package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.authoring.ExactTime;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.validation.DecodedValue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** Packaged native ruler routing over a fixture-owned transport; not a Replay seek backend. */
final class PlatformTimeTransportChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "TIME_TRANSPORT", PlatformTimeTransportChecks::new);
  }

  private static final int PRIMARY = InputConstants.MOUSE_BUTTON_LEFT;
  private static final ExactTime.Domain TICKS =
      new ExactTime.Domain(ExactTime.Unit.REPLAY_TICKS, new TimeCurve.Domain("example:transport"));

  private static ExactTime time(long numerator, long denominator) {
    return ExactTime.of(TICKS, numerator, denominator);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final net.minecraft.client.gui.screens.Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(), observations = new JsonArray();
  private final JsonObject finalUsage = new JsonObject();
  private OwnedScreen screen;
  private AbstractWidget widget;
  private int stage, beforeCalls;
  private long frame;
  private boolean focusRequested;

  private PlatformTimeTransportChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean value) {
    if (!value) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private boolean ready() {
    if (PlatformFrameObservations.sequence() - frame < 4) return false;
    if (!client.isWindowActive()) {
      if (!focusRequested) NativeClientProbe.requestWindowFocus(client);
      focusRequested = true;
      return false;
    }
    if (focusRequested) {
      focusRequested = false;
      frame = PlatformFrameObservations.sequence();
      return false;
    }
    return true;
  }

  private void key(String name) {
    check("native root key handled: " + name, NativeClientProbe.key(screen, name, true));
    NativeClientProbe.key(screen, name, false);
  }

  private String narration() {
    return NativeClientProbe.narration(widget::updateNarration);
  }

  private double x(double time) {
    return widget.getX() + 6 + (widget.getWidth() - 12) * time / 10;
  }

  private double y() {
    return widget.getY() + 12;
  }

  private void observe(String name) {
    var row = new JsonObject();
    row.addProperty("name", name);
    row.addProperty("calls", screen.calls.size());
    row.addProperty("mappingCalls", screen.mappingCalls);
    row.add("processed", exact(screen.processed));
    row.addProperty("stamp", screen.stamp.toString());
    screen.latest.ifPresent(
        request -> {
          row.add("requested", exact(request.target()));
          row.addProperty("phase", request.phase().name());
          row.addProperty("generation", request.generation());
        });
    screen.tracked.ifPresent(
        request -> {
          var tracked = new JsonObject();
          tracked.add("target", exact(request.target()));
          tracked.addProperty("generation", request.generation());
          tracked.addProperty("phase", request.phase().name());
          request.caller().ifPresent(caller -> tracked.addProperty("caller", caller.toString()));
          row.add("tracked", tracked);
        });
    row.addProperty("narration", narration());
    row.addProperty("captured", screen.mount.hasCapturedInteraction());
    observations.add(row);
  }

  private static JsonObject exact(ExactTime value) {
    var out = new JsonObject();
    out.addProperty("numerator", value.numerator().toString());
    out.addProperty("denominator", value.denominator().toString());
    out.addProperty("unit", value.domain().unit().name());
    return out;
  }

  public boolean tick() {
    if (stage != 0 && !ready()) return false;
    switch (stage) {
      case 0 -> {
        screen = new OwnedScreen();
        NativeScreens.open(client, screen);
        next(1);
      }
      case 1 -> {
        widget =
            widgets(screen).stream()
                .filter(w -> w.getClass().getSimpleName().equals("TimeTransportWidget"))
                .findFirst()
                .orElseThrow();
        check(
            "actual packaged native ruler visible and active",
            widget.visible && widget.active && widget.getWidth() > 32);
        check("ruler receives focus through original native root", focus(screen, widget));
        check(
            "paint did not map targets or enter service",
            screen.calls.isEmpty() && screen.mappingCalls == 0 && screen.paints > 0);
        observe("initial");
        driver.capture("time-transport-initial.png", () -> next(2));
      }
      case 2 -> {
        check(
            "continued paint and mounting have no request effects",
            screen.calls.isEmpty() && screen.mappingCalls == 0);
        key("key.keyboard.home");
        next(3);
      }
      case 3 -> {
        check(
            "Home enters one original exact target",
            screen.calls.size() == 1 && screen.last().target().equals(time(0, 1)));
        check(
            "requested zero does not manufacture processed zero",
            screen.processed.equals(time(2, 1))
                && screen.latest.orElseThrow().phase() == UiTimeTransport.Phase.PENDING);
        check(
            "narration separates request from processing",
            narration().contains("Waiting for processing") && narration().contains("Processed"));
        observe("pending-zero");
        driver.capture(
            "time-transport-pending.png",
            () -> {
              screen.settle();
              next(4);
            });
      }
      case 4 -> {
        check(
            "original explicit settlement changes processed observation",
            screen.processed.equals(time(0, 1))
                && screen
                    .tracked
                    .orElseThrow()
                    .processedAtSettlement()
                    .orElseThrow()
                    .equals(time(0, 1)));
        key("key.keyboard.right");
        next(5);
      }
      case 5 -> {
        check(
            "ordinary keyboard request uses exact owner step",
            screen.last().target().equals(time(1, 1)));
        check(
            "fine native keyboard input handled",
            NativeClientProbe.key(screen, "key.keyboard.right", NativeClientProbe.shiftModifier()));
        NativeClientProbe.key(screen, "key.keyboard.right", false);
        next(6);
      }
      case 6 -> {
        check(
            "fine step accumulates from requested position",
            screen.last().target().equals(time(5, 4)));
        check("fine request still leaves processed zero", screen.processed.equals(time(0, 1)));
        screen.phase(UiTimeTransport.Phase.HELD);
        next(7);
      }
      case 7 -> {
        check(
            "held request remains an observation rather than completed work",
            screen.latest.orElseThrow().phase() == UiTimeTransport.Phase.HELD
                && screen.processed.equals(time(0, 1)));
        observe("held");
        driver.capture(
            "time-transport-held.png",
            () -> {
              screen.foreign();
              next(8);
            });
      }
      case 8 -> {
        check(
            "latest foreign and tracked owned request remain distinct",
            screen.latest.orElseThrow().caller().isEmpty()
                && screen.tracked.orElseThrow().caller().isPresent()
                && screen.tracked.orElseThrow().phase() == UiTimeTransport.Phase.SUPERSEDED);
        check(
            "supersession is available through native narration",
            narration().contains("Superseded"));
        observe("foreign-superseded");
        check(
            "original native pointer down starts capture",
            NativeClientProbe.pointerDown(screen, x(6), y(), PRIMARY));
        next(9);
      }
      case 9 -> {
        check("pointer capture belongs to mounted ruler", screen.mount.hasCapturedInteraction());
        check(
            "native pointer drag handled",
            NativeClientProbe.drag(screen, x(8), y(), PRIMARY, x(8) - x(6), 0));
        NativeClientProbe.pointerUp(screen, x(8), y(), PRIMARY);
        next(10);
      }
      case 10 -> {
        check(
            "pointer release requests exact original target",
            screen.last().target().equals(time(8, 1)));
        check("pointer release retires local capture", !screen.mount.hasCapturedInteraction());
        check("pointer request does not claim processing", screen.processed.equals(time(4, 1)));
        observe("pointer-eight");
        check("second capture admitted", NativeClientProbe.pointerDown(screen, x(8), y(), PRIMARY));
        next(11);
      }
      case 11 -> {
        beforeCalls = screen.calls.size();
        key("key.keyboard.escape");
        NativeClientProbe.pointerUp(screen, x(8), y(), PRIMARY);
        next(12);
      }
      case 12 -> {
        check(
            "Escape retires only local capture without undoing entered requests",
            !screen.mount.hasCapturedInteraction()
                && screen.calls.size() == beforeCalls
                && screen.processed.equals(time(4, 1)));
        screen.enabled = false;
        next(13);
      }
      case 13 -> {
        beforeCalls = screen.calls.size();
        NativeClientProbe.pointerDown(screen, x(3), y(), PRIMARY);
        NativeClientProbe.pointerUp(screen, x(3), y(), PRIMARY);
        next(14);
      }
      case 14 -> {
        check(
            "withdrawn owner readiness prevents new native request",
            screen.calls.size() == beforeCalls && !screen.mount.hasCapturedInteraction());
        check(
            "all entered callers retain distinct original correlation",
            screen.calls.stream().map(UiTimeTransport.Seek::caller).distinct().count()
                == screen.calls.size());
        observe("withdrawn");
        driver.capture("time-transport-withdrawn.png", () -> next(15));
      }
      case 15 -> {
        var scope = screen.mount.scope();
        screen.closeHost();
        var usage = scope.usage();
        finalUsage.addProperty("scopes", usage.scopes());
        finalUsage.addProperty("states", usage.states());
        finalUsage.addProperty("stateBytes", usage.stateBytes());
        check(
            "original presentation resources retired",
            usage.scopes() == 0
                && usage.states() == 0
                && usage.stateBytes() == 0
                && scope.releaseFailure().isEmpty());
        NativeScreens.open(client, parent);
        next(16);
        return true;
      }
      default -> {
        return true;
      }
    }
    return false;
  }

  private final class OwnedScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Original transport owner thread");
            },
            OwnerContext.Limits.STANDARD);
    final UUID stamp = UUID.randomUUID();
    final UiReadKey<UiTimeTransport.Source<UUID>> sourceKey = key("example:transport_source");
    final UiReadKey<TimeTransportParts.Window> windowKey = key("example:transport_window");
    final List<UiTimeTransport.Seek<UUID>> calls = new ArrayList<>();
    ExactTime processed = time(2, 1);
    Optional<UiTimeTransport.Observation> latest = Optional.empty(), tracked = Optional.empty();
    long generation, publication, paints;
    int mappingCalls;
    boolean enabled = true;
    ClientUiMount mount;
    UiObservation<UiTimeTransport.Source<UUID>> sourcePublication;

    OwnedScreen() {
      super(Component.literal("Original transport observations"));
      publish();
    }

    <T> UiReadKey<T> key(String id) {
      return new UiReadKey<>(
          DocumentId.parse(id),
          SnapshotPolicy.immutable(),
          SnapshotContext.Limits.CONFIGURATION,
          4096,
          ignored -> 1024);
    }

    void publish() {
      sourcePublication =
          new UiObservation.Available<>(
              sourceKey.capture(
                  new UiTimeTransport.Source<>(
                      stamp, TICKS, Optional.of(processed), latest, tracked)),
              ++publication);
    }

    UiTimeTransport.Seek<UUID> last() {
      return calls.getLast();
    }

    void phase(UiTimeTransport.Phase phase) {
      var request = latest.orElseThrow();
      latest =
          tracked =
              Optional.of(
                  new UiTimeTransport.Observation(
                      request.caller(),
                      request.generation(),
                      request.target(),
                      phase,
                      ValidationReport.VALID));
      publish();
    }

    void settle() {
      var request = latest.orElseThrow();
      processed = request.target();
      latest =
          tracked =
              Optional.of(
                  new UiTimeTransport.Observation(
                      request.caller(),
                      request.generation(),
                      request.target(),
                      UiTimeTransport.Phase.SETTLED,
                      Optional.of(processed),
                      ValidationReport.VALID));
      publish();
    }

    void foreign() {
      phase(UiTimeTransport.Phase.SUPERSEDED);
      processed = time(4, 1);
      latest =
          Optional.of(
              new UiTimeTransport.Observation(
                  Optional.empty(),
                  ++generation,
                  processed,
                  UiTimeTransport.Phase.SETTLED,
                  Optional.of(processed),
                  ValidationReport.VALID));
      publish();
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component(
                    (scope, props) -> {
                      var source = scope.observe(sourceKey, () -> sourcePublication);
                      var window =
                          scope.observe(
                              windowKey,
                              () ->
                                  new UiObservation.Available<>(
                                      windowKey.capture(
                                          new TimeTransportParts.Window(TICKS, 0, 10, 128)),
                                      1));
                      var requests =
                          new UiCommand<UiTimeTransport.Seek<UUID>>() {
                            public UiAvailability availability() {
                              return enabled
                                  ? UiAvailability.READY
                                  : UiAvailability.blocked(
                                      "example.transport_unavailable",
                                      "This original transport is unavailable.");
                            }

                            public UiActionResult invoke(UiTimeTransport.Seek<UUID> request) {
                              if (!enabled || !request.stamp().equals(stamp))
                                return new UiActionResult.Refused(
                                    new PolicyRefusal(
                                            "example.transport_changed",
                                            "Reopen the original transport before seeking.")
                                        .report(),
                                    Optional.empty());
                              calls.add(request);
                              latest =
                                  tracked =
                                      Optional.of(
                                          new UiTimeTransport.Observation(
                                              Optional.of(request.caller()),
                                              ++generation,
                                              request.target(),
                                              UiTimeTransport.Phase.PENDING,
                                              ValidationReport.VALID));
                              publish();
                              return new UiActionResult.Applied();
                            }
                          };
                      var transport =
                          Views.timeTransport(
                              "original_transport",
                              new TimeTransportParts<>(
                                  UiText.of(
                                      Component.literal(
                                          "Original position (quarter-tick targets)")),
                                  UiText.of(
                                      Component.literal(
                                          "Independent fixture transport; requests do not edit, save, or complete themselves.")),
                                  TICKS,
                                  source,
                                  requests,
                                  window,
                                  value -> {
                                    mappingCalls++;
                                    return DecodedValue.success(time(Math.round(value * 4), 4));
                                  },
                                  time(1, 1),
                                  time(1, 4)));
                      return Views.focusRegion(
                          "transport-focus", "original_transport", List.of(transport));
                    },
                    "transport_owner")
                .bounds(bounds)
                .theme(theme())
                .build();
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public void render(FormCanvas canvas, int x, int y, float delta) {
      super.render(canvas, x, y, delta);
      paints++;
    }

    public void removed() {
      if (mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null && mount.isOpen()) mount.close();
      if (owner.isOpen()) owner.close();
    }
  }

  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("status", stage == 16 ? "PASS" : "INCOMPLETE");
    out.addProperty("stage", stage);
    out.add("checks", checks);
    out.add("observations", observations);
    out.add("finalUsage", finalUsage);
    out.addProperty(
        "scope",
        "Actual packaged native root/ruler input and cached marker/narration routing over this fixture's original transport. No real Replay seek, history, persistence, GPU, export, physical HID, or processing acknowledgement is inferred from request entry.");
    return out;
  }

  public void close() {
    if (screen != null) screen.closeHost();
    if (NativeScreens.current(client) == screen) NativeScreens.open(client, parent);
  }

  public String diagnostic() {
    return "time-transport stage=" + stage + " windowActive=" + client.isWindowActive();
  }
}
