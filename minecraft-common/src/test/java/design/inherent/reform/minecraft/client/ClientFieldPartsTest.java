package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.operation.DocumentActions;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.operation.OperationScope;
import design.inherent.reform.owner.EditorActor;
import design.inherent.reform.owner.FileOwner;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.FormPresentation;
import design.inherent.reform.presentation.ui.FieldBinding;
import design.inherent.reform.presentation.ui.UiLimits;
import design.inherent.reform.presentation.ui.UiScope;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.JsonStore;
import design.inherent.reform.storage.OwnedFile;
import design.inherent.reform.storage.StorageBinding;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Actual field owner/aggregate kernel, with no native widget/paint claim. */
class ClientFieldPartsTest {
  @TempDir Path directory;

  @Test
  void surfaceLinksOnlyItsOwnCollapsedErrorWithoutAddingVisibleCopies() {
    try (var h = new Host(directory)) {
      var expanded = new AtomicReference<design.inherent.reform.presentation.ui.UiLocal<Boolean>>();
      try (var tree =
          MountedUiTree.field(
              h.scope,
              (scope, parts) -> {
                var open =
                    scope.local(
                        new design.inherent.reform.presentation.ViewStateKey<>(
                            DocumentId.parse("example:linked_id_open"), ValueTypes.bool()),
                        false);
                var other =
                    scope.local(
                        new design.inherent.reform.presentation.ViewStateKey<>(
                            DocumentId.parse("example:other_open"), ValueTypes.bool()),
                        false);
                expanded.set(open);
                return Views.column(
                    "field",
                    List.of(
                        parts.label("label"),
                        parts.controlSurface(
                            "control",
                            Views.disclosure(
                                "other",
                                design.inherent.reform.presentation.ui.UiBindings.local(other),
                                design.inherent.reform.minecraft.client.ui.DisclosureParts.retained(
                                    UiText.of(Component.literal("Other")),
                                    UiText.of(Component.empty()),
                                    UiText.of(Component.empty()),
                                    branch ->
                                        Views.text(
                                            "content",
                                            Component.literal("Other content"),
                                            Component.empty()))),
                            design.inherent.reform.presentation.ui.UiBindings.local(open),
                            UiText.of(Component.literal("ID"))),
                        parts.feedback("feedback")));
              },
              h::parts)) {
        h.actions
            .edit(
                EntryPoint.GUI,
                new design.inherent.reform.edit.DraftEdit(
                    h.actions.view().snapshot().orElseThrow().target(FieldPath.ROOT),
                    new design.inherent.reform.edit.DraftEdit.SetRaw("x".repeat(129))))
            .completion()
            .toCompletableFuture()
            .join();
        tree.refresh(false);
        var linked =
            tree.snapshot().stream()
                .filter(r -> r.label().getString().equals("Show ID"))
                .findFirst()
                .orElseThrow();
        var error = linked.narration().getString();
        assertFalse(error.isBlank());
        assertTrue(
            tree.snapshot().stream()
                .filter(r -> r.label().getString().equals("Show Other"))
                .findFirst()
                .orElseThrow()
                .narration()
                .getString()
                .isEmpty());
        assertEquals(
            1, tree.snapshot().stream().filter(r -> r.body().getString().equals(error)).count());
        expanded.get().replace(true);
        tree.refresh(false);
        assertEquals(
            "",
            tree.snapshot().stream()
                .filter(r -> r.label().getString().equals("Hide ID"))
                .findFirst()
                .orElseThrow()
                .narration()
                .getString());
        expanded.get().replace(false);
        tree.refresh(false);
        h.readable = false;
        tree.refresh(false);
        assertTrue(tree.snapshot().isEmpty());
        h.readable = true;
        tree.refresh(false);
        assertEquals(
            error,
            tree.snapshot().stream()
                .filter(r -> r.label().getString().equals("Show ID"))
                .findFirst()
                .orElseThrow()
                .narration()
                .getString());
        h.actions
            .edit(
                EntryPoint.GUI,
                new design.inherent.reform.edit.DraftEdit(
                    h.actions.view().snapshot().orElseThrow().target(FieldPath.ROOT),
                    new design.inherent.reform.edit.DraftEdit.SetRaw("original")))
            .completion()
            .toCompletableFuture()
            .join();
        tree.refresh(false);
        assertEquals(
            "",
            tree.snapshot().stream()
                .filter(r -> r.label().getString().equals("Show ID"))
                .findFirst()
                .orElseThrow()
                .narration()
                .getString());
        assertFalse(h.actions.view().dirty());
      }
      assertTrue(h.actions.isOpen());
    }
  }

