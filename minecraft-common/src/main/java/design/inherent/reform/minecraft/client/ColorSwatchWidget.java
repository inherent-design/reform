package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.ColorDisplay;
import net.minecraft.network.chat.Component;

/** Cached display bytes only; paint never reads or converts the owner value. */
final class ColorSwatchWidget extends NativeColorSwatch {
  private Integer argb;

  ColorSwatchWidget() {
    super(Component.translatableWithFallback("reform.color.swatch", "Display swatch"));
    active = false;
  }

  void synchronize(ColorDisplay.Projection projection) {
    argb = projection == null ? null : projection.swatchArgb();
    setMessage(
        Component.translatableWithFallback(
            projection == null
                ? "reform.color.swatch_unavailable"
                : projection.displayClipped()
                    ? "reform.color.swatch_clipped"
                    : "reform.color.swatch",
            projection == null
                ? "Display swatch unavailable"
                : projection.displayClipped()
                    ? "Display swatch: clipped to the display range; stored values unchanged"
                    : "Display swatch"));
  }

  @Override
  protected void paint(FormCanvas canvas) {
    for (int x = 0; x < getWidth(); x += 5)
      for (int y = 0; y < getHeight(); y += 5)
        canvas.fill(
            getX() + x,
            getY() + y,
            getX() + Math.min(x + 5, getWidth()),
            getY() + Math.min(y + 5, getHeight()),
            ((x / 5 + y / 5) & 1) == 0 ? 0xff777777 : 0xffaaaaaa);
    if (argb != null) canvas.fill(getX(), getY(), getRight(), getBottom(), argb);
  }
}
