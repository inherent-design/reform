package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.UiBody;
import design.inherent.reform.minecraft.client.ui.UiComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Declare screens on the admitted client thread after startup; creation does not open a screen. */
public interface ManagedScreens {
  <P> ManagedScreen create(Screen parent, Component title, UiComponent<P> body, P props);

  ManagedScreen create(Screen parent, Component title, UiBody body);

  <P> ManagedScreen create(
      Screen parent, Component title, UiComponent<P> body, P props, ManagedScreenOptions options);

  ManagedScreen create(Screen parent, Component title, UiBody body, ManagedScreenOptions options);
}
