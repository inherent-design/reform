package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.SubjectForms;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

/** Typed capture declaration. Construction opens no source, editor, or native view. */
public abstract sealed class PreviewSource<S> {
  private PreviewSource() {}

  abstract ClientGraphicSource<S> provider();

  abstract PreviewController<?, S> controller(
      UiScope scope, ClientGraphicHost host, SubjectForms.Form<S> subjects, Component title);

  public static <S> PreviewSource<S> loaded(ClientLoadedGraphicProvider<S> provider) {
    return new Loaded<>(Objects.requireNonNull(provider));
  }

  public static <T, S> PreviewSource<S> draft(
      ClientEditor<T> editor, ClientGraphicProvider<T, S> provider) {
    return draft(editor, provider, ignored -> {});
  }

  /**
   * Configure existing typed picker/audition bindings once; this grants no new source authority.
   */
  public static <T, S> PreviewSource<S> draft(
      ClientEditor<T> editor,
      ClientGraphicProvider<T, S> provider,
      Consumer<PreviewController<T, S>> configure) {
    return new Draft<>(
        Objects.requireNonNull(editor),
        Objects.requireNonNull(provider),
        Objects.requireNonNull(configure));
  }

  private static final class Loaded<S> extends PreviewSource<S> {
    private final ClientLoadedGraphicProvider<S> provider;

    Loaded(ClientLoadedGraphicProvider<S> provider) {
      this.provider = provider;
    }

    ClientGraphicSource<S> provider() {
      return provider;
    }

    PreviewController<?, S> controller(
        UiScope scope, ClientGraphicHost host, SubjectForms.Form<S> subjects, Component title) {
      return PreviewController.loaded(
          scope, host, provider, subjects, title, PreviewController.Automatic.SUBJECT_PROPOSALS);
    }
  }

  private static final class Draft<T, S> extends PreviewSource<S> {
    private final ClientEditor<T> editor;
    private final ClientGraphicProvider<T, S> provider;
    private final Consumer<PreviewController<T, S>> configure;

    Draft(
        ClientEditor<T> editor,
        ClientGraphicProvider<T, S> provider,
        Consumer<PreviewController<T, S>> configure) {
      this.editor = editor;
      this.provider = provider;
      this.configure = configure;
    }

    ClientGraphicSource<S> provider() {
      return provider;
    }

    PreviewController<?, S> controller(
        UiScope scope, ClientGraphicHost host, SubjectForms.Form<S> subjects, Component title) {
      var controller =
          PreviewController.open(
              scope,
              editor,
              host,
              provider,
              subjects,
              title,
              PreviewController.Automatic.SUBJECT_PROPOSALS);
      try {
        configure.accept(controller);
        return controller;
      } catch (RuntimeException | Error failed) {
        controller.close();
        throw failed;
      }
    }
  }
}
