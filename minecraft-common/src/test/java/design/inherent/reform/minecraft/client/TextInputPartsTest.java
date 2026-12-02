package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.TextInputParts;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Mounted source/readiness boundaries only; no actual native text input claim. */
class TextInputPartsTest {
  private static <T> UiReadKey<T> key(String id) {
    return new UiReadKey<>(
        DocumentId.parse(id),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        4096,
        ignored -> 256L);
  }

  @Test
  void unavailableAuthoringDoesNotWithdrawReadableSelectableText() {
    assertReadableWithUnavailableAuthoring(false);
  }

  @Test
  void deniedAuthoringReadDoesNotWithdrawTheIndependentReadableText() {
    assertReadableWithUnavailableAuthoring(true);
  }

  private static void assertReadableWithUnavailableAuthoring(boolean editingReadDenied) {
    var readable = new AtomicBoolean(true);
    var grant =
        UiDisclosure.capture(
            () -> {
              if (!readable.get()) throw new PolicyRefusal("owner.private", "Text is unavailable.");
            });
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var valueKey = TextInputPartsTest.<UiTextBuffer.State<String>>key("test:raw_text");
                var value =
                    scope.observe(
                        valueKey,
                        new UiRead<>() {
                          public UiObservation<UiTextBuffer.State<String>> snapshot() {
                            return new UiObservation.Available<>(
                                valueKey.capture(
                                    new UiTextBuffer.State<>(
                                        "original:1", new UiTextBuffer("00042", 2, 5))),
                                1);
                          }

                          public UiDisclosure disclosure() {
                            return grant;
                          }
                        });
                var denied =
                    new PolicyRefusal("owner.read_only", "The original owner is unavailable.");
                var editKey = TextInputPartsTest.<UiAvailability>key("test:editing");
                var editGrant =
                    UiDisclosure.capture(
                        () -> {
                          if (editingReadDenied) throw denied;
                        });
                var editing =
                    scope.observe(
                        editKey,
                        new UiRead<>() {
                          public UiObservation<UiAvailability> snapshot() {
                            return editingReadDenied
                                ? new UiObservation.Available<>(
                                    editKey.capture(UiAvailability.READY), 1)
                                : new UiObservation.Unavailable<>(
                                    denied.report(), Optional.empty(), 1);
                          }

                          public UiDisclosure disclosure() {
                            return editGrant;
                          }
                        });
                UiCommand<UiTextBuffer.Change<String>> changes =
                    new UiCommand<>() {
                      public List<UiRead<?>> dependencies() {
                        return List.of(value);
                      }

                      public UiAvailability availability() {
                        return UiAvailability.READY;
                      }

                      public UiActionResult invoke(UiTextBuffer.Change<String> change) {
                        throw new AssertionError("Mounting cannot mutate a buffer or owner");
                      }
                    };
                UiCommand<Void> submit =
                    new UiCommand<>() {
                      public List<UiRead<?>> dependencies() {
                        return List.of(editing);
                      }

                      public UiAvailability availability() {
                        return editing.snapshot().value();
                      }

                      public UiActionResult invoke(Void ignored) {
                        throw new AssertionError("No submit while mounting");
                      }
                    };
                return Views.focusRegion(
                    "entry",
                    "time",
                    List.of(
                        Views.textInput(
                            "time",
                            new TextInputParts<>(
                                UiText.of(Component.literal("Time (ticks)")),
                                UiText.of(Component.literal("Enter an exact authored tick.")),
                                value,
                                changes,
                                editing,
                                submit,
                                Optional.empty(),
                                () -> {},
                                32))));
              },
              "fixed")) {
        assertTrue(tree.failure().isEmpty());
        var row =
            tree.snapshot().stream()
                .filter(r -> r.kind() == MountedUiTree.Kind.TEXT_INPUT)
                .findFirst()
                .orElseThrow();
        assertEquals("Time (ticks)", row.label().getString());
        assertTrue(row.availability().available());
        assertTrue(row.disclosure().allowed());
        readable.set(false);
        assertFalse(row.disclosure().allowed());
        tree.refresh(true);
        assertTrue(
            tree.snapshot().stream().noneMatch(r -> r.kind() == MountedUiTree.Kind.TEXT_INPUT));
        readable.set(true);
        assertFalse(row.disclosure().allowed(), "Restoring permission cannot revive old raw text");
      }
      assertTrue(owner.isOpen());
    }
  }
}
