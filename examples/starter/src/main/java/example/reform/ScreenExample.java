package example.reform;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ClientReform;
import design.inherent.reform.minecraft.client.ManagedScreen;
import design.inherent.reform.minecraft.client.ui.SubjectForms;
import design.inherent.reform.minecraft.client.ui.UiBody;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A screen without a document, file, or settings editor. */
public final class ScreenExample {
  public static ManagedScreen create(ClientReform client, Screen parent) {
    var host = new ManagedScreen[1];
    UiBody body =
        scope -> {
          var enabled =
              SubjectForms.of(
                  scope,
                  DocumentId.parse("reform_example:screen_state"),
                  ValueTypes.bool(),
                  false,
                  List.of(
                      new SubjectForms.Toggle<Boolean>(
                          "enabled",
                          UiText.of(Component.translatable("example.screen.enabled")),
                          UiText.of(Component.translatable("example.screen.enabled.help")),
                          new UiLens<>(value -> value, (before, value) -> value))));
          return Views.column(
              "content",
              enabled.content(),
              Views.text(
                  "state",
                  UiText.of(Component.translatable("example.screen.state")),
                  UiText.from(
                      enabled.value(),
                      value ->
                          Component.translatable(
                              value ? "example.screen.on" : "example.screen.off"))),
              Views.action(
                  "child",
                  Component.translatable("example.screen.child"),
                  command(
                      () ->
                          host[0].openChild(
                              ignored -> {
                                var child = new ManagedScreen[1];
                                child[0] =
                                    client
                                        .screens()
                                        .create(
                                            host[0].screen(),
                                            Component.translatable("example.screen.child"),
                                            childScope ->
                                                Views.column(
                                                    "child",
                                                    Views.text(
                                                        "help",
                                                        Component.translatable(
                                                            "example.screen.child"),
                                                        Component.translatable(
                                                            "example.screen.child.help")),
                                                    Views.action(
                                                        "back",
                                                        Component.translatable("gui.back"),
                                                        command(
                                                            () -> {
                                                              child[0].back();
                                                              return new UiActionResult.Applied();
                                                            }))));
                                return child[0].screen();
                              }))),
              Views.action(
                  "back",
                  Component.translatable("gui.back"),
                  command(
                      () -> {
                        host[0].back();
                        return new UiActionResult.Applied();
                      })));
        };
    host[0] = client.screens().create(parent, Component.translatable("example.screen.title"), body);
    return host[0];
  }

  private static UiCommand<Void> command(Supplier<UiActionResult> action) {
    return new UiCommand<>() {
      public List<UiRead<?>> dependencies() {
        return List.of();
      }

      public UiAvailability availability() {
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        return action.get();
      }
    };
  }

  private ScreenExample() {}
}
