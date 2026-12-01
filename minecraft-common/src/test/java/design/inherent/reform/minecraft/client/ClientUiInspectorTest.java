package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Actual mounted model/projection paths, not native input or paint qualification. */
class ClientUiInspectorTest {
  private static OwnerContext host() {
    var thread = Thread.currentThread();
    return new OwnerContext(
        Runnable::run,
        Runnable::run,
        () -> {
          if (Thread.currentThread() != thread) throw new IllegalStateException("Wrong thread");
        },
        OwnerContext.Limits.STANDARD);
  }

  private static MountedUiTree target(OwnerContext owner, int rows, AtomicInteger projected) {
    return target(owner, rows, projected, new AtomicInteger());
  }

  private static MountedUiTree target(
      OwnerContext owner, int rows, AtomicInteger projected, AtomicInteger invoked) {
    return MountedUiTree.open(
        ClientViewContext.borrow(owner),
        UiLimits.STANDARD,
        (scope, unused) -> {
          var privateValue =
              scope.local(
                  new ViewStateKey<>(DocumentId.parse("private:field"), ValueTypes.text(128)),
                  "private raw input");
          var content = new ArrayList<ViewSpec>();
          for (int i = 0; i < rows; i++) {
            content.add(
                Views.text(
                    "private-key-" + i,
                    UiText.of(Component.literal("Private caption")),
                    UiText.from(
                        privateValue,
                        value -> {
                          projected.incrementAndGet();
                          return Component.literal(value);
                        })));
          }
          content.add(
              Views.action(
                  "private-command",
                  UiText.of(Component.literal("Private action")),
                  UiText.of(Component.literal("Private help")),
                  new UiCommand<>() {
                    public UiAvailability availability() {
                      return UiAvailability.READY;
                    }

                    public UiActionResult invoke(Void ignored) {
                      invoked.incrementAndGet();
                      return new UiActionResult.Applied();
                    }
                  }));
          return Views.column("private-root", content);
        },
        "fixed");
  }

  private static MountedUiTree inspector(
      OwnerContext owner, ClientUiInspector.Target target, ClientUiInspector.Options options) {
    return MountedUiTree.open(
        ClientViewContext.borrow(owner),
        UiLimits.STANDARD,
        ClientUiInspector.component(options),
        target);
  }

  private static UiCommand<Void> command(MountedUiTree tree, String id) {
    return tree.snapshot().stream()
        .map(row -> row.node().spec)
        .filter(spec -> spec instanceof ViewSpec.Action action && action.key().equals(id))
        .map(spec -> ((ViewSpec.Action) spec).command())
        .findFirst()
        .orElseThrow();
  }

  private static String reading(MountedUiTree tree) {
    return String.join(
        "\n",
        tree.snapshot().stream()
            .map(row -> row.label().getString() + "\n" + row.body().getString())
            .toList());
  }

