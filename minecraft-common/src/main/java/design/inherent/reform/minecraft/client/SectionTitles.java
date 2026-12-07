package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.FormTarget;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.network.chat.Component;

/** Client text stays structured until the actual language is available. */
final class SectionTitles {
  private SectionTitles() {}

  static Map<FormTarget.Section, Component> capture(Map<FormTarget.Section, Component> titles) {
    if (Objects.requireNonNull(titles).size() > 64)
      throw new IllegalArgumentException("Too many authored section titles");
    var copy = new LinkedHashMap<FormTarget.Section, Component>();
    titles.forEach(
        (key, value) ->
            copy.put(Objects.requireNonNull(key), Objects.requireNonNull(value).copy()));
    return Map.copyOf(copy);
  }
}
