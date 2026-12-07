package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Real clipping geometry and native dispatch without introducing a settings owner. */
final class PlatformClipChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:clip");
  private static final DestinationId DESTINATION = new DestinationId(PAGE);
  private static final String ACTION = "Clipped action with a deliberately wide native caption";
  private static final int INNER = 0xffab29d1, OUTER = 0xff127947;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(), cases = new JsonArray();
  private final int[] width = new int[1], height = new int[1];
  private final int oldScale;
  private int host, stage;
  private long frame;
  private ClientEditingWorkflow workflow;
  private CallerScreen caller;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private State state;
  private EditBox retained;
  private AbstractButton capturedAction;
  private boolean complete;

  private static final class State {
    UiScope scope;
    int factories, partialActions, hiddenActions, publicActions;
    boolean readAllowed = true;
    PickerState.Query query = PickerState.Query.atEnd("");
    long revision = 1;
    final JsonObject pixels = new JsonObject();
    final JsonObject recovered = new JsonObject();
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "CLIPPING", PlatformClipChecks::new);
  }

  private PlatformClipChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    NativeClientProbe.size(client, width, height);
    oldScale = client.options.guiScale().get();
    client.options.guiScale().set(2);
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private static UiText label(String value) {
    return UiText.of(text(value));
  }

  private String name() {
    return host == 0 ? "framework" : "caller";
  }

  private Screen screen() {
    return host == 0 ? workflow.screen() : caller;
  }

  private void check(String message, boolean value) {
    if (!value) throw new AssertionError(name() + ": " + message);
    checks.add(name() + ": " + message);
  }

  private UiCommand<Void> command(int kind) {
    var captured = state;
    return new UiCommand<>() {
      public UiAvailability availability() {
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        if (kind == 0) captured.partialActions++;
        else if (kind == 1) captured.hiddenActions++;
        else captured.publicActions++;
        return new UiActionResult.Applied();
      }
    };
  }

  private ViewSpec background(String key, int color, ViewSpec child) {
    return Views.theme(
        key + "-theme",
        ThemePatch.empty().set(ThemeValues.Role.SURFACE_SELECTED, color),
        Views.background(key, ThemeValues.Role.SURFACE_SELECTED, child));
  }

  private ViewSpec content(UiScope scope) {
    var captured = state;
    captured.scope = scope;
    captured.factories++;
    var queryKey =
        new UiReadKey<PickerState.Query>(
            DocumentId.parse("fixture:clip_query"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            2048,
            value -> 64L + 2L * value.text().length());
    var query =
        scope.observe(
            queryKey,
            () ->
                new UiObservation.Available<>(queryKey.capture(captured.query), captured.revision));
    var change =
        new UiCommand<PickerState.Query>() {
          public List<UiRead<?>> dependencies() {
            return List.of(query);
          }

          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(PickerState.Query value) {
            captured.query = value;
            captured.revision++;
            return new UiActionResult.Applied();
          }
        };
    var paintedAction =
        background(
            "inner",
            INNER,
            Views.column(
                "paint",
                List.of(
                    Views.text("backdrop", text("Nested clip backdrop"), Component.empty()),
                    Views.action("partial", label(ACTION), label(""), command(0)))));
    var partial =
        Views.frame(
            "fixed",
            new UiLayout.Frame(UiLayout.Offer.fixed(260), 0, UiLayout.Alignment.START),
            background(
                "outer",
                OUTER,
                Views.clip(
                    "left",
                    new UiLayout.Insets(0, 0, 0, 13),
                    Views.clip("right", new UiLayout.Insets(0, 17, 0, 0), paintedAction))));
    var responsive =
        Views.clip(
            "responsive",
            new UiLayout.Insets(0, 0, 0, 320),
            Views.column(
                "retained",
                List.of(
                    Views.queryInput(
                        "query",
                        new QueryInputParts(
                            label("Retained query"), label(""), query, change, command(1), 128)),
                    Views.text(
                        "detail",
                        text("Private clipped detail"),
                        text("Retained without a logical unmount.")),
                    Views.action(
                        "hidden",
                        label(
                            "Retained private action with a deliberately long caption spanning the clipped left region"),
                        label(""),
                        command(1)))));
    var privateContent = Views.column("private", List.of(partial, responsive));
    var readKey = new ViewStateKey<>(DocumentId.parse("fixture:clip_read"), ValueTypes.bool());
    var admission =
        UiDisclosure.capture(
            () -> {
              if (!captured.readAllowed)
                throw new PolicyRefusal("fixture.read_denied", "Read access ended.");
            });
    var read =
        scope.observe(
            readKey,
            new UiRead<Boolean>() {
              public UiObservation<Boolean> snapshot() {
                return new UiObservation.Available<>(readKey.capture(true), 1);
              }

              public UiDisclosure disclosure() {
                return admission;
              }
            });
    return Views.column(
        "root",
        List.of(
            Views.show(
                "guarded",
                read,
                ignored -> privateContent,
                ignored -> Views.text("denied", text("Unavailable"), Component.empty())),
            Views.action("public", label("Independent action"), label(""), command(2))));
  }

  private AbstractWidget named(String caption) {
    return widgets(screen()).stream()
        .filter(widget -> widget.getMessage().getString().equals(caption))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Missing native control: " + caption));
  }

  private void open() {
    NativeClientProbe.resize(client, 1920, 1080);
    state = new State();
    if (host == 1) {
      caller = new CallerScreen();
      NativeScreens.open(client, caller);
      return;
    }
    var layout =
        new ClientWorkflowLayout(
            List.of(
                new ClientWorkflowLayout.Group(
                    List.of(
                        new ClientWorkflowLayout.Category(
                            PAGE, text("Clipping"), Component.empty())),
                    List.of(),
                    List.of())),
            List.of());
    var view =
        ClientCustomView.component(
            new ViewKey<>(DESTINATION, new ViewStateKey<>(PAGE, ValueTypes.integer(0, 1))),
            0,
            UiLimits.STANDARD,
            (scope, ignored) -> content(scope));
    workflow =
        ClientEditingWorkflow.open(
            parent,
            List.of(),
            layout,
            ClientWorkspacePresentation.standard(
                    new WorkspaceIdentity(
                        DocumentId.parse("fixture:clip_workspace"), text("Clipping")))
                .withView(view));
    NativeScreens.open(client, workflow.screen());
    check(
        "Home opens no settings owner or component",
        state.scope == null && workflow.documents().isEmpty());
    navigation =
        workflow
            .navigation()
            .open(new ClientDestination.View(DESTINATION))
            .completion()
            .toCompletableFuture();
  }

  private void capture(String phase, int next) {
    driver.capture(
        "clip-" + name() + "-" + phase + ".png",
        () -> {
          try {
            var image =
                javax.imageio.ImageIO.read(
                    client
                        .gameDirectory
                        .toPath()
                        .resolve("platform-clip-" + name() + "-" + phase + ".png")
                        .toFile());
            var result = new JsonObject();
            for (var entry : Map.of("inner", INNER, "outer", OUTER).entrySet()) {
              int minX = image.getWidth(), maxX = -1;
              long count = 0;
              for (int y = 0; y < image.getHeight(); y++)
                for (int x = 0; x < image.getWidth(); x++)
                  if (image.getRGB(x, y) == entry.getValue()) {
                    count++;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                  }
              var bounds = new JsonObject();
              bounds.addProperty("pixels", count);
              bounds.addProperty("x", count == 0 ? -1 : minX);
              bounds.addProperty("width", count == 0 ? 0 : maxX - minX + 1);
              result.add(entry.getKey(), bounds);
            }
            result.addProperty("guiWidth", screen().width);
            result.addProperty("imageWidth", image.getWidth());
            state.pixels.add(phase, result);
            stage = next;
          } catch (Exception failed) {
            throw new AssertionError(failed);
          }
        });
    stage = -1;
  }

  private void settled(int next) {
    frame = PlatformFrameObservations.sequence();
    stage = next;
  }

  private boolean waiting() {
    return PlatformFrameObservations.sequence() - frame < 8;
  }

  private void pointer(AbstractWidget widget, double x) {
    double y = widget.getY() + widget.getHeight() / 2.0;
    NativeClientProbe.pointerDown(screen(), x, y);
    NativeClientProbe.pointerUp(screen(), x, y);
  }

  public boolean tick() {
    switch (stage) {
      case 0 -> {
        open();
        settled(1);
      }
      case 1 -> {
        if (host == 0 && !navigation.isDone() || state.scope == null || waiting()) return false;
        if (host == 0)
          check(
              "native destination reveals",
              navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        retained = (EditBox) named("Retained query");
        capturedAction =
            (AbstractButton)
                named(
                    "Retained private action with a deliberately long caption spanning the clipped left region");
        check(
            "partly clipped query remains an actual native focus target",
            focus(screen(), retained));
        for (char c : "held".toCharArray())
          check("native typing is accepted", NativeClientProbe.character(screen(), c));
        retained.setCursorPosition(1);
        retained.setHighlightPos(3);
        NativeClientProbe.key(screen(), "key.keyboard.left.shift", true);
        NativeClientProbe.key(screen(), "key.keyboard.left.shift", false);
        settled(2);
      }
      case 2 -> {
        if (!waiting()) capture("wide", 3);
      }
      case 3 -> {
        var action = named(ACTION);
        check("native button retains its full measured width", action.getWidth() == 260);
        pointer(action, action.getX() + action.getWidth() - 2);
        check("clipped-away native hit does not invoke", state.partialActions == 0);
        pointer(action, action.getX() + 20);
        check("visible native hit invokes exactly once", state.partialActions == 1);
        var pixels = state.pixels.getAsJsonObject("wide");
        double scale =
            pixels.get("imageWidth").getAsDouble() / pixels.get("guiWidth").getAsDouble();
        check(
            "nested scissor and background retain their ordered exact widths",
            pixels.getAsJsonObject("inner").get("width").getAsInt() == Math.round(230 * scale)
                && pixels.getAsJsonObject("outer").get("width").getAsInt()
                    == Math.round(260 * scale));
        NativeClientProbe.resize(client, 320, 240);
        settled(4);
      }
      case 4 -> {
        if (waiting()) return false;
        check(
            "empty clip removes native focus and input targets",
            widgets(screen()).stream()
                    .noneMatch(widget -> widget == retained || widget == capturedAction)
                && !focus(screen(), retained));
        NativeClientProbe.press(capturedAction);
        check(
            "captured native callback cannot enter a wholly clipped command",
            state.hiddenActions == 0);
        check(
            "clipping keeps the logical scope and original factory alive",
            state.scope.isOpen() && state.factories == 1);
        check(
            "empty region removes its current reading",
            !screen().getNarrationMessage().getString().contains("Private clipped detail"));
        var independent = named("Independent action");
        check(
            "independent control remains reachable",
            focus(screen(), independent) && NativeClientProbe.click(screen(), independent));
        check("only independent action entered", state.publicActions == 1);
        for (int i = 0; i < 16; i++) {
          NativeClientProbe.key(screen(), "key.keyboard.tab", true);
          NativeClientProbe.key(screen(), "key.keyboard.tab", false);
          check("native Tab traversal excludes the wholly clipped input", !retained.isFocused());
        }
        capture("empty", 5);
      }
      case 5 -> {
        NativeClientProbe.resize(client, 1920, 1080);
        settled(6);
      }
      case 6 -> {
        if (waiting()) return false;
        check(
            "geometry recovery keeps the same native input and admitted selection",
            named("Retained query") == retained
                && retained.getValue().equals("held")
                && retained.getCursorPosition() == 1
                && retained.getHighlighted().equals("el"));
        check(
            "recovery does not invoke commands or recreate the subtree",
            state.factories == 1 && state.partialActions == 1 && state.hiddenActions == 0);
        state.recovered.addProperty("query", retained.getValue());
        state.recovered.addProperty("cursor", retained.getCursorPosition());
        state.recovered.addProperty("highlighted", retained.getHighlighted());
        capture("returned", 7);
      }
      case 7 -> {
        state.readAllowed = false;
        settled(8);
      }
      case 8 -> {
        if (waiting()) return false;
        check(
            "READ loss remains distinct from geometry recovery",
            widgets(screen()).stream()
                    .noneMatch(widget -> widget == retained || widget == capturedAction)
                && !screen().getNarrationMessage().getString().contains("Private clipped detail"));
        capture("denied", 9);
      }
      case 9 -> {
        var pixels = state.pixels.getAsJsonObject("denied");
        check(
            "denied cached geometry paints no private background",
            pixels.getAsJsonObject("inner").get("pixels").getAsLong() == 0
                && pixels.getAsJsonObject("outer").get("pixels").getAsLong() == 0);
        var result = new JsonObject();
        result.addProperty("host", name());
        result.addProperty("passed", true);
        result.addProperty("factories", state.factories);
        result.addProperty("partialActions", state.partialActions);
        result.addProperty("hiddenActions", state.hiddenActions);
        result.addProperty("publicActions", state.publicActions);
        result.add("recovered", state.recovered.deepCopy());
        result.addProperty("afterReadWithdrawalQuery", retained.getValue());
        result.add("pixels", state.pixels.deepCopy());
        cases.add(result);
        var scope = state.scope;
        closeCase();
        check("actual scope retires", !scope.isOpen());
        result.addProperty("scopeRetired", !scope.isOpen());
        if (++host == 2) {
          complete = true;
          return true;
        }
        stage = 0;
      }
      default -> {}
    }
    return false;
  }

  private void closeCase() {
    NativeScreens.open(client, parent);
    if (workflow != null) {
      workflow.close();
      workflow = null;
    }
    if (caller != null) {
      caller.closeHost();
      caller = null;
    }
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

    CallerScreen() {
      super(text("Caller clipping"));
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component((scope, ignored) -> content(scope), "fixed")
                .bounds(bounds)
                .theme(theme())
                .build();
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
      mount.statusAnnouncements(this);
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public Component getNarrationMessage() {
      return mount == null || !mount.isOpen()
          ? getTitle()
          : getTitle().copy().append("\n").append(mount.readingContent().narrationMessage());
    }

    public void removed() {
      if (owner.isOpen() && mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null) mount.close();
      owner.close();
    }
  }

  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("passed", complete);
    result.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    result.addProperty("stage", stage);
    result.add("checks", checks.deepCopy());
    result.add("cases", cases.deepCopy());
    if (state != null) result.add("currentPixels", state.pixels.deepCopy());
    if (state != null && (workflow != null || caller != null)) {
      var nativeControls = new JsonArray();
      for (var widget : widgets(screen())) {
        var bounds = new JsonObject();
        bounds.addProperty("caption", widget.getMessage().getString());
        bounds.addProperty("x", widget.getX());
        bounds.addProperty("y", widget.getY());
        bounds.addProperty("width", widget.getWidth());
        bounds.addProperty("height", widget.getHeight());
        bounds.addProperty("focused", widget.isFocused());
        nativeControls.add(bounds);
      }
      result.add("nativeControls", nativeControls);
    }
    result.addProperty(
        "scope",
        "Framework/caller UI-only rectangular clipping, native pointer/focus, retained query and guarded callbacks, ordered opaque backgrounds and READ withdrawal. No custom nested control, preview resource, GPU, IME, or consumer claim.");
    return result;
  }

  public int tickBudget() {
    return 1800;
  }

  public String diagnostic() {
    return "clipping " + name() + " stage=" + stage;
  }

  public void close() {
    closeCase();
    client.options.guiScale().set(oldScale);
    NativeClientProbe.resize(client, width[0], height[0]);
    NativeClientProbe.reflow(client);
  }
}