  @Test
  void onlyExplicitCaptureEntersTargetPagingAndClearNeverInvokeItsCommandsOrFactories() {
    var projections = new AtomicInteger();
    var invocations = new AtomicInteger();
    try (var owner = host();
        var original = target(owner, 60, projections, invocations)) {
      int originalProjections = projections.get();
      var calls = new AtomicInteger();
      var panel =
          inspector(
              owner,
              limits -> {
                calls.incrementAndGet();
                return Optional.of(original.inspect(limits));
              },
              ClientUiInspector.Options.STANDARD);
      try {
        var capture = command(panel, "capture");
        for (int i = 0; i < 5; i++) {
          assertTrue(capture.availability().available());
          panel.refresh(true);
          panel.readingContent();
          reading(panel);
        }
        assertEquals(0, calls.get());
        assertFalse(reading(panel).contains("Node "));
        assertInstanceOf(UiActionResult.Applied.class, capture.invoke(null));
        panel.refresh(false);
        assertEquals(1, calls.get());
        var text = reading(panel);
        assertTrue(text.contains("Historical metadata"));
        assertTrue(text.contains("locally attached false"));
        for (var secret :
            List.of(
                "Private caption",
                "private raw input",
                "private-key-",
                "private:field",
                "Private action",
                "Private help")) assertFalse(text.contains(secret));
        var next = command(panel, "next");
        assertTrue(next.availability().available());
        assertInstanceOf(UiActionResult.Applied.class, next.invoke(null));
        panel.refresh(false);
        assertTrue(reading(panel).contains("Page 2 of"));
        assertEquals(1, calls.get());
        assertInstanceOf(UiActionResult.Applied.class, command(panel, "clear").invoke(null));
        panel.refresh(false);
        assertTrue(reading(panel).contains("No inspection captured"));
        assertEquals(1, calls.get());
        panel
            .scope()
            .project(
                List.of(),
                () -> {
                  assertInstanceOf(UiActionResult.Refused.class, capture.invoke(null));
                  return null;
                });
        assertEquals(1, calls.get(), "Pure phases cannot enter the capture callback");
        panel.close();
        assertInstanceOf(UiActionResult.Refused.class, capture.invoke(null));
        assertEquals(1, calls.get());
        assertEquals(0, panel.scope().usage().stateBytes());
        assertEquals(0, panel.scope().usage().scopes());
        assertEquals(originalProjections, projections.get());
        assertEquals(0, invocations.get());
      } finally {
        panel.close();
      }
    }
  }

  @Test
  void originalReadLossWithdrawsDisplayRestorationNeedsNewCaptureAndTargetCloseStillRefuses() {
    var readable = new AtomicBoolean(true);
    var calls = new AtomicInteger();
    var projections = new AtomicInteger();
    try (var owner = host()) {
      var original = target(owner, 2, projections);
      try (var panel =
          inspector(
              owner,
              limits -> {
                calls.incrementAndGet();
                return Optional.of(
                    original.inspect(
                        limits,
                        original
                            .scope()
                            .captureDisclosure(
                                () -> {
                                  if (!readable.get())
                                    throw new PolicyRefusal(
                                        "example.read_lost", "Read unavailable");
                                })));
              },
              ClientUiInspector.Options.STANDARD)) {
        int before = projections.get();
        var capture = command(panel, "capture");
        assertInstanceOf(UiActionResult.Applied.class, capture.invoke(null));
        panel.refresh(false);
        assertTrue(reading(panel).contains("Historical metadata"));
        assertEquals(before, projections.get());
        readable.set(false);
        assertFalse(
            reading(panel).contains("Historical metadata"),
            "Withdrawal applies before another refresh");
        panel.refresh(false);
        readable.set(true);
        panel.refresh(false);
        assertFalse(reading(panel).contains("Historical metadata"));
        assertEquals(1, calls.get());
        assertInstanceOf(UiActionResult.Applied.class, capture.invoke(null));
        panel.refresh(false);
        assertTrue(reading(panel).contains("Historical metadata"));
        assertEquals(2, calls.get());
        original.close();
        assertFalse(reading(panel).contains("Historical metadata"));
        assertTrue(panel.isOpen());
        assertInstanceOf(UiActionResult.Refused.class, capture.invoke(null));
        panel.refresh(false);
        assertFalse(reading(panel).contains("Historical metadata"));
        assertEquals(before, projections.get());
      }
    }
  }

