package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Direct recursive and mapped fields over the original file owner and native scalar controls. */
final class PlatformRecursiveMappedChecks implements PlatformFormProbe.Scene {
  record Node(String name, List<Node> children) {
    Node {
      children = List.copyOf(children);
    }
  }

  record Measure(double value) {}

  record Document(Node tree, List<Map<UUID, Optional<Measure>>> table, int other) {}

  /** The fixture explicitly supplies recursion, bounds, codec and snapshots; no type reflection. */
  private static final class NodeType implements ValueType<Node> {
    private final ValueType<String> name = ValueTypes.text(32);
    private final ValueType<List<Node>> children;
    private final Codec<Node> codec =
        Codec.recursive(
            "native_fixture_tree",
            self ->
                RecordCodecBuilder.create(
                    instance ->
                        instance
                            .group(
                                name.codec().fieldOf("name").forGetter(Node::name),
                                self.listOf(0, 4).fieldOf("children").forGetter(Node::children))
                            .apply(instance, Node::new)));
    private final ValueShape shape;

    NodeType() {
      children = ValueTypes.list(this, 4);
      shape =
          new ValueShape.ObjectValue(
              List.of(FieldKey.of("name", name), FieldKey.of("children", children)));
    }

    public Codec<Node> codec() {
      return codec;
    }

    public ValueShape shape() {
      return shape;
    }

    public SnapshotPolicy<Node> snapshotPolicy() {
      return (value, context) ->
          new Node(name.freeze(value.name(), context), children.freeze(value.children(), context));
    }
  }

  private static final UUID FIRST = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
  private static final UUID SECOND = UUID.fromString("123e4567-e89b-12d3-a456-426614174001");
  private static final ValueType<Measure> MEASURE =
      ValueType.of(
          ValueTypes.decimal(0, 100).codec().xmap(Measure::new, Measure::value),
          ValueTypes.decimal(0, 100).shape(),
          SnapshotPolicy.immutable());
  private static final Document INITIAL =
      new Document(
          new Node("root", List.of(new Node("one", List.of()), new Node("two", List.of()))),
          List.of(
              Map.of(FIRST, Optional.of(new Measure(1.25)), SECOND, Optional.of(new Measure(2.5)))),
          7);
  private static final DocumentDefinition<Document> DEFINITION = definition();
  private static ClientFileSettings<Document> settings;

  private static DocumentDefinition<Document> definition() {
    var tree = FieldKey.of("tree", new NodeType());
    var table =
        FieldKey.of(
            "table",
            ValueTypes.list(
                ValueTypes.objectMap(
                    ValueTypes.uuid(),
                    ValueTypes.optional(MEASURE, ValueShape.OptionalEncoding.NULL_OR_VALUE),
                    4),
                4));
    var other = FieldKey.of("other", ValueTypes.integer(0, 10));
    var type =
        RecordType.<Document>builder(v -> new Document(v.get(tree), v.get(table), v.get(other)))
            .field(tree, Document::tree)
            .field(table, Document::table)
            .field(other, Document::other)
            .build();
    return new DocumentDefinition<>(
        DocumentId.parse("reform_platform_example:recursive_mapped"), 1, type, () -> INITIAL);
  }

  static void register(ClientRegistration registration) {
    settings = ClientFileSettings.clientJson(registration, DEFINITION);
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "RECURSIVE_MAPPED", PlatformRecursiveMappedChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private final int[] width = new int[1], height = new int[1];
  private ClientEditingWorkflow workflow;
  private ClientEditor<Document> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private OwnerContext observationOwner;
  private UiScope scope;
  private ClientTextInput input;
  private EditBox retained;
  private design.inherent.reform.operation.OperationHandle<?> history;
  private FieldPath treePath, mappedPath, mappingPath;
  private List<UUID> treeRows, mapRows;
  private ClientTextInput.State before;
  private byte[] source;
  private String mappedBaseline;
  private int stage;
  private int undoBufferWaitTicks;
  private long frame, version;

  private PlatformRecursiveMappedChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean accepted) {
    if (!accepted) throw new AssertionError(name);
    checks.add(name);
  }

