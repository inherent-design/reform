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
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual semantic theme/native row path, with UI-only state and no fabricated document. */
final class PlatformScopedThemeChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:scoped_theme");
  private static final DestinationId DESTINATION = new DestinationId(PAGE);
  private static final int TEAL = 0xff00d1b2, YELLOW = 0xffffd400, PRIVATE = 0xffe310f3;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(), cases = new JsonArray();
  private final int[] width = new int[1], height = new int[1];
  private int oldScale, index, stage;
  private long frame;
  private ClientEditingWorkflow workflow;
  private CallerScreen caller;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private State state;
  private EditBox input;
  private AbstractWidget list;
  private int wideListHeight;
  private boolean complete;

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "SCOPED_THEMES", PlatformScopedThemeChecks::new);
  }

  private PlatformScopedThemeChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    NativeClientProbe.size(client, width, height);
    oldScale = client.options.guiScale().get();
    client.options.guiScale().set(2);
    NativeClientProbe.resize(client, 1280, 900);
  }

  private static Component text(String s) {
    return Component.literal(s);
  }

  private static UiText label(String s) {
    return UiText.of(text(s));
  }

  private String name() {
    return index == 0 ? "framework" : "caller";
  }

  private Screen screen() {
    return index == 0 ? workflow.screen() : caller;
  }

  private ClientTheme baseTheme() {
    return ClientTheme.standard()
        .child(
            ThemePatch.empty()
                .set(ThemeValues.Role.TEXT, 0xffb0b0b0)
                .set(ThemeValues.Role.SPACE_CONTENT, 18));
  }

  private void check(String s, boolean valid) {
    if (!valid) throw new AssertionError(name() + ": " + s);
    checks.add(name() + ": " + s);
  }

  private static final class State {
    UiScope scope;
    final Map<String, UiRead<Optional<UiHostEnvironment>>> env = new LinkedHashMap<>();
    final AtomicBoolean permitted = new AtomicBoolean(true);
    PickerState.Query query = PickerState.Query.atEnd("");
    long revision = 1;
    int actions, factories;
    final JsonObject pixels = new JsonObject();
  }

  private ViewSpec probe(UiScope scope, String key, String title) {
    return Views.hostEnvironment(
        key,
        (child, read) -> {
          state.env.put(key, read);
          state.factories++;
          return Views.text(
              "facts",
              label(title),
              UiText.from(
                  read,
                  value ->
                      text(
                          value
                              .map(
                                  v ->
                                      "Gap "
                                          + v.theme().get(ThemeValues.Role.SPACE_CONTENT)
                                          + "; control "
                                          + v.theme().get(ThemeValues.Role.CONTROL_HEIGHT))
                              .orElse("Detached"))));
        });
  }

  private UiCommand<Void> action() {
    return new UiCommand<>() {
      public UiAvailability availability() {
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        state.actions++;
        return new UiActionResult.Applied();
      }
    };
  }

  private ViewSpec content(UiScope scope) {
    state.scope = scope;
    var queryKey =
        new UiReadKey<PickerState.Query>(
            DocumentId.parse("fixture:theme_query"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            2048,
            q -> 64L + 2L * q.text().length());
    var query =
        scope.observe(
            queryKey,
            () -> new UiObservation.Available<>(queryKey.capture(state.query), state.revision));
    var change =
        new UiCommand<PickerState.Query>() {
          public List<UiRead<?>> dependencies() {
            return List.of(query);
          }

          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(PickerState.Query next) {
            state.query = next;
            state.revision++;
            return new UiActionResult.Applied();
          }
        };
    var active =
        scope.local(
            new ViewStateKey<>(
                DocumentId.parse("fixture:theme_active"),
                ValueTypes.optional(
                    ValueTypes.text(64), ValueShape.OptionalEncoding.NULL_OR_VALUE)),
            Optional.<String>empty());
    var accepted =
        scope.local(
            new ViewStateKey<>(
                DocumentId.parse("fixture:theme_accepted"), ValueTypes.set(ValueTypes.text(64), 1)),
            Set.<String>of());
    var items = new ArrayList<ChoiceListData.Item>();
    for (int i = 0; i < 30; i++)
      items.add(new ChoiceListData.Item("item:" + i, "Item " + i, "", true));
    var data = new ChoiceListData("fixed", items, OptionalLong.of(30));
    var dataKey =
        new UiReadKey<ChoiceListData>(
            DocumentId.parse("fixture:theme_choices"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            8192,
            v -> 4096);
    var dataRead =
        scope.observe(dataKey, () -> new UiObservation.Available<>(dataKey.capture(data), 1));
    var accept =
        new UiCommand<String>() {
          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public List<UiRead<?>> dependencies() {
            return List.of(accepted);
          }

          public UiActionResult invoke(String value) {
            accepted.replace(Set.of(value));
            return new UiActionResult.Applied();
          }
        };
    var listSpec =
        Views.choiceList(
            "choices",
            new ChoiceListParts(
                label("Themed choices"),
                label(""),
                dataRead,
                UiBindings.local(active),
                accepted,
                accept,
                4,
                1));
    var privateKey =
        new ViewStateKey<>(DocumentId.parse("fixture:theme_permission"), ValueTypes.bool());
    var disclosure =
        UiDisclosure.capture(
            () -> {
              if (!state.permitted.get())
                throw new PolicyRefusal("fixture.read_denied", "Read access ended.");
            });
    var permitted =
        scope.observe(
            privateKey,
            new UiRead<Boolean>() {
              public UiObservation<Boolean> snapshot() {
                return new UiObservation.Available<>(privateKey.capture(true), 1);
              }

              public UiDisclosure disclosure() {
                return disclosure;
              }
            });
    var actions =
        Views.actions(
            "actions",
            List.of(
                Views.action("a", label("A"), label(""), action()),
                Views.theme(
                    "large-action",
                    ThemePatch.empty()
                        .set(ThemeValues.Role.CONTROL_HEIGHT, 40)
                        .set(ThemeValues.Role.TEXT, YELLOW),
                    Views.action("b", label("B"), label(""), action()))));
    var defaults =
        Views.themeDefaults(
            "defaults",
            ThemePatch.empty()
                .set(ThemeValues.Role.CONTROL_HEIGHT, 32)
                .set(ThemeValues.Role.SPACE_CONTENT, 75),
            Views.column(
                "default-content", List.of(probe(scope, "defaults", "Default facts"), actions)));
    var child =
        Views.theme(
            "subtree",
            ThemePatch.empty()
                .set(ThemeValues.Role.TEXT, TEAL)
                .set(ThemeValues.Role.SPACE_CONTENT, 0),
            Views.column(
                "child",
                List.of(
                    probe(scope, "child", "Child facts"),
                    Views.queryInput(
                        "query",
                        new QueryInputParts(
                            label("Themed query"), label(""), query, change, action(), 128)),
                    defaults,
                    Views.viewport(
                        "height",
                        UiLayout.Offer.flexible(24, 160),
                        Views.theme(
                            "list-theme",
                            ThemePatch.empty().set(ThemeValues.Role.SPACE_INLINE, 0),
                            listSpec)),
                    Views.theme(
                        "reset",
                        ThemePatch.empty().libraryDefault(ThemeValues.Role.SPACE_CONTENT),
                        probe(scope, "library", "Library facts")))));
    var privatePart =
        Views.show(
            "private",
            permitted,
            branch ->
                Views.theme(
                    "private-theme",
                    ThemePatch.empty()
                        .set(ThemeValues.Role.TEXT, PRIVATE)
                        .set(ThemeValues.Role.TEXT_SUPPORTING, PRIVATE),
                    probe(branch, "private", "Private palette")),
            branch -> Views.text("closed", text("Closed"), Component.empty()));
    return Views.column("root", List.of(probe(scope, "root", "Root facts"), child, privatePart));
  }

  private UiHostEnvironment env(String name) {
    return state.env.get(name).snapshot().value().orElseThrow();
  }

  private void facts() {
    var root = env("root");
    check(
        "subtree/default/reset role precedence",
        root.theme().get(ThemeValues.Role.SPACE_CONTENT) == 18
            && env("child").theme().get(ThemeValues.Role.SPACE_CONTENT) == 0
            && env("defaults").theme().get(ThemeValues.Role.SPACE_CONTENT) == 0
            && env("defaults").theme().get(ThemeValues.Role.CONTROL_HEIGHT) == 32
            && env("library").theme().get(ThemeValues.Role.SPACE_CONTENT)
                == ThemeValues.standard().value(ThemeValues.Role.SPACE_CONTENT));
    for (var read : state.env.values()) {
      var e = read.snapshot().value().orElseThrow();
      check(
          "host facts and capabilities remain actual and unchanged",
          e.body().equals(root.body())
              && e.capabilities().equals(root.capabilities())
              && e.selectedLanguage().equals(root.selectedLanguage())
              && e.textResourceEpoch().equals(root.textResourceEpoch()));
    }
    var a = button(screen(), "A");
    var b = button(screen(), "B");
    check(
        "mixed action row retains scoped heights and one overlapping line",
        a.getHeight() == 32
            && b.getHeight() == 40
            && Math.max(a.getY(), b.getY()) < Math.min(a.getBottom(), b.getBottom()));
  }

  private AbstractWidget named(String caption) {
    return widgets(screen()).stream()
        .filter(w -> w.getMessage().getString().equals(caption))
        .findFirst()
        .orElseThrow();
  }

  private void capture(String suffix, int next) {
    String file = "theme-" + name() + "-" + suffix + ".png";
    driver.capture(
        file,
        () -> {
          try {
            var image =
                javax.imageio.ImageIO.read(
                    client.gameDirectory.toPath().resolve("platform-" + file).toFile());
            long teal = 0, yellow = 0, priv = 0;
            for (int y = 0; y < image.getHeight(); y++)
              for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y) & 0xffffff;
                if (rgb == (TEAL & 0xffffff)) teal++;
                if (rgb == (YELLOW & 0xffffff)) yellow++;
                if (rgb == (PRIVATE & 0xffffff)) priv++;
              }
            var p = new JsonObject();
            p.addProperty("teal", teal);
            p.addProperty("yellow", yellow);
            p.addProperty("private", priv);
            state.pixels.add(suffix, p);
          } catch (Exception failed) {
            throw new AssertionError(failed);
          }
          stage = next;
        });
    stage = -1;
  }

  private void open() {
    state = new State();
    if (index == 1) {
      caller = new CallerScreen();
      caller.withTheme(baseTheme());
      NativeScreens.open(client, caller);
      return;
    }
    var layout =
        new ClientWorkflowLayout(
            List.of(
                new ClientWorkflowLayout.Group(
                    List.of(
                        new ClientWorkflowLayout.Category(
                            PAGE, text("Scoped themes"), Component.empty())),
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
                        DocumentId.parse("fixture:theme_workspace"), text("Scoped themes")))
                .withView(view));
    ((NativeFormScreen) workflow.screen()).withTheme(baseTheme());
    NativeScreens.open(client, workflow.screen());
    check(
        "framework Home creates no theme subtree or document",
        state.scope == null && workflow.documents().isEmpty());
    navigation =
        workflow
            .navigation()
            .open(new ClientDestination.View(DESTINATION))
            .completion()
            .toCompletableFuture();
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        open();
        frame = PlatformFrameObservations.sequence();
        stage = 1;
      }
      case 1 -> {
        if (index == 0) {
          if (!navigation.isDone()) return false;
          check(
              "framework component route reveals",
              navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        }
        if (state.scope == null
            || state.env.size() != 5
            || PlatformFrameObservations.sequence() - frame < 8) return false;
        facts();
        input = (EditBox) named("Themed query");
        list = named("Themed choices");
        wideListHeight = list.getHeight();
        check("theme-wrapped viewport receives spare native height", wideListHeight > 100);
        check("query takes actual native focus", focus(screen(), input));
        for (char c : "held".toCharArray())
          check("native character accepted", NativeClientProbe.character(screen(), c));
        input.setCursorPosition(1);
        input.setHighlightPos(3);
        frame = PlatformFrameObservations.sequence();
        stage = 2;
      }
      case 2 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        capture("wide", 3);
      }
      case 3 -> {
        var p = state.pixels.getAsJsonObject("wide");
        check(
            "actual pixels contain subtree/action/private colors",
            p.get("teal").getAsLong() > 10
                && p.get("yellow").getAsLong() > 0
                && p.get("private").getAsLong() > 10);
        NativeClientProbe.resize(client, 320, 240);
        frame = PlatformFrameObservations.sequence();
        stage = 4;
      }
      case 4 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "reflow retains native query text caret selection focus",
            named("Themed query") == input
                && input.getValue().equals("held")
                && input.getCursorPosition() == 1
                && input.getHighlighted().equals("el")
                && input.isFocused());
        check(
            "same themed viewport shrinks within its admitted offer",
            named("Themed choices") == list
                && list.getHeight() >= 24
                && list.getHeight() < wideListHeight);
        capture("compact", 5);
      }
      case 5 -> {
        NativeClientProbe.resize(client, 1280, 900);
        frame = PlatformFrameObservations.sequence();
        stage = 6;
      }
      case 6 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "native return keeps original widgets and offer",
            named("Themed choices") == list
                && list.getHeight() == wideListHeight
                && named("Themed query") == input
                && input.getValue().equals("held"));
        var a = button(screen(), "A");
        check("themed action takes focus", focus(screen(), a));
        check(
            "actual key activates themed action",
            NativeClientProbe.key(screen(), "key.keyboard.space", true));
        NativeClientProbe.key(screen(), "key.keyboard.space", false);
        check("one UI-only command receipt", state.actions == 1);
        state.permitted.set(false);
        check(
            "borrowed private environment withdraws before next refresh",
            state.env.get("private").snapshot() instanceof UiObservation.Unavailable<?>);
        frame = PlatformFrameObservations.sequence();
        stage = 7;
      }
      case 7 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "committed native narration withdraws private themed text",
            !screen().getNarrationMessage().getString().contains("Private palette"));
        capture("withdrawn", 8);
      }
      case 8 -> {
        check(
            "native unavailable content does not retain private role color",
            state.pixels.getAsJsonObject("withdrawn").get("private").getAsLong() == 0);
        var c = new JsonObject();
        c.addProperty("host", name());
        c.addProperty("passed", true);
        c.add("pixels", state.pixels.deepCopy());
        c.addProperty("wideListHeight", wideListHeight);
        c.addProperty("factories", state.factories);
        cases.add(c);
        var scope = state.scope;
        closeCase();
        check("actual component scope retires", !scope.isOpen());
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
      super(text("Caller scoped themes"));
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
    out.add("checks", checks.deepCopy());
    out.add("cases", cases.deepCopy());
    out.addProperty(
        "scope",
        "Actual framework and caller native theme/viewport/query/action path; no settings document, write or replacement renderer. Controlled cached READ fault; pixels and completed native loop draws, not audio/GPU presentation, all locales, or full modifier/consumer acceptance.");
    return out;
  }

  public int tickBudget() {
    return 1800;
  }

  public String diagnostic() {
    return "scoped themes "
        + name()
        + " stage="
        + stage
        + " env="
        + (state == null ? 0 : state.env.size());
  }

  public void close() {
    closeCase();
    client.options.guiScale().set(oldScale);
    NativeClientProbe.resize(client, width[0], height[0]);
    NativeClientProbe.reflow(client);
  }
}
