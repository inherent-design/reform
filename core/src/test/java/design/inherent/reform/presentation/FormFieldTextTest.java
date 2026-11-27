package design.inherent.reform.presentation;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.RecordType;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class FormFieldTextTest {
  private static final int FEATURES = 133;

  private static String id(int index) {
    return "feature." + index;
  }

  private static String label(int index) {
    return "Natural feature " + index;
  }

  private static RecordType<Map<String, Boolean>> type(int count) {
    var keys = new ArrayList<FieldKey<Boolean>>();
    var builder =
        RecordType.<Map<String, Boolean>>builder(
            values -> {
              var result = new LinkedHashMap<String, Boolean>();
              keys.forEach(key -> result.put(key.id(), values.get(key)));
              return Map.copyOf(result);
            });
    for (int i = 0; i < count; i++) {
      var key = FieldKey.of(id(i), ValueTypes.defaultedField(ValueTypes.bool(), true));
      keys.add(key);
      builder.field(key, values -> values.getOrDefault(key.id(), true));
    }
    return builder.build();
  }

  private static FormCatalog.Section root() {
    return new FormCatalog.Section(
        FieldPath.ROOT, "fixture.features", "Features", "Startup features");
  }

  @Test
  void flatFeatureFieldsHaveNaturalCatalogCaptionsWithoutPerFieldSections() {
    var type = type(FEATURES);
    var draft = DraftTree.from(type, Map.of(), DraftLimits.CONFIGURATION);
    var rows = new AtomicInteger();
    var catalog =
        new FormCatalog(
            List.of(root()),
            FormCatalog.Limits.STANDARD,
            node -> {
              rows.incrementAndGet();
              return Optional.of("Natural " + node.name());
            });
    var fieldText = new ArrayList<FormPresentation.FieldText>();
    for (int i = 0; i < FEATURES; i++)
      fieldText.add(
          new FormPresentation.FieldText(
              FieldPath.ROOT.field(id(i)),
              "fixture.caption." + i,
              label(i),
              "fixture.purpose." + i,
              "Purpose " + i));
    var presentation = FormPresentation.EMPTY.withCatalog(catalog).withFieldText(fieldText);
    var snapshot = catalog.snapshot(new FormModel(type, draft), presentation);
    assertEquals(FEATURES + 1, snapshot.entries().size());
    assertEquals(0, rows.get(), "Row labels must not be repurposed as static field metadata");
    for (int i = 0; i < FEATURES; i++) {
      var path = FieldPath.ROOT.field(id(i));
      assertEquals(label(i), snapshot.entry(path).orElseThrow().label());
      assertEquals(
          List.of(path),
          snapshot.search(label(i)).stream()
              .filter(entry -> entry.path().equals(path))
              .map(FormCatalog.Entry::path)
              .toList());
    }
  }

  @Test
  void structuralSectionAdmissionRemainsIndependentAndBounded() {
    var sections = new ArrayList<FormCatalog.Section>();
    for (int i = 0; i < FEATURES; i++)
      sections.add(
          new FormCatalog.Section(FieldPath.ROOT.field(id(i)), "fixture." + i, label(i), ""));
    var refusal = assertThrows(IllegalArgumentException.class, () -> new FormCatalog(sections));
    assertEquals("Catalog section admission exhausted", refusal.getMessage());
  }

  @Test
  void fieldTextDoesNotReorderFieldsOrChangeCodecDraftOrInclusion() {
    var type = type(3);
    var values = Map.of(id(0), false, id(1), true, id(2), false);
    var encoded = type.codec().encodeStart(JsonOps.INSTANCE, values).getOrThrow();
    var draft = DraftTree.from(type, values, DraftLimits.CONFIGURATION);
    var fields = new ArrayList<FormPresentation.FieldText>();
    for (int i = 2; i >= 0; i--)
      fields.add(
          new FormPresentation.FieldText(
              FieldPath.ROOT.field(id(i)), "label." + i, label(i), "Help"));
    var catalog = new FormCatalog(List.of(root()));
    var presentation = FormPresentation.EMPTY.withFieldText(fields).withCatalog(catalog);
    fields.clear();
    assertEquals(3, presentation.fieldText().size());
    assertThrows(UnsupportedOperationException.class, () -> presentation.fieldText().clear());
    var snapshot = catalog.snapshot(new FormModel(type, draft), presentation);
    assertEquals(
        List.of(
            FieldPath.ROOT,
            FieldPath.ROOT.field(id(0)),
            FieldPath.ROOT.field(id(1)),
            FieldPath.ROOT.field(id(2))),
        snapshot.entries().stream().map(FormCatalog.Entry::path).toList());
    assertSame(
        draft.root(), snapshot.entry(FieldPath.ROOT).orElseThrow().node().orElseThrow().input());
    assertEquals(encoded, type.codec().encodeStart(JsonOps.INSTANCE, values).getOrThrow());
    assertEquals(values, type.codec().parse(JsonOps.INSTANCE, encoded).getOrThrow());
    assertEquals(
        1,
        FormCatalog.NONE
            .snapshot(
                new FormModel(type, draft),
                FormPresentation.EMPTY.withFieldText(presentation.fieldText()))
            .entries()
            .size());
    assertEquals(
        presentation.fieldText(),
        presentation
            .withLayout(FormLayout.AUTO)
            .withTheme(FormTheme.EMPTY)
            .withUnavailableFields(List.of())
            .fieldText());
  }

  @Test
  void staticFieldTextAdmissionDoesNotReadValuesDefaultsOrCodecs() {
    var calls = new AtomicInteger();
    ValueType<Boolean> leaf =
        new ValueType<>() {
          public Codec<Boolean> codec() {
            calls.incrementAndGet();
            throw new AssertionError("codec");
          }

          public ValueShape shape() {
            return ValueTypes.bool().shape();
          }

          public SnapshotPolicy<Boolean> snapshotPolicy() {
            calls.incrementAndGet();
            throw new AssertionError("snapshot");
          }
        };
    var key = FieldKey.of("flag", leaf);
    var type =
        RecordType.<Boolean>builder(
                values -> {
                  calls.incrementAndGet();
                  throw new AssertionError("constructor");
                })
            .field(
                key,
                value -> {
                  calls.incrementAndGet();
                  throw new AssertionError("getter");
                })
            .build();
    var declaration =
        new FormPresentation.FieldText(
            FieldPath.ROOT.field("flag"), "flag.label", "Flag", "Purpose");
    var presentation =
        FormPresentation.EMPTY
            .withCatalog(new FormCatalog(List.of(root())))
            .withFieldText(List.of(declaration));
    presentation.requireCompatible(type);
    for (int i = 0; i < 20; i++)
      assertSame(declaration, presentation.fieldText(FieldPath.ROOT.field(key.id())).orElseThrow());
    assertEquals(0, calls.get());
  }

  @Test
  void fieldTextRefusesDuplicateForeignSessionAndConflictingDeclarations() {
    var path = FieldPath.ROOT.field(id(0));
    var text = new FormPresentation.FieldText(path, "label", "Feature", "help", "Purpose");
    assertThrows(
        IllegalArgumentException.class,
        () -> FormPresentation.EMPTY.withFieldText(List.of(text, text)));
    assertThrows(
        IllegalArgumentException.class,
        () -> new FormPresentation.FieldText(FieldPath.ROOT, "label", "Root", ""));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new FormPresentation.FieldText(
                path.row(java.util.UUID.randomUUID()).field("x"), "label", "Row", ""));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new FormPresentation.FieldText(path.append(FieldPath.Part.VALUE), "label", "Part", ""));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FormPresentation.EMPTY
                .withFieldText(
                    List.of(
                        new FormPresentation.FieldText(
                            FieldPath.ROOT.field("foreign"), "foreign", "Foreign", "")))
                .requireCompatible(type(1)));
    var catalog = new FormCatalog(List.of(new FormCatalog.Section(path, "section", "Section", "")));
    assertThrows(
        IllegalArgumentException.class,
        () -> FormPresentation.EMPTY.withCatalog(catalog).withFieldText(List.of(text)));
    assertThrows(
        IllegalArgumentException.class,
        () -> FormPresentation.EMPTY.withFieldText(List.of(text)).withCatalog(catalog));
    assertThrows(
        IllegalArgumentException.class,
        () -> new FormPresentation.FieldText(path, "", "Feature", ""));
    assertThrows(
        IllegalArgumentException.class,
        () -> new FormPresentation.FieldText(path, "label", " ", ""));
    assertThrows(IllegalArgumentException.class, () -> text.withSupplementalHelp("x".repeat(4097)));
  }

  @Test
  void completeFieldTextAndProjectionBudgetsStillRefuseWithoutTruncation() {
    var first =
        new FormPresentation.FieldText(FieldPath.ROOT.field(id(0)), "a", "A", "a.help", "Purpose");
    var second =
        new FormPresentation.FieldText(FieldPath.ROOT.field(id(1)), "b", "B", "b.help", "Purpose");
    var small =
        new FormCatalog(
            List.of(root()),
            new FormCatalog.Limits(1, 32, 128, 32, 4),
            ignored -> Optional.empty());
    assertThrows(
        IllegalArgumentException.class,
        () -> FormPresentation.EMPTY.withCatalog(small).withFieldText(List.of(first, second)));
    var textBound =
        new FormCatalog(
            List.of(root()), new FormCatalog.Limits(8, 32, 32, 32, 4), ignored -> Optional.empty());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FormPresentation.EMPTY
                .withCatalog(textBound)
                .withFieldText(List.of(first.withSupplementalHelp("x".repeat(32)))));
    var catalog =
        new FormCatalog(
            List.of(root()),
            new FormCatalog.Limits(3, 1024, 8192, 32, 4),
            ignored -> Optional.empty());
    var fields =
        List.of(
            first,
            second,
            new FormPresentation.FieldText(FieldPath.ROOT.field(id(2)), "c", "C", "Purpose"));
    var presentation = FormPresentation.EMPTY.withCatalog(catalog).withFieldText(fields);
    var type = type(3);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            catalog.snapshot(
                new FormModel(type, DraftTree.from(type, Map.of(), DraftLimits.CONFIGURATION)),
                presentation));
  }
}
