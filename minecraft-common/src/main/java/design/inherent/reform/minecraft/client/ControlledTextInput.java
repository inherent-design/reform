package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiTextBuffer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/**
 * Native buffer mechanics shared by both game seams. Domain state lives in the declared binding.
 */
abstract class ControlledTextInput extends FormEditBox implements NativeCapturedInput {
  Consumer<UiTextBuffer> changed = ignored -> {};
  Consumer<PolicyRefusal> refused = ignored -> {};
  Runnable submit = () -> {};
  Runnable interrupted = () -> {};
  Supplier<Boolean> discard = () -> false;
  java.util.function.IntPredicate step = ignored -> false;
  private int mutationDepth;
  private boolean synchronizing;

  ControlledTextInput(Font font, Component label) {
    super(font, 0, 0, 180, 20, label);
  }

  final UiTextBuffer buffer() {
    return new UiTextBuffer(getValue(), getCursorPosition(), selection());
  }

  final void synchronize(UiTextBuffer value) {
    NativeTextAdmission.display(value, maximumCharacters());
    synchronizing = true;
    try {
      if (!getValue().equals(value.text())) super.setValue(value.text());
      if (getCursorPosition() != value.caret()) super.setCursorPosition(value.caret());
      if (selection() != value.anchor()) super.setHighlightPos(value.anchor());
    } finally {
      synchronizing = false;
    }
  }

  final boolean nativeEvent(Supplier<Boolean> action) {
    mutationDepth++;
    try {
      return action.get();
    } finally {
      finishMutation();
    }
  }

  final void nativeEvent(Runnable action) {
    mutationDepth++;
    try {
      action.run();
    } finally {
      finishMutation();
    }
  }

  private void finishMutation() {
    mutationDepth--;
    if (mutationDepth == 0 && !synchronizing && changed != null) changed.accept(buffer());
  }

  @Override
  public void insertText(String input) {
    if (!acceptsInput()) return;
    // Refuse the whole insertion before the game filters or truncates it into different text.
    try {
      NativeTextAdmission.insert(buffer(), input, maximumCharacters());
    } catch (PolicyRefusal refusal) {
      refused.accept(refusal);
      return;
    }
    nativeEvent(() -> super.insertText(input));
  }

  @Override
  public void deleteCharsToPos(int position) {
    nativeEvent(() -> super.deleteCharsToPos(position));
  }

  @Override
  public void setCursorPosition(int position) {
    nativeEvent(() -> super.setCursorPosition(position));
  }

  @Override
  public void setHighlightPos(int position) {
    nativeEvent(() -> super.setHighlightPos(position));
  }

  @Override
  public boolean cancelCapturedInteraction() {
    interrupted.run(); // Keep raw text; interruption is not an explicit discard or Undo.
    return false;
  }

  @Override
  public boolean escapeCapturedInteraction() {
    return discard.get();
  }

  final void suspend() {
    try {
      interrupted.run();
    } finally {
      changed = ignored -> {};
      refused = ignored -> {};
      submit = () -> {};
      interrupted = () -> {};
      discard = () -> false;
      step = ignored -> false;
    }
  }
}
