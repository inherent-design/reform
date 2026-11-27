package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.UiLayout;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class MeasuredCompositionTest {
  @Test
  void rectangularClipKeepsLogicalOrderAndBorrowedActionThroughUnrelatedUpdates() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var local = new AtomicReference<UiLocal<String>>();
      var calls = new AtomicInteger();
      var command =
          new UiCommand<Void>() {
            public UiAvailability availability() {
              return UiAvailability.READY;
            }

            public UiActionResult invoke(Void ignored) {
              calls.incrementAndGet();
              return new UiActionResult.Applied();
            }
          };
      var frame = new UiLayout.Frame(UiLayout.Offer.fixed(100), 0, UiLayout.Alignment.START);
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                local.set(
                    scope.local(
                        new ViewStateKey<>(DocumentId.parse("test:clip"), ValueTypes.text(32)),
                        "first"));
                return Views.column(
                    "root",
                    List.of(
                        Views.clip(
                            "outside",
                            Views.frame(
                                "inner-frame",
                                frame,
                                Views.text(
                                    "first", Component.literal("First"), Component.empty()))),
                        Views.frame(
                            "outer-frame",
                            frame,
                            Views.clip(
                                "inside",
                                Views.action(
                                    "action",
                                    UiText.of(Component.literal("Second")),
                                    UiText.of(Component.empty()),
                                    command)))));
              },
              "fixed")) {
        assertEquals(
            List.of(
                MountedUiTree.Kind.LAYOUT_CLIP,
                MountedUiTree.Kind.LAYOUT_FRAME,
                MountedUiTree.Kind.LAYOUT_FRAME,
                MountedUiTree.Kind.LAYOUT_CLIP),
            tree.snapshot().stream()
                .map(MountedUiTree.Row::kind)
                .filter(
                    k ->
                        k == MountedUiTree.Kind.LAYOUT_CLIP || k == MountedUiTree.Kind.LAYOUT_FRAME)
                .toList());
        assertEquals(
            List.of("First", "Second"),
            tree.snapshot().stream()
                .map(row -> row.label().getString())
                .filter(s -> !s.isBlank())
                .toList());
        var action =
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow();
        local.get().replace("second");
        tree.refresh(false);
        assertSame(
            action,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow());
        assertEquals(0, calls.get());
        assertTrue(tree.failure().isEmpty());
      }
    }
  }

  @Test
  void clipRequiresContentAndDoesNotReplaceIntrinsicActionOrViewportParts() {
    var content = Views.text("text", Component.literal("Text"), Component.empty());
    var clip = Views.clip("clip", content);
    assertThrows(NullPointerException.class, () -> Views.clip("missing", null));
    assertThrows(NullPointerException.class, () -> Views.clip("missing-insets", null, content));
    var insets = new UiLayout.Insets(3, 7, 11, 13);
    assertEquals(insets, ((ViewSpec.Clip) Views.clip("inset", insets, content)).insets());
    assertThrows(IllegalArgumentException.class, () -> Views.clip(" ", content));
    assertThrows(IllegalArgumentException.class, () -> Views.actions("actions", List.of(clip)));
    assertThrows(
        IllegalArgumentException.class,
        () -> Views.viewport("viewport", UiLayout.Offer.fixed(80), clip));
  }

  @Test
  void backgroundsKeepWrapperThemeOrderAndOriginalControlAndReadingIdentity() {
    var role = design.inherent.reform.presentation.ThemeValues.Role.SURFACE_FORM;
    var patch = design.inherent.reform.presentation.ThemePatch.empty().set(role, 0xff123456);
    var calls = new AtomicInteger();
    var command =
        new UiCommand<Void>() {
          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(Void ignored) {
            calls.incrementAndGet();
            return new UiActionResult.Applied();
          }
        };
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var cell = new AtomicReference<UiLocal<String>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                cell.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("test:decoration"), ValueTypes.text(32)),
                        "first"));
                var content =
                    Views.column(
                        "content",
                        List.of(
                            Views.text(
                                "caption", Component.literal("Painted content"), Component.empty()),
                            Views.action(
                                "action",
                                UiText.of(Component.literal("Run")),
                                UiText.of(Component.empty()),
                                command)));
                return Views.background(
                    "outer",
                    role,
                    Views.theme("color", patch, Views.background("inner", role, content)));
              },
              "fixed")) {
        var rows = tree.snapshot();
        var paint =
            rows.stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.LAYOUT_BACKGROUND)
                .toList();
        assertEquals(2, paint.size());
        assertEquals(
            role.libraryDefault(),
            paint.get(0).node().theme(ClientTheme.standard()).values().value(role));
        assertEquals(
            0xff123456, paint.get(1).node().theme(ClientTheme.standard()).values().value(role));
        assertEquals(
            List.of("Painted content"),
            tree.readingContent().entries().stream().map(UiReadingContent.Entry::title).toList());
        var action =
            rows.stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow();
        cell.get().replace("second");
        tree.refresh(false);
        assertSame(
            action,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow());
        assertEquals(0, calls.get());
        assertTrue(tree.failure().isEmpty());
      }
    }
  }

  @Test
  void decorativeBackgroundRequiresAColorAndDoesNotMasqueradeAsAnIntrinsicPart() {
    var content = Views.text("text", Component.literal("Text"), Component.empty());
    var role = design.inherent.reform.presentation.ThemeValues.Role.SURFACE_FORM;
    var background = Views.background("background", role, content);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.background(
                "invalid",
                design.inherent.reform.presentation.ThemeValues.Role.SPACE_CONTENT,
                content));
    assertThrows(NullPointerException.class, () -> Views.background("missing", null, content));
    assertThrows(
        IllegalArgumentException.class, () -> Views.actions("actions", List.of(background)));
    assertThrows(
        IllegalArgumentException.class,
        () -> Views.viewport("viewport", UiLayout.Offer.fixed(80), background));
  }

  @Test
  void paddingRemainsAnOrderedScopeWithoutEnteringOrReplacingItsChildAction() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var local = new AtomicReference<UiLocal<String>>();
      var calls = new AtomicInteger();
      var command =
          new UiCommand<Void>() {
            public UiAvailability availability() {
              return UiAvailability.READY;
            }

            public UiActionResult invoke(Void ignored) {
              calls.incrementAndGet();
              return new UiActionResult.Applied();
            }
          };
      var frame = new UiLayout.Frame(UiLayout.Offer.fixed(100), 0, UiLayout.Alignment.START);
      var edges = new UiLayout.Insets(3, 7, 11, 13);
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                local.set(
                    scope.local(
                        new ViewStateKey<>(DocumentId.parse("test:padding"), ValueTypes.text(32)),
                        "first"));
                return Views.column(
                    "root",
                    List.of(
                        Views.padding(
                            "outside",
                            edges,
                            Views.frame(
                                "inner-frame",
                                frame,
                                Views.text(
                                    "first", Component.literal("First"), Component.empty()))),
                        Views.frame(
                            "outer-frame",
                            frame,
                            Views.padding(
                                "inside",
                                edges,
                                Views.action(
                                    "action",
                                    UiText.of(Component.literal("Second")),
                                    UiText.of(Component.empty()),
                                    command)))));
              },
              "fixed")) {
        assertEquals(
            List.of("First", "Second"),
            tree.snapshot().stream()
                .map(row -> row.label().getString())
                .filter(s -> !s.isBlank())
                .toList());
        assertEquals(
            2,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.LAYOUT_PADDING)
                .count());
        assertEquals(
            2,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.LAYOUT_FRAME)
                .count());
        var before =
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow();
        local.get().replace("second");
        tree.refresh(false);
        assertSame(
            before,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow());
        assertEquals(0, calls.get());
        assertTrue(tree.failure().isEmpty());
      }
    }
  }

  @Test
  void paddingIsGeometryRatherThanATransparentIntrinsicActionPart() {
    var action =
        Views.action(
            "action",
            UiText.of(Component.literal("Action")),
            UiText.of(Component.empty()),
            new UiCommand<Void>() {
              public UiAvailability availability() {
                throw new AssertionError("No command entry");
              }

              public UiActionResult invoke(Void ignored) {
                throw new AssertionError("No command entry");
              }
            });
    var padded = Views.padding("padding", UiLayout.Insets.all(8), action);
    assertThrows(IllegalArgumentException.class, () -> Views.actions("parts", List.of(padded)));
    assertThrows(
        IllegalArgumentException.class,
        () -> Views.viewport("viewport", UiLayout.Offer.fixed(80), padded));
    assertThrows(NullPointerException.class, () -> Views.padding("padding", null, action));
  }

  @Test
  void boundedRowsAndGridsRejectBeforeCopyAndKeepDeclaredCellsUnique() {
    var excessive =
        new java.util.AbstractList<ViewSpec>() {
          public int size() {
            return 65;
          }

          public ViewSpec get(int index) {
            throw new AssertionError("Reject oversized rows before visiting children");
          }
        };
    assertThrows(
        IllegalArgumentException.class, () -> Views.row("row", new UiLayout.Row(0, 0), excessive));
    var grid =
        new design.inherent.reform.presentation.UiGrid.Grid(
            List.of(design.inherent.reform.presentation.UiGrid.Track.fixed(20)), 1, 0, 0);
    var label = Views.text("same", Component.literal("Choice"), Component.empty());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.grid(
                "grid",
                grid,
                List.of(Views.cell(0, 0, 1, 1, label), Views.cell(0, 0, 1, 1, label))));
    assertThrows(
        IllegalArgumentException.class,
        () -> Views.grid("grid", grid, List.of(Views.cell(0, 0, 1, 2, label))));
  }

  @Test
  void wrappersKeepReadingOrderAndDoNotReplaceUnchangedActionProjection() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var cell = new AtomicReference<UiLocal<String>>();
      var calls = new AtomicInteger();
      var action =
          new UiCommand<Void>() {
            public UiAvailability availability() {
              return UiAvailability.READY;
            }

            public UiActionResult invoke(Void ignored) {
              calls.incrementAndGet();
              return new UiActionResult.Applied();
            }
          };
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                cell.set(
                    scope.local(
                        new ViewStateKey<>(DocumentId.parse("test:unrelated"), ValueTypes.text(64)),
                        "first"));
                return Views.browser(
                    "browser",
                    8,
                    16,
                    List.of(
                        Views.frame(
                            "choices",
                            new UiLayout.Frame(
                                UiLayout.Offer.flexible(80, 160), 8, UiLayout.Alignment.START),
                            Views.text(
                                "label",
                                Component.literal("Available profiles"),
                                Component.empty())),
                        Views.frame(
                            "preview",
                            new UiLayout.Frame(
                                UiLayout.Offer.flexible(80, 220), 8, UiLayout.Alignment.START),
                            Views.action(
                                "prepare",
                                UiText.of(Component.literal("Prepare preview")),
                                UiText.of(Component.empty()),
                                action))));
              },
              "fixed")) {
        var before =
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow();
        assertEquals(
            List.of("Available profiles", "Prepare preview"),
            tree.snapshot().stream()
                .map(row -> row.label().getString())
                .filter(text -> !text.isEmpty())
                .toList());
        cell.get().replace("second");
        tree.refresh(false);
        var after =
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow();
        assertSame(before, after, "Geometry wrappers do not change a command's declared inputs");
        assertEquals(0, calls.get(), "Mounting/projecting/reading layout must not invoke actions");
        assertTrue(tree.failure().isEmpty());
      }
    }
  }
}
