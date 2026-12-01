package design.inherent.reform.edit;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.serialization.JsonInput;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Public draft/history protocol combinations; no native widget or consumer-adoption claim. */
class RecursiveMappedDraftTest {
  private static final JsonLimits JSON = new JsonLimits(32768, 32, 4096, 2048, 128, 1024);
  private static final NodeType NODES = new NodeType();
  private static final String TREE =
      "{\"name\":\"root\",\"children\":[{\"name\":\"one\",\"children\":[]},"
          + "{\"name\":\"two\",\"children\":[]}]}";
  private static final String FIRST = "123e4567-e89b-12d3-a456-426614174000";
  private static final String SECOND = "123e4567-e89b-12d3-a456-426614174001";

  record Node(String name, List<Node> children) {
    Node {
      children = List.copyOf(children);
    }
  }

  /** Explicit recursion owns its codec, metadata and bounded snapshot; no reflective derivation. */
  private static final class NodeType implements ValueType<Node> {
    final ValueType<String> name = ValueTypes.text(32);
    final Codec<Node> codec;
    final ValueType<List<Node>> children;
    final ValueShape shape;

    NodeType() {
      codec =
          Codec.recursive(
              "fixture_tree",
              self ->
                  RecordCodecBuilder.create(
                      instance ->
                          instance
                              .group(
                                  name.codec().fieldOf("name").forGetter(Node::name),
                                  self.listOf(0, 4).fieldOf("children").forGetter(Node::children))
                              .apply(instance, Node::new)));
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
      return (node, context) ->
          new Node(name.freeze(node.name(), context), children.freeze(node.children(), context));
    }
  }

  record Measure(double value) {}

  private static final ValueType<Measure> MEASURE =
      ValueType.of(
          ValueTypes.decimal(0, 100).codec().xmap(Measure::new, Measure::value),
          ValueTypes.decimal(0, 100).shape(),
          SnapshotPolicy.immutable());
  private static final ValueType<Optional<Measure>> OPTIONAL =
      ValueTypes.optional(MEASURE, ValueShape.OptionalEncoding.NULL_OR_VALUE);
  private static final ValueType<List<Map<UUID, Optional<Measure>>>> TABLE =
      ValueTypes.list(ValueTypes.objectMap(ValueTypes.uuid(), OPTIONAL, 4), 4);

  private static <T> EditSession<T> session(ValueType<T> type, T defaults, String source)
      throws Exception {
    var definition =
        new DocumentDefinition<>(DocumentId.parse("fixture:compound"), 1, type, () -> defaults);
    return EditSession.fromSource(
        definition,
        UUID.randomUUID(),
        "original",
        JsonInput.read(source, JSON),
        JSON,
        DraftLimits.CONFIGURATION);
  }

  private static EditSession<List<Map<UUID, Optional<Measure>>>> table() throws Exception {
    return session(TABLE, List.of(), "[{\"" + FIRST + "\":1.250,\"" + SECOND + "\":2.500}]");
  }

  @Test
  void recursiveStructureRetainsExactTypesRowsSiblingDataAndHistory() throws Exception {
    try (var session = session(NODES, new Node("root", List.of()), TREE)) {
      var children = FieldPath.ROOT.field("children");
      var original = ((DraftNode.Sequence) session.snapshot().draft().at(children)).rows();
      var name = children.row(original.getFirst().id()).field("name");
      assertSame(NODES.name, DraftTypes.at(NODES, session.snapshot().draft(), name));
      var sibling = session.snapshot().draft().at(children.row(original.get(1).id()));
      session.setRaw(name, "changed");
      var value = session.snapshot().inspect().candidate().orElseThrow().value();
      assertEquals("changed", value.children().getFirst().name());
      assertEquals("two", value.children().get(1).name());
      assertEquals(sibling, session.snapshot().draft().at(children.row(original.get(1).id())));
      assertEquals(
          original.stream().map(DraftNode.Row::id).toList(),
          ((DraftNode.Sequence) session.snapshot().draft().at(children))
              .rows().stream().map(DraftNode.Row::id).toList());
      assertTrue(session.undo());
      assertEquals(
          "one",
          session
              .snapshot()
              .inspect()
              .candidate()
              .orElseThrow()
              .value()
              .children()
              .getFirst()
              .name());
      assertFalse(session.dirty());
      assertTrue(session.redo());
      assertEquals(
          "changed",
          session
              .snapshot()
              .inspect()
              .candidate()
              .orElseThrow()
              .value()
              .children()
              .getFirst()
              .name());
    }
  }

  @Test
  void recursiveBoundsRefuseWithoutTruncatingTheEarlierOwnedValue() {
    var earlier = new Node("root", List.of(new Node("leaf", List.of())));
    var copy = NODES.freeze(earlier);
    var deep = new Node("leaf", List.of());
    for (int i = 0; i < 130; i++) deep = new Node("branch", List.of(deep));
    var oversized = deep;
    assertThrows(IllegalArgumentException.class, () -> NODES.freeze(oversized));
    var tooWide = new Node("wide", List.of(copy, copy, copy, copy, copy));
    assertThrows(IllegalArgumentException.class, () -> NODES.freeze(tooWide));
    assertEquals(earlier, NODES.freeze(earlier));
    assertEquals(earlier, copy);
  }

