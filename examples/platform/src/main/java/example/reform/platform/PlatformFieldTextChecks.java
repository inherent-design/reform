package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.presentation.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Real flat fields keep one owner, editable values and searchable natural text. */
final class PlatformFieldTextChecks implements PlatformFormProbe.Scene {
  private static final int COUNT = 133;

  private static FieldPath path(int i) {
    return FieldPath.ROOT.field("feature." + i);
  }

  private static RecordType<Map<String, Boolean>> type() {
    var keys = new ArrayList<FieldKey<Boolean>>();
    var builder =
        RecordType.<Map<String, Boolean>>builder(
            values -> {
              var result = new LinkedHashMap<String, Boolean>();
              keys.forEach(key -> result.put(key.id(), values.get(key)));
              return Map.copyOf(result);
            });
    for (int i = 0; i < COUNT; i++) {
      var key = FieldKey.of("feature." + i, ValueTypes.defaultedField(ValueTypes.bool(), true));
      keys.add(key);
      builder.field(key, value -> value.getOrDefault(key.id(), true));
    }
    return builder.build();
  }

  private static final DocumentDefinition<Map<String, Boolean>> DEFINITION =
      new DocumentDefinition<>(
          DocumentId.parse("reform_platform_example:field_text"), 1, type(), Map::of);
  private static ClientFileSettings<Map<String, Boolean>> settings;

