package design.inherent.reform.minecraft.client;

import design.inherent.reform.migration.*;
import design.inherent.reform.minecraft.command.MigrationFeedback;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.ValidationReport;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** A retained recovery body over the original source service; no editor, source IO, or writer. */
final class ClientMigrationControls<T> implements AutoCloseable {
  private record Stamp(Object status, long revision) {}

  private final Supplier<Optional<MigrationActions<T>>> source;
  private final Consumer<MigrationReceipt<?>> settled;
  private final design.inherent.reform.presentation.FormPresentation presentation;
  private MigrationPlan<T> upgrade;
  private MigrationResumePlan<T> resume;
  private RecoveryPointRef restore;
  private MigrationInspection restoreBasis;
  private OperationHandle<?> pending;
  private ValidationReport report = ValidationReport.VALID;
  private Component outcome = Component.empty();
  private UUID outcomeReceipt;
  private Object frame;
  private long revision;
  private boolean closed;

  ClientMigrationControls(
      Supplier<Optional<MigrationActions<T>>> source, Consumer<MigrationReceipt<?>> settled) {
    this(source, settled, design.inherent.reform.presentation.FormPresentation.EMPTY);
  }

  ClientMigrationControls(
      Supplier<Optional<MigrationActions<T>>> source,
      Consumer<MigrationReceipt<?>> settled,
      design.inherent.reform.presentation.FormPresentation presentation) {
    this.source = Objects.requireNonNull(source);
    this.settled = Objects.requireNonNull(settled);
    this.presentation = Objects.requireNonNull(presentation);
  }

  Object stamp() {
    return new Stamp(source.get().map(MigrationActions::status), revision);
  }

  private static MutableComponent text(String key, String fallback) {
    return Component.translatableWithFallback("reform.migration." + key, fallback);
  }

  private Button button(
      ClientTheme theme,
      Component label,
      boolean enabled,
      BooleanSupplier admitted,
      Object token,
      Runnable selected) {
    var button =
        theme
            .buttonBuilder(
                label,
                ignored -> {
                  if (!closed && frame == token && admitted.getAsBoolean() && pending == null)
                    selected.run();
                })
            .bounds(0, 0, Math.max(80, Minecraft.getInstance().font.width(label) + 20), 20)
            .build();
    button.active = enabled && pending == null;
    return button;
  }

