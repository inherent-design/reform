package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class OptionalFieldCaptionsTest {
  @Test
  void nestedMembershipGetsItsOwnContextInsteadOfDuplicatingTheParentActionName() {
    var inner = ValueTypes.optional(ValueTypes.text(32), ValueShape.OptionalEncoding.NULL_OR_VALUE);
    var outer = new ValueShape.OptionalValue<>(inner, ValueShape.OptionalEncoding.SINGLETON_LIST);
    var parent = Component.literal("Second");
    var child = SettingsView.optionalValueLabel(outer, parent);
    assertEquals("Second value", child.getString());
    assertNotEquals(parent.getString() + ": Use empty", child.getString() + ": Use empty");
    assertEquals("Second", parent.getString());
  }

  @Test
  void plainOptionalKeepsItsDeclaredCaptionAndExistingObjectIdentity() {
    for (var encoding : ValueShape.OptionalEncoding.values()) {
      var plain = new ValueShape.OptionalValue<>(ValueTypes.text(32), encoding);
      var caption = Component.literal("Description").withStyle(ChatFormatting.BOLD);
      assertSame(caption, SettingsView.optionalValueLabel(plain, caption));
      assertTrue(caption.getStyle().isBold());
    }
  }

  @Test
  void nestedContextRetainsTheStyledCaptionWithoutMutatingIt() {
    var inner =
        ValueTypes.optional(ValueTypes.text(32), ValueShape.OptionalEncoding.SINGLETON_LIST);
    var outer = new ValueShape.OptionalValue<>(inner, ValueShape.OptionalEncoding.SINGLETON_LIST);
    var caption = Component.literal("Details").withStyle(ChatFormatting.BOLD);
    var child = SettingsView.optionalValueLabel(outer, caption);
    assertEquals("Details value", child.getString());
    assertEquals("Details", caption.getString());
    assertTrue(caption.getStyle().isBold());
  }
}
