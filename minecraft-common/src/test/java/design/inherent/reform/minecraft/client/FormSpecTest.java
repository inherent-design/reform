package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.value.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Construction uses original layout admission; no native screen is opened by these checks. */
class FormSpecTest {
  public record Values(boolean enabled, String caption, int count) {}

  private final FieldKey<Boolean> enabled = FieldKey.of("enabled", ValueTypes.bool());
  private final FieldKey<String> caption = FieldKey.of("caption", ValueTypes.text(64));
  private final FieldKey<Integer> count = FieldKey.of("count", ValueTypes.integer(0, 100));
  private final ValueType<Values> type =
      RecordType.<Values>builder(v -> new Values(v.get(enabled), v.get(caption), v.get(count)))
          .field(enabled, Values::enabled)
          .field(caption, Values::caption)
          .field(count, Values::count)
          .build();
  private final Schema<Values> schema =
      Schema.of(DocumentId.parse("test:form"), 1, type, () -> new Values(true, "", 3));

  @Test
  void sectionTitleBuiltBeforeLanguageLoadRemainsTranslatableInNavigation() {
    var original = net.minecraft.locale.Language.getInstance();
    var key = "fixture.section.late";
    var title = Component.translatable(key, "value");
    var spec =
        FormSpec.forSchema(schema)
            .title(Component.literal("Preferences"))
            .section("general", title, FieldViews.toggle(schema.field(enabled)))
            .build();
    title.append(" mutation");
    var index = new FormNavigationIndex(spec.options().presentation(), schema.id());
    index.withSectionTitles(spec.options().sectionTitles());
    try {
      for (var translated : List.of("Loaded %s", "Reloaded %s")) {
        net.minecraft.locale.Language.inject(
            new net.minecraft.locale.Language() {
              public String getOrDefault(String candidate, String fallback) {
                return candidate.equals(key)
                    ? translated
                    : original.getOrDefault(candidate, fallback);
              }

              public boolean has(String candidate) {
                return candidate.equals(key) || original.has(candidate);
              }

              public boolean isDefaultRightToLeft() {
                return false;
              }

              public net.minecraft.util.FormattedCharSequence getVisualOrder(
                  net.minecraft.network.chat.FormattedText text) {
                return original.getVisualOrder(text);
              }
            });
        var model =
            new FormModel(
                type,
                design.inherent.reform.edit.DraftTree.from(
                    type,
                    new Values(true, "", 3),
                    design.inherent.reform.edit.DraftLimits.CONFIGURATION));
        assertEquals(
            translated.startsWith("Loaded"),
            index.project(model, new UUID(0, 1), 1),
            "Language reload retains the selected navigation destination");
        var section =
            index.targets().stream()
                .filter(t -> t.id().equals(new FormTarget.Section("group:general")))
                .findFirst()
                .orElseThrow();
        assertEquals(translated.replace("%s", "value"), section.title().getString());
        assertTrue(section.search().contains(translated.substring(0, translated.indexOf(' '))));
      }
    } finally {
      index.close();
      net.minecraft.locale.Language.inject(original);
    }
  }

  @Test
  void builtPacketOwnsDeclarationsAndTextWithoutAllocatingAnEditor() {
    var title = Component.literal("Preferences");
    var field = FieldViews.toggle(schema.field(enabled));
    var builder =
        FormSpec.forSchema(schema)
            .title(title)
            .section("general", Component.literal("General"), field);
    var first = builder.build();
    title.append(" changed");
    builder
        .title(Component.literal("Other"))
        .section("extra", Component.literal("Extra"), FieldViews.number(schema.field(count)));
    assertEquals("Preferences", first.title().getString());
    assertEquals(1, first.options().fields().size());
    assertEquals(1, first.options().presentation().layout().groups().size());
    assertEquals("General", first.options().presentation().layout().groups().getFirst().label());
    assertSame(schema, first.schema());
    assertSame(field, first.options().fields().get(schema.field(enabled).path()));
    assertFalse(first.options().fields().containsKey(schema.field(caption).path()));
    assertEquals(2, builder.build().options().fields().size());
  }

