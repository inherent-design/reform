package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.FieldRef;
import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** Author once in the original presentation root, independently of placement and native reflow. */
@FunctionalInterface
public interface PopupBody {
  ViewSpec build(PopupContext context);

  /** One authored description and its explicitly borrowed canonical field parts. */
  record Content(ViewSpec view, List<ClientFieldParts<?>> fields) {
    public Content {
      Objects.requireNonNull(view);
      if (fields.size() > 256)
        throw new IllegalArgumentException("At most 256 popup fields are admitted");
      fields = List.copyOf(fields);
      if (new java.util.HashSet<>(fields).size() != fields.size())
        throw new IllegalArgumentException("Declare each popup field part once");
    }
  }

  /** Called once by the host before measurement; never called from painting or reflow. */
  default Content materialize(PopupContext context) {
    return new Content(build(context), List.of());
  }

  static PopupBody compose(Function<PopupContext, Content> factory) {
    Objects.requireNonNull(factory);
    return new PopupBody() {
      public ViewSpec build(PopupContext context) {
        return factory.apply(context).view();
      }

      public Content materialize(PopupContext context) {
        return Objects.requireNonNull(factory.apply(context));
      }
    };
  }

  /**
   * Reuse one retained editor's original scalar field, validation, history, and native input. Enter
   * through that editor's declared auxiliary screen. Structural and adapted native editors retain
   * their full-page navigation and refuse this borrowing path before mounting.
   */
  static <T, V> PopupBody field(ClientEditor<T> editor, FieldRef<T, V> field) {
    return field(editor, field, (scope, parts) -> parts.standard("field"));
  }

  static <T, V> PopupBody field(
      ClientEditor<T> editor, FieldRef<T, V> field, ClientFieldEditor<V> component) {
    Objects.requireNonNull(editor);
    Objects.requireNonNull(field);
    Objects.requireNonNull(component);
    return compose(
        context -> {
          var parts = editor.field(context.scope(), field);
          return new Content(component.build(context.scope(), parts), List.of(parts));
        });
  }

  /**
   * Authored order of original scalar controls. No new editor opens; field borrowing rules apply.
   */
  static <T> PopupBody fields(ClientEditor<T> editor, List<? extends FieldRef<T, ?>> fields) {
    Objects.requireNonNull(editor);
    var declared = List.copyOf(fields);
    if (declared.isEmpty() || declared.size() > 256)
      throw new IllegalArgumentException("Declare one to 256 original fields");
    return compose(
        context -> {
          var parts = new java.util.ArrayList<ClientFieldParts<?>>();
          var views = new java.util.ArrayList<ViewSpec>();
          for (var field : declared) {
            var current = editor.field(context.scope(), field);
            parts.add(current);
            views.add(current.standard("field-" + (parts.size() - 1)));
          }
          return new Content(Views.column("fields", views), parts);
        });
  }

  /** Inputs copied during construction; dynamic controls still declare their own reads. */
  default List<UiRead<?>> dependencies() {
    return List.of();
  }

  /** Optional originating branch; the host still owns only its new child presentation. */
  default Optional<UiScope> lifetime() {
    return Optional.empty();
  }

  static PopupBody scoped(UiScope lifetime, PopupBody body) {
    Objects.requireNonNull(lifetime);
    Objects.requireNonNull(body);
    return new PopupBody() {
      public ViewSpec build(PopupContext context) {
        return body.build(context);
      }

      public Content materialize(PopupContext context) {
        return body.materialize(context);
      }

      public List<UiRead<?>> dependencies() {
        return body.dependencies();
      }

      public Optional<UiScope> lifetime() {
        return Optional.of(lifetime);
      }
    };
  }

  static PopupBody withInputs(
      List<? extends UiRead<?>> inputs, Function<PopupContext, ViewSpec> body) {
    var captured = List.<UiRead<?>>copyOf(inputs);
    Objects.requireNonNull(body);
    return new PopupBody() {
      public ViewSpec build(PopupContext context) {
        return body.apply(context);
      }

      public List<UiRead<?>> dependencies() {
        return captured;
      }
    };
  }
}