  static void register(ClientRegistration registration) {
    settings = ClientFileSettings.clientJson(registration, DEFINITION);
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "FIELD_TEXT", PlatformFieldTextChecks::new);
  }

  private static FormPresentation presentation() {
    var text = new ArrayList<FormPresentation.FieldText>();
    for (int i = 0; i < COUNT; i++)
      text.add(
          new FormPresentation.FieldText(
                  path(i),
                  "fixture.field.caption." + i,
                  "Feature " + i,
                  "fixture.field.purpose." + i,
                  "Purpose " + i)
              .withSupplementalHelp("Restart required"));
    return FormPresentation.EMPTY
        .withCatalog(
            new FormCatalog(
                List.of(
                    new FormCatalog.Section(
                        FieldPath.ROOT, "fixture.features", "Features", "Startup features"))))
        .withFieldText(text);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final int[] width = {0}, height = {0};
  private ClientEditingWorkflow workflow;
  private ClientEditor<?> editor;
  private Object owner;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private CompletableFuture<?> undo;
  private Path source;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private int stage, scale;
  private long frame;
  private boolean restored, complete;

  private PlatformFieldTextChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  public String diagnostic() {
    return "field-text stage="
        + stage
        + " current="
        + NativeScreens.current(client).getClass().getSimpleName();
  }

  private void check(String title, boolean success) {
    if (!success) throw new AssertionError(title);
    checks.add(title);
  }

  private void enter(ClientDestination target) {
    navigation = workflow.navigation().open(target).completion().toCompletableFuture();
  }

  private boolean revealed() {
    if (!navigation.isDone()) return false;
    check(
        "actual navigation reveals requested field-text destination",
        navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
    return true;
  }

  private void capture(String name, int next) {
    driver.capture(name, () -> stage = next);
    stage = -1;
  }

  private DraftNode.Defaulted node(int i) {
    return (DraftNode.Defaulted) editor.view().snapshot().orElseThrow().draft().at(path(i));
  }

  private boolean sourceUnchanged() throws Exception {
    var current = Files.readAttributes(source, BasicFileAttributes.class);
    return Arrays.equals(bytes, Files.readAllBytes(source))
        && attributes.lastModifiedTime().equals(current.lastModifiedTime())
        && Objects.equals(attributes.fileKey(), current.fileKey());
  }

  private String reading() {
    return String.join("\n", measuredText(workflow.screen()));
  }

  private boolean settled(int w, int h) {
    int[] a = {0}, b = {0};
    NativeClientProbe.size(client, a, b);
    return a[0] == w && b[0] == h && PlatformFrameObservations.sequence() - frame >= 8;
  }

  @Override
  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (settings.runtime().isEmpty()) return false;
        source =
            client.gameDirectory.toPath().resolve("config/reform_platform_example/field_text.json");
        if (!Files.isRegularFile(source)) return false;
        bytes = Files.readAllBytes(source);
        attributes = Files.readAttributes(source, BasicFileAttributes.class);
        NativeClientProbe.size(client, width, height);
        scale = client.options.guiScale().get();
        client.options.guiScale().set(1);
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Field text workspace"),
                List.of(
                    settings.form(
                        Component.literal("Startup features"),
                        new ClientFormOptions<>(presentation(), Map.of()))));
        NativeScreens.open(client, workflow.screen());
        NativeClientProbe.resize(client, 960, 900);
        NativeClientProbe.reflow(client);
        enter(new ClientDestination.Document(DEFINITION.id()));
        stage = 1;
      }
      case 1 -> {
        if (!revealed()) return false;
        editor = workflow.editor(DEFINITION.id());
        if (editor.busy() || editor.form().fieldControl(path(0)).isEmpty()) return false;
        owner = editor.form().editingActions();
        var expected =
            java.util.stream.IntStream.range(0, COUNT)
                .mapToObj(PlatformFieldTextChecks::path)
                .toList();
        check(
            "all133 original dotted field paths retain authored order and one owner",
            editor.form().fieldOrder().equals(expected));
        check(
            "one root section and133 separate field captions are admitted",
            editor.form().fieldPresentation().catalog().sections().size() == 1
                && editor.form().fieldPresentation().fieldText().size() == COUNT);
        check(
            "actual first field and help use the declaration",
            reading().contains("Feature 0")
                && reading().contains("Purpose 0")
                && reading().contains("Restart required"));
        var search = input(workflow.screen(), "Search settings");
        replace(workflow.screen(), search, "Purpose 132");
        stage = 2;
      }
      case 2 -> {
        var found =
            widgets(workflow.screen()).stream()
                .filter(w -> w.getMessage().getString().equals("Feature 132"))
                .findFirst();
        if (found.isEmpty()) return false;
        check(
            "help query finds actual last field without its raw ID or caption in query",
            found.orElseThrow().active);
        check(
            "native search result participates in current focus",
            focus(workflow.screen(), found.orElseThrow()));
        click(workflow.screen(), found.orElseThrow());
        stage = 3;
      }
      case 3 -> {
        if (editor.busy() || editor.form().fieldControl(path(132)).isEmpty()) return false;
        check(
            "native filtered destination retains natural caption and separate purpose",
            reading().contains("Feature 132")
                && reading().contains("Purpose 132")
                && reading().contains("Restart required"));
        check(
            "same owner and source survive help search",
            editor.form().editingActions() == owner && sourceUnchanged());
        capture("field-text-search.png", 4);
      }
      case 4 -> {
        check(
            "actual defaulted boolean can receive native keyboard focus",
            editor.form().focusField(path(132)));
        check(
            "native gesture selects explicit true",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.space", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.space", false);
        stage = 5;
      }
      case 5 -> {
        if (editor.busy() || !node(132).overridden()) return false;
        check(
            "first gesture retains canonical true",
            ((DraftNode.Scalar) node(132).value()).raw().equals("true"));
        check(
            "replacement current boolean control retains focus",
            editor.form().focusField(path(132)));
        check(
            "native gesture selects explicit false",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.space", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.space", false);
        stage = 6;
      }
      case 6 -> {
        if (editor.busy() || !((DraftNode.Scalar) node(132).value()).raw().equals("false"))
          return false;
        check(
            "natural captions do not stage siblings or write the source",
            sourceUnchanged()
                && java.util.stream.IntStream.range(0, COUNT - 1)
                    .allMatch(i -> !node(i).overridden()));
        enter(new ClientDestination.Inspection(DEFINITION.id()));
        stage = 7;
      }
      case 7 -> {
        if (!revealed() || workflow.inspection().flatMap(ClientInspection::reviewedInput).isEmpty())
          return false;
        var inspection = workflow.inspection().orElseThrow();
        var captured = inspection.reviewedInput().orElseThrow();
        check(
            "actual inspection capture retains all133 original field identities",
            java.util.stream.IntStream.range(0, COUNT)
                .allMatch(
                    i -> captured.entries().stream().anyMatch(e -> e.path().equals(path(i)))));
        var selected = inspection.selectedField().orElseThrow();
        var text = presentation().fieldText(selected).orElseThrow();
        check(
            "actual inspection reads the same caption and help",
            reading().contains(text.label())
                && reading().contains(text.help())
                && reading().contains(text.supplementalHelp()));
        check(
            "inspection borrows the original owner and preserves source",
            workflow.editor(DEFINITION.id()) == editor && sourceUnchanged());
        capture("field-text-review.png", 8);
      }
      case 8 -> {
        NativeClientProbe.resize(client, 320, 240);
        NativeClientProbe.reflow(client);
        frame = PlatformFrameObservations.sequence();
        stage = 9;
      }
      case 9 -> {
        if (!settled(320, 240)) return false;
        check(
            "compact reflow retains the exact capture and dirty original field",
            workflow.inspection().flatMap(ClientInspection::reviewedInput).isPresent()
                && editor.form().editingActions() == owner
                && ((DraftNode.Scalar) node(132).value()).raw().equals("false"));
        capture("field-text-compact.png", 10);
      }
      case 10 -> {
        NativeClientProbe.resize(client, 960, 900);
        NativeClientProbe.reflow(client);
        frame = PlatformFrameObservations.sequence();
        stage = 11;
      }
      case 11 -> {
        if (!settled(960, 900)) return false;
        check(
            "returned field text still uses owner declarations",
            reading().contains("Feature ") && reading().contains("Purpose ") && sourceUnchanged());
        enter(new ClientDestination.Document(DEFINITION.id()));
        stage = 12;
      }
      case 12 -> {
        if (!revealed() || editor.busy()) return false;
        undo =
            editor.form().editingActions().undo(EntryPoint.GUI).completion().toCompletableFuture();
        stage = 13;
      }
      case 13 -> {
        if (!undo.isDone() || editor.busy()) return false;
        undo.join();
        undo =
            editor.form().editingActions().undo(EntryPoint.GUI).completion().toCompletableFuture();
        stage = 14;
      }
      case 14 -> {
        if (!undo.isDone() || editor.busy()) return false;
        undo.join();
        check(
            "original public history restores omitted defaults without a write",
            !editor.view().dirty()
                && java.util.stream.IntStream.range(0, COUNT).allMatch(i -> !node(i).overridden())
                && sourceUnchanged());
        workflow.close();
        check("actual framework closes its owned UI", !workflow.isOpen());
        check("actual closure preserves original source bytes and identity", sourceUnchanged());
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  @Override
  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("status", "PASS");
    out.add("checks", checks.deepCopy());
    out.addProperty("fieldCount", COUNT);
    out.addProperty("complete", complete);
    for (var key :
        List.of(
            "captionHelp",
            "helpSearch",
            "nativeEdit",
            "inspection",
            "reflow",
            "sourceUnchanged",
            "retired")) out.addProperty(key, complete);
    out.addProperty("nativeStage", stage);
    return out;
  }

  @Override
  public void close() {
    if (workflow != null) workflow.close();
    if (!restored && width[0] > 0) {
      client.options.guiScale().set(scale);
      NativeClientProbe.resize(client, width[0], height[0]);
      NativeClientProbe.reflow(client);
      restored = true;
    }
    NativeScreens.open(client, parent);
  }
}
