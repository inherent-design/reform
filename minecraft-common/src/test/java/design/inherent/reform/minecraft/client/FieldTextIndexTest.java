package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.value.ValueTypes;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;

class FieldTextIndexTest {
  private static final DocumentId ID = DocumentId.parse("test:field_text");

  private static RecordType<Map<String, Boolean>> type(int count, boolean defaulted) {
    var keys = new ArrayList<FieldKey<Boolean>>();
    var builder =
        RecordType.<Map<String, Boolean>>builder(
            values -> {
              var result = new LinkedHashMap<String, Boolean>();
              keys.forEach(key -> result.put(key.id(), values.get(key)));
              return Map.copyOf(result);
            });
    for (int i = 0; i < count; i++) {
      var key =
          FieldKey.of(
              "feature." + i,
              defaulted ? ValueTypes.defaultedField(ValueTypes.bool(), true) : ValueTypes.bool());
      keys.add(key);
      builder.field(key, value -> value.getOrDefault(key.id(), true));
    }
    return builder.build();
  }

  private static FieldPath path(int i) {
    return FieldPath.ROOT.field("feature." + i);
  }

  private static FormPresentation presentation(int count) {
    var text = new ArrayList<FormPresentation.FieldText>();
    for (int i = 0; i < count; i++)
      text.add(
          new FormPresentation.FieldText(
                  path(i),
                  "fixture.title." + i,
                  "Owner feature " + i,
                  "fixture.summary." + i,
                  "Owner purpose " + i)
              .withSupplementalHelp("Effective next boot"));
    return FormPresentation.EMPTY
        .withCatalog(
            new FormCatalog(
                List.of(
                    new FormCatalog.Section(
                        FieldPath.ROOT, "fixture.features", "Features", "Startup features"))))
        .withFieldText(text);
  }

  private static Language language(Language original, String prefix, AtomicInteger reads) {
    return language(original, prefix, reads, null);
  }

  private static Language language(
      Language original, String prefix, AtomicInteger reads, String purpose) {
    return new Language() {
      public String getOrDefault(String key, String fallback) {
        reads.incrementAndGet();
        if (key.startsWith("fixture.title.")) return prefix + " feature " + key.substring(14);
        if (key.startsWith("fixture.summary."))
          return purpose == null ? prefix + " purpose " + key.substring(16) : purpose;
        return original.getOrDefault(key, fallback);
      }

      public boolean has(String key) {
        return key.startsWith("fixture.title.")
            || key.startsWith("fixture.summary.")
            || original.has(key);
      }

      public boolean isDefaultRightToLeft() {
        return false;
      }

      public FormattedCharSequence getVisualOrder(FormattedText text) {
        return original.getVisualOrder(text);
      }
    };
  }

  @Test
  void customLeafKeepsItsActualFieldIdentityHelpAndSearchTarget() {
    var scalar = ValueTypes.text(128);
    var custom =
        design.inherent.reform.value.ValueType.of(
            scalar.codec(),
            new design.inherent.reform.value.ValueShape.Custom("fixture:custom_json"),
            scalar.snapshotPolicy());
    var key = FieldKey.of("payload", custom);
    var type =
        RecordType.<Map<String, String>>builder(v -> Map.of("payload", v.get(key)))
            .field(key, value -> value.get("payload"))
            .build();
    var path = FieldPath.ROOT.field("payload");
    var presentation =
        FormPresentation.EMPTY.withFieldText(
            List.of(
                new FormPresentation.FieldText(
                    path,
                    "fixture.custom.title",
                    "Custom payload",
                    "fixture.custom.help",
                    "Edit JSON for the original value")));
    var draft = DraftTree.from(type, Map.of("payload", "original"), DraftLimits.CONFIGURATION);
    var index = new FormNavigationIndex(presentation, ID);
    try {
      index.project(new FormModel(type, draft), UUID.randomUUID(), 1);
      assertTrue(index.searchProblem().isEmpty());
      var target =
          index.targets().stream()
              .filter(t -> t.id().equals(new FormTarget.Field(path)))
              .findFirst()
              .orElseThrow();
      assertEquals("Custom payload", target.title().getString());
      assertEquals("Edit JSON for the original value", target.help().getString());
      assertTrue(target.search().toLowerCase(Locale.ROOT).contains("json"));
      assertFalse(index.select(path));
      assertEquals(FieldPath.ROOT, index.selectedPath().orElseThrow());
    } finally {
      index.close();
    }
    assertNotNull(ClientControlAdapter.customJson(4));
    assertThrows(IllegalArgumentException.class, () -> ClientControlAdapter.customJson(1));
    assertThrows(IllegalArgumentException.class, () -> ClientControlAdapter.customJson(17));
  }

