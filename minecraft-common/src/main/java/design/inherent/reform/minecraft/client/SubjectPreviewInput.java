package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.SubjectForms;
import design.inherent.reform.minecraft.client.ui.SubjectPresentation;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;

/** One immutable subject request with provenance from the original gesture coordinator. */
final class SubjectPreviewInput<S> {
  private final SubjectForms.Form<S> form;
  private final SubjectPresentation basis;
  private final S subject;

  private SubjectPreviewInput(SubjectForms.Form<S> form, SubjectPresentation basis, S subject) {
    this.form = form;
    this.basis = basis;
    this.subject = subject;
  }

  static <S> SubjectPreviewInput<S> capture(UiScope scope, SubjectForms.Form<S> form) {
    return scope.project(
        List.of(form.presentation(), form.displayValue()),
        () ->
            new SubjectPreviewInput<>(
                form,
                form.presentation().snapshot().value(),
                form.type().freeze(form.displayValue().snapshot().value())));
  }

  S subject() {
    return form.type().freeze(subject);
  }

  boolean current() {
    return form.presentation().snapshot().value().retains(basis);
  }
}
