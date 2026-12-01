package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.UiComponent;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.network.chat.Component;

/** Explicitly mounted, read-only developer presentation over existing guarded inspection. */
public final class ClientUiInspector {
  private enum Action {
    CAPTURE,
    CLEAR,
    PREVIOUS,
    NEXT
  }

  /** Called only by Capture; delegate to a supported, already existing inspection target. */
  @FunctionalInterface
  public interface Target {
    Optional<ClientUiInspectionSnapshot> capture(UiInspectionSnapshot.Limits limits);
  }

  /** Payload admission is retained-data accounting, not a JVM or native-memory measurement. */
  public record Options(UiInspectionSnapshot.Limits traversal, long maximumPayloadBytes) {
    public static final Options STANDARD = new Options(UiInspectionSnapshot.Limits.STANDARD, 65536);

    public Options {
      Objects.requireNonNull(traversal);
      if (maximumPayloadBytes < 1024 || maximumPayloadBytes > 1048576)
        throw new IllegalArgumentException("Use an inspection payload allowance of 1 KiB to 1 MiB");
    }
  }

  /** No target capture occurs while constructing or mounting this component. */
  public static UiComponent<Target> component(Options options) {
    Objects.requireNonNull(options);
    return (scope, target) -> new Panel(scope, Objects.requireNonNull(target), options).content();
  }

  public static UiComponent<Target> component() {
    return component(Options.STANDARD);
  }

  private record Display(List<String> pages, int page, long retainedBytes, boolean captured) {
    Display {
      pages = List.copyOf(pages);
    }

    static Display empty() {
      return new Display(List.of("No inspection captured."), 0, 128, false);
    }
  }

  private static final class Panel {
    final UiScope scope;
    final Target target;
    final Options options;
    final UiReadKey<Display> key;
    final UiRead<Display> read;
    Display display = Display.empty();
    ClientUiInspectionSnapshot packet;
    UiDisclosure admission = UiDisclosure.OPEN;
    long revision = 1;

    Panel(UiScope scope, Target target, Options options) {
      this.scope = scope;
      this.target = target;
      this.options = options;
      key =
          new UiReadKey<>(
              DocumentId.parse("reform:inspection_display"),
              SnapshotPolicy.immutable(),
              SnapshotContext.Limits.CONFIGURATION,
              options.maximumPayloadBytes(),
              Display::retainedBytes);
      scope.onRetire(
          () -> {
            packet = null;
            display = Display.empty();
            admission = UiDisclosure.OPEN;
          });
      read =
          scope.observe(
              key,
              new UiRead<>() {
                public UiObservation<Display> snapshot() {
                  return new UiObservation.Available<>(key.capture(display), revision);
                }

                public UiDisclosure disclosure() {
                  return admission;
                }
              });
    }

    ViewSpec content() {
      return Views.column(
          "inspection",
          List.of(
              Views.text(
                  "purpose",
                  text("title", "Developer inspection"),
                  text(
                      "help",
                      "Capture reads mounted component metadata only. It does not edit, save, apply, or invoke inspected commands. If details become unavailable, capture again when the target is attached and readable.")),
              Views.actions(
                  "actions",
                  List.of(
                      action(
                          "capture",
                          "Capture",
                          "Read one bounded metadata snapshot from the existing target.",
                          Action.CAPTURE),
                      action(
                          "clear",
                          "Clear capture",
                          "Release this inspection without changing the inspected application.",
                          Action.CLEAR),
                      action(
                          "previous",
                          "Previous page",
                          "Read the previous page of the same historical capture.",
                          Action.PREVIOUS),
                      action(
                          "next",
                          "Next page",
                          "Read the next page of the same historical capture.",
                          Action.NEXT))),
              Views.text(
                  "page",
                  UiText.of(Component.empty()),
                  UiText.from(
                      read,
                      value ->
                          value.captured()
                              ? Component.translatableWithFallback(
                                  "reform.inspection.page",
                                  "Page %s of %s",
                                  value.page() + 1,
                                  value.pages().size())
                              : Component.empty())),
              Views.text(
                  "details",
                  UiText.of(Component.empty()),
                  UiText.from(read, value -> Component.literal(value.pages().get(value.page()))))));
    }

