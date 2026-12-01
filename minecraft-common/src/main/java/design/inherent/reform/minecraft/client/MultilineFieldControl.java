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
import net.minecraft.util.StringUtil;

/** One native multiline buffer, synchronized through the actual field's existing raw input. */
final class MultilineFieldControl implements ClientControlAdapter.TextInput {
  private ClientControlAdapter.Binding binding;
  private final MultiLineEditBox widget;
  private final Font font;
  private final int padding, height;
  private int lastWidth, allowance;
  private boolean synchronizing, closed;

  MultilineFieldControl(ClientControlAdapter.Binding binding, int lines) {
    this(binding, lines, false);
  }

  MultilineFieldControl(ClientControlAdapter.Binding binding, int lines, boolean customJson) {
    boolean supported =
        customJson
            ? binding.shape() instanceof ValueShape.Custom
            : binding.shape() instanceof ValueShape.Scalar scalar
                && scalar.kind() == ValueShape.ScalarKind.TEXT;
    if (!supported)
      throw new IllegalArgumentException(
          customJson
              ? "Custom JSON input requires an actual custom value"
              : "Multiline input requires an actual text scalar");
    this.binding = binding;
    font = Minecraft.getInstance().font;
    height = lines * font.lineHeight + 8;
    lastWidth = Math.max(80, binding.nativeControl().getWidth());
    widget =
        NativeMultilineFactory.create(
            font, lastWidth, height, binding.label(), binding.state().theme());
    padding = lastWidth - ((MultilineBufferAccessor) buffer()).reform$width();
    access().reform$buffer(new BoundedTextField(font, Math.max(1, lastWidth - padding)));
    listen();
    access().reform$onResize(this::rewrap);
    widget.setTooltip(
        Tooltip.create(
            Component.translatableWithFallback(
                customJson ? "reform.ui.custom_json_help" : "reform.ui.multiline_help",
                customJson
                    ? "Edit JSON for this custom value. Enter adds a line. Tab moves focus. Save stays explicit."
                    : "Enter adds a line. Tab moves focus. Save stays explicit.")));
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
    rewrap();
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

  private void rewrap() {
    current();
    if (widget.getWidth() != lastWidth) {
      var raw = raw();
      var selection = selection();
      double scroll = NativeMultilineFactory.scroll(widget);
      buffer().setValueListener(ignored -> {});
      access().reform$buffer(new BoundedTextField(font, Math.max(1, widget.getWidth() - padding)));
      lastWidth = widget.getWidth();
      listen();
      present(raw, selection);
      // Geometry must not reveal an offscreen caret or discard a deliberately scrolled view.
      // The native setter clamps the retained pixel offset to its new content range.
      NativeMultilineFactory.scroll(widget, scroll);
    }
  }

  /** Native filtering and mutation, with selection-aware UTF-16 insertion allowance. */
  private static final class BoundedTextField extends MultilineTextField {
    BoundedTextField(Font font, int width) {
      super(font, width);
    }

    private int boundary(long requested, int direction) {
      int at = (int) Math.max(0, Math.min(value().length(), requested));
      if (at > 0
          && at < value().length()
          && Character.isHighSurrogate(value().charAt(at - 1))
          && Character.isLowSurrogate(value().charAt(at))) at += direction < 0 ? -1 : 1;
      return at;
    }

    @Override
    public void seekCursor(Whence whence, int offset) {
      long requested =
          switch (whence) {
            case ABSOLUTE -> offset;
            case RELATIVE -> (long) cursor() + offset;
            case END -> (long) value().length() + offset;
          };
      super.seekCursor(Whence.ABSOLUTE, boundary(requested, Long.compare(requested, cursor())));
    }

    @Override
    public void deleteText(int direction) {
      super.deleteText(
          hasSelection() ? direction : boundary((long) cursor() + direction, direction) - cursor());
    }

    @Override
    public void insertText(String text) {
      int limit = characterLimit();
      int selected = getSelectedText().length();
      int remaining = Math.max(0, limit - (value().length() - selected));
      String filtered = StringUtil.filterText(text, true);
      int end = Math.min(remaining, filtered.length());
      if (end > 0
          && end < filtered.length()
          && Character.isHighSurrogate(filtered.charAt(end - 1))
          && Character.isLowSurrogate(filtered.charAt(end))) end--;
      // An insertion that cannot fit one complete code point must not erase selected text.
      if (!filtered.isEmpty() && end == 0) return;
      try {
        // The pinned native method subtracts the full current value, including the selection.
        // Credit that range for this insertion only, then keep native filtering/callbacks.
        setCharacterLimit((int) Math.min(Integer.MAX_VALUE, (long) limit + selected));
        super.insertText(filtered.substring(0, end));
      } finally {
        setCharacterLimit(limit);
      }
    }
  }

  private void close() {
    if (closed) return;
    widget.active = false;
    widget.visible = false;
    access().reform$onResize(() -> {});
    buffer().setValueListener(ignored -> {});
    buffer().setCursorListener(() -> {});
    buffer().setValue("");
    binding = null;
    closed = true;
  }
}
