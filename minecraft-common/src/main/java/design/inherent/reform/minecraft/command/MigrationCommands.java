package design.inherent.reform.minecraft.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.migration.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.ValidationReport;
import java.util.*;
import java.util.function.*;
import net.minecraft.network.chat.Component;
import org.slf4j.LoggerFactory;

/** Explicit registered commands over an already admitted source service; never opens an editor. */
public final class MigrationCommands {
  public record Target<T>(
      DocumentId document,
      OwnerContext context,
      OwnerContext.Access access,
      MigrationActions<T> actions) {
    public Target {
      Objects.requireNonNull(document);
      Objects.requireNonNull(context);
      Objects.requireNonNull(access);
      if (!access.context().equals(context.id()))
        throw new IllegalArgumentException(
            "Migration command access belongs to another owner context");
      Objects.requireNonNull(actions);
    }
  }

  public interface Binding<S, T> {
    /** Cached actual actor/context lookup only. No file reads, default creation, or new owner. */
    Optional<Target<T>> existing(S source);

    boolean available(S source);

    void requireInvocation(S source);

    void reply(S source, SettingsCommands.Reply reply);
  }

  private MigrationCommands() {}

  public static <S, T> LiteralArgumentBuilder<S> branch(Binding<S, T> binding) {
    return new Bridge<>(binding).tree();
  }

  private record Selection<T, V>(Target<T> target, V value) {}

  private record Review<T>(UUID id, MigrationPlan<T> plan) {}

  private static final class Bridge<S, T> {
    private final Binding<S, T> binding;
    private final LinkedHashMap<UUID, Selection<T, OperationHandle<?>>> handles =
        new LinkedHashMap<>();
    private Selection<T, Review<T>> preview;
    private Selection<T, MigrationResumePlan<T>> resume;
    private Selection<T, MigrationInspection> inspection;
    private long reviewRequest;

    Bridge(Binding<S, T> binding) {
      this.binding = Objects.requireNonNull(binding);
    }

