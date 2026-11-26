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
  private java.nio.file.Path file;
  private byte[] bytes;
  private java.nio.file.attribute.BasicFileAttributes attributes;
  private UiScope scope;
  private EditBox originalInput;
  private AbstractWidget originalAction;
  private PickerState.Query query = PickerState.Query.atEnd("");
  private int queryRevision = 1, builds, calls, closes, stage, originalScale;
  private long frame;
  private boolean complete;

  private PlatformBrowserChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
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
        Views.frame(
            "preview",
            new UiLayout.Frame(UiLayout.Offer.flexible(400, 440), 4, UiLayout.Alignment.START),
            Views.column(
                "preview-content",
                List.of(
                    Views.text(
                        "details", text("Preview details"), text("No preparation during layout")),
                    Views.text(
                        "basis",
                        text("Current basis"),
                        text("This is cached reading content, not a prepared graphic.")),
                    Views.action("accept", UiText.of(text("Accept choice")), empty, action))));
    return Views.browser("browser", 8, 12, List.of(left, right));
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
    observations.add(value);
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
        replace(screen, originalInput, "barrel");
        originalInput.setCursorPosition(2);
        originalInput.setHighlightPos(5);
        focus(screen, originalInput);
        frame = PlatformFrameObservations.sequence();
        stage = 2;
      }
      case 2 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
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
        driver.capture("browser-returned.png", () -> stage = 6);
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
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  private final class BrowserScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute, NativeClientProbe.ioPool(), () -> {}, OwnerContext.Limits.STANDARD);
    ClientUiMount mount;

    BrowserScreen() {
      super(text("Measured browser"));
    }

    @Override
    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 28, Math.max(1, width - 16), Math.max(1, height - 36));
      if (mount == null)
        mount =
            ClientUiMount.mount(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> content(scope),
                "fixed",
                bounds,
                ClientTheme.standard());
      else mount.reflow(bounds, ClientTheme.standard());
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
    value.addProperty("commands", calls);
    value.addProperty("closes", closes);
    value.addProperty("stateBytes", scope == null ? -1 : scope.usage().stateBytes());
    return value;
  }

  @Override
  public void close() {
    // Detach the retired host before GLFW can synchronously resize the current screen.
    NativeScreens.open(client, parent);
    if (screen != null) screen.removed();
    if (originalWidth[0] > 0) {
      client.options.guiScale().set(originalScale);
      NativeClientProbe.resize(client, originalWidth[0], originalHeight[0]);
      NativeClientProbe.reflow(client);
    }
  }
}
