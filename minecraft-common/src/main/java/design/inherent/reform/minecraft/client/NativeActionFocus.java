package design.inherent.reform.minecraft.client;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;

/** A bounded focus bookmark for explicitly keyed native actions, never an activation callback. */
final class NativeActionFocus<K> {
  private final int maximum;
  private final Map<K, AbstractWidget> current = new LinkedHashMap<>();
  private K remembered;

  NativeActionFocus(int maximum) {
    if (maximum < 1) throw new IllegalArgumentException("A focus registry needs a finite offer");
    this.maximum = maximum;
  }

  void preserve(GuiEventListener focused) {
    remembered = null;
    for (var entry : current.entrySet())
      if (entry.getValue() == focused) {
        remembered = entry.getKey();
        break;
      }
  }

  void begin() {
    current.clear();
  }

  void register(K key, AbstractWidget widget) {
    Objects.requireNonNull(key);
    Objects.requireNonNull(widget);
    if (current.containsKey(key) || current.values().stream().anyMatch(value -> value == widget))
      throw new IllegalArgumentException("A native action needs one unambiguous focus key");
    if (current.size() >= maximum)
      throw new IllegalStateException("Native action focus admission exhausted");
    current.put(key, widget);
  }

  Optional<AbstractWidget> restore(Predicate<AbstractWidget> attached) {
    var key = remembered;
    remembered = null;
    var widget = current.get(key);
    return widget != null && widget.active && widget.visible && attached.test(widget)
        ? Optional.of(widget)
        : Optional.empty();
  }

  void clear() {
    current.clear();
    remembered = null;
  }
}
