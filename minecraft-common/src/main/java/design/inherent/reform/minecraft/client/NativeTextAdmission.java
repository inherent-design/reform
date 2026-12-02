package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiTextBuffer;
import java.util.Objects;
import net.minecraft.util.StringUtil;

/** Admission before native filtering/truncation; the caller retains the complete prior buffer. */
final class NativeTextAdmission {
  static void display(UiTextBuffer value, int maximum) {
    allowance(maximum);
    if (value.text().length() > maximum
        || !StringUtil.filterText(value.text()).equals(value.text()))
      throw new PolicyRefusal(
          "ui.text_unrepresentable",
          "This native single-line control cannot represent that exact text.");
  }

  static void insert(UiTextBuffer current, String input, int maximum) {
    Objects.requireNonNull(input);
    allowance(maximum);
    int selected = Math.abs(current.caret() - current.anchor());
    if ((long) current.text().length() - selected + input.length() > maximum)
      throw new PolicyRefusal(
          "ui.text_limit",
          "Nothing was inserted. The complete text exceeds this control's allowance.");
    if (!StringUtil.filterText(input).equals(input))
      throw new PolicyRefusal(
          "ui.text_characters",
          "Nothing was inserted. This single-line control cannot preserve those characters.");
  }

  private static void allowance(int maximum) {
    if (maximum < 1 || maximum > 4096)
      throw new IllegalArgumentException("Invalid single-line text allowance");
  }

  private NativeTextAdmission() {}
}