  @Test
  void oversizedEmptyAndSelfContainingCapturesRefuseWithoutPartialMetadataOrHistory() {
    try (var owner = host();
        var original = target(owner, 30, new AtomicInteger());
        var small =
            inspector(
                owner,
                limits -> Optional.of(original.inspect(limits)),
                new ClientUiInspector.Options(UiInspectionSnapshot.Limits.STANDARD, 1024));
        var empty =
            inspector(owner, limits -> Optional.empty(), ClientUiInspector.Options.STANDARD)) {
      var refused =
          assertInstanceOf(UiActionResult.Refused.class, command(small, "capture").invoke(null));
      assertEquals("ui.inspection_payload_exceeded", refused.report().issues().getFirst().code());
      small.refresh(false);
      assertFalse(reading(small).contains("Historical metadata"));
      var absent =
          assertInstanceOf(UiActionResult.Refused.class, command(empty, "capture").invoke(null));
      assertEquals("ui.inspection_target_absent", absent.report().issues().getFirst().code());
      var itself = new AtomicReference<MountedUiTree>();
      try (var panel =
          inspector(
              owner,
              limits -> Optional.of(itself.get().inspect(limits)),
              ClientUiInspector.Options.STANDARD)) {
        itself.set(panel);
        for (int i = 0; i < 4; i++) {
          var recursive =
              assertInstanceOf(
                  UiActionResult.Refused.class, command(panel, "capture").invoke(null));
          assertEquals("ui.inspection_recursive", recursive.report().issues().getFirst().code());
          panel.refresh(false);
          assertFalse(reading(panel).contains("Historical metadata"));
        }
      }
    }
  }

  @Test
  void emptyAndDirectionalPageFeedbackAgreeWithTheActualCapture() {
    try (var owner = host();
        var original = target(owner, 60, new AtomicInteger());
        var panel =
            inspector(
                owner,
                limits -> Optional.of(original.inspect(limits)),
                ClientUiInspector.Options.STANDARD)) {
      var previous = command(panel, "previous");
      var next = command(panel, "next");
      assertFalse(reading(panel).contains("Page 1 of"));
      assertEquals(
          "ui.inspection_no_capture", previous.availability().report().issues().getFirst().code());
      assertEquals(
          "ui.inspection_no_capture", next.availability().report().issues().getFirst().code());
      assertInstanceOf(UiActionResult.Applied.class, command(panel, "capture").invoke(null));
      panel.refresh(false);
      assertEquals(
          "This is the first page of this capture.",
          previous.availability().report().issues().getFirst().fallback());
      assertTrue(next.availability().available());
      for (int i = 0; i < 64 && next.availability().available(); i++) {
        assertInstanceOf(UiActionResult.Applied.class, next.invoke(null));
        panel.refresh(false);
      }
      assertFalse(next.availability().available());
      assertEquals(
          "This is the last page of this capture.",
          next.availability().report().issues().getFirst().fallback());
      assertTrue(previous.availability().available());
      assertInstanceOf(UiActionResult.Applied.class, command(panel, "clear").invoke(null));
      panel.refresh(false);
      assertFalse(reading(panel).contains("Page 1 of"));
      assertEquals(
          "ui.inspection_no_capture", next.availability().report().issues().getFirst().code());
    }
  }

  @Test
  void failedReplacementWithdrawsPriorDetailsWithoutExposingThePrivateCause() {
    var fail = new AtomicBoolean();
    var failure = new IllegalStateException("private target cause");
    try (var owner = host();
        var original = target(owner, 2, new AtomicInteger());
        var panel =
            inspector(
                owner,
                limits -> {
                  if (fail.get()) throw failure;
                  return Optional.of(original.inspect(limits));
                },
                ClientUiInspector.Options.STANDARD)) {
      var capture = command(panel, "capture");
      assertInstanceOf(UiActionResult.Applied.class, capture.invoke(null));
      panel.refresh(false);
      assertTrue(reading(panel).contains("Historical metadata"));
      fail.set(true);
      var refused = assertInstanceOf(UiActionResult.Refused.class, capture.invoke(null));
      assertTrue(refused.cause().isEmpty());
      assertFalse(refused.report().toString().contains("private target cause"));
      panel.refresh(false);
      assertFalse(reading(panel).contains("Historical metadata"));
      assertFalse(reading(panel).contains("private target cause"));
    }
  }
}
