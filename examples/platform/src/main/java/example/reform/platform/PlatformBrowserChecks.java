package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.List;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual height-only and width-only adaptation of one mounted tree, without a settings owner. */
final class PlatformBrowserChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "BROWSER", PlatformBrowserChecks::new);
  }

  private final PlatformFormProbe.Driver driver;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray(), observations = new JsonArray();
  private final int[] originalWidth = {0}, originalHeight = {0};
  private BrowserScreen screen;
  private ClientEditingWorkflow workflow;
  private java.util.concurrent.CompletableFuture<NavigationAttempt.Result> navigation;
  private NavigationBookmark frameworkBookmark;
  private EditBox frameworkInput;
  private boolean callerRetired, frameworkRetired;
  private final DestinationId frameworkPage = DestinationId.parse("fixture:host_environment_page");
  private java.nio.file.Path file;
  private byte[] bytes;
  private java.nio.file.attribute.BasicFileAttributes attributes;
  private UiScope scope;
  private UiRead<java.util.Optional<UiHostEnvironment>> environment;
  private long stableEnvironmentRevision;
  private int environmentBuilds, stableConstructed;
  private EditBox originalInput;
  private AbstractWidget originalAction;
  private PickerState.Query query = PickerState.Query.atEnd("");
  private int queryRevision = 1, builds, calls, closes, stage, originalScale;
  private long frame;
  private java.util.concurrent.CompletableFuture<Void> reload;
  private java.util.UUID textEpochBefore;
  private boolean complete;

  private PlatformBrowserChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    PlatformEnvironmentObservations.begin();
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private void check(String title, boolean valid) {
    if (!valid) throw new AssertionError(title);
    checks.add(title);
  }

  private ViewSpec content(UiScope admitted) {
    scope = admitted;
    builds++;
    scope.onRetire(() -> closes++);
    var key =
        new UiReadKey<PickerState.Query>(
            DocumentId.parse("fixture:browser_query"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            1024,
            value -> 64 + 2L * value.text().length());
    var read =
        scope.observe(key, () -> new UiObservation.Available<>(key.capture(query), queryRevision));
    var changes =
        new UiCommand<PickerState.Query>() {
          public List<UiRead<?>> dependencies() {
            return List.of(read);
          }

          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(PickerState.Query value) {
            query = value;
            queryRevision++;
            return new UiActionResult.Applied();
          }
        };
    var action =
        new UiCommand<Void>() {
          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(Void ignored) {
            calls++;
            return new UiActionResult.Applied();
          }
        };
    var empty = UiText.of(Component.empty());
    var input =
        Views.queryInput(
            "query",
            new QueryInputParts(
                UiText.of(text("Browser query")), empty, read, changes, action, 128));
    var left =
        Views.frame(
            "choices",
            new UiLayout.Frame(UiLayout.Offer.flexible(400, 440), 4, UiLayout.Alignment.START),
            Views.column(
                "choice-content",
                List.of(
                    Views.text("available", text("Available choices"), text("Retained input")),
                    input,
                    Views.text(
                        "help",
                        text("Choice details"),
                        text("Read the current choice before accepting it.")),
                    Views.text(
                        "purpose",
                        text("Purpose"),
                        text("The choices and details belong to the same browser.")),
                    Views.text(
                        "basis",
                        text("Selection"),
                        text("Moving through these choices does not accept one.")),
                    Views.text(
                        "acceptance",
                        text("Acceptance"),
                        text("Use the explicit action to accept the current choice.")),
                    Views.text(
                        "ownership",
                        text("Ownership"),
                        text("Reflow retains this input without invoking a command.")),
                    Views.text(
                        "context1",
                        text("Context 1"),
                        text("Cached details remain in authored reading order.")),
                    Views.text(
                        "context2",
                        text("Context 2"),
                        text("Cached details remain in authored reading order.")),
                    Views.text(
                        "context3",
                        text("Context 3"),
                        text("Cached details remain in authored reading order.")),
                    Views.text(
                        "context4",
                        text("Context 4"),
                        text("Cached details remain in authored reading order.")),
                    Views.text(
                        "context5",
                        text("Context 5"),
                        text("Cached details remain in authored reading order.")),
                    Views.text(
                        "context6",
                        text("Context 6"),
                        text("Cached details remain in authored reading order.")),
                    Views.text(
                        "context7",
                        text("Context 7"),
                        text("Cached details remain in authored reading order.")),
                    Views.text(
                        "context8",
                        text("Context 8"),
                        text("Cached details remain in authored reading order.")))));
    var right =
        Views.column(
            "height-frames",
            List.of(
                heightFrame("first", "Height reference", 120, UiLayout.Alignment.START, action),
                heightFrame("second", "Second reference", 240, UiLayout.Alignment.START, action),
                heightFrame("end", "End alignment", 120, UiLayout.Alignment.END, action),
                heightFrame("overflow", "Accept choice", 5, UiLayout.Alignment.END, action)));
    return Views.hostEnvironment(
        "host",
        (child, hostRead) -> {
          environmentBuilds++;
          environment = hostRead;
          return Views.column(
              "content",
              List.of(
                  Views.browser("browser", 8, 12, List.of(left, right)),
                  Views.text(
                      "environment",
                      UiText.of(text("Host observations")),
                      UiText.from(
                          hostRead,
                          value -> {
                            var message =
                                value
                                    .map(
                                        e ->
                                            e.body().width()
                                                + " x "
                                                + e.body().height()
                                                + " / "
                                                + e.selectedLanguage()
                                                + " / "
                                                + e.direction())
                                    .orElse("Not attached");
                            return text(message);
                          }))));
        });
  }

  private ViewSpec heightFrame(
      String key, String label, int height, UiLayout.Alignment alignment, UiCommand<Void> action) {
    return Views.frame(
        key,
        new UiLayout.Frame(UiLayout.Offer.flexible(400, 440), 4, UiLayout.Alignment.START)
            .withHeight(UiLayout.Offer.fixed(height), alignment),
        Views.frame(
            "fill",
            new UiLayout.Frame(UiLayout.Offer.flexible(400, 440), 0, UiLayout.Alignment.START)
                .withHeight(UiLayout.Offer.flexible(1, 1), alignment),
            Views.action("control", UiText.of(text(label)), UiText.of(Component.empty()), action)));
  }

  private AbstractWidget action() {
    return button(screen, "Accept choice");
  }

  private EditBox input() {
    return PlatformWidgets.input(screen, "Browser query");
  }

  private void observe(String mode, boolean adjacent) {
    var input = input();
    var action = action();
    var value = new JsonObject();
    value.addProperty("mode", mode);
    value.addProperty("logicalWidth", screen.width);
    value.addProperty("logicalHeight", screen.height);
    value.addProperty("fontLineHeight", client.font.lineHeight);
    value.addProperty("inputX", input.getX());
    value.addProperty("inputY", input.getY());
    value.addProperty("actionX", action.getX());
    value.addProperty("actionY", action.getY());
    value.addProperty("inputWidth", input.getWidth());
    value.addProperty("inputValue", input.getValue());
    value.addProperty("caret", input.getCursorPosition());
    value.addProperty("selection", input.getHighlighted());
    value.addProperty("inputFocused", input.isFocused());
    value.addProperty("actionWidth", action.getWidth());
    value.addProperty("completedFrames", PlatformFrameObservations.sequence() - frame);
    var env = environment.snapshot().value().orElseThrow();
    value.addProperty("environmentRevision", environment.snapshot().revision());
    value.addProperty("bodyWidth", env.body().width());
    value.addProperty("bodyHeight", env.body().height());
    value.addProperty("selectedLanguage", env.selectedLanguage());
    value.addProperty(
        "textEpoch", env.textResourceEpoch().map(Object::toString).orElse("unavailable"));
    value.addProperty("firstHeightY", button(screen, "Height reference").getY());
    value.addProperty("secondHeightY", button(screen, "Second reference").getY());
    value.addProperty("endHeightY", button(screen, "End alignment").getY());
    observations.add(value);
    check(
        mode + " observes actual finite host facts without remount",
        environmentBuilds == 1
            && !(environment instanceof UiLocal<?>)
            && env.body().width() > 0
            && env.body().width() <= screen.bounds().width()
            && env.body().height() > 0
            && env.body().height() <= screen.bounds().height()
            && env.defaultFontLineHeight() == client.font.lineHeight
            && env.selectedLanguage().equals(client.options.languageCode)
            && env.theme().equals(screen.theme.values().snapshot())
            && env.motion().isEmpty());
    var first = button(screen, "Height reference");
    var second = button(screen, "Second reference");
    var end = button(screen, "End alignment");
    check(
        mode + " reserves declared height and places end-aligned native content",
        second.getY() - first.getY() == 120 && end.getY() - second.getY() > 240);
    check(
        mode + " preserves overflowing required native actions",
        action.getHeight() >= 20 && action.getY() > end.getBottom());
    check(
        mode + " uses the expected measured arrangement",
        adjacent
            ? input.getRight() < action.getX()
            : input.getX() == action.getX() && action.getY() > input.getBottom());
    check(
        mode + " retains the actual native input and text selection",
        input == originalInput
            && input.getValue().equals("barrel")
            && input.getCursorPosition() == 2
            && input.getHighlighted().equals("rre")
            && input.isFocused());
    check(
        mode + " does not rebuild the owner or invoke a command",
        builds == 1 && calls == 0 && closes == 0);
  }

  private void resize(int width, int height) {
    NativeClientProbe.resize(client, width, height);
    frame = PlatformFrameObservations.sequence();
  }

  private boolean settled(int width, int height) {
    int[] w = {0}, h = {0};
    NativeClientProbe.size(client, w, h);
    return w[0] == width && h[0] == height && PlatformFrameObservations.sequence() - frame >= 8;
  }

  @Override
  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/workflow_preferences.json");
        if (java.nio.file.Files.exists(file)) {
          bytes = java.nio.file.Files.readAllBytes(file);
          attributes =
              java.nio.file.Files.readAttributes(
                  file, java.nio.file.attribute.BasicFileAttributes.class);
        }
        NativeClientProbe.size(client, originalWidth, originalHeight);
        originalScale = client.options.guiScale().get();
        client.options.guiScale().set(1);
        screen = new BrowserScreen();
        NativeScreens.open(client, screen);
        resize(960, 900);
        NativeClientProbe.reflow(client);
        stage = 1;
      }
      case 1 -> {
        if (!settled(960, 900)) return false;
        originalInput = input();
        originalAction = action();
        stableEnvironmentRevision = environment.snapshot().revision();
        stableConstructed = PlatformEnvironmentObservations.count();
        replace(screen, originalInput, "barrel");
        originalInput.setCursorPosition(2);
        originalInput.setHighlightPos(5);
        focus(screen, originalInput);
        frame = PlatformFrameObservations.sequence();
        stage = 2;
      }
      case 2 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "stable layout and text edits do not republish the host observation",
            stableEnvironmentRevision == environment.snapshot().revision());
        check(
            "stable native updates and rendering do not construct new host snapshots",
            stableConstructed == PlatformEnvironmentObservations.count());
        observe("tall", true);
        driver.capture(
            "browser-tall.png",
            () -> {
              resize(960, 240);
              stage = 3;
            });
        stage = -1;
      }
      case 3 -> {
        if (!settled(960, 240)) return false;
        observe("short", false);
        driver.capture(
            "browser-short.png",
            () -> {
              resize(320, 900);
              stage = 4;
            });
        stage = -1;
      }
      case 4 -> {
        if (!settled(320, 900)) return false;
        observe("narrow", false);
        driver.capture(
            "browser-narrow.png",
            () -> {
              resize(960, 900);
              stage = 5;
            });
        stage = -1;
      }
      case 5 -> {
        if (!settled(960, 900)) return false;
        observe("returned", true);
        driver.capture("browser-returned.png", () -> stage = 61);
        stage = -1;
      }
      case 61 -> {
        screen.mount.visible(false);
        check(
            "hidden host withdraws its environment observation",
            environment.snapshot().value().isEmpty());
        screen.mount.visible(true);
        check(
            "return restores host facts without recreating the subtree",
            environmentBuilds == 1 && environment.snapshot().value().isPresent());
        screen.theme =
            screen.theme.child(ThemePatch.empty().set(ThemeValues.Role.CONTROL_HEIGHT, 26));
        screen.mount.reflow(screen.bounds(), screen.theme);
        focus(screen, input());
        frame = PlatformFrameObservations.sequence();
        stage = 62;
      }
      case 62 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        observe("themed", true);
        check(
            "host theme token matches actual native control height",
            action().getHeight()
                == environment
                    .snapshot()
                    .value()
                    .orElseThrow()
                    .theme()
                    .get(ThemeValues.Role.CONTROL_HEIGHT));
        driver.capture(
            "browser-themed.png",
            () -> {
              textEpochBefore =
                  environment.snapshot().value().orElseThrow().textResourceEpoch().orElseThrow();
              reload = client.reloadResourcePacks();
              stage = 63;
            });
        stage = -1;
      }
      case 63 -> {
        if (!reload.isDone() || !NativeClientProbe.ready(client)) return false;
        reload.join();
        var epoch = environment.snapshot().value().orElseThrow().textResourceEpoch();
        if (epoch.isEmpty() || epoch.orElseThrow().equals(textEpochBefore)) return false;
        check(
            "actual text resource reload publishes a new host epoch without rebuilding the component",
            environmentBuilds == 1
                && input() == originalInput
                && input().getValue().equals("barrel"));
        frame = PlatformFrameObservations.sequence();
        stage = 64;
      }
      case 64 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        focus(screen, input());
        observe("reloaded", true);
        driver.capture("browser-reloaded.png", () -> stage = 6);
        stage = -1;
      }
      case 6 -> {
        check("reflow retires the old native command attachment", originalAction != action());
        NativeClientProbe.pressRetired((net.minecraft.client.gui.components.Button) originalAction);
        check("retired command attachment cannot invoke", calls == 0);
        check("explicit command remains usable after reflow", focus(screen, action()));
        check(
            "native Space invokes the retained command",
            NativeClientProbe.key(screen, "key.keyboard.space", true));
        NativeClientProbe.key(screen, "key.keyboard.space", false);
        check("command ran exactly once", calls == 1);
        screen.removed();
        check(
            "close retires the single scope",
            closes == 1 && scope.usage().scopes() == 0 && scope.usage().stateBytes() == 0);
        boolean preserved = java.nio.file.Files.notExists(file);
        if (bytes != null) {
          var after =
              java.nio.file.Files.readAttributes(
                  file, java.nio.file.attribute.BasicFileAttributes.class);
          preserved =
              java.util.Arrays.equals(bytes, java.nio.file.Files.readAllBytes(file))
                  && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                  && java.util.Objects.equals(attributes.fileKey(), after.fileKey());
        }
        check(
            "browser preserves initial source absence or exact existing source identity",
            preserved);
        callerRetired = true;
        NativeScreens.open(client, parent);
        var layout =
            new ClientWorkflowLayout(
                List.of(
                    new ClientWorkflowLayout.Group(
                        List.of(
                            new ClientWorkflowLayout.Category(
                                frameworkPage.value(), text("Host browser"), Component.empty())),
                        List.of(),
                        List.of())),
                List.of());
        var declaration =
            ClientCustomView.component(
                new ViewKey<>(
                    frameworkPage,
                    new ViewStateKey<>(
                        DocumentId.parse("fixture:host_environment_state"), ValueTypes.bool())),
                false,
                UiLimits.STANDARD,
                (child, props) -> content(child));
        var presentation =
            ClientWorkspacePresentation.standard(
                    new WorkspaceIdentity(
                        DocumentId.parse("fixture:host_environment_workspace"),
                        text("Host environment")))
                .withView(declaration);
        workflow = ClientEditingWorkflow.open(parent, List.of(), layout, presentation);
        NativeScreens.open(client, workflow.screen());
        check(
            "framework Home stays lazy without a document owner",
            workflow.documents().isEmpty() && builds == 1);
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.View(frameworkPage))
                .completion()
                .toCompletableFuture();
        stage = 7;
      }
      case 7 -> {
        if (!navigation.isDone()) return false;
        check(
            "framework host is revealed through public navigation",
            navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        check(
            "framework receives its actual body and current native facts",
            builds == 2 && environmentBuilds == 2 && environment.snapshot().value().isPresent());
        frameworkInput = PlatformWidgets.input(workflow.screen(), "Browser query");
        replace(workflow.screen(), frameworkInput, "framework");
        frameworkInput.setCursorPosition(3);
        frameworkInput.setHighlightPos(6);
        focus(workflow.screen(), frameworkInput);
        frame = PlatformFrameObservations.sequence();
        stage = 71;
      }
      case 71 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        frameworkBookmark = workflow.navigation().bookmark();
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Home())
                .completion()
                .toCompletableFuture();
        stage = 8;
      }
      case 8 -> {
        if (!navigation.isDone()) return false;
        check(
            "framework Home withdraws the retained task environment",
            navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED
                && environment.snapshot().value().isEmpty()
                && closes == 1);
        navigation =
            workflow.navigation().restore(frameworkBookmark).completion().toCompletableFuture();
        stage = 9;
      }
      case 9 -> {
        if (!navigation.isDone()) return false;
        check(
            "framework restore retains the same input, caret, selection and focus",
            navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED
                && frameworkInput == PlatformWidgets.input(workflow.screen(), "Browser query")
                && frameworkInput.getValue().equals("framework")
                && frameworkInput.getCursorPosition() == 3
                && frameworkInput.getHighlighted().equals("mew")
                && frameworkInput.isFocused());
        check(
            "framework restores host facts without a new component or effect",
            builds == 2
                && environmentBuilds == 2
                && calls == 1
                && environment.snapshot().value().isPresent());
        textEpochBefore =
            environment.snapshot().value().orElseThrow().textResourceEpoch().orElseThrow();
        reload = client.reloadResourcePacks();
        stage = 10;
      }
      case 10 -> {
        if (!reload.isDone() || !NativeClientProbe.ready(client)) return false;
        reload.join();
        var current = environment.snapshot().value().orElseThrow().textResourceEpoch();
        if (current.isEmpty() || current.orElseThrow().equals(textEpochBefore)) return false;
        check(
            "framework cached observations follow actual text resource reload",
            builds == 2
                && environmentBuilds == 2
                && frameworkInput == PlatformWidgets.input(workflow.screen(), "Browser query")
                && frameworkInput.getValue().equals("framework"));
        frame = PlatformFrameObservations.sequence();
        stage = 11;
      }
      case 11 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        driver.capture("browser-framework.png", () -> stage = 12);
        stage = -1;
      }
      case 12 -> {
        check(
            "task-only framework never opens a document or invokes an extra command",
            workflow.documents().isEmpty() && calls == 1);
        workflow.close();
        frameworkRetired =
            closes == 2 && scope.usage().scopes() == 0 && scope.usage().stateBytes() == 0;
        check(
            "both framework and caller hosts retire their charged UI state",
            callerRetired && frameworkRetired);
        check(
            "task-only framework preserves initial source absence or identity", sourcePreserved());
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  private boolean sourcePreserved() throws java.io.IOException {
    if (bytes == null) return java.nio.file.Files.notExists(file);
    var after =
        java.nio.file.Files.readAttributes(file, java.nio.file.attribute.BasicFileAttributes.class);
    return java.util.Arrays.equals(bytes, java.nio.file.Files.readAllBytes(file))
        && attributes.lastModifiedTime().equals(after.lastModifiedTime())
        && java.util.Objects.equals(attributes.fileKey(), after.fileKey());
  }

  private final class BrowserScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute, NativeClientProbe.ioPool(), () -> {}, OwnerContext.Limits.STANDARD);
    ClientUiMount mount;
    ClientTheme theme = ClientTheme.standard();

    FormGeometry.Placement bounds() {
      return new FormGeometry.Placement(8, 28, Math.max(1, width - 16), Math.max(1, height - 36));
    }

    BrowserScreen() {
      super(text("Measured browser"));
    }

    @Override
    protected void init() {
      var bounds = bounds();
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component((scope, props) -> content(scope), "fixed")
                .bounds(bounds)
                .theme(theme)
                .build();
      else mount.reflow(bounds, theme);
      addRenderableWidget(mount);
    }

    @Override
    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    @Override
    public void removed() {
      if (mount != null) mount.close();
      owner.close();
    }
  }

  @Override
  public JsonObject report() {
    var value = new JsonObject();
    value.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    value.add("checks", checks.deepCopy());
    value.add("geometry", observations.deepCopy());
    value.addProperty("builds", builds);
    value.addProperty("environmentBuilds", environmentBuilds);
    value.addProperty("constructedHostSnapshots", PlatformEnvironmentObservations.count());
    value.addProperty("commands", calls);
    value.addProperty("closes", closes);
    value.addProperty("stateBytes", scope == null ? -1 : scope.usage().stateBytes());
    value.addProperty("callerRetired", callerRetired);
    value.addProperty("frameworkRetired", frameworkRetired);
    return value;
  }

  @Override
  public void close() {
    PlatformEnvironmentObservations.end();
    // Detach the retired host before GLFW can synchronously resize the current screen.
    NativeScreens.open(client, parent);
    if (screen != null) screen.removed();
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (originalWidth[0] > 0) {
      client.options.guiScale().set(originalScale);
      NativeClientProbe.resize(client, originalWidth[0], originalHeight[0]);
      NativeClientProbe.reflow(client);
    }
  }
}
