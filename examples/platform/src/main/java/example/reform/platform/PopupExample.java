package example.reform.platform;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A page, dialog, and anchored popover borrowing one accepted subject. */
public final class PopupExample {
  private final ManagedScreen page;
  private SubjectForms.Form<String> subject;

  private PopupExample(ClientRegistration registration, Screen parent) {
    page =
        ClientReform.using(registration)
            .screens()
            .create(
                parent,
                Component.literal("Name"),
                scope -> {
                  subject =
                      SubjectForms.of(
                          scope,
                          DocumentId.parse("example:popup_name"),
                          ValueTypes.text(64),
                          "Player",
                          ui ->
                              ui.text(
                                      "name",
                                      ValueTypes.text(64),
                                      new UiLens<>(value -> value, (before, value) -> value))
                                  .label(text("Name")));
                  var anchor = PopupAnchor.create(scope);
                  return Views.column(
                      "page",
                      Views.text(
                          "accepted",
                          text("Accepted name"),
                          UiText.from(subject.value(), Component::literal)),
                      Views.action(
                          "dialog",
                          Component.literal("Edit name"),
                          command(scope, () -> show(PopupOptions.dialog()))),
                      Views.anchor(
                          "options-anchor",
                          anchor,
                          Views.action(
                              "popover",
                              Component.literal("Name options"),
                              command(scope, () -> show(PopupOptions.popover(anchor))))));
                });
  }

  /** Return screen() from a native menu factory, or call open() for a guarded explicit entry. */
  public static ManagedScreen create(ClientRegistration registration, Screen parent) {
    return new PopupExample(registration, parent).page;
  }

  private void show(PopupOptions options) {
    page.popups().show(Component.literal("Edit name"), this::body, options);
  }

  private ViewSpec body(PopupContext popup) {
    return Views.column(
        "body",
        subject.content(),
        Views.action("done", Component.literal("Done"), popup.closeCommand()));
  }

  private static UiText text(String value) {
    return UiText.of(Component.literal(value));
  }

  private static UiCommand<Void> command(UiScope scope, Runnable effect) {
    return new UiCommand<>() {
      public UiAvailability availability() {
        scope.requireCurrent();
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        scope.requireCurrent();
        effect.run();
        return new UiActionResult.Applied();
      }
    };
  }
}