  @Test
  void nestedMappedOptionalRetainsInvalidRawInputAndTypedUndo() throws Exception {
    try (var session = table()) {
      var outer = ((DraftNode.Sequence) session.snapshot().draft().root()).rows().getFirst();
      var map = FieldPath.ROOT.row(outer.id());
      var rows = ((DraftNode.Mapping) session.snapshot().draft().at(map)).rows();
      var option = map.row(rows.getFirst().id()).append(FieldPath.Part.VALUE);
      var content = option.append(FieldPath.Part.VALUE);
      assertSame(MEASURE, DraftTypes.at(TABLE, session.snapshot().draft(), content));
      var sibling = session.snapshot().draft().at(map.row(rows.get(1).id()));
      session.setRaw(content, "-");
      assertTrue(session.snapshot().inspect().candidate().isEmpty());
      session.edit(
          option, node -> ((DraftNode.OptionalValue) node).withPresent(false), "Use empty");
      assertEquals(
          Optional.empty(),
          session
              .snapshot()
              .inspect()
              .candidate()
              .orElseThrow()
              .value()
              .getFirst()
              .get(UUID.fromString(FIRST)));
      assertEquals("-", ((DraftNode.Scalar) session.snapshot().draft().at(content)).raw());
      session.edit(option, node -> ((DraftNode.OptionalValue) node).withPresent(true), "Restore");
      assertTrue(session.snapshot().inspect().candidate().isEmpty());
      assertEquals(sibling, session.snapshot().draft().at(map.row(rows.get(1).id())));
      assertTrue(session.undo());
      assertTrue(session.undo());
      assertTrue(session.undo());
      assertEquals("1.250", ((DraftNode.Scalar) session.snapshot().draft().at(content)).raw());
      assertEquals(
          Optional.of(new Measure(1.25)),
          session
              .snapshot()
              .inspect()
              .candidate()
              .orElseThrow()
              .value()
              .getFirst()
              .get(UUID.fromString(FIRST)));
      assertFalse(session.dirty());
    }
  }

  @Test
  void nestedDecodedKeyCollisionRetainsBothOriginalRowsAndRepairHistory() throws Exception {
    try (var session = table()) {
      var outer = ((DraftNode.Sequence) session.snapshot().draft().root()).rows().getFirst();
      var map = FieldPath.ROOT.row(outer.id());
      var rows = ((DraftNode.Mapping) session.snapshot().draft().at(map)).rows();
      var second = map.row(rows.get(1).id()).append(FieldPath.Part.KEY);
      session.setRaw(second, FIRST.toUpperCase(Locale.ROOT));
      var result = session.snapshot().inspect();
      assertTrue(result.candidate().isEmpty());
      var issue =
          result.report().issues().stream()
              .filter(i -> i.code().equals("input.duplicate_key"))
              .findFirst()
              .orElseThrow();
      assertEquals(second, issue.path());
      assertEquals(
          List.of(map.row(rows.getFirst().id()).append(FieldPath.Part.KEY)), issue.related());
      assertEquals(
          rows.stream().map(DraftNode.Row::id).toList(),
          ((DraftNode.Mapping) session.snapshot().draft().at(map))
              .rows().stream().map(DraftNode.Row::id).toList());
      assertEquals(
          FIRST.toUpperCase(Locale.ROOT),
          ((DraftNode.Scalar) session.snapshot().draft().at(second)).raw());
      assertTrue(session.undo());
      assertEquals(
          2, session.snapshot().inspect().candidate().orElseThrow().value().getFirst().size());
      assertFalse(session.dirty());
    }
  }

  @Test
  void opaqueCustomDraftKeepsRawFailuresAndUsesItsOriginalRecursiveCodec() throws Exception {
    var custom =
        ValueType.of(
            NODES.codec(), new ValueShape.Custom("fixture:tree_json"), NODES.snapshotPolicy());
    try (var session = session(custom, new Node("root", List.of()), TREE)) {
      var original = (DraftNode.Opaque) session.snapshot().draft().root();
      session.edit(FieldPath.ROOT, ignored -> new DraftNode.Opaque("{\"name\":"), "Edit JSON");
      assertTrue(session.snapshot().inspect().candidate().isEmpty());
      assertEquals("{\"name\":", ((DraftNode.Opaque) session.snapshot().draft().root()).json());
      assertTrue(session.undo());
      assertEquals(original, session.snapshot().draft().root());
      session.edit(
          FieldPath.ROOT,
          ignored -> new DraftNode.Opaque(TREE.replace("root", "updated")),
          "Edit JSON");
      var value = session.snapshot().inspect().candidate().orElseThrow().value();
      assertEquals("updated", value.name());
      assertEquals(
          List.of(new Node("one", List.of()), new Node("two", List.of())), value.children());
    }
  }

  @Test
  void scalarActionDoesNotImplyAWholeCustomJsonWriter() throws Exception {
    var custom =
        ValueType.of(
            NODES.codec(), new ValueShape.Custom("fixture:tree_json"), NODES.snapshotPolicy());
    try (var session = session(custom, new Node("root", List.of()), TREE)) {
      var before = session.snapshot();
      assertThrows(
          DraftEditRefusal.class,
          () ->
              session.execute(
                  new DraftEdit(
                      before.target(FieldPath.ROOT),
                      new DraftEdit.SetRaw(TREE.replace("root", "updated")))));
      assertEquals(before.draft(), session.snapshot().draft());
      assertFalse(session.dirty());
    }
  }
}