  @Test
  void combinedNativeContributionArrangesTheActualFieldWithoutAnotherBinding() {
    try (var h = new Host(directory)) {
      var nativeCalls = new java.util.concurrent.atomic.AtomicInteger();
      ClientControlAdapter adapter =
          binding -> {
            nativeCalls.incrementAndGet();
            throw new AssertionError("The logical model must not create native widgets");
          };
      var seen = new AtomicReference<ClientFieldParts<?>>();
      var component =
          ClientFieldComponent.withNativeControl(
              adapter,
              (scope, parts) -> {
                seen.set(parts);
                return parts.standard("field");
              });
      try (var tree = MountedUiTree.field(h.scope, component, scope -> h.parts(scope, adapter))) {
        assertTrue(tree.failure().isEmpty());
        assertEquals(
            1,
            tree.snapshot().stream().filter(row -> row.kind() == MountedUiTree.Kind.FIELD).count());
        assertSame(h.type, seen.get().binding().identity().type());
        assertEquals(0, nativeCalls.get());
        assertTrue(h.actions.isOpen());
      }
      assertTrue(h.actions.isOpen(), "A field contribution does not own the borrowed document");
    }
  }

  @Test
  void adaptedFieldRejectsASecondSurfaceAndUnregisteredAdapterMetadata() {
    try (var h = new Host(directory)) {
      var callbacks = new java.util.concurrent.atomic.AtomicInteger();
      ClientControlAdapter adapter =
          binding -> {
            callbacks.incrementAndGet();
            throw new AssertionError("No native factory expected");
          };
      var component =
          ClientFieldComponent.withNativeControl(
              adapter,
              (scope, parts) -> {
                callbacks.incrementAndGet();
                return parts.standard("field");
              });
      assertThrows(
          IllegalArgumentException.class, () -> component.build(h.scope, h.parts(h.scope)));
      var parts = h.parts(h.scope, adapter);
      var open =
          h.scope.local(
              new design.inherent.reform.presentation.ViewStateKey<>(
                  DocumentId.parse("test:adapted_open"), ValueTypes.bool()),
              false);
      assertThrows(
          IllegalArgumentException.class,
          () ->
              parts.controlSurface(
                  "control",
                  Views.text("replacement", Component.literal("Replacement"), Component.empty()),
                  design.inherent.reform.presentation.ui.UiBindings.local(open),
                  UiText.of(Component.literal("Edit value"))));
      assertEquals(0, callbacks.get());
      assertTrue(h.actions.isOpen());
    }
  }

  @Test
  void errorFallbackCannotSubstituteForRequiredActualFieldParts() {
    try (var h = new Host(directory)) {
      var baseline = h.scope.usage();
      var failed =
          assertThrows(
              PolicyRefusal.class,
              () ->
                  MountedUiTree.field(
                      h.scope,
                      (scope, parts) ->
                          Views.errored(
                              "boundary",
                              child -> {
                                throw new IllegalArgumentException("Broken field declaration");
                              },
                              (child, failure, reset) ->
                                  Views.text(
                                      "fallback",
                                      Component.literal("Unavailable"),
                                      Component.empty())),
                      h::parts));
      assertEquals("ui.missing_field_part", failed.report().issues().getFirst().code());
      assertEquals(baseline, h.scope.usage());
      assertTrue(h.actions.isOpen());
    }
  }