    LiteralArgumentBuilder<S> tree() {
      var root = LiteralArgumentBuilder.<S>literal("migration").requires(binding::available);
      root.then(
          LiteralArgumentBuilder.<S>literal("inspect")
              .executes(
                  command ->
                      invoke(
                          command.getSource(),
                          target ->
                              target.actions().inspect(OperationDescriptor.EntryPoint.COMMAND),
                          (target, handle, value) -> {
                            requireDocument(target, value.documentId());
                            inspection = new Selection<>(target, value);
                          },
                          null)));
      root.then(
          LiteralArgumentBuilder.<S>literal("preview")
              .executes(
                  command -> {
                    long request = ++reviewRequest;
                    return invoke(
                        command.getSource(),
                        target -> target.actions().preview(OperationDescriptor.EntryPoint.COMMAND),
                        (target, handle, value) -> {
                          requireDocument(target, value.inspection().documentId());
                          if (request == reviewRequest)
                            preview =
                                value
                                    .plan()
                                    .map(
                                        plan ->
                                            new Selection<>(
                                                target, new Review<>(handle.snapshot().id(), plan)))
                                    .orElse(null);
                        },
                        "Use migration upgrade <preview-operation-id> only after reviewing this exact preview.");
                  }));
      root.then(
          LiteralArgumentBuilder.<S>literal("upgrade")
              .then(
                  argument(
                      "review",
                      (source, id) ->
                          invoke(
                              source,
                              target -> {
                                var selected = preview;
                                if (selected == null
                                    || !same(selected.target(), target)
                                    || !selected.value().id().equals(id))
                                  throw missing(
                                      target,
                                      "Preview this source again and review its operation ID before upgrading.");
                                preview = null;
                                return target
                                    .actions()
                                    .commit(
                                        OperationDescriptor.EntryPoint.COMMAND,
                                        selected.value().plan());
                              },
                              (target, handle, value) -> {},
                              null))));
      root.then(
          LiteralArgumentBuilder.<S>literal("reconcile")
              .then(
                  argument(
                      "operation",
                      (source, id) ->
                          invoke(
                              source,
                              target ->
                                  target
                                      .actions()
                                      .reconcile(OperationDescriptor.EntryPoint.COMMAND, id),
                              (target, handle, value) -> {
                                requireDocument(target, value.inspection().documentId());
                                inspection = new Selection<>(target, value.inspection());
                                resume =
                                    value
                                        .resumePlan()
                                        .map(plan -> new Selection<>(target, plan))
                                        .orElse(null);
                              },
                              "If a continuation is available, migration resume <recovery-operation-id> confirms that retained operation."))));
      root.then(
          LiteralArgumentBuilder.<S>literal("resume")
              .then(
                  argument(
                      "operation",
                      (source, id) ->
                          invoke(
                              source,
                              target -> {
                                var selected = resume;
                                if (selected == null
                                    || !same(selected.target(), target)
                                    || !selected.value().operationId().equals(id))
                                  throw missing(
                                      target,
                                      "Reconcile this recovery operation and review the current source before resuming.");
                                resume = null;
                                return target
                                    .actions()
                                    .resume(
                                        OperationDescriptor.EntryPoint.COMMAND, selected.value());
                              },
                              (target, handle, value) -> {},
                              null))));
      root.then(
          LiteralArgumentBuilder.<S>literal("restore")
              .then(
                  argument(
                      "operation",
                      (source, id) ->
                          invoke(
                              source,
                              target -> {
                                var basis = inspection;
                                if (basis == null || !same(basis.target(), target))
                                  throw missing(
                                      "Inspect the current saved settings and recovery points before selecting a restore.");
                                var point =
                                    target.actions().status().recoveryPoints().stream()
                                        .map(RecoveryPointSummary::point)
                                        .filter(value -> value.operationId().equals(id))
                                        .findFirst()
                                        .orElseThrow(
                                            () ->
                                                missing(
                                                    "The inspected recovery point is unavailable; inspect the source again."));
                                inspection = null;
                                return target
                                    .actions()
                                    .restore(
                                        OperationDescriptor.EntryPoint.COMMAND,
                                        point,
                                        basis.value());
                              },
                              (target, handle, value) -> {},
                              null))));
      root.then(
          LiteralArgumentBuilder.<S>literal("status")
              .then(argument("operation", (source, id) -> retained(source, id, false))));
      root.then(
          LiteralArgumentBuilder.<S>literal("cancel")
              .then(argument("operation", (source, id) -> retained(source, id, true))));
      return root;
    }

    private RequiredArgumentBuilder<S, String> argument(
        String name, java.util.function.ToIntBiFunction<S, UUID> action) {
      return RequiredArgumentBuilder.<S, String>argument(name, StringArgumentType.word())
          .executes(
              command -> {
                UUID id;
                try {
                  String raw = StringArgumentType.getString(command, name);
                  id = UUID.fromString(raw);
                  if (!id.toString().equalsIgnoreCase(raw)) throw new IllegalArgumentException();
                } catch (IllegalArgumentException invalid) {
                  error(
                      command.getSource(),
                      new PolicyRefusal(
                          "migration.operation_id",
                          "Use the complete operation ID from the inspected result."));
                  return 0;
                }
                return action.applyAsInt(command.getSource(), id);
              });
    }

    @FunctionalInterface
    private interface Accepted<T, R> {
      void accept(Target<T> target, OperationHandle<R> handle, R value);
    }

