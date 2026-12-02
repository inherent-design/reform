package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** Independent original selection owner and real native root events. Not a Replay adapter. */
final class PlatformTimeLaneChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "TIME_LANE", PlatformTimeLaneChecks::new);
  }

  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("example:scene_ticks");

  private record Stamp(UUID scene, long revision) {}

  private final Minecraft client = Minecraft.getInstance();
  private final net.minecraft.client.gui.screens.Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private OwnedScreen screen;
  private AbstractWidget widget;
  private int stage;
  private long frame;
  private boolean focusRequested;

  private PlatformTimeLaneChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean value) {
    if (!value) throw new AssertionError(name);
    checks.add(name);
  }

  private void fact(String name, boolean value) {
    check(name, value);
    facts.addProperty(name, true);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private boolean ready() {
    if (PlatformFrameObservations.sequence() - frame < 4) return false;
    if (!client.isWindowActive()) {
      if (!focusRequested) {
        facts.addProperty("focusRequest", NativeClientProbe.requestWindowFocus(client));
        focusRequested = true;
      }
      return false;
    }
    if (focusRequested) {
      focusRequested = false;
      frame = PlatformFrameObservations.sequence();
      return false;
    }
    return true;
  }

  private void focusLane() {
    widget =
        widgets(screen).stream()
            .filter(value -> value.getClass().getSimpleName().equals("TimeLaneWidget"))
            .findFirst()
            .orElseThrow();
    check("actual native lane leaf focused through root", focus(screen, widget));
  }

  private void key(String name) {
    check("native root key handled: " + name, NativeClientProbe.key(screen, name, true));
    NativeClientProbe.key(screen, name, false);
  }

  private void clickPoint(double time, double value) {
    double x = widget.getX() + 6 + (widget.getWidth() - 12) * time / 10;
    double y =
        widget.getY() + 6 + (widget.getHeight() - client.font.lineHeight - 18) * (1 - value / 10);
    check("actual root pointer down admitted", NativeClientProbe.pointerDown(screen, x, y));
    NativeClientProbe.pointerUp(screen, x, y);
  }

  public boolean tick() {
    if (stage != 0 && stage != 90 && !ready()) return false;
    switch (stage) {
      case 0 -> {
        screen = new OwnedScreen();
        NativeScreens.open(client, screen);
        next(1);
      }
      case 1 -> {
        focusLane();
        fact("originalOwnerOnly", screen.calls == 0 && screen.selected.equals("key:first"));
        fact(
            "acceptedSelectionText",
            NativeClientProbe.narration(widget::updateNarration).contains("Selected key:first."));
        driver.capture("time-lane-initial.png", () -> next(2));
        stage = 90;
      }
      case 2 -> {
        clickPoint(8, 8);
        fact("pointerOriginalSelection", screen.calls == 1 && screen.selected.equals("key:last"));
        next(3);
      }
      case 3 -> {
        focusLane();
        key("key.keyboard.home");
        check("inspection enters no command", screen.calls == 1);
        key("key.keyboard.enter");
        fact("keyboardOriginalSelection", screen.calls == 2 && screen.selected.equals("key:first"));
        next(4);
      }
      case 4 -> {
        focusLane();
        key("key.keyboard.right");
        check("next inspection preserves accepted key", screen.selected.equals("key:first"));
        key("key.keyboard.enter");
        check(
            "explicit keyboard selects middle key",
            screen.calls == 3 && screen.selected.equals("key:middle"));
        next(5);
      }
      case 5 -> {
        focusLane();
        clickPoint(5, 5);
        fact(
            "overlapNoImplicitSelection",
            screen.calls == 3 && screen.selected.equals("key:middle"));
        var narration = NativeClientProbe.narration(widget::updateNarration);
        fact(
            "overlapTextAndNarration",
            narration.contains("2 overlapping points")
                && narration.contains("No selection changed"));
        fact("acceptedSelectionTextAfterChange", narration.contains("Selected key:middle."));
        driver.capture(
            "time-lane-overlap.png",
            () -> {
              screen.editable = false;
              screen.publish();
              next(6);
            });
        stage = 90;
      }
      case 6 -> {
        focusLane();
        key("key.keyboard.end");
        key("key.keyboard.enter");
        fact(
            "readOnlyNoCommand",
            screen.calls == 3
                && screen.mount.lastAction().orElseThrow() instanceof UiActionResult.Refused);
        screen.editable = true;
        screen.readable = false;
        next(7);
      }
      case 7 -> {
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact(
            "readWithdrawalNoCommand",
            screen.calls == 3
                && !NativeClientProbe.narration(widget::updateNarration).contains("Inspecting"));
        screen.readable = true;
        screen.publish();
        next(8);
      }
      case 8 -> {
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact("oldLeaseDoesNotRevive", screen.calls == 3);
        screen.grant = screen.grant();
        screen.publish();
        next(9);
      }
      case 9 -> {
        focusLane();
        key("key.keyboard.end");
        key("key.keyboard.enter");
        fact(
            "freshAdmissionOriginalSelection",
            screen.calls == 4 && screen.selected.equals("key:last"));
        fact("exactOriginalStamps", screen.allStampsMatched);
        screen.closeHost();
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact(
            "retiredNoCommand",
            screen.calls == 4 && !screen.owner.isOpen() && !screen.mount.isOpen());
        next(10);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private final class OwnedScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread()) throw new IllegalStateException("Native owner thread");
            },
            OwnerContext.Limits.STANDARD);
    final UUID scene = UUID.randomUUID();
    final Parameter<Double> parameter =
        new Parameter<>(
            "example:brightness",
            ValueTypes.decimal(0, 10),
            1d,
            Set.of(TimeCurve.Interpolation.STEP));
    final TimeLane lane =
        TimeLane.prepare(
            TICKS,
            List.of(
                entry("key:first", 2, 2),
                entry("key:middle", 5, 5),
                entry("key:overlap", 5.00001, 5),
                entry("key:last", 8, 8)),
            Set.of(TimeCurve.Interpolation.STEP));
    final UiReadKey<UiTimeLane.Source<Stamp>> sourceKey = key("example:lane_original");
    final UiReadKey<Boolean> readyKey = key("example:lane_selection_ready");
    final UiReadKey<TimeLaneParts.Window> windowKey = key("example:lane_display_window");
    UiObservation<UiTimeLane.Source<Stamp>> publication;
    UiObservation<Boolean> editing;
    UiDisclosure grant = grant();
    String selected = "key:first";
    long revision = 1, publicationRevision;
    int calls;
    boolean readable = true, editable = true, allStampsMatched = true;
    ClientUiMount mount;

    OwnedScreen() {
      super(Component.literal("Original owner time lane"));
      publish();
    }

    private <T> UiReadKey<T> key(String id) {
      return new UiReadKey<>(
          DocumentId.parse(id),
          SnapshotPolicy.immutable(),
          SnapshotContext.Limits.CONFIGURATION,
          32768,
          ignored -> 2048);
    }

    UiDisclosure grant() {
      return UiDisclosure.capture(
          () -> {
            if (!readable)
              throw new PolicyRefusal("owner.read_denied", "The original lane is private.");
          });
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              sourceKey.capture(
                  new UiTimeLane.Source<>(
                      parameter, new Stamp(scene, revision), lane, Optional.of(selected))),
              ++publicationRevision);
      editing = new UiObservation.Available<>(readyKey.capture(editable), publicationRevision);
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
      if (mount == null)
        mount =
            ClientUiMount.mount(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> {
                  var source =
                      scope.observe(
                          sourceKey,
                          new UiRead<>() {
                            public UiObservation<UiTimeLane.Source<Stamp>> snapshot() {
                              return publication;
                            }

                            public UiDisclosure disclosure() {
                              return grant;
                            }
                          });
                  var ready = scope.observe(readyKey, () -> editing);
                  var display =
                      windowKey.capture(new TimeLaneParts.Window(TICKS, 0, 10, 0, 10, 160));
                  var window =
                      scope.observe(windowKey, () -> new UiObservation.Available<>(display, 1));
                  return Views.timeLane(
                      "original_keys",
                      new TimeLaneParts<>(
                          UiText.of(Component.literal("Brightness keys")),
                          UiText.of(
                              Component.literal(
                                  "Original scene selection; no document, history edit, or seek.")),
                          parameter,
                          source,
                          new UiCommand<>() {
                            public List<UiRead<?>> dependencies() {
                              return List.of(ready);
                            }

                            public UiAvailability availability() {
                              return ready.snapshot().value()
                                  ? UiAvailability.READY
                                  : UiAvailability.blocked(
                                      "owner.read_only", "The original scene is read-only.");
                            }

                            public UiActionResult invoke(UiTimeLane.Selection<Stamp> request) {
                              calls++;
                              boolean matches = new Stamp(scene, revision).equals(request.stamp());
                              allStampsMatched &= matches;
                              if (!readable
                                  || !editable
                                  || !matches
                                  || lane.find(request.keyId()).isEmpty())
                                return new UiActionResult.Refused(
                                    new PolicyRefusal(
                                            "owner.stale", "Select the current original key.")
                                        .report(),
                                    Optional.empty());
                              selected = request.keyId();
                              revision++;
                              publish();
                              return new UiActionResult.Applied();
                            }
                          },
                          window));
                },
                "original_owner",
                bounds,
                theme());
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public void removed() {
      if (mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null && mount.isOpen()) mount.close();
      if (owner.isOpen()) owner.close();
    }
  }

  private static TimeLane.Entry entry(String id, double time, double value) {
    return new TimeLane.Entry(id, new TimeCurve.Key(time, value, TimeCurve.Interpolation.STEP));
  }

  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("status", stage == 10 ? "PASS" : "INCOMPLETE");
    out.addProperty("stage", stage);
    out.add("checks", checks.deepCopy());
    out.add("facts", facts.deepCopy());
    out.addProperty("commandCalls", screen == null ? 0 : screen.calls);
    out.addProperty("documentOwners", 0);
    out.addProperty("historyEdits", 0);
    out.addProperty(
        "scope",
        "Independent original selection owner/native root events; no point editing, real Replay, physical input, persistence, seek, or export.");
    return out;
  }

  public String diagnostic() {
    return "time-lane stage=" + stage + ", active=" + client.isWindowActive();
  }

  public void close() {
    if (screen != null) screen.closeHost();
    NativeScreens.open(client, parent);
  }
}
