package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.mixin.MultilineBufferAccessor;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.value.ValueShape;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.network.chat.Component;

/** One native multiline buffer, synchronized through the actual field's existing raw input. */
final class MultilineFieldControl implements ClientControlAdapter.TextInput {
  private ClientControlAdapter.Binding binding;
  private final MultiLineEditBox widget;
  private final Font font;
  private final int padding, height;
  private int lastWidth, allowance;
  private boolean synchronizing, closed;

  MultilineFieldControl(ClientControlAdapter.Binding binding, int lines) {
    if (!(binding.shape() instanceof ValueShape.Scalar scalar)
        || scalar.kind() != ValueShape.ScalarKind.TEXT)
      throw new IllegalArgumentException("Multiline input requires an actual text scalar");
    this.binding = binding;
    font = Minecraft.getInstance().font;
    height = lines * font.lineHeight + 8;
    lastWidth = Math.max(80, binding.nativeControl().getWidth());
    widget =
        NativeMultilineFactory.create(
            font, lastWidth, height, binding.label(), binding.state().theme());
    padding = lastWidth - ((MultilineBufferAccessor) buffer()).reform$width();
    listen();
    widget.setTooltip(
        Tooltip.create(
            Component.translatableWithFallback(
                "reform.ui.multiline_help",
                "Enter adds a line. Tab moves focus. Save stays explicit.")));
    synchronize(binding.state());
  }

  private NativeMultilineAccess access() {
    return (NativeMultilineAccess) widget;
  }

  private MultilineTextField buffer() {
    return access().reform$buffer();
  }

  ClientControlAdapter.Control contribution() {
    return new ClientControlAdapter.Control(
        widget,
        new FormGeometry.Size(lastWidth, height),
        this::synchronize,
        () -> Optional.of(selection()),
        this::close,
        Optional.of(this));
  }

  private void current() {
    if (closed) throw new IllegalStateException("This multiline field input is retired");
  }

  public String raw() {
    current();
    return buffer().value();
  }

  public ClientControlAdapter.Selection selection() {
    current();
    return new ClientControlAdapter.Selection(
        buffer().cursor(), ((MultilineBufferAccessor) buffer()).reform$anchor());
  }

  private void listen() {
    buffer().setCursorListener(access()::reform$revealCaret);
    buffer()
        .setValueListener(
            raw -> {
              if (!synchronizing && !closed) binding.editRaw(raw);
            });
  }

  private void select(ClientControlAdapter.Selection selection) {
    buffer().setSelecting(false);
    buffer().seekCursor(Whence.ABSOLUTE, Math.min(selection.anchor(), buffer().value().length()));
    buffer().setSelecting(true);
    buffer().seekCursor(Whence.ABSOLUTE, Math.min(selection.cursor(), buffer().value().length()));
    buffer().setSelecting(false);
  }

  public void present(String raw, ClientControlAdapter.Selection selection) {
    current();
    boolean prior = synchronizing;
    synchronizing = true;
    try {
      buffer().setCharacterLimit(Math.max(allowance, raw.length()));
      buffer().setValue(raw);
      select(selection);
    } finally {
      synchronizing = prior;
    }
  }

  private void synchronize(ClientControlAdapter.State state) {
    current();
    allowance = state.maximumCharacters();
    if (widget.getWidth() != lastWidth) {
      var raw = raw();
      var selection = selection();
      buffer().setValueListener(ignored -> {});
      access()
          .reform$buffer(new MultilineTextField(font, Math.max(1, widget.getWidth() - padding)));
      lastWidth = widget.getWidth();
      listen();
      present(raw, selection);
    }
    buffer().setCharacterLimit(Math.max(allowance, state.raw().length()));
    if (!raw().equals(state.raw()))
      present(
          state.raw(),
          state
              .selection()
              .orElse(
                  new ClientControlAdapter.Selection(state.raw().length(), state.raw().length())));
    widget.active = state.editable();
  }

  private void close() {
    if (closed) return;
    widget.active = false;
    widget.visible = false;
    buffer().setValueListener(ignored -> {});
    buffer().setCursorListener(() -> {});
    buffer().setValue("");
    binding = null;
    closed = true;
  }
}
