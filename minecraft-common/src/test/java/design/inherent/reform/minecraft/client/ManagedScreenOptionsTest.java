package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.presentation.ui.UiLimits;
import org.junit.jupiter.api.Test;

class ManagedScreenOptionsTest {
  @Test
  void optionChangesReturnIndependentImmutablePackets() {
    var standard = ManagedScreenOptions.standard();
    var theme = ClientTheme.standard();
    var changed = standard.withTheme(theme).withLimits(UiLimits.STANDARD);
    assertNotSame(standard, changed);
    assertSame(theme, changed.theme());
    assertSame(UiLimits.STANDARD, standard.limits());
    assertThrows(NullPointerException.class, () -> standard.withTheme(null));
    assertThrows(NullPointerException.class, () -> standard.withLimits(null));
  }
}