  @Test
  void surfaceKeepsOneSemanticControlAndLazilyRevealsTheOriginalInput() {
    try (var h = new Host(directory)) {
      var expanded = new AtomicReference<design.inherent.reform.presentation.ui.UiLocal<Boolean>>();
      var baseline = h.scope.usage();
      try (var tree =
          MountedUiTree.field(
              h.scope,
              (scope, parts) -> {
                var open =
                    scope.local(
                        new design.inherent.reform.presentation.ViewStateKey<>(
                            DocumentId.parse("example:native_open"), ValueTypes.bool()),
                        false);
                expanded.set(open);
                return Views.column(
                    "field",
                    List.of(
                        parts.label("label"),
                        parts.controlSurface(
                            "control",
                            Views.text(
                                "replacement", Component.literal("Choices"), Component.empty()),
                            design.inherent.reform.presentation.ui.UiBindings.local(open),
                            UiText.of(Component.literal("ID"))),
                        parts.feedback("feedback")));
              },
              h::parts)) {
        assertTrue(tree.failure().isEmpty());
        assertEquals(
            1,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.SURFACE)
                .count());
        assertEquals(
            0,
            tree.snapshot().stream().filter(row -> row.kind() == MountedUiTree.Kind.FIELD).count());
        expanded.get().replace(true);
        tree.refresh(true);
        assertTrue(tree.failure().isEmpty());
        assertEquals(
            1,
            tree.snapshot().stream().filter(row -> row.kind() == MountedUiTree.Kind.FIELD).count());
        expanded.get().replace(false);
        tree.refresh(true);
        assertEquals(
            0,
            tree.snapshot().stream().filter(row -> row.kind() == MountedUiTree.Kind.FIELD).count());
        assertFalse(h.actions.view().dirty());
      }
      assertEquals(baseline, h.scope.usage());
      assertTrue(h.actions.isOpen());
    }
  }

  @Test
  void completionRequiresTheSameVisibleNativeSlotAndDoesNotAdmitItsSourceDuringProjection() {
    try (var h = new Host(directory, true)) {
      var baseline = h.scope.usage();
      for (int invalid = 0; invalid < 3; invalid++) {
        final int mode = invalid;
        java.util.function.Supplier<MountedUiTree> mount =
            () ->
                MountedUiTree.field(
                    h.scope,
                    (scope, parts) -> {
                      var picker =
                          design.inherent.reform.presentation.ui.ReferencePicker.open(
                              scope,
                              h.actions,
                              DocumentId.parse("example:choices"),
                              () -> {
                                throw new AssertionError(
                                    "Collapsed/projected suggestions must not admit a source");
                              },
                              List.of(
                                  new design.inherent.reform.presentation.ui.PickerRole<String>(
                                      "value", FieldPath.ROOT)),
                              Map.of(),
                              design.inherent.reform.presentation.ui.ReferencePicker.Policy
                                  .STANDARD,
                              () -> 0L);
                      var completion =
                          new design.inherent.reform.minecraft.client.ui.CompletionParts(
                              picker.suggestions(
                                  design.inherent.reform.presentation.ui.ReferenceSuggestions.Policy
                                      .STANDARD),
                              UiText.of(Component.literal("Suggested IDs")),
                              4);
                      var open =
                          scope.local(
                              new design.inherent.reform.presentation.ViewStateKey<>(
                                  DocumentId.parse("example:completion_open"), ValueTypes.bool()),
                              mode == 0);
                      var surface =
                          (design.inherent.reform.minecraft.client.ui.ViewSpec.FieldSurface)
                              parts.controlSurface(
                                  "surface",
                                  Views.text("choices", Component.empty(), Component.empty()),
                                  design.inherent.reform.presentation.ui.UiBindings.local(open),
                                  UiText.of(Component.literal("Edit ID")),
                                  completion);
                      var orphan =
                          new design.inherent.reform.minecraft.client.ui.ViewSpec.FieldCompletion(
                              "orphan", surface.surface(), completion);
                      return Views.column(
                          "field",
                          List.of(
                              parts.label("label"),
                              mode == 2 ? orphan : surface,
                              mode == 1
                                  ? orphan
                                  : Views.text("empty", Component.empty(), Component.empty()),
                              parts.feedback("feedback")));
                    },
                    h::parts);
        if (mode == 0) {
          try (var tree = mount.get()) {
            assertTrue(tree.failure().isEmpty());
            assertEquals(
                1,
                tree.snapshot().stream()
                    .filter(row -> row.kind() == MountedUiTree.Kind.COMPLETION)
                    .count());
            assertEquals(
                1,
                tree.snapshot().stream()
                    .filter(row -> row.kind() == MountedUiTree.Kind.FIELD)
                    .count());
          }
        } else
          assertEquals(
              "ui.foreign_field_part",
              assertThrows(PolicyRefusal.class, mount::get).report().issues().getFirst().code());
        assertEquals(baseline, h.scope.usage());
        assertFalse(h.actions.view().dirty());
      }
    }
  }

  @Test
  void duplicateSurfaceOrOrphanNativeInputCannotReplaceTheRequiredFieldFamily() {
    try (var h = new Host(directory)) {
      var baseline = h.scope.usage();
      for (boolean orphan : List.of(false, true)) {
        var failure =
            assertThrows(
                PolicyRefusal.class,
                () ->
                    MountedUiTree.field(
                        h.scope,
                        (scope, parts) -> {
                          var open =
                              scope.local(
                                  new design.inherent.reform.presentation.ViewStateKey<>(
                                      DocumentId.parse("example:native_open"), ValueTypes.bool()),
                                  false);
                          var surface =
                              (design.inherent.reform.minecraft.client.ui.ViewSpec.FieldSurface)
                                  parts.controlSurface(
                                      "surface",
                                      Views.text("empty", Component.empty(), Component.empty()),
                                      design.inherent.reform.presentation.ui.UiBindings.local(open),
                                      UiText.of(Component.literal("ID")));
                          return Views.column(
                              "field",
                              List.of(
                                  parts.label("label"),
                                  orphan
                                      ? new design.inherent.reform.minecraft.client.ui.ViewSpec
                                          .NativeFieldInput("orphan", surface.surface())
                                      : surface,
                                  parts.control("duplicate"),
                                  parts.feedback("feedback")));
                        },
                        h::parts));
        assertEquals(
            orphan ? "ui.foreign_field_part" : "ui.duplicate_field_part",
            failure.report().issues().getFirst().code());
        assertEquals(baseline, h.scope.usage());
      }
    }
  }

  @Test
  void missingDuplicateAndForeignPartsRefuseBeforeAttachmentAndRefundChildAdmission() {
    try (var h = new Host(directory)) {
      var baseline = h.scope.usage();
      for (boolean duplicate : List.of(false, true)) {
        var failure =
            assertThrows(
                PolicyRefusal.class,
                () ->
                    MountedUiTree.field(
                        h.scope,
                        (scope, parts) ->
                            duplicate
                                ? Views.column(
                                    "bad",
                                    List.of(
                                        parts.label("label"),
                                        parts.control("one"),
                                        parts.control("two"),
                                        parts.feedback("error")))
                                : Views.text(
                                    "unrelated",
                                    Component.literal("No control"),
                                    Component.empty()),
                        h::parts));
        assertEquals(
            duplicate ? "ui.duplicate_field_part" : "ui.missing_field_part",
            failure.report().issues().getFirst().code());
        assertEquals(baseline, h.scope.usage());
        assertTrue(h.actions.isOpen());
      }
      var original = new AtomicReference<ClientFieldParts<?>>();
      try (var first =
          MountedUiTree.field(
              h.scope,
              (scope, parts) -> {
                original.set(parts);
                return parts.standard("root");
              },
              h::parts)) {
        var before = h.scope.usage();
        var failure =
            assertThrows(
                PolicyRefusal.class,
                () ->
                    MountedUiTree.field(
                        h.scope,
                        (scope, parts) ->
                            Views.column(
                                "foreign",
                                List.of(
                                    original.get().label("label"),
                                    parts.control("control"),
                                    parts.feedback("error"))),
                        h::parts));
        assertEquals("ui.foreign_field_part", failure.report().issues().getFirst().code());
        assertEquals(before, h.scope.usage());
        first.refresh(true);
        assertTrue(first.failure().isEmpty());
      }
      assertEquals(baseline, h.scope.usage());
      assertTrue(h.actions.isOpen());
    }
  }

  @Test
  void actualBindingIsSharedAndClosingPartsDoesNotCloseItsOwner() throws Exception {
    try (var h = new Host(directory)) {
      var reference = new AtomicReference<ClientFieldParts<?>>();
      var before = java.nio.file.Files.readAllBytes(h.path);
      try (var tree =
          MountedUiTree.field(
              h.scope,
              (scope, parts) -> {
                reference.set(parts);
                return parts.standard("root");
              },
              h::parts)) {
        var parts = reference.get();
        assertSame(h.actions.definition(), parts.binding().identity().definition());
        h.actions
            .edit(
                EntryPoint.GUI,
                new design.inherent.reform.edit.DraftEdit(
                    h.actions.view().snapshot().orElseThrow().target(FieldPath.ROOT),
                    new design.inherent.reform.edit.DraftEdit.SetRaw("changed")))
            .completion()
            .toCompletableFuture()
            .join();
        tree.refresh(false);
        assertEquals("changed", parts.state().snapshot().value().value().orElseThrow());
        assertFalse(tree.snapshot().isEmpty());
      }
      assertTrue(h.actions.isOpen());
      assertThrows(PolicyRefusal.class, () -> reference.get().state().snapshot());
      assertArrayEquals(before, java.nio.file.Files.readAllBytes(h.path));
    }
  }

  @Test
  void independentlyMountedFieldTreesCannotCollideInOneNativePanel() {
    try (var h = new Host(directory);
        var first =
            MountedUiTree.field(h.scope, (scope, parts) -> parts.standard("first"), h::parts);
        var second =
            MountedUiTree.field(h.scope, (scope, parts) -> parts.standard("second"), h::parts)) {
      var identities =
          first.snapshot().stream()
              .map(row -> row.node().id)
              .collect(java.util.stream.Collectors.toSet());
      assertTrue(
          second.snapshot().stream().noneMatch(row -> identities.contains(row.node().id)),
          "Field roots that share one native panel require independent native identities");
    }
  }

  @Test
  void optionCopiesRetainComponentsAndRefuseTwoControlAuthorities() {
    ClientFieldComponent component = (scope, parts) -> parts.standard("root");
    var options =
        new ClientFormOptions<String>(FormPresentation.EMPTY, Map.of())
            .withComponent(FieldPath.ROOT, component);
    assertSame(
        component,
        options
            .withDefaults(Component.literal("Defaults"), Component.empty())
            .components()
            .get(FieldPath.ROOT));
    assertThrows(
        IllegalArgumentException.class, () -> options.withControl(FieldPath.ROOT, binding -> null));
    assertThrows(
        IllegalArgumentException.class, () -> options.withComponent(FieldPath.ROOT, component));
  }

  @Test
  void typedEditorUsesTheOriginalBindingHistoryAndSource() throws Exception {
    try (var h = new Host(directory)) {
      var seen = new AtomicReference<ClientFieldParts<String>>();
      var before = java.nio.file.Files.readAllBytes(h.path);
      var component =
          new TypedFieldComponent<>(
              h.type,
              (scope, field) -> {
                seen.set(field);
                return field.standard("typed-field");
              });
      try (var tree = MountedUiTree.field(h.scope, component, h::parts)) {
        var field = seen.get();
        assertSame(h.type, field.binding().identity().type());
        assertSame(h.actions.definition(), field.binding().identity().definition());
        var result =
            field
                .binding()
                .edits()
                .invoke(
                    new design.inherent.reform.presentation.ui.FieldEdit.Typed<>("typed change"));
        var operation =
            assertInstanceOf(
                    design.inherent.reform.presentation.ui.UiActionResult.Pending.class, result)
                .operation();
        operation.completion().toCompletableFuture().join();
        tree.refresh(false);
        assertEquals("typed change", field.state().snapshot().value().value().orElseThrow());
        h.actions.undo(EntryPoint.GUI).completion().toCompletableFuture().join();
        tree.refresh(false);
        assertEquals("original", field.state().snapshot().value().value().orElseThrow());
      }
      assertTrue(h.actions.isOpen());
      assertArrayEquals(before, java.nio.file.Files.readAllBytes(h.path));
      assertThrows(PolicyRefusal.class, () -> seen.get().state().snapshot());
    }
  }

  @Test
  void equalShapeAndCodecDoNotAdmitAnotherFieldTypeOrInvokeTheFactory() {
    try (var h = new Host(directory)) {
      var calls = new java.util.concurrent.atomic.AtomicInteger();
      var component =
          new TypedFieldComponent<>(
              ValueTypes.text(128),
              (scope, field) -> {
                calls.incrementAndGet();
                return field.standard("wrong");
              });
      var baseline = h.scope.usage();
      assertThrows(
          IllegalArgumentException.class, () -> MountedUiTree.field(h.scope, component, h::parts));
      assertEquals(0, calls.get());
      assertEquals(baseline, h.scope.usage());
      assertTrue(h.actions.isOpen());
      assertFalse(h.actions.view().dirty());
    }
  }

  @Test
  void typedFactoryFailureReleasesItsPartialScopeWithoutRetiringTheOwner() {
    try (var h = new Host(directory)) {
      var cleaned = new java.util.concurrent.atomic.AtomicInteger();
      var component =
          new TypedFieldComponent<>(
              h.type,
              (scope, field) -> {
                scope.onRetire(cleaned::incrementAndGet);
                scope.local(
                    new design.inherent.reform.presentation.ViewStateKey<>(
                        DocumentId.parse("test:typed_partial"), ValueTypes.text(64)),
                    "owned");
                throw new IllegalStateException("fixture field construction failed");
              });
      var baseline = h.scope.usage();
      assertThrows(
          IllegalStateException.class, () -> MountedUiTree.field(h.scope, component, h::parts));
      assertEquals(1, cleaned.get());
      assertEquals(baseline, h.scope.usage());
      assertTrue(h.actions.isOpen());
      assertFalse(h.actions.view().dirty());
      try (var tree =
          MountedUiTree.field(
              h.scope,
              new TypedFieldComponent<>(h.type, (scope, field) -> field.standard("recovered")),
              h::parts)) {
        assertTrue(tree.failure().isEmpty());
      }
    }
  }

  @Test
  void typedRegistrationKeepsExistingFieldConflictsAndDoesNotRunTheFactory() {
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    var type = ValueTypes.text(128);
    ClientFieldEditor<String> factory =
        (scope, field) -> {
          calls.incrementAndGet();
          return field.standard("field");
        };
    var options =
        new ClientFormOptions<String>(FormPresentation.EMPTY, Map.of())
            .withFieldEditor(FieldPath.ROOT, type, factory);
    assertInstanceOf(TypedFieldComponent.class, options.components().get(FieldPath.ROOT));
    assertThrows(
        IllegalArgumentException.class,
        () -> options.withFieldEditor(FieldPath.ROOT, type, factory));
    assertThrows(
        IllegalArgumentException.class, () -> options.withControl(FieldPath.ROOT, binding -> null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ClientFormOptions<String>(FormPresentation.EMPTY, Map.of())
                .withControl(FieldPath.ROOT, binding -> null)
                .withFieldEditor(FieldPath.ROOT, type, factory));
    assertEquals(0, calls.get());
  }

  @Test
  void separateTypedChoicesHaveSeparateUndoBoundaries() {
    try (var h = new Host(directory)) {
      var seen = new AtomicReference<ClientFieldParts<String>>();
      try (var tree =
          MountedUiTree.field(
              h.scope,
              new TypedFieldComponent<>(
                  h.type,
                  (scope, field) -> {
                    seen.set(field);
                    return field.standard("choices");
                  }),
              h::parts)) {
        for (var choice : List.of("first choice", "second choice")) {
          var result =
              seen.get()
                  .binding()
                  .edits()
                  .invoke(new design.inherent.reform.presentation.ui.FieldEdit.Typed<>(choice));
          assertInstanceOf(
                  design.inherent.reform.presentation.ui.UiActionResult.Pending.class, result)
              .operation()
              .completion()
              .toCompletableFuture()
              .join();
          tree.refresh(false);
          assertEquals(choice, seen.get().state().snapshot().value().value().orElseThrow());
        }
        h.actions.undo(EntryPoint.GUI).completion().toCompletableFuture().join();
        tree.refresh(false);
        assertEquals(
            "first choice",
            seen.get().state().snapshot().value().value().orElseThrow(),
            "Undo one explicit typed choice must retain the previous choice");
        h.actions.undo(EntryPoint.GUI).completion().toCompletableFuture().join();
        tree.refresh(false);
        assertEquals("original", seen.get().state().snapshot().value().value().orElseThrow());
        for (var text : List.of("t", "typing")) {
          var result =
              seen.get()
                  .binding()
                  .edits()
                  .invoke(new design.inherent.reform.presentation.ui.FieldEdit.Raw<>(text));
          assertInstanceOf(
                  design.inherent.reform.presentation.ui.UiActionResult.Pending.class, result)
              .operation()
              .completion()
              .toCompletableFuture()
              .join();
          tree.refresh(false);
        }
        h.actions.undo(EntryPoint.GUI).completion().toCompletableFuture().join();
        tree.refresh(false);
        assertEquals(
            "original",
            seen.get().state().snapshot().value().value().orElseThrow(),
            "Original raw input must still coalesce into one typing step");
      }
    }
  }

  private static final class Host implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final design.inherent.reform.value.ValueType<String> type;
    final DocumentActions<String> actions;
    final UiScope scope;
    final Path path;
    boolean readable = true;

    Host(Path directory) {
      this(directory, false);
    }

    Host(Path directory, boolean reference) {
      type =
          reference
              ? ValueTypes.reference(ValueTypes.text(128), DocumentId.parse("example:choices"))
              : ValueTypes.text(128);
      path = directory.resolve("parts.json");
      var definition =
          new DocumentDefinition<>(DocumentId.parse("example:parts"), 1, type, () -> "original");
      var store =
          new JsonStore<>(
              definition,
              new OwnedFile(StorageBinding.relative(directory, "parts.json"), 8192, 4096),
              JsonStore.Format.NEW_ENVELOPE,
              new JsonLimits(8192, 32, 1024, 512, 64, 1024),
              DraftLimits.CONFIGURATION);
      var owner = new FileOwner<>(context, store, 16);
      var access = context.access(() -> readable, () -> true);
      var session = owner.open(access);
      session.initialize().toCompletableFuture().join();
      var actor =
          new EditorActor<>(
              context,
              session,
              definition,
              new JsonLimits(8192, 32, 1024, 512, 64, 1024),
              DraftLimits.CONFIGURATION,
              32);
      actions =
          new DocumentActions<>(context, access, actor, OperationScope.Limits.STANDARD, 262144);
      DocumentActions.result(actions.ensureLoaded(EntryPoint.GUI)).toCompletableFuture().join();
      scope = UiScope.borrow(context, UiLimits.STANDARD);
    }

    ClientFieldParts<String> parts(UiScope root) {
      return parts(root, null);
    }

    ClientFieldParts<String> parts(UiScope root, ClientControlAdapter adapter) {
      return new ClientFieldParts<>(
          root,
          FieldBinding.bind(root, actions, FieldPath.ROOT, type),
          UiText.of(Component.literal("Actual field")),
          UiText.of(Component.literal("Help")),
          List::of,
          List::of,
          Optional::empty,
          null,
          adapter);
    }

    @Override
    public void close() {
      actions.close();
      context.close();
    }
  }
}
