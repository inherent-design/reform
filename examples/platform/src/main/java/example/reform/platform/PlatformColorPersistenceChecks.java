package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.operation.OperationHandle;
import design.inherent.reform.owner.CommitReceipt;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Native authored proposals, explicit original-owner persistence, and a fresh-JVM load. */
final class PlatformColorPersistenceChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration, boolean reopened) {
    return PlatformFormProbe.run(
        registration, "COLOR_PERSISTENCE", d -> new PlatformColorPersistenceChecks(d, reopened));
  }

  private static final PlatformColorExample.Palette AUTHORED =
      new PlatformColorExample.Palette(
          new PlatformColorExample.Color(.15, .2, .3, .5, "retain this metadata"),
          0xabcdef,
          "0x44112233");
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final boolean reopened;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformColorExample.Palette> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private OperationHandle<?> defaults;
  private OperationHandle<
          design.inherent.reform.owner.EditorActor.Commit<PlatformColorExample.Palette>>
      save;
  private EditBox input;
  private byte[] source;
  private BasicFileAttributes sourceAttributes;
  private PlatformColorExample.Palette beforeStage;
  private long version, frame;
  private int stage, field;
  private final String[] fields = {"color", "packed", "hex"};
  private final String[] labels = {"Red", "Hex RGB", "Hex RGB + alpha"};
  private final String[] proposals = {"0.15", "#ABCDEF", "#11223344"};

  private PlatformColorPersistenceChecks(PlatformFormProbe.Driver driver, boolean reopened) {
    this.driver = driver;
    this.reopened = reopened;
  }

  private Screen current() {
    return NativeScreens.current(client);
  }

  private Path path() {
    return client.gameDirectory.toPath().resolve("config/reform_platform_example/colors.json");
  }

  private PlatformColorExample.Palette value() {
    return editor.view().snapshot().orElseThrow().inspect().candidate().orElseThrow().value();
  }

  private void check(String name, boolean passed) {
    if (!passed) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int n) {
    stage = n;
    frame = PlatformFrameObservations.sequence();
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private String sha(byte[] bytes) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
  }

  private void unchanged() throws Exception {
    check(
        "Stage never persists color proposals", Arrays.equals(source, Files.readAllBytes(path())));
    var a = Files.readAttributes(path(), BasicFileAttributes.class);
    check(
        "Stage retains source identity and mtime",
        sourceAttributes.lastModifiedTime().equals(a.lastModifiedTime())
            && sourceAttributes.fileKey().equals(a.fileKey()));
  }

  private EditBox input(String label) {
    return widgets(current()).stream()
        .filter(EditBox.class::isInstance)
        .map(EditBox.class::cast)
        .filter(w -> w.getMessage().getString().equals(label))
        .findFirst()
        .orElseThrow();
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Color persistence"),
                List.of(PlatformColorExample.form()));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(PlatformColorExample.DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        next(1);
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        editor = workflow.editor(PlatformColorExample.DEFINITION);
        if (editor.busy()) return false;
        source = Files.readAllBytes(path());
        sourceAttributes = Files.readAttributes(path(), BasicFileAttributes.class);
        check(
            "fresh owner loads the entire expected palette",
            value().equals(reopened ? AUTHORED : PlatformColorExample.DEFINITION.defaults())
                && !editor.dirty());
        facts.addProperty("reopened", reopened);
        facts.addProperty("loadedSourceSha256", sha(source));
        facts.addProperty("loadedRed", value().color().red());
        facts.addProperty("loadedPacked", value().packed());
        facts.addProperty("loadedHex", value().hex());
        facts.addProperty("context", editor.view().snapshot().orElseThrow().context().toString());
        facts.addProperty("loadedClean", true);
        if (reopened) {
          defaults = editor.actions().defaults(EntryPoint.GUI);
          next(10);
        } else {
          check(
              "native form reveals authored color field",
              editor.form().focusField(FieldPath.ROOT.field(fields[field])));
          next(2);
        }
      }
      case 2 -> {
        if (!painted()) return false;
        var entry = editor.form().fieldControl(FieldPath.ROOT.field(fields[field])).orElseThrow();
        check(
            "actual native color edit entry is mounted",
            widgets(workflow.screen()).contains(entry) && entry.active);
        beforeStage = value();
        version = editor.view().snapshot().orElseThrow().version();
        click(workflow.screen(), entry);
        next(3);
      }
      case 3 -> {
        if (!painted() || current() == workflow.screen()) return false;
        input = input(labels[field]);
        check("authored color input is on native focus path", focus(current(), input));
        next(4);
      }
      case 4 -> {
        if (!painted()) return false;
        replace(current(), input, proposals[field]);
        next(5);
      }
      case 5 -> {
        if (!painted()) return false;
        check(
            "native color proposal leaves original candidate and version unchanged",
            value().equals(beforeStage)
                && editor.view().snapshot().orElseThrow().version() == version);
        unchanged();
        var stageButton = button(current(), "Stage color");
        check(
            "valid authored color has a current Stage action",
            stageButton.active && focus(current(), stageButton));
        next(6);
      }
      case 6 -> {
        if (!painted()) return false;
        click(current(), button(current(), "Stage color"));
        next(7);
      }
      case 7 -> {
        if (current() != workflow.screen() || editor.busy()) return false;
        check(
            "native Stage edits same original owner once",
            workflow.editor(PlatformColorExample.DEFINITION) == editor
                && editor.view().snapshot().orElseThrow().version() == version + 1
                && editor
                    .view()
                    .snapshot()
                    .orElseThrow()
                    .context()
                    .toString()
                    .equals(facts.get("context").getAsString()));
        check(
            "staged authored value is exact",
            switch (field) {
              case 0 -> value().color().red() == .15;
              case 1 -> value().packed() == 0xabcdef;
              default -> value().hex().equals("0x44112233");
            });
        unchanged();
        if (++field < fields.length) {
          check(
              "native form reveals next authored color",
              editor.form().focusField(FieldPath.ROOT.field(fields[field])));
          next(2);
        } else next(11);
      }
      case 10 -> {
        if (!defaults.snapshot().terminal() || editor.busy()) return false;
        check(
            "original owner Defaults restores original entire palette",
            value().equals(PlatformColorExample.DEFINITION.defaults()));
        unchanged();
        next(11);
      }
      case 11 -> {
        if (!painted() || editor.busy()) return false;
        check("complete original owner admits explicit Save", editor.canSubmit());
        check(
            "unselected alpha and sibling metadata are retained",
            value().color().green() == .2
                && value().color().blue() == .3
                && value().color().alpha() == .5
                && value().color().note().equals("retain this metadata"));
        facts.addProperty("stagesBeforeSave", field);
        save = editor.actions().save(EntryPoint.GUI);
        next(12);
      }
      case 12 -> {
        if (!save.snapshot().terminal() || editor.busy() || !painted()) return false;
        var receipt = save.snapshot().result().orElseThrow().receipt().orElseThrow();
        var expected = reopened ? PlatformColorExample.DEFINITION.defaults() : AUTHORED;
        check(
            "explicit original owner Save confirms exact palette and clean draft",
            receipt.persistence() == CommitReceipt.Persistence.SAVED
                && value().equals(expected)
                && !editor.dirty());
        byte[] saved = Files.readAllBytes(path());
        check("only explicit Save changes source bytes", !Arrays.equals(source, saved));
        var json =
            JsonParser.parseString(new String(saved, StandardCharsets.UTF_8)).getAsJsonObject();
        var original =
            JsonParser.parseString(new String(source, StandardCharsets.UTF_8)).getAsJsonObject();
        check(
            "original schema envelope is preserved",
            json.keySet().equals(original.keySet())
                && json.get("schemaVersion").equals(original.get("schemaVersion")));
        var values = json.getAsJsonObject("values");
        var color = values.getAsJsonObject("color");
        check(
            "saved original JSON retains numeric channels integer packing alpha and exact hex spelling",
            color.get("r").getAsDouble() == expected.color().red()
                && color.get("g").getAsDouble() == .2
                && color.get("b").getAsDouble() == .3
                && color.get("a").getAsDouble() == .5
                && color.get("note").getAsString().equals(expected.color().note())
                && values.get("packed").getAsInt() == expected.packed()
                && values.get("hex").getAsString().equals(expected.hex()));
        facts.addProperty("savedSourceSha256", sha(saved));
        facts.addProperty("savedRevision", receipt.savedRevision().orElseThrow());
        check(
            "receipt identifies exact consumed saved bytes",
            receipt.savedRevision().orElseThrow().equals("sha256:" + sha(saved)));
        facts.addProperty("savedRed", expected.color().red());
        facts.addProperty("savedPacked", expected.packed());
        facts.addProperty("savedHex", expected.hex());
        facts.addProperty("persistence", receipt.persistence().toString());
        facts.addProperty("application", receipt.application().toString());
        facts.addProperty("sameEditor", workflow.editor(PlatformColorExample.DEFINITION) == editor);
        facts.addProperty("unselectedDataPreserved", true);
        facts.addProperty("sourceUntouchedUntilSave", true);
        facts.addProperty("savedClean", true);
        facts.addProperty("schemaPreserved", true);
        next(13);
      }
      case 13 -> {
        if (!painted()) return false;
        stage = 90;
        driver.capture(
            "colors-persistence.png",
            () -> {
              workflow.close();
              NativeScreens.open(client, parent);
              next(14);
            });
      }
      case 14 -> {
        check("original owner closes after persistence", !workflow.isOpen() && !editor.isOpen());
        facts.addProperty("closed", true);
        return true;
      }
      default -> {}
    }
    return false;
  }

  public JsonObject report() {
    var r = new JsonObject();
    r.addProperty("status", stage == 14 ? "PASS" : "INCOMPLETE");
    r.addProperty("stage", stage);
    r.add("checks", checks.deepCopy());
    r.add("facts", facts.deepCopy());
    return r;
  }

  public String diagnostic() {
    return "color persistence stage=" + stage + " field=" + field;
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
  }
}