    private ViewSpec action(String id, String label, String help, Action operation) {
      return Views.action(
          id,
          UiText.of(text(id, label)),
          UiText.of(text(id + ".help", help)),
          new UiCommand<>() {
            public List<UiRead<?>> dependencies() {
              return operation == Action.PREVIOUS || operation == Action.NEXT
                  ? List.of(read)
                  : List.of();
            }

            public UiAvailability availability() {
              try {
                scope.requireCurrent();
                if (operation == Action.PREVIOUS || operation == Action.NEXT) {
                  var observed = read.snapshot();
                  if (observed instanceof UiObservation.Unavailable<Display> denied)
                    return new UiAvailability(false, denied.report());
                  var current = observed.value();
                  if (!current.captured())
                    return UiAvailability.blocked(
                        "ui.inspection_no_capture", "Capture an inspection before changing pages.");
                  if (operation == Action.PREVIOUS
                      ? current.page() == 0
                      : current.page() + 1 == current.pages().size())
                    return UiAvailability.blocked(
                        "ui.inspection_page_boundary",
                        operation == Action.PREVIOUS
                            ? "This is the first page of this capture."
                            : "This is the last page of this capture.");
                }
                return UiAvailability.READY;
              } catch (PolicyRefusal closed) {
                return UiAvailability.blocked(
                    "ui.inspection_closed", "This inspection panel is closed.");
              }
            }

            public UiActionResult invoke(Void ignored) {
              var ready = availability();
              if (!ready.available())
                return new UiActionResult.Refused(ready.report(), Optional.empty());
              try {
                try {
                  scope.update(() -> change(operation));
                } finally {
                  if (scope.isOpen()) scope.refreshObservation(read);
                }
                var observed = read.snapshot();
                if (observed instanceof UiObservation.Unavailable<Display> denied)
                  return new UiActionResult.Refused(denied.report(), Optional.empty());
                return new UiActionResult.Applied();
              } catch (PolicyRefusal refused) {
                return new UiActionResult.Refused(refused.report(), Optional.empty());
              }
            }
          });
    }

    private void change(Action operation) {
      if (revision == Long.MAX_VALUE)
        throw new PolicyRefusal(
            "ui.inspection_epoch_exhausted", "Reopen this panel before another capture.");
      if (operation == Action.CAPTURE) {
        // Clear first: a refused replacement cannot leave old details claiming to be the new
        // capture.
        clear();
        try {
          var captured = Objects.requireNonNull(target.capture(options.traversal()));
          if (captured.isEmpty())
            throw new PolicyRefusal(
                "ui.inspection_target_absent",
                "No existing component is available. Attach the target and capture again.");
          var original = captured.orElseThrow();
          if (original.originContains(scope))
            throw new PolicyRefusal(
                "ui.inspection_recursive",
                "Inspect a separate component, not this panel's own source tree.");
          var data = prepare(original.metadata(), options.maximumPayloadBytes());
          var guard = scope.captureDisclosure(original::metadata);
          key.capture(data); // Validate the complete retained payload before publishing it.
          packet = original;
          display = data;
          admission = guard;
        } catch (PolicyRefusal refused) {
          scope.refreshObservation(read);
          var code = refused.report().issues().getFirst().code();
          if (code.equals("ui.inspection_payload_exceeded")) throw oversized();
          if (code.equals("ui.inspection_recursive"))
            throw new PolicyRefusal(
                "ui.inspection_recursive",
                "Inspect a separate component, not this panel's own source tree.");
          if (code.equals("ui.inspection_target_absent"))
            throw new PolicyRefusal(
                "ui.inspection_target_absent",
                "No existing component is available. Attach the target and capture again.");
          throw new PolicyRefusal(
              "ui.inspection_unavailable",
              "Inspection could not be captured. Use a readable attached target and smaller inspection limits, then capture again.");
        } catch (RuntimeException failed) {
          // The callback supplies no disclosure for a private failure. Do not attach its cause
          // or exception message to this panel's otherwise public Capture action receipt.
          scope.refreshObservation(read);
          throw new PolicyRefusal(
              "ui.inspection_failed",
              "Inspection could not be captured. Check the target in its owning application, then capture again.");
        }
      } else if (operation == Action.CLEAR) clear();
      else {
        display =
            new Display(
                display.pages(),
                display.page() + (operation == Action.PREVIOUS ? -1 : 1),
                display.retainedBytes(),
                true);
        revision++;
      }
    }

    private void clear() {
      packet = null;
      display = Display.empty();
      admission = UiDisclosure.OPEN;
      revision++;
    }
  }

