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

/** Actual native ordered geometry, local refusal, and retained UI-only input. */
final class PlatformPaddingChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:padding");
  private static final DestinationId DESTINATION = new DestinationId(PAGE);
  private static final int COLOR = 0xffe310f3;
  private static final int OUTER = 0xff197547,
      INNER = 0xff3652ab,
      NESTED = 0xffb88814,
      PRIVATE = 0xff6925a5;
  private final boolean backgrounds;
  private static final int FIXED = 0xffa83627;
  private final boolean geometry;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(), cases = new JsonArray();
  private final int[] width = new int[1], height = new int[1];
  private final int oldScale;
  private int index, stage;
  private long frame;
  private ClientEditingWorkflow workflow;
  private CallerScreen caller;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private State state;
  private EditBox retained;
  private int outsideWidth, insideWidth;
  private boolean complete;

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "PADDING", driver -> new PlatformPaddingChecks(driver, false, false));
  }

  static CompletionStage<JsonObject> runBackgrounds(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "BACKGROUND", driver -> new PlatformPaddingChecks(driver, true, false));
  }

  static CompletionStage<JsonObject> runGeometry(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "GEOMETRY", driver -> new PlatformPaddingChecks(driver, true, true));
  }

  private PlatformPaddingChecks(
      PlatformFormProbe.Driver driver, boolean backgrounds, boolean geometry) {
    this.driver = driver;
    this.backgrounds = backgrounds;
    this.geometry = geometry;
    NativeClientProbe.size(client, width, height);
    oldScale = client.options.guiScale().get();
    client.options.guiScale().set(2);
    NativeClientProbe.resize(client, 1280, 900);
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private static UiText label(String value) {
    return UiText.of(text(value));
  }

  private String name() {
    return index == 0 ? "framework" : "caller";
  }

  private Screen screen() {
    return index == 0 ? workflow.screen() : caller;
  }

  private void check(String message, boolean accepted) {
    if (!accepted) throw new AssertionError(name() + ": " + message);
    checks.add(name() + ": " + message);
  }

  private static final class Input {
    PickerState.Query value = PickerState.Query.atEnd("");
    long revision = 1;
  }

  private static final class State {
    UiScope scope;
    int factories, publicActions, paddedActions;
    boolean readAllowed = true;
    boolean paintedReadWithdrawn;
    int sourceReads;
    final Map<String, Input> inputs = new LinkedHashMap<>();
    final JsonObject pixels = new JsonObject();
    final JsonObject layout = new JsonObject();
    final JsonObject backgrounds = new JsonObject();
  }

  private UiCommand<Void> action(boolean padded) {
    var captured = state;
    return new UiCommand<>() {
      public UiAvailability availability() {
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        if (padded) captured.paddedActions++;
        else captured.publicActions++;
        return new UiActionResult.Applied();
      }
    };
  }

  private ViewSpec query(UiScope scope, String key, String caption) {
    var stateInput = new Input();
    state.inputs.put(key, stateInput);
    var readKey =
        new UiReadKey<PickerState.Query>(
            DocumentId.parse("fixture:padding_" + key),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            2048,
            q -> 64L + 2L * q.text().length());
    var read =
        scope.observe(
            readKey,
            () ->
                new UiObservation.Available<>(
                    readKey.capture(stateInput.value), stateInput.revision));
    var change =
        new UiCommand<PickerState.Query>() {
          public List<UiRead<?>> dependencies() {
            return List.of(read);
          }

          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(PickerState.Query next) {
            stateInput.value = next;
            stateInput.revision++;
            return new UiActionResult.Applied();
          }
        };
    return Views.queryInput(
        key, new QueryInputParts(label(caption), label(""), read, change, action(false), 128));
  }

  private ViewSpec content(UiScope scope) {
    state.scope = scope;
    state.factories++;
    var edges = new UiLayout.Insets(3, 7, 11, 13);
    var frameSpec = new UiLayout.Frame(UiLayout.Offer.fixed(220), 0, UiLayout.Alignment.START);
    ViewSpec outsideQuery = query(scope, "outside", "Outer query");
    ViewSpec insideQuery = query(scope, "inside", "Inner query");
    if (backgrounds) {
      outsideQuery = decorated("nested-background", NESTED, outsideQuery);
      insideQuery = decorated("inner-background", INNER, insideQuery);
    }
    ViewSpec outside =
        Views.padding("outside", edges, Views.frame("inner-frame", frameSpec, outsideQuery));
    if (backgrounds) outside = decorated("outer-background", OUTER, outside);
    ViewSpec privateContent =
        Views.column(
            "limited-content",
            List.of(
                query(scope, "retained", "Recoverable query"),
                Views.text("detail", text("Padded detail"), text("Retained UI-only content")),
                Views.action("padded-action", label("Padded action"), label(""), action(true))));
    if (backgrounds) privateContent = decorated("private-background", PRIVATE, privateContent);
    var children = new ArrayList<ViewSpec>();
    if (geometry)
      children.add(
          decorated(
              "fixed-frame-background",
              FIXED,
              Views.frame(
                  "centered-frame",
                  new UiLayout.Frame(UiLayout.Offer.fixed(220), 0, UiLayout.Alignment.CENTER),
                  query(scope, "fixed", "Child bounds query"))));
    children.addAll(
        List.of(
            Views.row(
                "order",
                new UiLayout.Row(8, 8),
                List.of(
                    outside,
                    Views.frame(
                        "outer-frame", frameSpec, Views.padding("inside", edges, insideQuery)))),
            guarded(
                scope,
                Views.theme(
                    "refusal-color",
                    ThemePatch.empty().set(ThemeValues.Role.TEXT, COLOR),
                    Views.padding("limited", new UiLayout.Insets(3, 140, 5, 140), privateContent))),
            Views.action("public-action", label("Public action"), label(""), action(false))));
    return Views.column("root", children);
  }

  private ViewSpec decorated(String key, int color, ViewSpec content) {
    return Views.theme(
        key + "-color",
        ThemePatch.empty().set(ThemeValues.Role.SURFACE_SELECTED, color),
        Views.background(key, ThemeValues.Role.SURFACE_SELECTED, content));
  }

  private ViewSpec guarded(UiScope scope, ViewSpec content) {
    var captured = state;
    var key = new ViewStateKey<>(DocumentId.parse("fixture:padding_read"), ValueTypes.bool());
    var admission =
        UiDisclosure.capture(
            () -> {
              if (!captured.readAllowed)
                throw new PolicyRefusal("fixture.read_denied", "Read access ended.");
            });
    var read =
        scope.observe(
            key,
            new UiRead<Boolean>() {
              public UiObservation<Boolean> snapshot() {
                captured.sourceReads++;
                return new UiObservation.Available<>(key.capture(true), 1);
              }

              public UiDisclosure disclosure() {
                return admission;
              }
            });
    return Views.show(
        "guarded",
        read,
        branch -> content,
        branch -> Views.text("closed", text("Closed"), Component.empty()));
  }

  private AbstractWidget named(String caption) {
    return widgets(screen()).stream()
        .filter(w -> w.getMessage().getString().equals(caption))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Missing native control: " + caption));
  }

  private void capture(String phase, int next) {
    String file = (backgrounds ? "background-" : "padding-") + name() + "-" + phase + ".png";
    driver.capture(
        file,
        () -> {
          try {
            var image =
                javax.imageio.ImageIO.read(
                    client.gameDirectory.toPath().resolve("platform-" + file).toFile());
            long colored = 0;
            for (int y = 0; y < image.getHeight(); y++)
              for (int x = 0; x < image.getWidth(); x++)
                if ((image.getRGB(x, y) & 0xffffff) == (COLOR & 0xffffff)) colored++;
            state.pixels.addProperty(phase, colored);
            if (backgrounds) {
              var facts = new JsonObject();
              facts.addProperty("imageWidth", image.getWidth());
              facts.addProperty("imageHeight", image.getHeight());
              facts.addProperty("guiWidth", screen().width);
              facts.addProperty("guiHeight", screen().height);
              if (geometry) {
                var input = named("Child bounds query");
                var bounds = new JsonObject();
                bounds.addProperty("x", input.getX());
                bounds.addProperty("y", input.getY());
                bounds.addProperty("width", input.getWidth());
                bounds.addProperty("height", input.getHeight());
                facts.add("fixedControl", bounds);
              }
              var colors =
                  new LinkedHashMap<>(
                      Map.of("outer", OUTER, "inner", INNER, "nested", NESTED, "private", PRIVATE));
              if (geometry) colors.put("fixed", FIXED);
              for (var entry : colors.entrySet()) {
                int minX = image.getWidth(), minY = image.getHeight(), maxX = -1, maxY = -1;
                long count = 0;
                for (int y = 0; y < image.getHeight(); y++)
                  for (int x = 0; x < image.getWidth(); x++)
                    if (image.getRGB(x, y) == entry.getValue()) {
                      count++;
                      minX = Math.min(minX, x);
                      minY = Math.min(minY, y);
                      maxX = Math.max(maxX, x);
                      maxY = Math.max(maxY, y);
                    }
                var bounds = new JsonObject();
                bounds.addProperty("pixels", count);
                bounds.addProperty("x", count == 0 ? -1 : minX);
                bounds.addProperty("y", count == 0 ? -1 : minY);
                bounds.addProperty("width", count == 0 ? 0 : maxX - minX + 1);
                bounds.addProperty("height", count == 0 ? 0 : maxY - minY + 1);
                facts.add(entry.getKey(), bounds);
              }
              state.backgrounds.add(phase, facts);
            }
          } catch (Exception failed) {
            throw new AssertionError(failed);
          }
          stage = next;
        });
    stage = -1;
  }

  private void open() {
    NativeClientProbe.resize(client, 1280, 900);
    state = new State();
    if (index == 1) {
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
                            PAGE, text("Ordered padding"), Component.empty())),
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
                        DocumentId.parse("fixture:padding_workspace"), text("Ordered padding")))
                .withView(view));
    NativeScreens.open(client, workflow.screen());
    check(
        "Home admits no document or component subtree",
        state.scope == null && workflow.documents().isEmpty());
    navigation =
        workflow
            .navigation()
            .open(new ClientDestination.View(DESTINATION))
            .completion()
            .toCompletableFuture();
  }

  private long background(String phase, String role, String value) {
    return state.backgrounds.getAsJsonObject(phase).getAsJsonObject(role).get(value).getAsLong();
  }

  private void checkBackgrounds(String phase) {
    var facts = state.backgrounds.getAsJsonObject(phase);
    long imageWidth = facts.get("imageWidth").getAsLong();
    long imageHeight = facts.get("imageHeight").getAsLong();
    long guiWidth = facts.get("guiWidth").getAsLong();
    long guiHeight = facts.get("guiHeight").getAsLong();
    check(
        "background outside padding includes exactly both horizontal edges",
        background(phase, "outer", "width") * guiWidth == (outsideWidth + 20L) * imageWidth);
    check(
        "nested background paints above its parent at the child width",
        background(phase, "nested", "width") * guiWidth == outsideWidth * imageWidth);
    check(
        "background inside padding excludes exactly both horizontal edges",
        background(phase, "inner", "width") * guiWidth == insideWidth * imageWidth);
    check(
        "outer background keeps the exact physical left padding",
        (background(phase, "nested", "x") - background(phase, "outer", "x")) * guiWidth
            == 13 * imageWidth);
    check(
        "background order includes exactly both vertical edges",
        (background(phase, "outer", "height") - background(phase, "nested", "height")) * guiHeight
            == 14 * imageHeight);
    check(
        "visible private content has an actual decorative background",
        background(phase, "private", "pixels") > 10);
  }

  private void checkChildBounds(String phase) {
    var facts = state.backgrounds.getAsJsonObject(phase);
    var control = facts.getAsJsonObject("fixedControl");
    long imageWidth = facts.get("imageWidth").getAsLong();
    long guiWidth = facts.get("guiWidth").getAsLong();
    check("fixed child retains its declared native width", control.get("width").getAsInt() == 220);
    check(
        "decoration follows measured child width rather than parent offer",
        background(phase, "fixed", "width") * guiWidth
            == control.get("width").getAsLong() * imageWidth);
    check(
        "decoration follows the actual centered child position",
        background(phase, "fixed", "x") * guiWidth == control.get("x").getAsLong() * imageWidth);
  }

  public boolean tick() {
    switch (stage) {
      case 0 -> {
        open();
        frame = PlatformFrameObservations.sequence();
        stage = 1;
      }
      case 1 -> {
        if (index == 0 && !navigation.isDone()) return false;
        if (index == 0)
          check(
              "actual component navigation reveals",
              navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        if (state.scope == null || PlatformFrameObservations.sequence() - frame < 8) return false;
        var outer = named("Outer query");
        var inner = named("Inner query");
        outsideWidth = outer.getWidth();
        insideWidth = inner.getWidth();
        state.layout.addProperty("guiWidth", screen().width);
        state.layout.addProperty("guiHeight", screen().height);
        state.layout.addProperty("outsideX", outer.getX());
        state.layout.addProperty("insideX", inner.getX());
        state.layout.addProperty("outsideY", outer.getY());
        state.layout.addProperty("insideY", inner.getY());
        state.layout.addProperty("outsideWidth", outsideWidth);
        state.layout.addProperty("insideWidth", insideWidth);
        check(
            "frame and padding order retain exact native widths",
            outsideWidth == 220 && insideWidth == 200);
        check(
            "asymmetric horizontal edges enter parent allocation once",
            inner.getX() - outer.getX() == 248);
        check("equal top edges retain a common native input line", inner.getY() == outer.getY());
        retained = (EditBox) named("Recoverable query");
        check("native query receives focus", focus(screen(), retained));
        for (char c : "held".toCharArray())
          check("native typing is accepted", NativeClientProbe.character(screen(), c));
        retained.setCursorPosition(1);
        retained.setHighlightPos(3);
        frame = PlatformFrameObservations.sequence();
        stage = 2;
      }
      case 2 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "wide reading retains authored detail without a refusal",
            screen().getNarrationMessage().getString().contains("Padded detail")
                && !screen().getNarrationMessage().getString().contains("cannot fit its spacing"));
        capture("wide", 3);
      }
      case 3 -> {
        check("wide detail is actually drawn", state.pixels.get("wide").getAsLong() > 10);
        if (backgrounds) checkBackgrounds("wide");
        if (geometry) checkChildBounds("wide");
        var padded = button(screen(), "Padded action");
        check("padded action can be reached through native focus", focus(screen(), padded));
        NativeClientProbe.pointerDown(
            screen(), padded.getX() - 5, padded.getY() + padded.getHeight() / 2.0);
        NativeClientProbe.pointerUp(
            screen(), padded.getX() - 5, padded.getY() + padded.getHeight() / 2.0);
        check("padding space does not activate the control", state.paddedActions == 0);
        check(
            "arranged native pointer activates once",
            NativeClientProbe.click(screen(), padded) && state.paddedActions == 1);
        NativeClientProbe.resize(client, 320, 240);
        frame = PlatformFrameObservations.sequence();
        stage = 4;
      }
      case 4 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "narrow refusal excludes native query and action traversal",
            widgets(screen()).stream()
                .noneMatch(
                    w -> w == retained || w.getMessage().getString().equals("Padded action")));
        check(
            "unarranged native query cannot receive focus",
            !focus(screen(), retained) && !retained.isFocused());
        var narration = screen().getNarrationMessage().getString();
        check(
            "root reading substitutes recoverable feedback for hidden detail",
            narration.contains("cannot fit its spacing") && !narration.contains("Padded detail"));
        check(
            "refusal preserves mounted buffer and selection",
            retained.getValue().equals("held")
                && retained.getCursorPosition() == 1
                && retained.getHighlighted().equals("el"));
        var independent = button(screen(), "Public action");
        check("independent native action remains focusable", focus(screen(), independent));
        check(
            "independent keyboard action is handled",
            NativeClientProbe.key(screen(), "key.keyboard.space", true));
        NativeClientProbe.key(screen(), "key.keyboard.space", false);
        check("independent command executes once", state.publicActions == 1);
        frame = PlatformFrameObservations.sequence();
        stage = 5;
      }
      case 5 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        capture("refused", 6);
      }
      case 6 -> {
        check(
            "local refusal feedback has actual visible pixels",
            state.pixels.get("refused").getAsLong() > 10);
        if (backgrounds)
          check(
              "refused child paints no private background",
              background("refused", "private", "pixels") == 0);
        NativeClientProbe.resize(client, 1280, 900);
        frame = PlatformFrameObservations.sequence();
        stage = 7;
      }
      case 7 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "return recovers original widget and mounted scope",
            named("Recoverable query") == retained && state.factories == 1 && state.scope.isOpen());
        check(
            "returned query keeps original native buffer caret selection",
            retained.getValue().equals("held")
                && retained.getCursorPosition() == 1
                && retained.getHighlighted().equals("el"));
        check("native focus can explicitly return to recovered input", focus(screen(), retained));
        var narration = screen().getNarrationMessage().getString();
        check(
            "return clears feedback and restores authored detail",
            !narration.contains("cannot fit its spacing") && narration.contains("Padded detail"));
        check(
            "geometry did not repeat commands",
            state.publicActions == 1 && state.paddedActions == 1);
        capture("returned", 8);
      }
      case 8 -> {
        if (backgrounds) {
          checkBackgrounds("returned");
          if (geometry) checkChildBounds("returned");
          int reads = state.sourceReads;
          state.readAllowed = false;
          check(
              "READ ends while private background geometry is still visible and cached",
              !screen().getNarrationMessage().getString().contains("Padded detail")
                  && state.sourceReads == reads);
          state.paintedReadWithdrawn = true;
          frame = PlatformFrameObservations.sequence();
          stage = 10;
          return false;
        }
        NativeClientProbe.resize(client, 320, 240);
        frame = PlatformFrameObservations.sequence();
        stage = 9;
      }
      case 9 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "second compact offer actually caches the local refusal",
            screen().getNarrationMessage().getString().contains("cannot fit its spacing"));
        int reads = state.sourceReads;
        state.readAllowed = false;
        var narration = screen().getNarrationMessage().getString();
        check(
            "cached local refusal withdraws immediately with its actual READ lease",
            !narration.contains("cannot fit its spacing")
                && !narration.contains("Padded detail")
                && state.sourceReads == reads);
        frame = PlatformFrameObservations.sequence();
        stage = 10;
      }
      case 10 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        var independent = button(screen(), "Public action");
        check("READ withdrawal preserves independent native focus", focus(screen(), independent));
        check(
            "independent command remains available after READ withdrawal",
            NativeClientProbe.key(screen(), "key.keyboard.space", true));
        NativeClientProbe.key(screen(), "key.keyboard.space", false);
        check(
            "only explicit native actions ran",
            state.publicActions == 2 && state.paddedActions == 1);
        capture("denied", 11);
      }
      case 11 -> {
        check(
            "settled denied frame draws no private diagnostic role",
            state.pixels.get("denied").getAsLong() == 0);
        if (backgrounds)
          check(
              "READ denial paints no private background",
              background("denied", "private", "pixels") == 0);
        check(
            "denied controls stay outside native traversal",
            widgets(screen()).stream()
                .noneMatch(
                    w -> w == retained || w.getMessage().getString().equals("Padded action")));
        var result = new JsonObject();
        result.addProperty("host", name());
        result.addProperty("passed", true);
        result.addProperty("outsideWidth", outsideWidth);
        result.addProperty("insideWidth", insideWidth);
        result.addProperty("factories", state.factories);
        result.addProperty("readWithdrawn", true);
        result.add("pixels", state.pixels.deepCopy());
        if (backgrounds) {
          result.addProperty("backgroundOrder", true);
          result.addProperty("paintedReadWithdrawn", state.paintedReadWithdrawn);
          result.add("backgrounds", state.backgrounds.deepCopy());
          if (geometry) result.addProperty("childBoundsChecked", true);
        }
        cases.add(result);
        var scope = state.scope;
        closeCase();
        check("actual mounted scope retires", !scope.isOpen());
        if (++index == 2) {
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
      super(text("Caller ordered padding"));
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
    var out = new JsonObject();
    out.addProperty("passed", complete);
    out.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    out.addProperty("stage", stage);
    out.addProperty("hostIndex", index);
    out.addProperty("decorativeBackgrounds", backgrounds);
    out.addProperty("measuredChildGeometry", geometry);
    out.add("checks", checks.deepCopy());
    out.add("cases", cases.deepCopy());
    if (state != null) out.add("currentLayout", state.layout.deepCopy());
    if (state != null && backgrounds) out.add("currentBackgrounds", state.backgrounds.deepCopy());
    out.addProperty(
        "scope",
        "Actual native framework/caller per-edge geometry, local width refusal, reading/focus/input recovery. Background mode adds exact opaque paint bounds, nested order and READ withdrawal from visible cached geometry. UI-only, no settings source/write, replacement renderer, all-locale/IME/audio/GPU or full modifier/consumer claim.");
    return out;
  }

  public int tickBudget() {
    return 1800;
  }

  public String diagnostic() {
    return "padding " + name() + " stage=" + stage;
  }

  public void close() {
    closeCase();
    client.options.guiScale().set(oldScale);
    NativeClientProbe.resize(client, width[0], height[0]);
    NativeClientProbe.reflow(client);
  }
}