  private byte[] source() throws Exception {
    var path =
        client
            .gameDirectory
            .toPath()
            .resolve("config/reform_platform_example/recursive_mapped.json");
    return Files.exists(path) ? Files.readAllBytes(path) : null;
  }

  private DraftNode at(FieldPath path) {
    return editor.view().snapshot().orElseThrow().draft().at(path);
  }

  private Document candidate() {
    return editor.view().snapshot().orElseThrow().inspect().candidate().orElseThrow().value();
  }

  private ClientTextInput.State state() {
    scope.refreshObservation(input.state());
    return input.state().snapshot().value();
  }

  private void bind(FieldPath path) {
    if (input != null) input.close();
    check("native field can be focused: " + path, editor.form().focusField(path));
    retained = (EditBox) editor.form().fieldControl(path).orElseThrow();
    input = ClientTextInput.bind(scope, editor, path);
  }

  private UiActionResult replace(String text, int caret, int anchor) {
    var current = state();
    return input
        .replacements()
        .invoke(
            new ClientTextInput.Replacement(
                current.stamp(), 0, current.raw().length(), text, caret, anchor));
  }

  private boolean settled() {
    return !editor.busy() && PlatformFrameObservations.sequence() - frame >= 4;
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        NativeClientProbe.size(client, width, height);
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Recursive and mapped fields"),
                List.of(settings.form(Component.literal("Recursive and mapped document"))));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        next(1);
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        editor = workflow.editor(DEFINITION);
        if (editor.busy() || editor.view().snapshot().isEmpty()) return false;
        check(
            "original file owner loads exact recursive and mapped values",
            candidate().equals(INITIAL));
        source = source();
        var children = FieldPath.ROOT.field("tree").field("children");
        var rows = ((DraftNode.Sequence) at(children)).rows();
        treeRows = rows.stream().map(DraftNode.Row::id).toList();
        treePath = children.row(rows.getFirst().id()).field("name");
        var outer = ((DraftNode.Sequence) at(FieldPath.ROOT.field("table"))).rows().getFirst();
        mappingPath = FieldPath.ROOT.field("table").row(outer.id());
        var mapping = ((DraftNode.Mapping) at(mappingPath)).rows();
        mapRows = mapping.stream().map(DraftNode.Row::id).toList();
        var first =
            mapping.stream()
                .filter(
                    row ->
                        ((DraftNode.Scalar)
                                ((DraftNode.ObjectValue) row.value()).fields().get("key"))
                            .raw()
                            .equals(FIRST.toString()))
                .findFirst()
                .orElseThrow();
        mappedPath =
            mappingPath.row(first.id()).append(FieldPath.Part.VALUE).append(FieldPath.Part.VALUE);
        observationOwner =
            new OwnerContext(
                client::execute,
                NativeClientProbe.ioPool(),
                () -> {
                  if (!client.isSameThread())
                    throw new IllegalStateException("Native thread required");
                },
                OwnerContext.Limits.STANDARD);
        scope = UiScope.borrow(observationOwner, UiLimits.STANDARD);
        bind(treePath);
        next(2);
      }
      case 2 -> {
        if (!settled()) return false;
        check("recursive native leaf starts with original value", state().raw().equals("one"));
        PlatformWidgets.replace(workflow.screen(), retained, "changed");
        next(3);
      }
      case 3 -> {
        if (!settled()) return false;
        check(
            "native recursive input preserves complete sibling data",
            candidate().tree().children().getFirst().name().equals("changed")
                && candidate().tree().children().get(1).name().equals("two")
                && candidate().table().equals(INITIAL.table())
                && candidate().other() == 7);
        check(
            "recursive edits preserve original row identities",
            treeRows.equals(
                ((DraftNode.Sequence) at(FieldPath.ROOT.field("tree").field("children")))
                    .rows().stream().map(DraftNode.Row::id).toList()));
        history = editor.actions().undo(EntryPoint.GUI);
        next(4);
      }
      case 4 -> {
        if (!history.snapshot().terminal() || !settled()) return false;
        check(
            "one original Undo restores native recursive typing",
            candidate().equals(INITIAL) && !editor.dirty() && state().raw().equals("one"));
        history = editor.actions().redo(EntryPoint.GUI);
        next(5);
      }
      case 5 -> {
        if (!history.snapshot().terminal() || !settled()) return false;
        check(
            "original Redo restores recursive leaf",
            candidate().tree().children().getFirst().name().equals("changed"));
        bind(mappedPath);
        next(6);
      }
      case 6 -> {
        if (!settled()) return false;
        before = state();
        mappedBaseline = before.raw();
        check(
            "mapped non-Number value uses its actual native scalar input",
            candidate().table().getFirst().get(FIRST).orElseThrow().equals(new Measure(1.25))
                && before.editable());
        check(
            "invalid mapped text enters original input command",
            !(replace("-", 1, 1) instanceof UiActionResult.Refused));
        next(7);
      }
      case 7 -> {
        if (!settled()) return false;
        check(
            "mapped invalid raw is retained and whole candidate refused",
            state().raw().equals("-")
                && editor.view().snapshot().orElseThrow().inspect().candidate().isEmpty());
        check(
            "stale mapped input stamp refuses",
            input
                    .replacements()
                    .invoke(
                        new ClientTextInput.Replacement(
                            before.stamp(), 0, before.raw().length(), "4", 1, 1))
                instanceof UiActionResult.Refused);
        check(
            "valid mapped text enters original input command",
            !(replace("2.750", 2, 1) instanceof UiActionResult.Refused));
        next(8);
      }
      case 8 -> {
        if (!settled()) return false;
        check(
            "actual mapped codec returns Measure and preserves siblings",
            candidate().table().getFirst().get(FIRST).equals(Optional.of(new Measure(2.75)))
                && candidate().table().getFirst().get(SECOND).equals(Optional.of(new Measure(2.5)))
                && candidate().tree().children().getFirst().name().equals("changed")
                && candidate().other() == 7);
        check(
            "mapped edits preserve stable UUID rows",
            mapRows.equals(
                ((DraftNode.Mapping) at(mappingPath))
                    .rows().stream().map(DraftNode.Row::id).toList()));
        check(
            "mapped native raw and directed selection remain exact",
            state().raw().equals("2.750") && state().caret() == 2 && state().anchor() == 1);
        check("recursive and mapped edits never save source", Arrays.equals(source, source()));
        version = editor.view().snapshot().orElseThrow().version();
        facts.addProperty("treePath", treePath.toString());
        facts.addProperty("mappedPath", mappedPath.toString());
        facts.addProperty(
            "typedMeasure", candidate().table().getFirst().get(FIRST).orElseThrow().value());
        next(90);
        driver.capture("recursive-mapped-wide.png", () -> next(9));
      }
      case 9 -> {
        NativeClientProbe.resize(client, 480, 360);
        NativeClientProbe.reflow(client);
        next(10);
      }
      case 10 -> {
        if (!settled()) return false;
        facts.addProperty(
            "sameNativeWidgetAfterReflow",
            editor.form().fieldControl(mappedPath).orElseThrow() == retained);
        check(
            "mapped reflow retains actual native widget and owner version",
            editor.form().fieldControl(mappedPath).orElseThrow() == retained
                && editor.view().snapshot().orElseThrow().version() == version);
        check(
            "mapped reflow retains exact raw caret and selection",
            state().raw().equals("2.750") && state().caret() == 2 && state().anchor() == 1);
        next(90);
        driver.capture("recursive-mapped-reflow.png", () -> next(11));
      }
      case 11 -> {
        NativeClientProbe.resize(client, width[0], height[0]);
        NativeClientProbe.reflow(client);
        facts.addProperty("mappedUndoBaselineRaw", mappedBaseline);
        facts.addProperty("mappedUndoBeforeRaw", state().raw());
        facts.addProperty("mappedUndoBeforeDraftRaw", ((DraftNode.Scalar) at(mappedPath)).raw());
        facts.addProperty(
            "mappedUndoBeforeVersion", editor.view().snapshot().orElseThrow().version());
        history = editor.actions().undo(EntryPoint.GUI);
        next(12);
      }
      case 12 -> {
        if (!history.snapshot().terminal() || !settled()) return false;
        var afterUndo = state();
        var snapshot = editor.view().snapshot().orElseThrow();
        var inspected = snapshot.inspect();
        facts.addProperty("mappedUndoOperationState", history.snapshot().state().toString());
        facts.addProperty("mappedUndoOperationReport", history.snapshot().report().toString());
        facts.addProperty("mappedUndoAfterRaw", afterUndo.raw());
        facts.addProperty("mappedUndoAfterDraftRaw", ((DraftNode.Scalar) at(mappedPath)).raw());
        facts.addProperty("mappedUndoAfterVersion", snapshot.version());
        facts.addProperty("mappedUndoHasCandidate", inspected.candidate().isPresent());
        facts.addProperty(
            "mappedUndoCandidate",
            inspected.candidate().map(value -> value.value().toString()).orElse("UNAVAILABLE"));
        // Owner-operation completion publishes the draft; the native form synchronizes on tick.
        // Wait for that separate acknowledgment, then keep the original semantic Undo assertion.
        // A wrong acknowledged draft still fails, and a missing acknowledgment hits the same
        // budget.
        if (!afterUndo.raw().equals(((DraftNode.Scalar) at(mappedPath)).raw())) {
          undoBufferWaitTicks++;
          facts.addProperty("mappedUndoBufferWaitTicks", undoBufferWaitTicks);
          return false;
        }
        facts.addProperty("mappedUndoBufferWaitTicks", undoBufferWaitTicks);
        check(
            "one original Undo restores mapped group without undoing recursive edit",
            afterUndo.raw().equals(mappedBaseline)
                && candidate().table().equals(INITIAL.table())
                && candidate().tree().children().getFirst().name().equals("changed"));
        history = editor.actions().redo(EntryPoint.GUI);
        next(13);
      }
      case 13 -> {
        if (!history.snapshot().terminal() || !settled()) return false;
        check(
            "original Redo restores mapped raw and typed value",
            state().raw().equals("2.750")
                && candidate()
                    .table()
                    .getFirst()
                    .get(FIRST)
                    .equals(Optional.of(new Measure(2.75))));
        check("history and reflow preserve source bytes", Arrays.equals(source, source()));
        var last = state();
        var disclosure = input.state().disclosure();
        var presentation = editor.form();
        editor.close();
        check("original editor close denies nested input disclosure", !disclosure.allowed());
        check(
            "original editor close refuses stale nested input",
            input
                    .replacements()
                    .invoke(
                        new ClientTextInput.Replacement(
                            last.stamp(), 0, last.raw().length(), "5", 1, 1))
                instanceof UiActionResult.Refused);
        check(
            "original editor close keeps sibling observation scope alive",
            scope.isOpen() && workflow.isOpen());
        scope.refreshObservation(input.state());
        check(
            "closed original editor withdraws current nested input and native control",
            input.state().snapshot() instanceof UiObservation.Unavailable<?>
                && presentation.fieldControl(mappedPath).isEmpty());
        input.close();
        scope.close();
        observationOwner.close();
        workflow.close();
        // Standard generated EditBox references are native objects, not revocable read leases.
        // Unlike the explicitly adapted multiline control, their disposal promises no zeroing.
        facts.addProperty("retainedNativeActiveAfterClose", retained.active);
        facts.addProperty("retainedNativeVisibleAfterClose", retained.visible);
        facts.addProperty("retainedNativeTextLengthAfterClose", retained.getValue().length());
        facts.addProperty("sourceUnchangedAfterClose", Arrays.equals(source, source()));
        check(
            "nested editor and workflow retire without saving",
            !editor.isOpen() && !workflow.isOpen() && Arrays.equals(source, source()));
        NativeScreens.open(client, parent);
        next(14);
      }
      case 14 -> {
        return true;
      }
      case 90 -> {
        return false;
      }
      default -> throw new AssertionError("Unknown recursive/mapped stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var value = new JsonObject();
    value.addProperty("status", stage == 14 ? "PASS" : "INCOMPLETE");
    value.addProperty("stage", stage);
    value.add("checks", checks.deepCopy());
    value.add("facts", facts.deepCopy());
    return value;
  }

  public String diagnostic() {
    return "recursive/mapped stage=" + stage + ", checks=" + checks;
  }

  public void close() {
    if (input != null) input.close();
    if (scope != null) scope.close();
    if (observationOwner != null) observationOwner.close();
    if (workflow != null) workflow.close();
    NativeClientProbe.resize(client, width[0], height[0]);
    NativeScreens.open(client, parent);
  }
}