  @Test
  void all133DefaultedFieldsShareLocalizedCaptionHelpAndCachedSearch() {
    var original = Language.getInstance();
    var reads = new AtomicInteger();
    try {
      Language.inject(language(original, "First", reads));
      var presentation = presentation(133);
      var type = type(133, true);
      var draft = DraftTree.from(type, Map.of(), DraftLimits.CONFIGURATION);
      var model = new FormModel(type, draft);
      var index = new FormNavigationIndex(presentation, ID);
      var session = UUID.randomUUID();
      assertTrue(index.project(model, session, 1));
      assertTrue(index.searchProblem().isEmpty());
      assertEquals(134, index.targets().size());
      for (int i = 0; i < 133; i++) {
        var field = path(i);
        var target =
            index.targets().stream()
                .filter(t -> t.id().equals(new FormTarget.Field(field)))
                .findFirst()
                .orElseThrow();
        assertEquals("First feature " + i, target.title().getString());
        assertEquals("First purpose " + i + "\nEffective next boot", target.help().getString());
        assertTrue(target.search().contains("First purpose " + i));
        assertTrue(target.search().contains("Effective next boot"));
        assertEquals(
            target.title().getString(),
            FieldLabels.input(ID, field, Component.empty(), presentation).getString());
        assertEquals(
            target.help().getString(),
            FieldLabels.help(ID, field, presentation).orElseThrow().getString());
      }
      assertTrue(index.select(path(132)));
      assertTrue(index.narration().getString().contains("First feature 132"));
      assertTrue(index.narration().getString().contains("First purpose 132"));
      int afterReading = reads.get();
      assertFalse(index.project(model, session, 1));
      index
          .targets()
          .forEach(
              t -> {
                t.title().getString();
                t.help().getString();
              });
      assertEquals(
          afterReading, reads.get(), "Cached index and filter text do not repeat translations");
      Language.inject(language(original, "Second", reads));
      assertFalse(
          index.project(model, session, 1),
          "Relabel alone need not change the selected destination");
      assertEquals(Optional.of(path(132)), index.selectedPath());
      assertEquals("Second feature 132", index.caption(path(132)).getString());
      assertTrue(index.targets().getLast().help().getString().startsWith("Second purpose"));
      assertSame(draft.root(), model.root().input());
      index.close();
    } finally {
      Language.inject(original);
    }
  }

  @Test
  void scalarLeafSearchUsesDeclaredTextWithoutCreatingCatalogSections() {
    var presentation = presentation(3);
    var type = type(3, false);
    var draft = DraftTree.from(type, Map.of(), DraftLimits.CONFIGURATION);
    assertEquals(
        1,
        presentation.catalog().snapshot(new FormModel(type, draft), presentation).entries().size());
    var index = new FormNavigationIndex(presentation, ID);
    index.project(new FormModel(type, draft), UUID.randomUUID(), 1);
    assertEquals(4, index.targets().size());
    assertTrue(index.searchProblem().isEmpty());
    for (var target : index.targets().subList(1, 4)) {
      assertTrue(target.searchOnly());
      assertTrue(target.title().getString().startsWith("Owner feature "));
      assertTrue(target.search().contains("owner purpose"));
      assertTrue(target.search().contains("effective next boot"));
    }
    index.close();
  }

  @Test
  void wrapperPartsRetainFieldIdentityButNestedFieldsDoNotBorrowParentText() {
    var presentation = presentation(1);
    assertEquals(
        "Owner feature 0",
        FieldLabels.input(ID, path(0).append(FieldPath.Part.VALUE), Component.empty(), presentation)
            .getString());
    assertEquals(
        "Child",
        FieldLabels.input(ID, path(0).field("child"), Component.empty(), presentation).getString());
    assertEquals(
        "Owner purpose 0\nEffective next boot",
        FieldLabels.help(ID, path(0).append(FieldPath.Part.VALUE), presentation)
            .orElseThrow()
            .getString());
    var section =
        new FormCatalog.Section(path(0), "fixture.legacy", "Legacy field", "Legacy purpose");
    var legacy = FormPresentation.EMPTY.withCatalog(new FormCatalog(List.of(section)));
    assertEquals(
        "Legacy field", FieldLabels.input(ID, path(0), Component.empty(), legacy).getString());
    assertEquals("Legacy purpose", FieldLabels.help(ID, path(0), legacy).orElseThrow().getString());
  }

  @Test
  void localizedHelpCannotBypassCompleteSearchTextAdmissionOnCatalogFields() {
    var original = Language.getInstance();
    try {
      Language.inject(language(original, "Translated", new AtomicInteger(), "x".repeat(512)));
      var presentation =
          presentation(1)
              .withCatalog(
                  new FormCatalog(
                      List.of(
                          new FormCatalog.Section(
                              FieldPath.ROOT, "fixture.features", "Features", "Startup features")),
                      new FormCatalog.Limits(8, 128, 512, 32, 4),
                      ignored -> Optional.empty()));
      var type = type(1, true);
      var model = new FormModel(type, DraftTree.from(type, Map.of(), DraftLimits.CONFIGURATION));
      var index = new FormNavigationIndex(presentation, ID);
      index.project(model, UUID.randomUUID(), 1);
      assertTrue(
          index.searchProblem().isPresent(),
          "Oversized translated help must refuse the complete index");
      assertTrue(index.targets().isEmpty(), "Do not publish a partial field search");
      index.close();
    } finally {
      Language.inject(original);
    }
  }
}