  @Test
  void equivalentForeignSchemaAndDuplicatePlacementRefuse() {
    var other = Schema.of(schema.id(), 1, type, () -> new Values(true, "", 3));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FormSpec.forSchema(schema)
                .title(Component.literal("Preferences"))
                .section(
                    "general",
                    Component.literal("General"),
                    FieldViews.toggle(other.field(enabled))));
    var field = FieldViews.toggle(schema.field(enabled));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FormSpec.forSchema(schema)
                .title(Component.literal("Preferences"))
                .section("general", Component.literal("General"), field, field)
                .build());
    assertThrows(IllegalArgumentException.class, () -> FormSpec.forSchema(schema).build());
  }

  @Test
  void advancedControlConflictCannotSilentlyChooseARenderer() {
    var field = schema.field(enabled);
    var advanced =
        new ClientFormOptions<Values>(FormPresentation.EMPTY, Map.of())
            .withControl(
                field.path(),
                binding -> {
                  throw new AssertionError("Construction must not run control factories");
                });
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FormSpec.forSchema(schema)
                .title(Component.literal("Preferences"))
                .options(advanced)
                .section("general", Component.literal("General"), FieldViews.toggle(field))
                .build());
  }

  @Test
  void fluentAdvancedOptionsKeepCompiledFieldPacket() {
    var spec =
        FormSpec.forSchema(schema)
            .title(Component.literal("Preferences"))
            .section(
                "general", Component.literal("General"), FieldViews.toggle(schema.field(enabled)))
            .build();
    var amended =
        spec.options()
            .withDefaults(Component.literal("Defaults"), Component.literal("Restore defaults"));
    assertEquals(spec.options().fields(), amended.fields());
    var section = new FormTarget.Section("group:general");
    assertEquals("General", amended.sectionTitles().get(section).getString());
    var exposed =
        (net.minecraft.network.chat.MutableComponent) amended.sectionTitles().get(section);
    exposed.append(" mutated");
    assertEquals(
        "General",
        amended
            .withInformation(ignored -> Optional.empty())
            .sectionTitles()
            .get(section)
            .getString());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            amended.withSectionTitle(
                new FormTarget.Section("group:missing"), Component.literal("Missing")));
    assertEquals(
        spec.options().fields(), amended.withInformation(ignored -> Optional.empty()).fields());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            amended.withControl(
                schema.field(enabled).path(),
                binding -> {
                  throw new AssertionError("No factory execution");
                }));
  }

  @Test
  void interactionStepUsesOriginalUnitlessDraftActionsAndPreservesInvalidInputAndUndo() {
    var ref = schema.field(count);
    var declaration = FieldViews.number(ref).step(2);
    var input =
        NumericInput.open(
            declaration.inputShape(), new design.inherent.reform.edit.DraftNode.Scalar("3"));
    var step = input.step(1);
    assertTrue(step.accepted());
    var action = SettingsView.numericEdit(ref.type().shape(), step.input(), true);
    assertInstanceOf(design.inherent.reform.edit.DraftEdit.SelectScalar.class, action);
    var limits = design.inherent.reform.edit.DraftLimits.CONFIGURATION;
    var json = new design.inherent.reform.serialization.JsonLimits(8192, 32, 1024, 1024, 64, 4096);
    try (var editor =
        design.inherent.reform.edit.EditSession.fromDraft(
            schema,
            UUID.randomUUID(),
            "one",
            design.inherent.reform.edit.DraftTree.from(type, new Values(true, "", 3), limits),
            json,
            limits)) {
      editor.execute(
          new design.inherent.reform.edit.DraftEdit(editor.snapshot().target(ref.path()), action));
      assertEquals(5, editor.snapshot().inspect().candidate().orElseThrow().value().count());
      var invalid = SettingsView.numericEdit(ref.type().shape(), step.input().edit("-"), false);
      editor.execute(
          new design.inherent.reform.edit.DraftEdit(
              editor.snapshot().target(ref.path()).typing(), invalid));
      assertTrue(editor.snapshot().inspect().candidate().isEmpty());
      assertEquals(
          "-",
          ((design.inherent.reform.edit.DraftNode.Scalar) editor.snapshot().draft().at(ref.path()))
              .raw());
      assertTrue(editor.undo());
      assertEquals(5, editor.snapshot().inspect().candidate().orElseThrow().value().count());
      assertTrue(editor.undo());
      assertEquals(3, editor.snapshot().inspect().candidate().orElseThrow().value().count());
    }
  }

  @Test
  void relatedLayoutAndCompanionsRemainInTheirSectionAndDoNotRunDuringDeclaration() {
    var builder =
        FormSpec.forSchema(schema)
            .title(Component.literal("Preferences"))
            .section(
                "general",
                Component.literal("General"),
                FieldViews.toggle(schema.field(enabled)),
                FieldViews.text(schema.field(caption)),
                FieldViews.number(schema.field(count)))
            .group(
                "purpose",
                Component.literal("Purpose"),
                schema.field(enabled),
                schema.field(caption))
            .row("related", schema.field(enabled), schema.field(caption))
            .custom(
                "general",
                "note",
                (scope, editor) -> {
                  throw new AssertionError("No factory at declaration");
                });
    var first = builder.build();
    assertEquals(1, first.options().sections().size());
    assertEquals(3, first.options().fields().size());
    builder.custom(
        "general",
        "next",
        (scope, editor) -> {
          throw new AssertionError("No factory at declaration");
        });
    assertEquals(1, first.options().sections().size());
    assertThrows(
        IllegalArgumentException.class,
        () -> builder.custom("missing", "another", (scope, editor) -> null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            builder.group(
                "interleaved",
                Component.literal("Invalid"),
                schema.field(enabled),
                schema.field(count)));
    assertThrows(
        IllegalArgumentException.class,
        () -> builder.row("purpose", schema.field(enabled), schema.field(caption)));
  }

  @Test
  void sectionAndGroupConditionsIntersectOriginalFieldsAndRetainCompanionOwnership() {
    var visible = FieldConditions.equalTo(schema.field(enabled), true);
    var enabledCondition = FieldConditions.equalTo(schema.field(count), 3);
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    var builder =
        FormSpec.forSchema(schema)
            .title(Component.literal("Preferences"))
            .section(
                "general",
                Component.literal("General"),
                FieldViews.toggle(schema.field(enabled)),
                FieldViews.text(schema.field(caption)),
                FieldViews.number(schema.field(count)).step(2))
            .group(
                "related", Component.literal("Related"), schema.field(caption), schema.field(count))
            .visibleWhen("general", visible)
            .enabledWhen("related", enabledCondition)
            .custom(
                "general",
                "notice",
                (scope, editor) -> {
                  calls.incrementAndGet();
                  throw new AssertionError("No component factory during declaration");
                });
    var first = builder.build();
    assertEquals(0, calls.get());
    assertEquals(
        List.of(visible), first.options().fields().get(schema.field(caption).path()).visibility());
    assertEquals(
        List.of(enabledCondition),
        first.options().fields().get(schema.field(caption).path()).enablement());
    var number =
        (NumberFieldView<Values, ?>) first.options().fields().get(schema.field(count).path());
    assertEquals(Optional.of(2), number.step());
    assertTrue(first.options().fields().get(schema.field(enabled).path()).enablement().isEmpty());
    assertEquals(1, first.options().sections().size());
    builder.visibleWhen("related", visible).enabledWhen("general", enabledCondition);
    assertEquals(
        List.of(visible), first.options().fields().get(schema.field(caption).path()).visibility());
    assertEquals(
        List.of(visible, visible),
        builder.build().options().fields().get(schema.field(caption).path()).visibility());
    assertEquals(0, calls.get());
  }

  @Test
  void conditionsRejectUnknownRowsAndForeignSchemasBeforeAnyCallback() {
    var condition = FieldConditions.equalTo(schema.field(enabled), true);
    var builder =
        FormSpec.forSchema(schema)
            .title(Component.literal("Preferences"))
            .section(
                "general",
                Component.literal("General"),
                FieldViews.toggle(schema.field(enabled)),
                FieldViews.text(schema.field(caption)))
            .row("related", schema.field(enabled), schema.field(caption));
    assertThrows(IllegalArgumentException.class, () -> builder.visibleWhen("missing", condition));
    assertThrows(IllegalArgumentException.class, () -> builder.enabledWhen("related", condition));
    var foreign = Schema.of(schema.id(), 1, type, () -> new Values(true, "", 3));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            builder.enabledWhen("general", FieldConditions.equalTo(foreign.field(enabled), true)));
    for (int i = 0; i < 16; i++) builder.visibleWhen("general", condition);
    assertThrows(IllegalArgumentException.class, () -> builder.visibleWhen("general", condition));
    assertEquals(
        16,
        builder.build().options().fields().get(schema.field(enabled).path()).visibility().size());
  }

  @Test
  void overlappingRelationshipsAndGeneratedKeyConflictsRefuseBeforeMount() {
    var builder =
        FormSpec.forSchema(schema)
            .title(Component.literal("Preferences"))
            .section(
                "general",
                Component.literal("General"),
                FieldViews.toggle(schema.field(enabled)),
                FieldViews.text(schema.field(caption)),
                FieldViews.number(schema.field(count)));
    builder.group(
        "first", Component.literal("First"), schema.field(enabled), schema.field(caption));
    builder.group(
        "second", Component.literal("Second"), schema.field(caption), schema.field(count));
    assertThrows(IllegalArgumentException.class, builder::build);
    var conflict =
        FormSpec.forSchema(schema)
            .title(Component.literal("Preferences"))
            .section(
                "general", Component.literal("General"), FieldViews.toggle(schema.field(enabled)))
            .custom("general", "field-0", (scope, editor) -> null);
    assertThrows(IllegalArgumentException.class, conflict::build);
  }
}
