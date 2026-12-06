package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.definition.Schema;
import design.inherent.reform.minecraft.client.ClientEditor;
import design.inherent.reform.operation.DocumentActions;
import design.inherent.reform.presentation.ui.*;
import java.util.Objects;
import java.util.function.BiFunction;
import net.minecraft.network.chat.Component;

/** Exact-schema condition over a complete field observation; it grants no source or edit rights. */
public final class FieldCondition<T> {
  public record Evaluation(
      UiRead<Boolean> available, UiRead<Boolean> matches, UiRead<Component> feedback) {}

  private final Schema<T> schema;
  private final BiFunction<UiScope, DocumentActions<T>, Evaluation> backend;
  private final BiFunction<UiScope, ClientEditor<T>, Evaluation> frontend;

  FieldCondition(
      Schema<T> schema,
      BiFunction<UiScope, DocumentActions<T>, Evaluation> backend,
      BiFunction<UiScope, ClientEditor<T>, Evaluation> frontend) {
    this.schema = Objects.requireNonNull(schema);
    this.backend = Objects.requireNonNull(backend);
    this.frontend = Objects.requireNonNull(frontend);
  }

  public Schema<T> schema() {
    return schema;
  }

  public Evaluation observe(UiScope scope, ClientEditor<T> editor) {
    require(editor.actions().schema());
    return allocated(scope, child -> frontend.apply(child, editor));
  }

  /**
   * Pure non-native observation; an enclosing native form uses its actual input frontend instead.
   */
  public Evaluation observe(UiScope scope, DocumentActions<T> actions) {
    require(actions.schema());
    return allocated(scope, child -> backend.apply(child, actions));
  }

  private Evaluation allocated(
      UiScope parent, java.util.function.Function<UiScope, Evaluation> factory) {
    var child = parent.child();
    try {
      return factory.apply(child);
    } catch (RuntimeException | Error failed) {
      try {
        child.close();
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != failed) failed.addSuppressed(cleanup);
      }
      throw failed;
    }
  }

  private void require(Schema<T> actual) {
    if (actual != schema)
      throw new IllegalArgumentException("Use a condition from this exact schema");
  }
}
