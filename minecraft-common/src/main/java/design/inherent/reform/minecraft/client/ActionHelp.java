package design.inherent.reform.minecraft.client;

import java.util.List;
import net.minecraft.network.chat.Component;

/** Formats already-admitted support text; command state and per-control help stay independent. */
final class ActionHelp {
  record Part(Component label, Component help) {}

  static Component summarize(List<Part> parts) {
    var result = Component.empty();
    for (int index = 0; index < parts.size(); ) {
      var part = parts.get(index++);
      if (part.help().getString().isBlank()) continue;
      Component names = part.label().copy();
      // Only adjacent, equal Components share a line. An intervening action, different
      // translation identity, or different style keeps the original authored order.
      while (index < parts.size() && part.help().equals(parts.get(index).help())) {
        names =
            Component.translatableWithFallback(
                "reform.ui.action_help_names", "%s, %s", names, parts.get(index++).label().copy());
      }
      if (!result.getString().isEmpty()) result.append("\n");
      result.append(
          Component.translatableWithFallback(
              "reform.ui.action_help", "%s: %s", names, part.help().copy()));
    }
    return result;
  }

  private ActionHelp() {}
}
