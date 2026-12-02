package design.inherent.reform.minecraft.client;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Formats already-admitted support text; command state and per-control help stay independent. */
final class ActionHelp {
  record Part(Component label, Component help, Component reason) {
    Part(Component label, Component help) {
      this(label, help, Component.empty());
    }

    Component combinedHelp() {
      var result = help.copy();
      if (!reason.getString().isBlank()) {
        if (!result.getString().isBlank()) result.append("\n");
        result.append(reason.copy());
      }
      return result;
    }
  }

  static Component summarize(List<Part> parts) {
    var result = Component.empty();
    for (int first = 0; first < parts.size(); ) {
      var reason = parts.get(first).reason();
      int end = first + 1;
      while (end < parts.size() && reason.equals(parts.get(end).reason())) end++;
      var group = parts.subList(first, end);
      if (!reason.getString().isBlank() && group.size() == 1) {
        line(result, group.getFirst().label(), group.getFirst().combinedHelp());
      } else {
        if (!reason.getString().isBlank()) {
          Component names = group.getFirst().label().copy();
          for (int index = 1; index < group.size(); index++)
            names = names(names, group.get(index).label());
          line(result, names, reason);
        }
        purposes(result, group);
      }
      first = end;
    }
    return result;
  }

  private static void purposes(MutableComponent result, List<Part> parts) {
    for (int index = 0; index < parts.size(); ) {
      var part = parts.get(index++);
      if (part.help().getString().isBlank()) continue;
      Component names = part.label().copy();
      // Only adjacent, equal Components share a line. An intervening action, different
      // translation identity, or different style keeps the original authored order.
      while (index < parts.size() && part.help().equals(parts.get(index).help())) {
        names = names(names, parts.get(index++).label());
      }
      line(result, names, part.help());
    }
  }

  private static Component names(Component before, Component next) {
    return Component.translatableWithFallback(
        "reform.ui.action_help_names", "%s, %s", before, next.copy());
  }

  private static void line(MutableComponent result, Component names, Component help) {
    if (!result.getString().isEmpty()) result.append("\n");
    result.append(
        Component.translatableWithFallback("reform.ui.action_help", "%s: %s", names, help.copy()));
  }

  private ActionHelp() {}
}
