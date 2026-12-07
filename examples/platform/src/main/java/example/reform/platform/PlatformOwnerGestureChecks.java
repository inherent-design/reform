package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.NumericDisplay;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Independent original history owner, exercised through actual native root input. Not Replay. */
final class PlatformOwnerGestureChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "OWNER_GESTURES", PlatformOwnerGestureChecks::new);
  }

  private static final ValueType<Double> NUMBER =
      ValueTypes.numericDisplay(
          ValueTypes.decimal(0, 100), NumericDisplay.percentStored().withSlider());

  private record Stamp(UUID key, long revision) {}

  private final Minecraft client = Minecraft.getInstance();
  private final net.minecraft.client.gui.screens.Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private OwnedScreen screen;
  private AbstractSliderButton slider;
  private Map<String, String> sources;
  private long frame, basis, wheelStart;
  private int stage, beforeCalls, oldWidth, originalWidth, originalHeight;
  private int focusRequests;
  private boolean focusRequested, firstPointerPress = true;
  private double x, y, committed, focusValue;
  private String proposal;

  private PlatformOwnerGestureChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean result) {
    if (!result) throw new AssertionError(name);
    checks.add(name);
  }

  private void fact(String name, boolean result) {
    check(name, result);
    facts.addProperty(name, true);
  }

  private void next(int value) {
    frame = PlatformFrameObservations.sequence();
    stage = value;
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private boolean inputReady() {
    if (!painted()) return false;
    if (!client.isWindowActive()) {
      if (!focusRequested) {
        if (++focusRequests > 8)
          throw new AssertionError("Owned native window did not regain focus");
        facts.addProperty(
            "focusRequest" + focusRequests, NativeClientProbe.requestWindowFocus(client));
        focusRequested = true;
      }
      return false;
    }
    if (focusRequested) {
      focusRequested = false;
      frame = PlatformFrameObservations.sequence();
      return false;
    }
    facts.addProperty("windowActiveAtInput", true);
    return true;
  }

  private void focusSlider(int next) {
    slider =
        widgets(screen).stream()
            .filter(AbstractSliderButton.class::isInstance)
            .map(AbstractSliderButton.class::cast)
            .findFirst()
            .orElseThrow();
    check("actual owner slider is focused native child", focus(screen, slider));
    next(next);
  }

  private void drag() {
    beforeCalls = screen.calls;
    basis = screen.revision;
    x = slider.getX() + slider.getWidth() / 2d;
    y = slider.getY() + slider.getHeight() / 2d;
    if (firstPointerPress) {
      check("first pointer press starts on an unfocused slider", !slider.isFocused());
      facts.addProperty("firstPressWindowActiveBefore", client.isWindowActive());
    }
    check("owner native press admitted", NativeClientProbe.pointerDown(screen, x, y));
    if (firstPointerPress) {
      facts.addProperty("firstPressWindowActiveAfter", client.isWindowActive());
      facts.addProperty("firstPressFocusedAfter", slider.isFocused());
      facts.addProperty("firstPressCapturedAfter", screen.mount.hasCapturedInteraction());
      fact("unfocusedPointerCapture", screen.mount.hasCapturedInteraction());
      firstPointerPress = false;
    }
    for (int i = 0; i < 10; i++) {
      check("owner native drag admitted", NativeClientProbe.drag(screen, x + 2, y, 2, 0));
      x += 2;
    }
    check(
        "native proposals enter no original owner command",
        screen.calls == beforeCalls
            && screen.revision == basis
            && screen.mount.hasCapturedInteraction());
  }

  private JsonObject inputState() {
    var state = new JsonObject();
    state.addProperty("ownerAmount", screen.amount);
    state.addProperty("ownerRevision", screen.revision);
    state.addProperty("ownerCalls", screen.calls);
    state.addProperty("captured", screen.mount.hasCapturedInteraction());
    state.addProperty("sliderId", System.identityHashCode(slider));
    state.addProperty("sliderAttached", widgets(screen).contains(slider));
    state.addProperty("sliderFocused", slider.isFocused());
    state.addProperty("sliderMessage", slider.getMessage().getString());
    state.addProperty("sliderWidth", slider.getWidth());
    return state;
  }

  private Map<String, String> sourceSnapshot() throws Exception {
    var root = client.gameDirectory.toPath().resolve("config/reform_platform_example");
    var hashes = new TreeMap<String, String>();
    if (!Files.isDirectory(root)) return hashes;
    try (var paths = Files.walk(root)) {
      for (var path : paths.filter(Files::isRegularFile).toList()) {
        if (hashes.size() >= 64 || Files.size(path) > 1_048_576)
          throw new AssertionError("Owned source inventory exceeds its bound");
        hashes.put(
            root.relativize(path).toString(),
            HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))));
      }
    }
    return hashes;
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        sources = sourceSnapshot();
        int[] width = {0}, height = {0};
        NativeClientProbe.size(client, width, height);
        originalWidth = width[0];
        originalHeight = height[0];
        screen = new OwnedScreen();
        NativeScreens.open(client, screen);
        next(1);
      }
      case 1 -> {
        if (!inputReady() || screen.mount == null) return false;
        check("original non-settings history owner begins at7.25", screen.amount == 7.25);
        slider =
            widgets(screen).stream()
                .filter(AbstractSliderButton.class::isInstance)
                .map(AbstractSliderButton.class::cast)
                .findFirst()
                .orElseThrow();
        check(
            "first pointer starts from another native focus target",
            focus(screen, screen.undoButton));
        check("native slider begins unfocused", !slider.isFocused());
        next(2);
      }
      case 2 -> {
        if (!inputReady()) return false;
        drag();
        check("original accepted value remains untouched during capture", screen.amount == 7.25);
        next(3);
      }
      case 3 -> {
        if (!painted()) return false;
        screen.publish(); // Equivalent original owner data, not a new edit or grant.
        check(
            "original capture survives equivalent publication",
            screen.mount.hasCapturedInteraction());
        driver.capture("owner-gestures-pending.png", () -> stage = 4);
        stage = 90;
      }
      case 4 -> {
        NativeClientProbe.pointerUp(screen, x, y);
        committed = screen.amount;
        fact(
            "pointerOneEdit",
            screen.calls == 1
                && screen.accepted == 1
                && screen.undo.size() == 1
                && committed > 7.25
                && screen.received.stamp().equals(new Stamp(screen.keyId, 1)));
        NativeClientProbe.pointerUp(screen, x, y);
        check("duplicate native release does not enter owner again", screen.calls == 1);
        next(5);
      }
      case 5 -> {
        if (!inputReady()) return false;
        click(screen, screen.undoButton);
        check("original native Undo restores complete gesture", screen.amount == 7.25);
        next(6);
      }
      case 6 -> {
        if (!inputReady()) return false;
        click(screen, screen.redoButton);
        check("original native Redo restores accepted gesture", screen.amount == committed);
        next(7);
      }
      case 7 -> {
        if (!inputReady()) return false;
        click(screen, screen.undoButton);
        fact("undoRedoExact", screen.amount == 7.25 && screen.undo.isEmpty() && screen.calls == 1);
        focusSlider(8);
      }
      case 8 -> {
        if (!inputReady()) return false;
        drag();
        check("native Escape admitted", NativeClientProbe.key(screen, "key.keyboard.escape", true));
        NativeClientProbe.key(screen, "key.keyboard.escape", false);
        NativeClientProbe.pointerUp(screen, x, y);
        fact(
            "escapeNoEntry",
            screen.amount == 7.25
                && screen.calls == beforeCalls
                && !screen.mount.hasCapturedInteraction()
                && NativeScreens.current(client) == screen);
        focusSlider(9);
      }
      case 9 -> {
        if (!inputReady()) return false;
        beforeCalls = screen.calls;
        for (int i = 0; i < 3; i++)
          check(
              "native owner arrow repeat admitted",
              NativeClientProbe.key(screen, "key.keyboard.right", true));
        check("key repeats enter no owner", screen.calls == beforeCalls && screen.amount == 7.25);
        NativeClientProbe.key(screen, "key.keyboard.right", false);
        fact("keyboardOneEdit", screen.calls == beforeCalls + 1 && screen.amount == 10.25);
        next(10);
      }
      case 10 -> {
        if (!inputReady()) return false;
        click(screen, screen.undoButton);
        check("original Undo restores keyboard batch", screen.amount == 7.25);
        focusSlider(11);
      }
      case 11 -> {
        if (!inputReady()) return false;
        beforeCalls = screen.calls;
        x = slider.getX() + slider.getWidth() / 2d;
        y = slider.getY() + slider.getHeight() / 2d;
        wheelStart = System.nanoTime();
        check("native root wheel admitted", screen.mouseScrolled(x, y, 0, 1));
        check("wheel stays a local proposal", screen.amount == 7.25 && screen.calls == beforeCalls);
        stage = 12;
      }
      case 12 -> {
        if (screen.amount == 7.25) return false;
        facts.addProperty("wheelObservedMillis", (System.nanoTime() - wheelStart) / 1e6);
        fact(
            "wheelOneEdit",
            screen.calls == beforeCalls + 1
                && screen.amount == 8.25
                && System.nanoTime() - wheelStart >= 250_000_000L
                && !screen.mount.hasCapturedInteraction());
        next(13);
      }
      case 13 -> {
        if (!inputReady()) return false;
        click(screen, screen.undoButton);
        check("original Undo restores wheel edit", screen.amount == 7.25);
        focusSlider(14);
      }
      case 14 -> {
        if (!inputReady()) return false;
        drag();
        facts.add("immediateResizeBaseline", inputState());
        next(140);
      }
      case 140 -> {
        if (!painted()) return false;
        check(
            "resize baseline is an acknowledged local capture",
            screen.amount == 7.25
                && screen.calls == beforeCalls
                && screen.mount.hasCapturedInteraction());
        facts.add("beforeResize", inputState());
        proposal = slider.getMessage().getString();
        oldWidth = slider.getWidth();
        NativeClientProbe.resize(client, 480, 360);
        next(15);
      }
      case 15 -> {
        if (!painted() || slider.getWidth() == oldWidth) return false;
        facts.add("afterResize", inputState());
        fact(
            "reflowRetained",
            widgets(screen).contains(slider)
                && slider.isFocused()
                && screen.amount == 7.25
                && screen.calls == beforeCalls
                && screen.mount.hasCapturedInteraction()
                && proposal.equals(slider.getMessage().getString()));
        double outsideX = slider.getX() + slider.getWidth() + 40, outsideY = screen.height + 20;
        check(
            "outside pointer is outside measured native slider",
            !slider.isMouseOver(outsideX, outsideY));
        check(
            "original capture accepts outside motion",
            NativeClientProbe.drag(screen, outsideX, outsideY, outsideX - x, outsideY - y));
        NativeClientProbe.pointerUp(screen, outsideX, outsideY);
        fact(
            "outsideOneEdit",
            screen.calls == beforeCalls + 1
                && screen.amount > 7.25
                && !screen.mount.hasCapturedInteraction());
        next(16);
      }
      case 16 -> {
        if (!inputReady()) return false;
        click(screen, screen.undoButton);
        NativeClientProbe.resize(client, originalWidth, originalHeight);
        focusSlider(17);
      }
      case 17 -> {
        if (!inputReady()) return false;
        drag();
        screen.revision++; // Actual owner replacement before it publishes the new observation.
        NativeClientProbe.pointerUp(screen, x, y);
        fact(
            "staleOwnerRefused",
            screen.calls == beforeCalls + 1
                && screen.amount == 7.25
                && screen.undo.isEmpty()
                && screen.mount.lastAction().orElseThrow() instanceof UiActionResult.Refused);
        screen.publish();
        focusSlider(18);
      }
      case 18 -> {
        if (!inputReady()) return false;
        drag();
        screen.editable = false;
        screen.publish();
        next(19);
      }
      case 19 -> {
        if (!painted()) return false;
        NativeClientProbe.pointerUp(screen, x, y);
        fact(
            "editWithdrawalNoEntry",
            !slider.active
                && screen.calls == beforeCalls
                && screen.amount == 7.25
                && !screen.mount.hasCapturedInteraction());
        driver.capture(
            "owner-gestures-readonly.png",
            () -> {
              screen.editable = true;
              screen.publish();
              next(20);
            });
        stage = 90;
      }
      case 20 -> {
        if (!inputReady()) return false;
        focusSlider(21);
      }
      case 21 -> {
        if (!inputReady()) return false;
        drag();
        screen.readable = false;
        next(22);
      }
      case 22 -> {
        if (!painted()) return false;
        NativeClientProbe.pointerUp(screen, x, y);
        fact(
            "readWithdrawalNoEntry",
            screen.calls == beforeCalls
                && screen.amount == 7.25
                && slider.getMessage().getString().isEmpty()
                && !screen.mount.hasCapturedInteraction());
        screen.readable = true;
        screen.publish();
        next(23);
      }
      case 23 -> {
        if (!painted()) return false;
        fact("noRevival", slider.getMessage().getString().isEmpty() && screen.calls == beforeCalls);
        screen.readGrant = screen.grant();
        screen.publish();
        next(24);
      }
      case 24 -> {
        if (!inputReady()) return false;
        focusSlider(25);
      }
      case 25 -> {
        if (!inputReady()) return false;
        drag();
        NativeClientProbe.pointerUp(screen, x, y);
        fact("freshAfterGrant", screen.calls == beforeCalls + 1 && screen.amount > 7.25);
        driver.capture("owner-gestures-restored.png", () -> next(26));
        stage = 90;
      }
      case 26 -> {
        if (!inputReady()) return false;
        focusSlider(260);
      }
      case 260 -> {
        if (!inputReady()) return false;
        drag();
        focusValue = screen.amount;
        check("actual native focus leaves the captured slider", focus(screen, screen.undoButton));
        next(261);
      }
      case 261 -> {
        if (!painted()) return false;
        NativeClientProbe.pointerUp(screen, x, y);
        fact(
            "focusLossNoEntry",
            screen.calls == beforeCalls
                && screen.amount == focusValue
                && !screen.mount.hasCapturedInteraction());
        focusSlider(27);
      }
      case 27 -> {
        if (!inputReady()) return false;
        drag();
        var scope = screen.mount.scope();
        screen.closeHost();
        NativeClientProbe.pointerUp(screen, x, y);
        var usage = scope.usage();
        fact("closeNoEntry", screen.calls == beforeCalls && !screen.owner.isOpen());
        facts.addProperty("finalScopes", usage.scopes());
        facts.addProperty("finalStates", usage.states());
        facts.addProperty("finalStateBytes", usage.stateBytes());
        check(
            "owner mount retires all charged state",
            usage.scopes() == 0
                && usage.states() == 0
                && usage.stateBytes() == 0
                && scope.releaseFailure().isEmpty());
        fact("sourceUnchanged", sources.equals(sourceSnapshot()));
        facts.addProperty("ownerCalls", screen.calls);
        facts.addProperty("acceptedEdits", screen.accepted);
        facts.addProperty("unrelatedValue", screen.unrelated);
        next(28);
      }
      case 28 -> {
        return true;
      }
      case 90 -> {
        return false;
      }
      default -> throw new AssertionError("Unknown original owner stage " + stage);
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
                throw new IllegalStateException("Actual native owner thread required");
            },
            OwnerContext.Limits.STANDARD);
    final UUID keyId = UUID.randomUUID();
    final ArrayDeque<Double> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    final UiReadKey<UiValueGesture.OwnedValue<Stamp, Double>> sourceKey =
        new UiReadKey<>(
            DocumentId.parse("example:owner_key"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            256,
            ignored -> 96);
    final UiReadKey<Boolean> editKey =
        new UiReadKey<>(
            DocumentId.parse("example:owner_editing"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            32,
            ignored -> 1);
    double amount = 7.25, unrelated = 91;
    long revision = 1, publicationRevision;
    int calls, accepted;
    boolean readable = true, editable = true;
    UiDisclosure readGrant = grant();
    UiObservation<UiValueGesture.OwnedValue<Stamp, Double>> publication;
    UiObservation<Boolean> editPublication;
    UiValueGesture.OwnerEdit<Stamp, Double> received;
    ClientUiMount mount;
    Button undoButton, redoButton;

    OwnedScreen() {
      super(Component.literal("Original history owner gestures"));
      publish();
    }

    UiDisclosure grant() {
      return UiDisclosure.capture(
          () -> {
            if (!readable)
              throw new PolicyRefusal("owner.read_denied", "The original key is private.");
          });
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              sourceKey.capture(
                  new UiValueGesture.OwnedValue<>(new Stamp(keyId, revision), amount)),
              ++publicationRevision);
      editPublication =
          new UiObservation.Available<>(editKey.capture(editable), publicationRevision);
    }

    void history(boolean forward) {
      var from = forward ? redo : undo;
      var to = forward ? undo : redo;
      if (!owner.isOpen() || !editable || from.isEmpty()) return;
      to.push(amount);
      amount = from.pop();
      revision++;
      publish();
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 48));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component(
                    (scope, ignored) -> {
                      var read =
                          scope.observe(
                              sourceKey,
                              new UiRead<>() {
                                public UiObservation<UiValueGesture.OwnedValue<Stamp, Double>>
                                    snapshot() {
                                  return publication;
                                }

                                public UiDisclosure disclosure() {
                                  return readGrant;
                                }
                              });
                      var editing = scope.observe(editKey, () -> editPublication);
                      var tuning =
                          scope.derive(
                              new UiReadKey<ScalarSliderParts.Tuning>(
                                  DocumentId.parse("example:owner_slider_tuning"),
                                  SnapshotPolicy.immutable(),
                                  SnapshotContext.Limits.CONFIGURATION,
                                  128,
                                  value -> 64),
                              List.of(),
                              values -> ScalarSliderParts.Tuning.DEFAULT);
                      return Views.scalarSlider(
                          "owner_amount",
                          ScalarSliderParts.owner(
                              UiText.of(Component.literal("Amount")),
                              UiText.of(Component.literal("One original owner edit")),
                              NUMBER,
                              read,
                              new UiCommand<UiValueGesture.OwnerEdit<Stamp, Double>>() {
                                public List<UiRead<?>> dependencies() {
                                  return List.of(read, editing);
                                }

                                public UiAvailability availability() {
                                  read.snapshot().value();
                                  return editing.snapshot().value()
                                      ? UiAvailability.READY
                                      : UiAvailability.blocked(
                                          "owner.edit_denied", "The key is read-only.");
                                }

                                public UiActionResult invoke(
                                    UiValueGesture.OwnerEdit<Stamp, Double> edit) {
                                  if (!client.isSameThread())
                                    throw new AssertionError("Original owner thread required");
                                  calls++;
                                  received = edit;
                                  if (!owner.isOpen()
                                      || !readable
                                      || !editable
                                      || !edit.stamp().equals(new Stamp(keyId, revision)))
                                    return new UiActionResult.Refused(
                                        new PolicyRefusal(
                                                "owner.stale_key", "Select the current key again.")
                                            .report(),
                                        Optional.empty());
                                  var encoded =
                                      NUMBER
                                          .codec()
                                          .encodeStart(
                                              com.mojang.serialization.JsonOps.INSTANCE,
                                              edit.value());
                                  if (encoded.error().isPresent())
                                    throw new AssertionError(
                                        "Original complete type refused value");
                                  undo.push(amount);
                                  redo.clear();
                                  amount = edit.value();
                                  revision++;
                                  accepted++;
                                  publish();
                                  return new UiActionResult.Applied();
                                }
                              },
                              tuning));
                    },
                    "original_owner")
                .bounds(bounds)
                .theme(theme())
                .build();
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
      undoButton =
          addRenderableWidget(
              theme()
                  .buttonBuilder(Component.literal("Undo"), button -> history(false))
                  .bounds(8, height - 30, 100, 20)
                  .build());
      redoButton =
          addRenderableWidget(
              theme()
                  .buttonBuilder(Component.literal("Redo"), button -> history(true))
                  .bounds(116, height - 30, 100, 20)
                  .build());
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
      undoButton.active = editable && !undo.isEmpty();
      redoButton.active = editable && !redo.isEmpty();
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
    out.addProperty("status", stage == 28 ? "PASS" : "INCOMPLETE");
    out.addProperty("stage", stage);
    out.add("checks", checks.deepCopy());
    out.add("facts", facts.deepCopy());
    out.addProperty(
        "scope",
        "Independent original history owner/native root input; no actual Replay, physical input, persistence, seek, or export proof.");
    return out;
  }

  public String diagnostic() {
    return "original owner stage=" + stage + ", active=" + client.isWindowActive();
  }

  public void close() {
    if (screen != null) screen.closeHost();
    NativeScreens.open(client, parent);
    if (originalWidth > 0 && originalHeight > 0)
      NativeClientProbe.resize(client, originalWidth, originalHeight);
  }
}