  void append(FormPanel panel, ClientTheme theme, BooleanSupplier admitted) {
    Object token = new Object();
    frame = token;
    var actions = source.get();
    if (closed || actions.isEmpty()) return;
    var actual = actions.orElseThrow();
    var status = actual.status();
    var inspected = status.source();
    panel.row(
        text("format", "Settings format"),
        inspected
            .map(MigrationFeedback::inspection)
            .orElseGet(() -> text("not_inspected", "The source has not been inspected.")));
    panel.row(
        Component.empty(),
        Component.empty(),
        button(
            theme,
            text("inspect", "Inspect saved settings"),
            true,
            admitted,
            token,
            () ->
                submit(
                    () -> actual.inspect(OperationDescriptor.EntryPoint.GUI),
                    value -> {
                      clearSelections();
                      report = value.report();
                      outcome = MigrationFeedback.inspection(value);
                    })),
        button(
            theme,
            text("preview", "Preview upgrade"),
            status.canPreview(),
            admitted,
            token,
            () ->
                submit(
                    () -> actual.preview(OperationDescriptor.EntryPoint.GUI),
                    value -> {
                      clearSelections();
                      upgrade = value.plan().orElse(null);
                      report = value.report();
                      outcome =
                          value.plan().isPresent()
                              ? text("preview_ready", "The upgrade preview is ready for review.")
                              : MigrationFeedback.inspection(value.inspection());
                    })));
    if (upgrade != null) {
      var selected = upgrade;
      panel.row(
          text("upgrade_review", "Upgrade review"),
          Component.literal(
              "Version "
                  + selected.fromVersion()
                  + " to "
                  + selected.toVersion()
                  + "; "
                  + selected.changes().retainedCount()
                  + " changed fields; "
                  + selected.changes().omittedCount()
                  + " additional changes."),
          button(
              theme,
              text("upgrade", "Upgrade saved settings"),
              status.canCommit(),
              admitted,
              token,
              () -> {
                upgrade = null;
                submit(
                    () -> actual.commit(OperationDescriptor.EntryPoint.GUI, selected),
                    this::receipt);
              }));
      for (var path : selected.changes().paths())
        panel.row(
            FieldLabels.input(
                selected.documentId(),
                path,
                text("whole_document", "Whole document"),
                presentation),
            Component.empty());
    }
    status
        .activeOperation()
        .ifPresent(
            operation ->
                panel.row(
                    text("unfinished", "Unfinished operation"),
                    Component.literal(operation.toString()),
                    button(
                        theme,
                        text("reconcile", "Inspect recovery"),
                        status.canReconcile(),
                        admitted,
                        token,
                        () ->
                            submit(
                                () ->
                                    actual.reconcile(OperationDescriptor.EntryPoint.GUI, operation),
                                value -> {
                                  clearSelections();
                                  resume = value.resumePlan().orElse(null);
                                  report = value.report();
                                  outcome = MigrationFeedback.relation(value.relation());
                                }))));
    if (resume != null) {
      var selected = resume;
      panel.row(
          text("resume_review", "Recovery review"),
          Component.literal(
              "Observed source: " + selected.relation().name().toLowerCase(Locale.ROOT)),
          button(
              theme,
              text("resume", "Resume saved operation"),
              true,
              admitted,
              token,
              () -> {
                resume = null;
                submit(
                    () -> actual.resume(OperationDescriptor.EntryPoint.GUI, selected),
                    this::receipt);
              }));
    }
    for (var point : status.recoveryPoints()) {
      var selected = point.point();
      panel.row(
          text("recovery_point", "Recovery point"),
          Component.literal(selected.operationId() + "; " + point.storedBytes() + " bytes"),
          button(
              theme,
              text("review_restore", "Review restore"),
              status.canRestore(),
              admitted,
              token,
              () ->
                  submit(
                      () -> actual.inspect(OperationDescriptor.EntryPoint.GUI),
                      value -> {
                        clearSelections();
                        restore = selected;
                        restoreBasis = value;
                        outcome =
                            text(
                                "restore_warning",
                                "Restoring replaces saved settings with this point's original bytes. The current bytes will be retained first.");
                      })));
    }
    if (restore != null && restoreBasis != null) {
      var selected = restore;
      var basis = restoreBasis;
      panel.row(
          text("restore_review", "Restore review"),
          Component.literal(selected.operationId().toString()),
          button(
              theme,
              text("restore", "Restore saved settings"),
              status.canRestore(),
              admitted,
              token,
              () -> {
                clearSelections();
                submit(
                    () -> actual.restore(OperationDescriptor.EntryPoint.GUI, selected, basis),
                    this::receipt);
              }));
    }
    if (pending != null)
      panel.row(
          text("working", "Working"),
          text(
              "working_detail",
              "Wait for the operation's actual result. Cancelling does not undo saved changes."));
    if (!outcome.getString().isEmpty()
        && (outcomeReceipt == null
            || status
                .lastReceipt()
                .map(last -> !last.operationId().equals(outcomeReceipt))
                .orElse(true))) panel.row(text("result", "Result"), outcome);
    status
        .lastReceipt()
        .ifPresent(
            last -> {
              panel.row(text("last_change", "Last change"), MigrationFeedback.receipt(last));
              var remaining =
                  last.originalReceipt().map(value -> value.requirements()).orElse(List.of());
              for (var requirement : remaining.stream().limit(64).toList())
                panel.row(
                    status
                        .source()
                        .map(
                            value ->
                                FieldLabels.input(
                                    value.documentId(),
                                    requirement.path(),
                                    text("application_required", "Application required"),
                                    presentation))
                        .orElseGet(() -> text("application_required", "Application required")),
                    Component.literal(requirement.explanation()));
              if (remaining.size() > 64)
                panel.row(
                    text("more_requirements", "Additional requirements"),
                    text(
                        "requirements_omitted",
                        "More application requirements remain in the original result."));
            });
    var diagnostics =
        java.util.stream.Stream.concat(status.report().issues().stream(), report.issues().stream())
            .distinct()
            .toList();
    for (var issue : diagnostics.stream().limit(64).toList())
      panel.row(Component.literal(issue.code()), Component.literal(issue.fallback()));
    if (diagnostics.size() > 64)
      panel.row(
          text("more_details", "Additional details"),
          text(
              "details_omitted",
              "More diagnostics are available from the original operation result."));
  }

  private void clearSelections() {
    upgrade = null;
    resume = null;
    restore = null;
    restoreBasis = null;
  }

  private void receipt(MigrationReceipt<T> receipt) {
    clearSelections();
    report = receipt.report();
    outcomeReceipt = receipt.operationId();
    outcome = MigrationFeedback.receipt(receipt);
    if (receipt.phase() == MigrationPhase.SETTLED) settled.accept(receipt);
  }

  private <R> void submit(Supplier<OperationHandle<R>> begin, Consumer<R> accepted) {
    if (closed || pending != null) return;
    try {
      var handle = begin.get();
      pending = handle;
      outcomeReceipt = null;
      outcome = Component.empty();
      revision++;
      handle
          .completion()
          .whenComplete(
              (result, failed) ->
                  Minecraft.getInstance()
                      .execute(
                          () -> {
                            if (closed || pending != handle) return;
                            pending = null;
                            revision++;
                            if (failed != null) {
                              outcome =
                                  text(
                                      "unavailable",
                                      "The operation did not return a result. Inspect saved settings and recovery before retrying.");
                              clearSelections();
                              return;
                            }
                            report = result.report();
                            if (result.result().isPresent())
                              accepted.accept(result.result().orElseThrow());
                            else {
                              clearSelections();
                              outcome =
                                  Component.literal(result.state().name().toLowerCase(Locale.ROOT));
                            }
                          }));
    } catch (PolicyRefusal refused) {
      outcomeReceipt = null;
      outcome = text("not_started", "The operation was not started.");
      report = refused.report();
      clearSelections();
      revision++;
    }
  }

  Component narration() {
    return source
        .get()
        .flatMap(value -> value.status().source())
        .map(
            value ->
                text("format", "Settings format")
                    .append(". ")
                    .append(MigrationFeedback.state(value.state()))
                    .append(". ")
                    .append(outcome))
        .orElseGet(() -> outcome.copy());
  }

  @Override
  public void close() {
    if (closed) return;
    closed = true;
    frame = null;
    clearSelections();
    var active = pending;
    pending = null;
    if (active != null)
      try {
        active.requestCancellation();
      } catch (PolicyRefusal retired) {
        /* original service retains completion */
      }
  }
}
