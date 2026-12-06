package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.Schema;
import java.util.Objects;
import net.minecraft.network.chat.Component;

/** One immutable authored presentation over an existing schema, not a live settings form. */
public final class FormSpec<T> {
  private final Schema<T> schema;
  private final Component title;
  private final ClientFormOptions<T> options;

  FormSpec(Schema<T> schema, Component title, ClientFormOptions<T> options) {
    this.schema = Objects.requireNonNull(schema);
    this.title = Objects.requireNonNull(title).copy();
    this.options = Objects.requireNonNull(options);
  }

  public static <T> FormBuilder<T> forSchema(Schema<T> schema) {
    return new FormBuilder<>(schema);
  }

  public Schema<T> schema() {
    return schema;
  }

  public Component title() {
    return title.copy();
  }

  public ClientFormOptions<T> options() {
    return options;
  }

  void requireSchema(Schema<T> actual) {
    if (schema != actual)
      throw new IllegalArgumentException("Use the exact schema that authored this form");
  }
}