  private static Display prepare(ClientUiInspectionSnapshot.Metadata m, long maximumBytes) {
    var graph = m.graph();
    long retained =
        512L
            + 32L * graph.scopes().size()
            + 48L * graph.nodes().size()
            + 24L * graph.dependencies().size()
            + 96L * graph.operations().size()
            + 96L * m.parts().size()
            + 128L * m.controls().size();
    for (var part : m.parts()) {
      retained = Math.addExact(retained, 2L * part.kind().length());
      for (var code : part.refusalCodes()) retained = Math.addExact(retained, 2L * code.length());
    }
    if (retained > maximumBytes) throw oversized();
    var rows = new Rows(retained, maximumBytes);
    rows.add("Historical metadata; identities are local to the captured kernel.");
    rows.add(
        "Format "
            + graph.formatVersion()
            + "; graph revision "
            + graph.revision()
            + "; attachment "
            + m.attachment()
            + "; locally attached "
            + m.locallyAttached());
    rows.add(
        "Traversal truncated: "
            + (graph.truncated() || m.truncated())
            + "; redacted nodes: "
            + graph.redactedNodes()
            + "; unobserved controls: "
            + m.unobservedControls());
    rows.add(
        "Included admitted-node payload bytes: "
            + (graph.includedStateBytes().isPresent()
                ? graph.includedStateBytes().getAsLong()
                : "unobserved")
            + ". Not heap, native, GPU, or a global total.");
    rows.add("Drawn/extracted/presented: " + m.drawn() + "/" + m.extracted() + "/" + m.presented());
    rows.add(
        "Bounds and clips use logical GUI units. Focus and pointer capture describe only the inspected panel.");
    for (var s : graph.scopes()) rows.add("Scope " + s.identity() + "; parent " + s.parent());
    for (var n : graph.nodes())
      rows.add(
          "Node "
              + n.identity()
              + "; scope "
              + n.scope()
              + "; "
              + n.kind()
              + " "
              + n.state()
              + "; revision "
              + n.revision());
    for (var edge : graph.dependencies())
      rows.add("Dependency " + edge.input() + " → " + edge.dependent());
    for (var part : m.parts())
      rows.add(
          "Part scope "
              + part.scope()
              + "; "
              + part.kind()
              + "; available "
              + part.available()
              + "; refusal codes "
              + part.refusalCodes());
    for (var c : m.controls())
      rows.add(
          "Control "
              + c.scope()
              + "/"
              + c.ordinal()
              + "; bounds "
              + bounds(c.bounds())
              + "; clip "
              + c.clip().map(ClientUiInspector::bounds).orElse("unobserved")
              + "; visible "
              + c.visible()
              + "; active "
              + c.active()
              + "; local focus "
              + c.panelFocused()
              + "; local pointer capture "
              + c.panelPointerCaptured());
    rows.add(
        "Supported operation observations (per admitted node): "
            + graph.operations().size()
            + "; not a global job count.");
    for (var op : graph.operations())
      rows.add(
          "Operation node "
              + op.node()
              + "; current "
              + operation(op.current())
              + "; previous "
              + op.previous().map(ClientUiInspector::operation).orElse("not observed"));
    return rows.finish();
  }

  private static String bounds(design.inherent.reform.presentation.FormGeometry.Placement value) {
    return value.x() + "," + value.y() + " " + value.width() + "x" + value.height();
  }

  private static String operation(UiInspectionSnapshot.OperationState value) {
    return value.state()
        + " (revision "
        + value.revision()
        + ", started "
        + value.started()
        + ", cancellation requested "
        + value.cancellationRequested()
        + ")";
  }

  private static final class Rows {
    final long maximumBytes;
    final List<String> pages = new ArrayList<>();
    final StringBuilder page = new StringBuilder();
    long retained;

    Rows(long retained, long maximumBytes) {
      this.retained = retained;
      this.maximumBytes = maximumBytes;
    }

    void add(String row) {
      if (row.length() > 3500) throw oversized();
      retained = Math.addExact(retained, 2L * row.length() + 64);
      if (retained > maximumBytes) throw oversized();
      if (page.length() + row.length() + 1 > 3500) {
        pages.add(page.toString());
        page.setLength(0);
      }
      if (!page.isEmpty()) page.append('\n');
      page.append(row);
    }

    Display finish() {
      if (!page.isEmpty()) pages.add(page.toString());
      return new Display(pages, 0, retained, true);
    }
  }

  private static PolicyRefusal oversized() {
    return new PolicyRefusal(
        "ui.inspection_payload_exceeded",
        "Inspection metadata exceeds this panel's payload allowance. Use smaller inspection limits and capture again.");
  }

  private static Component text(String key, String fallback) {
    return Component.translatableWithFallback("reform.inspection." + key, fallback);
  }

  private ClientUiInspector() {}
}
