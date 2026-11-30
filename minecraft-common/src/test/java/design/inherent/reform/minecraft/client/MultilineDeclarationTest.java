package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.value.ValueTypes;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class MultilineDeclarationTest {
  @Test
  void finiteOfferRejectsUnboundedAndUnusableHeightsBeforeAnyNativeFactory() {
    for (int lines : new int[] {-1, 0, 1, 17, Integer.MAX_VALUE})
      assertThrows(IllegalArgumentException.class, () -> ClientControlAdapter.multiline(lines));
    assertNotNull(ClientControlAdapter.multiline(2));
    assertNotNull(ClientControlAdapter.multiline(16));
  }

  @Test
  void wrongFieldKindRefusesBeforeReadingStateOrCreatingAnyWidget() {
    var binding =
        new ClientControlAdapter.Binding(
            FieldPath.ROOT.field("count"),
            ValueTypes.integer(1, 64).shape(),
            Component.literal("Count"),
            null,
            () -> {
              throw new AssertionError("Refused factory read field state");
            },
            raw -> {
              throw new AssertionError("Refused factory edited its owner");
            },
            Optional::empty);
    assertThrows(
        IllegalArgumentException.class, () -> ClientControlAdapter.multiline(4).create(binding));
  }
}