    private <R> int invoke(
        S source,
        Function<Target<T>, OperationHandle<R>> operation,
        Accepted<T, R> accepted,
        String next) {
      try {
        var target = target(source);
        requireRead(target);
        while (handles.size() >= 16) {
          var old =
              handles.entrySet().stream()
                  .filter(item -> item.getValue().value().snapshot().terminal())
                  .findFirst();
          if (old.isEmpty())
            throw new PolicyRefusal(
                "operation.busy",
                "Wait for a current migration operation to finish before starting another.");
          handles.remove(old.orElseThrow().getKey());
        }
        var handle = operation.apply(target);
        handles.put(handle.snapshot().id(), new Selection<>(target, handle));
        deliver(
            source,
            new SettingsCommands.Reply(
                SettingsCommands.Kind.QUEUED,
                SettingsCommands.Level.INFO,
                Component.literal("Queued migration operation " + handle.snapshot().id()),
                Optional.of(handle.snapshot())));
        handle
            .completion()
            .whenComplete(
                (result, failed) ->
                    target
                        .context()
                        .onOwner(
                            () -> {
                              if (!current(source, target)) return null;
                              try {
                                requireRead(target);
                              } catch (PolicyRefusal hidden) {
                                error(
                                    source,
                                    hidden,
                                    Optional.of(
                                        new SettingsCommands.Correlation(
                                            handle.snapshot().id(),
                                            SettingsCommands.Kind.COMPLETED)));
                                return null;
                              }
                              if (failed != null) {
                                error(
                                    source,
                                    new PolicyRefusal(
                                        "migration.unavailable",
                                        "The operation returned no reliable result; inspect saved settings and recovery before retrying.",
                                        false));
                                return null;
                              }
                              try {
                                if (result.result().isPresent())
                                  accepted.accept(target, handle, result.result().orElseThrow());
                                terminal(source, result, SettingsCommands.Kind.COMPLETED, next);
                              } catch (PolicyRefusal refused) {
                                error(
                                    source,
                                    refused,
                                    Optional.of(
                                        new SettingsCommands.Correlation(
                                            result.id(), SettingsCommands.Kind.COMPLETED)));
                              }
                              return null;
                            }));
        return 1;
      } catch (PolicyRefusal refused) {
        error(source, refused);
        return 0;
      }
    }

    private void requireRead(Target<T> target) {
      try {
        target.access().require(OwnerContext.Right.READ);
      } catch (PolicyRefusal refused) {
        if (preview != null && same(preview.target(), target)) preview = null;
        if (resume != null && same(resume.target(), target)) resume = null;
        if (inspection != null && same(inspection.target(), target)) inspection = null;
        throw refused;
      }
    }

    private Target<T> target(S source) {
      binding.requireInvocation(source);
      var target =
          binding
              .existing(source)
              .orElseThrow(
                  () ->
                      new PolicyRefusal(
                          "owner.unavailable", "The migration owner is unavailable."));
      target.context().requireOwner();
      if (!current(source, target))
        throw new PolicyRefusal(
            "owner.closed", "The migration owner or command recipient changed.");
      return target;
    }

    private boolean current(S source, Target<T> target) {
      return target.context().isOpen()
          && binding.available(source)
          && binding.existing(source).filter(actual -> same(actual, target)).isPresent();
    }

    private static boolean same(Target<?> left, Target<?> right) {
      return left.context() == right.context()
          && left.access() == right.access()
          && left.actions() == right.actions()
          && left.document().equals(right.document());
    }

    private static void requireDocument(Target<?> target, DocumentId actual) {
      if (!target.document().equals(actual))
        throw new PolicyRefusal(
            "migration.foreign_plan", "The migration result belongs to another document.");
    }

    private int retained(S source, UUID id, boolean cancel) {
      try {
        var target = target(source);
        var selected = handles.get(id);
        if (selected == null || !same(selected.target(), target))
          throw missing(
              "This operation handle is no longer retained. Inspect recovery to find durable unfinished work.");
        if (!cancel) {
          try {
            requireRead(target);
          } catch (PolicyRefusal hidden) {
            error(
                source,
                hidden,
                Optional.of(new SettingsCommands.Correlation(id, SettingsCommands.Kind.STATUS)));
            return 0;
          }
          terminal(source, selected.value().snapshot(), SettingsCommands.Kind.STATUS, null);
        } else
          selected
              .value()
              .requestCancellation()
              .whenComplete(
                  (snapshot, failed) ->
                      target
                          .context()
                          .onOwner(
                              () -> {
                                if (current(source, target) && snapshot != null) {
                                  try {
                                    requireRead(target);
                                    terminal(
                                        source, snapshot, SettingsCommands.Kind.CANCELLATION, null);
                                  } catch (PolicyRefusal hidden) {
                                    error(
                                        source,
                                        hidden,
                                        Optional.of(
                                            new SettingsCommands.Correlation(
                                                id, SettingsCommands.Kind.CANCELLATION)));
                                  }
                                }
                                return null;
                              }));
        return 1;
      } catch (PolicyRefusal refused) {
        error(source, refused);
        return 0;
      }
    }

