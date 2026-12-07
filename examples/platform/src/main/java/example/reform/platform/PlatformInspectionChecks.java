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
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * An opt-in inspector beside an original caller-owned tool, with no settings document or writer.
 */
final class PlatformInspectionChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "INSPECTION", PlatformInspectionChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonArray samples = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private final ViewStateKey<String> key =
      new ViewStateKey<>(DocumentId.parse("fixture:private_tool_input"), ValueTypes.text(128));
  private ToolScreen screen;
  private Map<String, String> sources;
  private boolean readable = true, complete;
  private UiDisclosure admission = UiDisclosure.OPEN;
  private ClientUiInspectionSnapshot previousPacket;
  private long epoch = 1, frame;
  private int stage, reads, projections, targetActions, factories, captureCalls, tabs, pageAdvances;
  private Button retiredCapture;

  private PlatformInspectionChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    readAccess(true);
  }

  private void check(String label, boolean accepted) {
    if (!accepted) throw new AssertionError(label);
    checks.add(label);
  }

  private void readAccess(boolean value) {
    readable = value;
    epoch++;
    admission =
        UiDisclosure.capture(
            () -> {
              if (!readable)
                throw new PolicyRefusal("fixture.tool_read_denied", "Tool reading is unavailable.");
            });
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private boolean settled() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private String reading() {
    return screen.inspector.readingContent().narrationMessage().getString();
  }

  private String nativeHelp(String label, String restore) {
    var control = button(screen, label);
    check(
        "native help control remains in its original focus path: " + label, focus(screen, control));
    var value = narration(screen, control);
    check(
        "native focus restores before original input: " + restore,
        focus(screen, button(screen, restore)));
    return value;
  }

  private String narration(
      net.minecraft.client.gui.components.events.ContainerEventHandler parent, Button control) {
    if (parent.children().contains(control)
        && parent instanceof net.minecraft.client.gui.narration.NarratableEntry entry)
      return NativeClientProbe.narration(entry::updateNarration);
    for (var child : parent.children())
      if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler nested
          && widgets(nested).contains(control)) return narration(nested, control);
    throw new AssertionError("Native narration parent missing");
  }

  private void capture(String name, int after) {
    driver.capture("inspection-" + name + ".png", () -> next(after));
    stage = -1;
  }

  private boolean tabTo(String label) {
    var desired = button(screen, label);
    if (desired.isFocused()) return true;
    if (++tabs > 64) throw new AssertionError("Native Tab did not reach " + label);
    NativeClientProbe.key(screen, "key.keyboard.tab", true);
    NativeClientProbe.key(screen, "key.keyboard.tab", false);
    return false;
  }

  private void space() {
    check(
        "native Space enters the focused inspector action",
        NativeClientProbe.key(screen, "key.keyboard.space", true));
    NativeClientProbe.key(screen, "key.keyboard.space", false);
  }

  private Map<String, String> sources() throws Exception {
    var directory = client.gameDirectory.toPath().resolve("config/reform_platform_example");
    var result = new TreeMap<String, String>();
    if (!Files.isDirectory(directory)) return result;
    try (var paths = Files.walk(directory)) {
      for (var path : paths.filter(Files::isRegularFile).toList()) {
        if (result.size() >= 64 || Files.size(path) > 1048576)
          throw new AssertionError("Fixture source inventory exceeds its allowance");
        result.put(
            directory.relativize(path).toString(),
            HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))));
      }
    }
    return result;
  }

  private Optional<ClientUiInspectionSnapshot> inspect(UiInspectionSnapshot.Limits limits) {
    captureCalls++;
    if (!screen.target.isOpen()) return Optional.of(screen.target.inspect(limits));
    int beforeReads = reads,
        beforeProjections = projections,
        beforeActions = targetActions,
        beforeFactories = factories;
    var usage = screen.target.scope().usage();
    long revision = screen.target.scope().revision(), start = System.nanoTime();
    var packet = screen.target.inspect(limits);
    long elapsed = System.nanoTime() - start;
    check(
        "explicit native target capture performs no source, factory, action, or projection work",
        reads == beforeReads
            && projections == beforeProjections
            && targetActions == beforeActions
            && factories == beforeFactories
            && screen.target.scope().usage().equals(usage)
            && screen.target.scope().revision() == revision);
    var metadata = packet.metadata();
    var sample = new JsonObject();
    sample.addProperty("capture", captureCalls);
    sample.addProperty("scopes", metadata.graph().scopes().size());
    sample.addProperty("nodes", metadata.graph().nodes().size());
    sample.addProperty("parts", metadata.parts().size());
    sample.addProperty("controls", metadata.controls().size());
    sample.addProperty("locallyAttached", metadata.locallyAttached());
    sample.addProperty("elapsedNanos", elapsed);
    sample.addProperty("extraReads", reads - beforeReads);
    sample.addProperty("extraProjections", projections - beforeProjections);
    sample.addProperty("extraFactories", factories - beforeFactories);
    sample.addProperty("extraActions", targetActions - beforeActions);
    samples.add(sample);
    previousPacket = packet;
    return Optional.of(packet);
  }

  private void denied(String label, ClientUiInspectionSnapshot packet) {
    boolean refused = false;
    try {
      packet.metadata();
    } catch (PolicyRefusal expected) {
      refused = true;
    }
    check(label, refused);
  }

  @Override
  public boolean tick() throws Exception {
    if (screen != null && stage > 0 && !client.isWindowActive()) {
      facts.addProperty("focusRequestAt" + stage, NativeClientProbe.requestWindowFocus(client));
      return false;
    }
    switch (stage) {
      case 0 -> {
        sources = sources();
        screen = new ToolScreen();
        NativeScreens.open(client, screen);
        next(1);
      }
      case 1 -> {
        if (!settled()) return false;
        check("mounting and completed paints do not capture the target", captureCalls == 0);
        check(
            "uncaptured panel offers explicit safe help",
            reading().contains("No inspection captured"));
        check(
            "uncaptured inspection exposes no fictitious page count",
            !reading().contains("Page 1 of"));
        retiredCapture = button(screen, "Capture");
        click(screen, retiredCapture);
        facts.addProperty("pointerCapture", true);
        next(2);
      }
      case 2 -> {
        if (!settled() || !reading().contains("Historical metadata")) return false;
        check("root pointer Capture enters the target exactly once", captureCalls == 1);
        var firstHelp = nativeHelp("Previous page", "Capture");
        facts.addProperty("firstPageNativeNarration", firstHelp);
        check(
            "first-page feedback identifies the unavailable previous direction",
            firstHelp.contains("This is the first page of this capture.")
                && !firstHelp.contains("There are no more pages in this capture."));
        check(
            "inspection includes actual attached native control geometry",
            previousPacket.metadata().locallyAttached()
                && !previousPacket.metadata().controls().isEmpty());
        for (var privateText :
            List.of(
                "Private tool value",
                "Private tool action",
                "Private help",
                "fixture:private_tool_input"))
          check(
              "inspector omits private original text: " + privateText,
              !reading().contains(privateText));
        capture("wide", 3);
      }
      case 3 -> {
        if (!tabTo("Next page")) return false;
        space();
        pageAdvances++;
        next(4);
      }
      case 4 -> {
        if (!settled() || !reading().contains("Page 2 of")) return false;
        check("native Tab and Space page the same original capture", captureCalls == 1);
        var lastHelp = nativeHelp("Next page", "Next page");
        facts.addProperty("lastPageNativeNarration", lastHelp);
        check(
            "last-page feedback identifies the unavailable next direction",
            !button(screen, "Next page").active
                && lastHelp.contains("This is the last page of this capture."));
        facts.addProperty("keyboardPage", true);
        screen.narrow(true);
        next(5);
      }
      case 5 -> {
        if (!settled()) return false;
        check(
            "inspector-only native reflow retains the original capture and page",
            captureCalls == 1 && reading().contains("Page 2 of"));
        facts.addProperty("narrowRetention", true);
        capture("narrow", 6);
      }
      case 6 -> {
        screen.narrow(false);
        readAccess(false);
        denied("actual READ loss immediately revokes the captured packet", previousPacket);
        check(
            "actual READ loss immediately withdraws inspector details",
            !reading().contains("Historical metadata") && !reading().contains("Node "));
        facts.addProperty("readWithdrawn", true);
        next(7);
      }
      case 7 -> {
        if (!settled()) return false;
        check("withheld details do not trigger recapture", captureCalls == 1);
        capture("withdrawn", 8);
      }
      case 8 -> {
        readAccess(true);
        next(9);
      }
      case 9 -> {
        if (!settled()) return false;
        denied("restoring READ cannot revive the old inspector packet", previousPacket);
        check(
            "restoring READ cannot automatically redisplay old metadata",
            captureCalls == 1 && !reading().contains("Historical metadata"));
        if (!tabTo("Capture")) return false;
        space();
        next(10);
      }
      case 10 -> {
        if (!settled() || !reading().contains("Historical metadata")) return false;
        check("a new explicit native capture restores admitted metadata", captureCalls == 2);
        facts.addProperty("readRestoredFresh", true);
        capture("restored", 11);
      }
      case 11 -> {
        screen.target.close();
        check(
            "target retirement leaves the inspector's original scope alive",
            screen.inspector.isOpen());
        denied("target retirement revokes the current packet", previousPacket);
        check(
            "target retirement immediately withdraws inspector details",
            !reading().contains("Historical metadata"));
        facts.addProperty("targetRetired", true);
        next(12);
      }
      case 12 -> {
        if (!settled()) return false;
        if (!tabTo("Capture")) return false;
        space();
        next(13);
      }
      case 13 -> {
        if (!settled()) return false;
        check(
            "closed-target Capture returns a refused original receipt",
            captureCalls == 3
                && screen.inspector.lastAction().orElseThrow() instanceof UiActionResult.Refused);
        check(
            "closed-target Capture cannot retain old metadata",
            !reading().contains("Historical metadata"));
        capture("retired", 14);
      }
      case 14 -> {
        screen.inspector.close();
        int before = captureCalls;
        NativeClientProbe.press(retiredCapture);
        check(
            "retired native Capture callback cannot enter a replacement target",
            captureCalls == before);
        facts.addProperty("staleCaptureInert", true);
        screen.closeHost();
        check(
            "both original native UI roots retire their tracked scopes and payload",
            screen.target.scope().usage().scopes() == 0
                && screen.target.scope().usage().stateBytes() == 0
                && screen.inspector.scope().usage().scopes() == 0
                && screen.inspector.scope().usage().stateBytes() == 0);
        check("inspecting never invokes the original tool command", targetActions == 0);
        check(
            "inspection performs no source polling from native paint",
            screen.paintReads == 0 && screen.paints >= 8);
        check("inspector creates no settings source or write", sources.equals(sources()));
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  private final class ToolScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Actual native client thread required");
            },
            OwnerContext.Limits.STANDARD);
    ClientUiMount target, inspector;
    int paints, paintReads;
    boolean small;

    ToolScreen() {
      super(Component.literal("Opt-in developer inspection"));
    }

    private FormGeometry.Placement targetBounds() {
      return new FormGeometry.Placement(
          8, 8, Math.max(1, width / 3 - 16), Math.max(1, height - 16));
    }

    private FormGeometry.Placement inspectorBounds() {
      int left = width / 3 + 8;
      return new FormGeometry.Placement(
          left, 8, Math.max(1, (small ? width / 3 : width - left) - 16), Math.max(1, height - 16));
    }

    void narrow(boolean value) {
      small = value;
      inspector.reflow(inspectorBounds(), theme());
    }

    @Override
    protected void init() {
      if (target == null) {
        target =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component(
                    (scope, unused) -> {
                      factories++;
                      var input =
                          scope.observe(
                              key,
                              new UiRead<>() {
                                public UiObservation<String> snapshot() {
                                  reads++;
                                  return new UiObservation.Available<>(
                                      key.capture("Private tool value"), epoch);
                                }

                                public UiDisclosure disclosure() {
                                  return admission;
                                }
                              });
                      var children = new ArrayList<ViewSpec>();
                      children.add(
                          Views.text(
                              "original",
                              Component.literal("Original caller-owned tool"),
                              Component.literal("No document, editor, or persistence backend.")));
                      children.add(
                          Views.action(
                              "private-command",
                              UiText.of(Component.literal("Private tool action")),
                              UiText.of(Component.literal("Private help")),
                              new UiCommand<>() {
                                public UiAvailability availability() {
                                  return UiAvailability.READY;
                                }

                                public UiActionResult invoke(Void ignored) {
                                  targetActions++;
                                  return new UiActionResult.Applied();
                                }
                              }));
                      for (int i = 0; i < 48; i++)
                        children.add(
                            Views.text(
                                "private-row-" + i,
                                UiText.of(Component.literal("Private caption " + i)),
                                UiText.from(
                                    input,
                                    value -> {
                                      projections++;
                                      return Component.literal(value);
                                    })));
                      return Views.column("original-tool", children);
                    },
                    "fixed")
                .bounds(targetBounds())
                .theme(theme())
                .build();
        inspector =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component(ClientUiInspector.component(), PlatformInspectionChecks.this::inspect)
                .bounds(inspectorBounds())
                .theme(theme())
                .build();
      } else {
        target.reflow(targetBounds(), theme());
        inspector.reflow(inspectorBounds(), theme());
      }
      addRenderableWidget(target);
      addRenderableWidget(inspector);
    }

    @Override
    public void tick() {
      if (target.isOpen()) target.update();
      if (inspector.isOpen()) inspector.update();
    }

    @Override
    public void render(FormCanvas canvas, int x, int y, float delta) {
      int before = reads;
      super.render(canvas, x, y, delta);
      paintReads += reads - before;
      paints++;
    }

    @Override
    public void removed() {
      if (target != null && target.isOpen()) target.visible(false);
      if (inspector != null && inspector.isOpen()) inspector.visible(false);
    }

    void closeHost() {
      if (target != null) target.close();
      if (inspector != null) inspector.close();
      owner.close();
    }
  }

  @Override
  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    result.add("checks", checks.deepCopy());
    result.add("captureObservations", samples.deepCopy());
    result.add("facts", facts.deepCopy());
    result.addProperty("captureCalls", captureCalls);
    result.addProperty("pageAdvances", pageAdvances);
    result.addProperty("nativeTabs", tabs);
    result.addProperty("targetActions", targetActions);
    result.addProperty("factories", factories);
    result.addProperty("paintReads", screen == null ? -1 : screen.paintReads);
    result.addProperty("sourceUnchanged", complete);
    result.addProperty(
        "targetScopes",
        screen == null || screen.target == null ? -1 : screen.target.scope().usage().scopes());
    result.addProperty(
        "targetBytes",
        screen == null || screen.target == null ? -1 : screen.target.scope().usage().stateBytes());
    result.addProperty(
        "inspectorScopes",
        screen == null || screen.inspector == null
            ? -1
            : screen.inspector.scope().usage().scopes());
    result.addProperty(
        "inspectorBytes",
        screen == null || screen.inspector == null
            ? -1
            : screen.inspector.scope().usage().stateBytes());
    return result;
  }

  @Override
  public String diagnostic() {
    return "inspection stage=" + stage + ", calls=" + captureCalls + ", tabs=" + tabs;
  }

  @Override
  public int tickBudget() {
    return 1200;
  }

  @Override
  public void close() {
    if (screen != null) screen.closeHost();
    NativeScreens.open(client, parent);
  }
}
