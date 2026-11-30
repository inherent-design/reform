package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.RecordTypes;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.NumericDisplay;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual caller-owned local state, without a document, editor, history, or persistence backend. */
final class PlatformCallerGestureChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "CALLER_GESTURES", PlatformCallerGestureChecks::new);
  }

  private static final ValueType<Integer> NUMBER =
      ValueTypes.numericDisplay(ValueTypes.integer(1, 64), NumericDisplay.blocks().withSlider());
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private CallerScreen caller;
  private UiLocal<Integer> cell;
  private AbstractSliderButton slider;
  private Map<String, String> sources;
  private long frame, basis, wheelStart, committedRevision;
  private int committedValue;
  private boolean windowFocusRequested;
  private int windowFocusRequests;
  private double x, y;
  private int stage;

  private PlatformCallerGestureChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean accepted) {
    if (!accepted) throw new AssertionError(name);
    checks.add(name);
  }

  private int value() {
    return cell.snapshot().value();
  }

  private long revision() {
    return cell.snapshot().revision();
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private boolean inputReady() {
    if (!painted()) return false;
    if (!client.isWindowActive()) {
      if (!windowFocusRequested) {
        if (++windowFocusRequests > 8)
          throw new AssertionError("Owned native window focus did not remain available");
        facts.addProperty(
            "windowFocusRequest" + windowFocusRequests,
            "stage=" + stage + ": " + NativeClientProbe.requestWindowFocus(client));
        windowFocusRequested = true;
      }
      return false;
    }
    if (windowFocusRequested) {
      windowFocusRequested = false;
      frame = PlatformFrameObservations.sequence();
      return false;
    }
    facts.addProperty("windowActiveAtStage" + stage, true);
    return true;
  }

  private void next(int value) {
    frame = PlatformFrameObservations.sequence();
    stage = value;
  }

  private Map<String, String> sourceSnapshot() throws Exception {
    var root = client.gameDirectory.toPath().resolve("config/reform_platform_example");
    var result = new TreeMap<String, String>();
    if (!Files.isDirectory(root)) return result;
    try (var files = Files.walk(root)) {
      for (var p : files.filter(Files::isRegularFile).toList()) {
        if (result.size() >= 64 || Files.size(p) > 1_048_576)
          throw new AssertionError("Owned fixture source inventory exceeds its bound");
        result.put(
            root.relativize(p).toString(),
            HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p))));
      }
    }
    return result;
  }

  private void focusSlider(int next) {
    slider =
        widgets(caller).stream()
            .filter(AbstractSliderButton.class::isInstance)
            .map(AbstractSliderButton.class::cast)
            .findFirst()
            .orElseThrow();
    check("caller slider is an actual current native child", focus(caller, slider));
    next(next);
  }

  private void drag() {
    x = slider.getX() + slider.getWidth() / 2d;
    y = slider.getY() + slider.getHeight() / 2d;
    facts.add("beforePress" + stage, inputState());
    check("caller native pointer press handled", NativeClientProbe.pointerDown(caller, x, y));
    facts.add("afterPress" + stage, inputState());
    for (int i = 0; i < 10; i++) {
      boolean handled = NativeClientProbe.drag(caller, x + 2, y, 2, 0);
      if (i == 0 || !handled) facts.add("drag" + stage + "-" + i, inputState());
      check("caller native drag handled", handled);
      x += 2;
    }
  }

  private JsonObject inputState() {
    var out = new JsonObject();
    out.addProperty("cell", value());
    out.addProperty("revision", revision());
    out.addProperty("captured", caller.mount.hasCapturedInteraction());
    out.addProperty("sliderId", System.identityHashCode(slider));
    out.addProperty("sliderFocused", slider.isFocused());
    out.addProperty("sliderAttached", widgets(caller).contains(slider));
    out.addProperty("lastAction", caller.mount.lastAction().map(Object::toString).orElse("none"));
    var path = new JsonArray();
    net.minecraft.client.gui.components.events.ContainerEventHandler current = caller;
    var seen =
        Collections.newSetFromMap(
            new IdentityHashMap<
                net.minecraft.client.gui.components.events.ContainerEventHandler, Boolean>());
    for (int i = 0; i < 32 && seen.add(current); i++) {
      var item = new JsonObject();
      var child = current.getFocused();
      item.addProperty("type", current.getClass().getSimpleName());
      item.addProperty("id", System.identityHashCode(current));
      item.addProperty("dragging", current.isDragging());
      item.addProperty("focusedChildId", child == null ? 0 : System.identityHashCode(child));
      item.addProperty("focusedChildAttached", child != null && current.children().contains(child));
      path.add(item);
      if (!(child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler next))
        break;
      current = next;
    }
    out.add("focusPath", path);
    return out;
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        sources = sourceSnapshot();
        caller = new CallerScreen();
        NativeScreens.open(client, caller);
        next(1);
      }
      case 1 -> {
        if (!painted() || cell == null) return false;
        check("caller local begins at7 without a document", value() == 7);
        focusSlider(2);
      }
      case 2 -> {
        if (!inputReady()) return false;
        facts.addProperty("windowActiveAtInput", client.isWindowActive());
        basis = revision();
        drag();
        check(
            "caller pointer samples stay outside committed cell",
            value() == 7 && revision() == basis);
        check(
            "caller can inspect actual captured-input readiness",
            caller.mount.hasCapturedInteraction());
        next(3);
      }
      case 3 -> {
        if (!painted()) return false;
        check(
            "caller capture survives completed frames",
            value() == 7 && revision() == basis && caller.mount.hasCapturedInteraction());
        facts.addProperty("pointerProposal", slider.getMessage().getString());
        driver.capture("caller-gestures-pending.png", () -> stage = 4);
        stage = 90;
      }
      case 4 -> {
        facts.add("beforeRelease", inputState());
        NativeClientProbe.pointerUp(caller, x, y);
        facts.add("afterRelease", inputState());
        committedValue = value();
        committedRevision = revision();
        check(
            "caller release publishes the proposed cell with a new stamp",
            committedValue != 7
                && committedRevision > basis
                && !caller.mount.hasCapturedInteraction());
        NativeClientProbe.pointerUp(caller, x, y);
        check(
            "duplicate caller release cannot publish again",
            value() == committedValue && revision() == committedRevision);
        next(5);
      }
      case 5 -> {
        if (!painted()) return false;
        facts.add("settledRelease", inputState());
        facts.addProperty("releaseBasis", basis);
        check(
            "caller released publication stays stable across completed frames",
            value() == committedValue && revision() == committedRevision);
        check(
            "caller completed capture releases readiness", !caller.mount.hasCapturedInteraction());
        facts.addProperty("releasedValue", value());
        cell.replace(7); // Explicit tool-local reset, not an invented Undo service.
        focusSlider(6);
      }
      case 6 -> {
        if (!inputReady()) return false;
        basis = revision();
        drag();
        check(
            "caller root accepts capture Escape",
            NativeClientProbe.key(caller, "key.keyboard.escape", true));
        NativeClientProbe.key(caller, "key.keyboard.escape", false);
        check(
            "Escape keeps caller host open",
            NativeScreens.current(client) == caller && caller.owner.isOpen());
        NativeClientProbe.pointerUp(caller, x, y);
        next(7);
      }
      case 7 -> {
        if (!painted()) return false;
        check(
            "caller cancellation and late release preserve cell",
            value() == 7 && revision() == basis && !caller.mount.hasCapturedInteraction());
        focusSlider(8);
      }
      case 8 -> {
        if (!inputReady()) return false;
        basis = revision();
        for (int i = 0; i < 3; i++)
          check(
              "caller arrow repeat handled",
              NativeClientProbe.key(caller, "key.keyboard.right", true));
        check("caller key repeats remain local", value() == 7 && revision() == basis);
        NativeClientProbe.key(caller, "key.keyboard.right", false);
        committedRevision = revision();
        check(
            "caller key release publishes the exact batch",
            value() == 10 && committedRevision > basis);
        next(9);
      }
      case 9 -> {
        if (!painted()) return false;
        check(
            "caller key batch remains stable across completed frames",
            value() == 10 && revision() == committedRevision);
        cell.replace(7);
        focusSlider(10);
      }
      case 10 -> {
        if (!inputReady()) return false;
        basis = revision();
        wheelStart = System.nanoTime();
        x = slider.getX() + slider.getWidth() / 2d;
        y = slider.getY() + slider.getHeight() / 2d;
        check("caller focused wheel handled", caller.mouseScrolled(x, y, 0, 1));
        check(
            "caller wheel proposal remains local",
            value() == 7 && revision() == basis && caller.mount.hasCapturedInteraction());
        stage = 11;
      }
      case 11 -> {
        if (value() == 7) return false;
        long elapsed = System.nanoTime() - wheelStart;
        facts.addProperty("wheelObservedMillis", elapsed / 1e6);
        check(
            "caller wheel quiet commits once without reentry",
            elapsed >= 250_000_000L
                && value() == 8
                && revision() > basis
                && !caller.mount.hasCapturedInteraction());
        cell.replace(7);
        focusSlider(12);
      }
      case 12 -> {
        if (!inputReady()) return false;
        basis = revision();
        drag();
        check("actual other control receives caller focus", focus(caller, caller.other));
        facts.add("afterFocusLoss", inputState());
        next(13);
      }
      case 13 -> {
        if (!painted()) return false;
        NativeClientProbe.pointerUp(caller, x, y);
        facts.add("afterFocusLossLateRelease", inputState());
        check(
            "focus loss cancels without changing caller cell",
            value() == 7 && revision() == basis && !caller.mount.hasCapturedInteraction());
        check(
            "caller creates or changes no fixture settings source",
            sources.equals(sourceSnapshot()));
        driver.capture("caller-gestures-restored.png", () -> stage = 14);
        stage = 90;
      }
      case 14 -> {
        UiScope scope = caller.mount.scope();
        caller.closeHost();
        var usage = scope.usage();
        check(
            "caller closure retires charged local UI state",
            usage.scopes() == 0
                && usage.states() == 0
                && usage.stateBytes() == 0
                && scope.releaseFailure().isEmpty());
        check(
            "caller source remains unchanged after actual close", sources.equals(sourceSnapshot()));
        NativeScreens.open(client, parent);
        stage = 15;
      }
      case 15 -> {
        return true;
      }
      case 90 -> {
        return false;
      }
      default -> throw new AssertionError("Unknown caller gesture stage " + stage);
    }
    return false;
  }

  private final class CallerScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Actual native thread required");
            },
            OwnerContext.Limits.STANDARD);
    ClientUiMount mount;
    Button other;

    CallerScreen() {
      super(Component.literal("Caller-local numeric tool"));
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 48));
      if (mount == null)
        mount =
            ClientUiMount.mount(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  cell =
                      scope.local(
                          new ViewStateKey<>(DocumentId.parse("example:caller_ruler"), NUMBER), 7);
                  var tuning =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("example:caller_ruler_tuning"),
                              RecordTypes.record(ScalarSliderParts.Tuning.class).build()),
                          ScalarSliderParts.Tuning.DEFAULT);
                  return Views.scalarSlider(
                      "ruler",
                      ScalarSliderParts.local(
                          UiText.of(Component.literal("Tool scale")),
                          UiText.of(Component.empty()),
                          NUMBER,
                          cell,
                          tuning));
                },
                "tool",
                bounds,
                theme());
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
      other =
          addRenderableWidget(
              theme()
                  .buttonBuilder(Component.literal("Other control"), ignored -> {})
                  .bounds(8, height - 30, 140, 20)
                  .build());
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public void removed() {
      if (owner.isOpen() && mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null) mount.close();
      if (owner.isOpen()) owner.close();
    }
  }

  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("status", stage == 15 ? "PASS" : "INCOMPLETE");
    out.addProperty("stage", stage);
    out.add("checks", checks.deepCopy());
    out.add("facts", facts.deepCopy());
    out.addProperty(
        "scope",
        "Actual caller-owned local cell/native mount; no document, Save, or Undo backend. Fixture callbacks/real frames; physical modifiers, resize/outside-bounds and READ withdrawal remain separate.");
    return out;
  }

  public String diagnostic() {
    return "caller gesture stage=" + stage + ", active=" + client.isWindowActive();
  }

  public void close() {
    if (caller != null) caller.closeHost();
    NativeScreens.open(client, parent);
  }
}
