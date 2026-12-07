package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.owner.EditorActor;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.CompletionStage;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

/** Real independent starter mod, actual world/chat entry and original controls; no source roots. */
final class PlatformAuthorStarterChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "AUTHOR_STARTER", PlatformAuthorStarterChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final PlatformFormProbe.Driver driver;
  private final JsonObject result = new JsonObject();
  private final JsonArray checks = new JsonArray();
  private final Path file = Path.of("config/reform_example/preferences.json");
  private Screen parent, form;
  private int stage, distance;
  private long frame;
  private String baseline, saved;
  private final boolean screenOnly;

  private PlatformAuthorStarterChecks(PlatformFormProbe.Driver driver) throws Exception {
    this.driver = driver;
    var input =
        JsonParser.parseString(Files.readString(Path.of("platform-input.json"))).getAsJsonObject();
    var mode = input.getAsJsonObject("authorStarterInput").get("mode").getAsString();
    screenOnly = mode.equals("screen");
    if (mode.equals("settings"))
      throw new AssertionError("This joint journey selects both or screen mode");
    result.addProperty("path", mode);
    var type = Class.forName("example.reform.ExampleCommands");
    var path = NativeRuntimeArtifacts.starter();
    if (!Files.isRegularFile(path) || Files.size(path) > 8 * 1024 * 1024)
      throw new AssertionError("Starter must be an actual bounded packaged mod");
    var witness = "example/reform/ExampleCommands.class";
    try (var archive = new ZipFile(path.toFile());
        var resource = type.getClassLoader().getResourceAsStream(witness)) {
      if (screenOnly)
        check(
            "screen-only artifact contains no settings schema or registration class",
            archive.getEntry("example/reform/ExampleSchema.class") == null
                && archive.getEntry("example/reform/SettingsClient.class") == null);
      byte[] compiled = archive.getInputStream(archive.getEntry(witness)).readAllBytes();
      boolean matches =
          resource != null && java.util.Arrays.equals(compiled, resource.readAllBytes());
      check("actual starter class resource matches its loaded archive", matches);
      var origin = new JsonObject();
      origin.addProperty("path", path.toString());
      origin.addProperty("bytes", Files.size(path));
      origin.addProperty("sha256", hash(Files.readAllBytes(path)));
      origin.addProperty("classSha256", hash(compiled));
      origin.addProperty("resourceMatchesArchive", matches);
      result.add("loadedStarter", origin);
    }
  }

  private static String hash(byte[] bytes) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
  }

  private void check(String name, boolean value) {
    if (!value) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private Screen screen() {
    return NativeScreens.current(client);
  }

  private Checkbox toggle(Screen host, String label) {
    return widgets(host).stream()
        .filter(Checkbox.class::isInstance)
        .map(Checkbox.class::cast)
        .filter(w -> w.getMessage().getString().equals(label))
        .findFirst()
        .orElseThrow();
  }

  private void key(Screen host, String name) {
    NativeClientProbe.key(host, "key.keyboard." + name, true);
    NativeClientProbe.key(host, "key.keyboard." + name, false);
  }

  private boolean title(String text) {
    return screen() != null && screen().getTitle().getString().equals(text);
  }

  private boolean editorReady() {
    return screen() instanceof SettingsScreen<?> host
        && host.editorView().availability() == EditorActor.Availability.READY
        && button(host, "Done").active
        && widgets(host).stream()
            .anyMatch(w -> w instanceof EditBox && w.getMessage().getString().equals("Distance"));
  }

  private JsonObject values() throws Exception {
    return JsonParser.parseString(Files.readString(file))
        .getAsJsonObject()
        .getAsJsonObject("values");
  }

  private int draftDistance() {
    var encoded =
        ((SettingsScreen<?>) form)
            .editorView()
            .snapshot()
            .orElseThrow()
            .inspect()
            .candidate()
            .orElseThrow()
            .authoredJson();
    return JsonParser.parseString(encoded).getAsJsonObject().get("distance").getAsInt();
  }

  public boolean tick() throws Exception {
    if (stage > 0 && PlatformFrameObservations.sequence() - frame < 4) return false;
    if (screen() instanceof SettingsScreen<?> host && !button(host, "Done").active) return false;
    switch (stage) {
      case 0 -> {
        if (screenOnly) {
          check(
              "screen-only entry creates no settings source directory",
              !Files.exists(file.getParent()));
          baseline = "";
        } else {
          if (!Files.isRegularFile(file)) return false;
          baseline = Files.readString(file);
          result.add("before", values().deepCopy());
          result.addProperty("beforeText", baseline);
          result.addProperty(
              "beforeSha256", hash(baseline.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
          distance = values().get("distance").getAsInt() == 77 ? 78 : 77;
        }
        NativeWorldProbe.start();
        next(1);
      }
      case 1 -> {
        if (client.player == null || client.level == null || screen() != null) return false;
        NativeWorldProbe.typed("/examplescreen");
        next(2);
      }
      case 2 -> {
        if (!title("Example screen")) return false;
        result.addProperty("actualCommands", true);
        parent = screen();
        check(
            "managed parent has one native Back action",
            widgets(parent).stream().filter(w -> w.getMessage().getString().equals("Back")).count()
                == 1);
        check(
            "actual chat command opens standalone host after chat closure",
            !toggle(parent, "Enable preview").selected());
        click(parent, toggle(parent, "Enable preview"));
        next(3);
      }
      case 3 -> {
        check(
            "native toggle updates the retained standalone subject",
            toggle(parent, "Enable preview").selected());
        click(parent, button(parent, "Open details"));
        next(4);
      }
      case 4 -> {
        if (!title("Open details")) return false;
        check("declared actual child is a different native screen", screen() != parent);
        check(
            "managed child has one native Back action",
            widgets(screen()).stream()
                    .filter(w -> w.getMessage().getString().equals("Back"))
                    .count()
                == 1);
        click(screen(), button(screen(), "Back"));
        next(5);
      }
      case 5 -> {
        check(
            "actual child Back returns the same parent with its subject",
            screen() == parent && toggle(parent, "Enable preview").selected());
        result.addProperty("sameParent", true);
        driver.capture(
            "author-starter-screen.png",
            () -> {
              key(parent, "escape");
              next(6);
            });
        next(99);
      }
      case 6 -> {
        if (screen() != null) return false;
        NativeWorldProbe.typed("/examplescreen");
        next(7);
      }
      case 7 -> {
        if (!title("Example screen")) return false;
        check(
            "new command creates fresh screen state without a file write",
            screen() != parent
                && !toggle(screen(), "Enable preview").selected()
                && (screenOnly
                    ? !Files.exists(file.getParent())
                    : Files.readString(file).equals(baseline)));
        result.addProperty("freshScreen", true);
        key(screen(), "escape");
        next(8);
      }
      case 8 -> {
        if (screen() != null) return false;
        NativeWorldProbe.typed(screenOnly ? "/examplesubject" : "/examplesettings");
        next(screenOnly ? 24 : 9);
      }
      case 9 -> {
        if (!editorReady()) return false;
        form = screen();
        check(
            "actual GUI command opens the original declared settings document",
            ((SettingsScreen<?>) form).document().toString().equals("reform_example:preferences"));
        replace(form, input(form, "Distance"), "0");
        next(10);
      }
      case 10 -> {
        var save = button(form, "Save and apply");
        if (save.active) click(form, save);
        next(11);
      }
      case 11 -> {
        check(
            "invalid native raw input remains while Save leaves source unchanged",
            input(form, "Distance").getValue().equals("0")
                && (screenOnly
                    ? !Files.exists(file.getParent())
                    : Files.readString(file).equals(baseline)));
        result.addProperty("invalidRetained", true);
        replace(form, input(form, "Distance"), Integer.toString(distance));
        replace(form, input(form, "Label"), "Reviewed-" + distance);
        next(12);
      }
      case 12 -> {
        click(
            form,
            ((SettingsScreen<?>) form).fieldControl(FieldPath.ROOT.field("enabled")).orElseThrow());
        next(13);
      }
      case 13 -> {
        if (widgets(form).stream()
            .anyMatch(w -> w instanceof EditBox && w.getMessage().getString().equals("Label")))
          return false;
        check(
            "condition hides only its original label field",
            input(form, "Distance").getValue().equals(Integer.toString(distance)));
        click(
            form,
            ((SettingsScreen<?>) form).fieldControl(FieldPath.ROOT.field("enabled")).orElseThrow());
        next(14);
      }
      case 14 -> {
        if (widgets(form).stream()
            .noneMatch(w -> w instanceof EditBox && w.getMessage().getString().equals("Label")))
          return false;
        check(
            "conditional remount retains edited caption and same editor",
            screen() == form && input(form, "Label").getValue().equals("Reviewed-" + distance));
        result.addProperty("conditionalRetained", true);
        click(form, button(form, "Save and apply"));
        next(15);
      }
      case 15 -> {
        if (values().get("distance").getAsInt() != distance
            || !values().get("label").getAsString().equals("Reviewed-" + distance)) return false;
        if (((SettingsScreen<?>) form).editorView().dirty()) return false;
        saved = Files.readString(file);
        result.add("after", values().deepCopy());
        result.addProperty("afterText", saved);
        result.addProperty(
            "afterSha256", hash(saved.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        result.addProperty("saved", true);
        check(
            "real save preserves the original complete three-field source",
            values().get("enabled").getAsBoolean());
        driver.capture(
            "author-starter-settings.png",
            () -> {
              form.onClose();
              next(16);
            });
        next(99);
      }
      case 16 -> {
        if (screen() != null) return false;
        NativeWorldProbe.typed("/examplevalue");
        next(17);
      }
      case 17 -> {
        if (!title("Active preferences")) return false;
        check(
            "explicit feature entry consumes actual published value",
            screen().getNarrationMessage().getString().contains("Active distance: " + distance));
        result.addProperty("activeConsumed", true);
        key(screen(), "escape");
        next(18);
      }
      case 18 -> {
        if (screen() != null) return false;
        NativeWorldProbe.typed("/examplechoices");
        next(19);
      }
      case 19 -> {
        if (!(screen() instanceof SettingsScreen<?> host)
            || host.editorView().availability() != EditorActor.Availability.READY
            || !button(host, "Done").active) return false;
        form = screen();
        check(
            "choice presentation retains the actual source and complete accepted domain",
            ((SettingsScreen<?>) form).document().toString().equals("reform_example:preferences")
                && draftDistance() == distance
                && Files.readString(file).equals(saved));
        var choice =
            ((SettingsScreen<?>) form).fieldControl(FieldPath.ROOT.field("distance")).orElseThrow();
        check("offered choice is in the real native focus path", focus(form, choice));
        key(form, "space");
        next(20);
      }
      case 20 -> {
        if (!java.util.Set.of(64, 128).contains(draftDistance())) return false;
        check(
            "offered choice edits the original draft without saving",
            Files.readString(file).equals(saved));
        click(actionHost(form), ownerAction(form, "Undo"));
        next(21);
      }
      case 21 -> {
        returnToSettings(form);
        if (draftDistance() != distance) return false;
        check(
            "original Undo restores non-offered value without changing the file",
            Files.readString(file).equals(saved));
        result.addProperty("choiceOwner", true);
        form.onClose();
        next(22);
      }
      case 22 -> {
        if (screen() != null) return false;
        NativeWorldProbe.typed("/examplesubject");
        next(24);
      }
      case 24 -> {
        if (!title("Subject options")) return false;
        check(
            "builder catalogue and custom slot share the actual displayed subject",
            input(screen(), "Caption").getValue().equals("Example")
                && screen().getNarrationMessage().getString().contains("Accepted amount: 0.371")
                && screen().getNarrationMessage().getString().contains("Displayed amount"));
        check(
            "subject catalogue creates no competing settings write",
            screenOnly ? !Files.exists(file.getParent()) : Files.readString(file).equals(saved));
        driver.capture(
            "author-starter-subject.png",
            () -> {
              key(screen(), "escape");
              next(25);
            });
        next(99);
      }
      case 25 -> {
        if (screen() != null) return false;
        NativeWorldProbe.leave();
        next(23);
      }
      case 23 -> {
        if (client.player != null
            || client.level != null
            || client.getSingleplayerServer() != null
            || !(screen() instanceof TitleScreen)) return false;
        if (screenOnly) {
          check(
              "screen-only path leaves no settings source after real controls and world retirement",
              !Files.exists(file.getParent()));
          result.addProperty("noSourceCreated", true);
        }
        result.addProperty("worldClosed", true);
        result.addProperty("status", "PASS");
        result.addProperty("stage", stage);
        result.add("checks", checks);
        return true;
      }
      case 99 -> {} // Existing frame-qualified capture driver owns the next transition.
      default -> throw new AssertionError("Unknown starter stage " + stage);
    }
    return false;
  }

  public int tickBudget() {
    return 2400;
  }

  public String diagnostic() {
    return "author starter stage=" + stage;
  }

  public JsonObject report() {
    return result;
  }
}
