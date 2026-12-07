package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class SegmentedChoiceTest {
  private static final ValueType<Integer> TYPE = ValueTypes.integer(0, 9);

  private static UiText text(String value) {
    return UiText.of(Component.literal(value));
  }

  private static List<ControlChoice<Integer>> choices() {
    return java.util.stream.IntStream.range(0, 4)
        .mapToObj(i -> new ControlChoice<>("v" + i, text("" + i), i))
        .toList();
  }

  private static OwnerContext owner() {
    return new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
  }

  @Test
  void pendingOperationDoesNotSelectUntilTheOriginalOwnerPublishes() {
    try (var owner = owner();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD);
        var access = owner.access(() -> true, () -> true);
        var operations =
            new design.inherent.reform.operation.OperationScope(
                owner, access, design.inherent.reform.operation.OperationScope.Limits.STANDARD)) {
      var value =
          scope.local(new ViewStateKey<>(DocumentId.parse("test:pending_segment"), TYPE), 1);
      var completion = new java.util.concurrent.CompletableFuture<Integer>();
      var descriptor =
          new design.inherent.reform.operation.OperationDescriptor<Integer, Integer>(
              DocumentId.parse("test:segment_request"),
              TYPE,
              OwnerContext.Right.WRITE,
              Set.of(design.inherent.reform.operation.OperationDescriptor.Effect.EDIT_DRAFT),
              Set.of(design.inherent.reform.operation.OperationDescriptor.EntryPoint.GUI));
      operations.register(
          descriptor,
          (execution, next) ->
              completion.thenApply(
                  ignored -> {
                    value.replace(next);
                    return next;
                  }));
      operations.freeze();
      var binding =
          new UiBinding<Integer>() {
            public UiRead<Integer> value() {
              return value;
            }

            public UiCommand<Integer> changes() {
              return new UiCommand<>() {
                public UiAvailability availability() {
                  scope.requireCurrent();
                  return UiAvailability.READY;
                }

                public UiActionResult invoke(Integer next) {
                  return new UiActionResult.Pending(
                      operations.submit(
                          descriptor,
                          design.inherent.reform.operation.OperationDescriptor.EntryPoint.GUI,
                          next));
                }
              };
            }
          };
      var parts = new SegmentedChoiceParts<>(text("Limit"), text(""), TYPE, binding, choices());
      var result = parts.changes().invoke("v2");
      assertInstanceOf(UiActionResult.Pending.class, result);
      assertEquals(Optional.of("v1"), scope.project(parts.dependencies(), parts::selected));
      completion.complete(2);
      assertEquals(Optional.of("v2"), scope.project(parts.dependencies(), parts::selected));
    }
  }

  @Test
  void originalAcceptedValueAndCommandOwnSelectionIncludingRefusalAndUnknownValues() {
    var retired = new AtomicReference<UiCommand<String>>();
    try (var owner = owner();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var value = scope.local(new ViewStateKey<>(DocumentId.parse("test:segments"), TYPE), 1);
      var ready = new AtomicBoolean(true);
      var calls = new AtomicInteger();
      var binding =
          new UiBinding<Integer>() {
            public UiRead<Integer> value() {
              return value;
            }

            public UiCommand<Integer> changes() {
              return new UiCommand<>() {
                public UiAvailability availability() {
                  scope.requireCurrent();
                  return ready.get()
                      ? UiAvailability.READY
                      : UiAvailability.blocked("test.blocked", "Unavailable");
                }

                public UiActionResult invoke(Integer next) {
                  scope.requireCurrent();
                  calls.incrementAndGet();
                  if (next == 3)
                    return new UiActionResult.Refused(
                        new PolicyRefusal("test.refused", "Keep the original").report(),
                        Optional.empty());
                  value.replace(next);
                  return new UiActionResult.Applied();
                }
              };
            }
          };
      var parts =
          new SegmentedChoiceParts<>(
              text("Missing"), text("Choose a limit"), TYPE, binding, choices());
      assertEquals(Optional.of("v1"), scope.project(parts.dependencies(), parts::selected));
      assertInstanceOf(UiActionResult.Applied.class, parts.changes().invoke("v2"));
      assertEquals(2, value.snapshot().value());
      assertInstanceOf(UiActionResult.Refused.class, parts.changes().invoke("v3"));
      assertEquals(Optional.of("v2"), scope.project(parts.dependencies(), parts::selected));
      assertInstanceOf(UiActionResult.Refused.class, parts.changes().invoke("unknown"));
      ready.set(false);
      assertInstanceOf(UiActionResult.Refused.class, parts.changes().invoke("v0"));
      assertEquals(2, calls.get());
      value.replace(9);
      assertEquals(Optional.empty(), scope.project(parts.dependencies(), parts::selected));
      retired.set(parts.changes());
    }
    assertThrows(PolicyRefusal.class, () -> retired.get().invoke("v0"));
  }

  @Test
  void declarationRejectsAmbiguousOrUnboundedChoicesAndAdmitsTheFocusFallback() {
    var unavailable =
        new UiBinding<Integer>() {
          public UiRead<Integer> value() {
            throw new AssertionError("No reads during declaration");
          }

          public UiCommand<Integer> changes() {
            throw new AssertionError("No commands during declaration");
          }
        };
    var parts = new SegmentedChoiceParts<>(text("Limit"), text(""), TYPE, unavailable, choices());
    assertNotNull(
        new ViewSpec.FocusRegion("group", "limit", List.of(Views.segmentedChoice("limit", parts))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new SegmentedChoiceParts<>(
                text("Limit"), text(""), TYPE, unavailable, List.of(choices().getFirst())));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new SegmentedChoiceParts<>(
                text("Limit"),
                text(""),
                TYPE,
                unavailable,
                List.of(choices().getFirst(), choices().getFirst())));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new SegmentedChoiceParts<>(
                text("Limit"),
                text(""),
                TYPE,
                unavailable,
                List.of(choices().getFirst(), new ControlChoice<>("other", text("Other"), 0))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new SegmentedChoiceParts<>(
                text("Limit"),
                text(""),
                TYPE,
                unavailable,
                List.of(
                    choices().getFirst(), new ControlChoice<>("invalid", text("Invalid"), 10))));
  }

  @Test
  void nativeKeysPointerAndResizeUseAuthoritativeReadbackWithoutWrapOrOptimisticSelection() {
    var widget = new ChoiceListWidget(Component.literal("Limit"));
    var data =
        new ChoiceListData(
            "row",
            java.util.stream.IntStream.range(0, 4)
                .mapToObj(i -> new ChoiceListData.Item("v" + i, "" + i, "", true))
                .toList(),
            OptionalLong.of(4));
    var accepted = new AtomicReference<>(Optional.of("v1"));
    var calls = new ArrayList<String>();
    widget.prepareSegments(
        data,
        accepted.get(),
        ClientTheme.standard(),
        key -> {
          calls.add(key);
          if (!key.equals("v3")) accepted.set(Optional.of(key)); // Actual owner refuses 3.
          widget.observe(data, accepted.get(), accepted.get().map(Set::of).orElse(Set.of()));
        });
    widget.setX(10);
    widget.setY(10);
    widget.setWidth(160);
    widget.setFocused(true);
    assertTrue(widget.listKey(InputConstants.KEY_RIGHT));
    assertEquals(Optional.of("v2"), widget.observedActive());
    widget.listKey(InputConstants.KEY_END);
    assertEquals(Optional.of("v2"), widget.observedActive());
    widget.listKey(InputConstants.KEY_HOME);
    widget.listKey(InputConstants.KEY_LEFT);
    assertEquals(Optional.of("v0"), widget.observedActive());
    assertEquals(List.of("v2", "v3", "v0"), calls);
    assertFalse(widget.listKey(InputConstants.KEY_RIGHT, false, true));
    assertFalse(widget.listKey(InputConstants.KEY_DOWN));
    widget.setWidth(100);
    widget.assignedViewportHeight();
    assertTrue(widget.listClick(74, 19, InputConstants.MOUSE_BUTTON_LEFT));
    assertEquals(Optional.of("v2"), widget.observedActive());
    assertFalse(widget.listClick(20, 19, InputConstants.MOUSE_BUTTON_RIGHT));
    assertTrue(widget.listNarration().getString().contains("2"));
    assertTrue(widget.listUsage().getString().contains("Home"));
    int count = calls.size();
    widget.detach();
    widget.listKey(InputConstants.KEY_HOME);
    assertEquals(count, calls.size());
    widget.clear();
    assertEquals(Optional.empty(), widget.observedActive());
  }
}
