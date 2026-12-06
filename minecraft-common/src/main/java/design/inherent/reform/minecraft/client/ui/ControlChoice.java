package design.inherent.reform.minecraft.client.ui;

import java.util.Objects;

/** One stable static choice; the receiving control captures its value through the declared type. */
public record ControlChoice<V>(String key, UiText label, V value) {
  public ControlChoice {
    if (!Objects.requireNonNull(key).matches("[a-z][a-z0-9._/-]{0,127}"))
      throw new IllegalArgumentException("Choice keys must be bounded stable identities");
    Objects.requireNonNull(label);
  }
}