    private void terminal(
        S source, OperationSnapshot<?> snapshot, SettingsCommands.Kind kind, String next) {
      Object result = snapshot.result().orElse(null);
      ValidationReport report = snapshot.report();
      Component message = Component.literal(snapshot.state().name().toLowerCase(Locale.ROOT));
      if (result instanceof MigrationInspection value) {
        message = MigrationFeedback.inspection(value);
        report = value.report();
      } else if (result instanceof MigrationPreview<?> value) {
        message =
            MigrationFeedback.inspection(value.inspection())
                .copy()
                .append(
                    value.plan().isPresent()
                        ? " Upgrade preview available."
                        : " No upgrade plan was admitted.");
        report = value.report();
      } else if (result instanceof MigrationReconciliation<?> value) {
        message = MigrationFeedback.relation(value.relation());
        report = value.report();
      } else if (result instanceof MigrationReceipt<?> value) {
        message =
            MigrationFeedback.receipt(value)
                .copy()
                .append(" Recovery operation: " + value.operationId());
        report = value.report();
      }
      var text = new StringBuilder(message.getString());
      if (result instanceof MigrationReceipt<?> value) {
        var requirements =
            value.originalReceipt().map(actual -> actual.requirements()).orElse(List.of());
        int shown = 0;
        for (var requirement : requirements) {
          if (text.length() + requirement.explanation().length() > 5000) break;
          text.append("\nApplication required: ").append(requirement.explanation());
          shown++;
        }
        if (shown < requirements.size())
          text.append("\nAdditional application requirements remain in the operation result.");
      }
      int displayed = 0;
      for (var issue : report.issues()) {
        if (text.length() + issue.fallback().length() > 6000) break;
        text.append("\n").append(issue.code()).append(": ").append(issue.fallback());
        displayed++;
      }
      if (displayed < report.issues().size())
        text.append("\nAdditional diagnostics remain in the operation result.");
      if (next != null) text.append("\n").append(next);
      var level =
          report.valid()
              ? SettingsCommands.Level.INFO
              : result instanceof MigrationReceipt<?> value
                      && value.persistence()
                          == design.inherent.reform.storage.OwnedFile.Persistence.SAVED
                  ? SettingsCommands.Level.WARNING
                  : SettingsCommands.Level.ERROR;
      deliver(
          source,
          new SettingsCommands.Reply(
              kind, level, Component.literal(text.toString()), Optional.of(snapshot)));
    }

    private void error(S source, PolicyRefusal refused) {
      error(source, refused, Optional.empty());
    }

    private void error(
        S source, PolicyRefusal refused, Optional<SettingsCommands.Correlation> correlation) {
      deliver(
          source,
          new SettingsCommands.Reply(
              SettingsCommands.Kind.ERROR,
              SettingsCommands.Level.ERROR,
              Component.literal(
                  refused.report().issues().stream()
                      .findFirst()
                      .map(issue -> issue.code() + ": " + issue.fallback())
                      .orElse("The operation was refused.")),
              Optional.empty(),
              correlation));
    }

    private void deliver(S source, SettingsCommands.Reply reply) {
      try {
        binding.reply(source, reply);
      } catch (RuntimeException failed) {
        LoggerFactory.getLogger(MigrationCommands.class)
            .warn(
                "Migration feedback delivery failed; the original operation result is unchanged",
                failed);
      }
    }

    private static PolicyRefusal missing(Target<?> target, String next) {
      return target
          .actions()
          .status()
          .activeOperation()
          .map(
              operation ->
                  new PolicyRefusal(
                      "migration.recovery_pending",
                      "Inspect recovery for unfinished operation "
                          + operation
                          + " before choosing another saved-source change."))
          .orElseGet(() -> missing(next));
    }

    private static PolicyRefusal missing(String next) {
      return new PolicyRefusal("migration.review_required", next);
    }
  }
}
