package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.edit.DraftTypes;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import net.minecraft.network.chat.Component;

/**
 * Bounded owner-declared entry facts. These captions neither grant authority nor certify saving or
 * application. Capture current facts outside rendering; keep actual owner outcomes authoritative.
 */
public record ClientEntryMetadata(List<Fact> facts) {
  public static final ClientEntryMetadata EMPTY = new ClientEntryMetadata(List.of());

  public enum Kind {
    APPLICABILITY("Applies to"),
    EDITING_CONTEXT("Editing"),
    APPLICATION_REQUIREMENT("After saving");

    private final String fallback;

    Kind(String fallback) {
      this.fallback = fallback;
    }

    Component label() {
      return Component.translatableWithFallback(
          "reform.settings.metadata." + name().toLowerCase(Locale.ROOT), fallback);
    }
  }

  /** Purpose copy belongs above the control; this is a separate attributed fact. */
  public record Fact(Kind kind, Component text) {
    public Fact {
      Objects.requireNonNull(kind);
      text = Objects.requireNonNull(text).copy();
      if (text.getString().isBlank() || text.getString().length() > 1024)
        throw new IllegalArgumentException("Entry facts need bounded readable text");
    }

    @Override
    public Component text() {
      return text.copy();
    }

    public Component caption() {
      return kind.label().copy().append(": ").append(text());
    }
  }

  public ClientEntryMetadata {
    Objects.requireNonNull(facts);
    if (facts.size() > 16)
      throw new IllegalArgumentException("An entry supports at most 16 metadata facts");
    facts = List.copyOf(new LinkedHashSet<>(facts));
    if (facts.stream().mapToLong(fact -> fact.text().getString().length()).sum() > 8192)
      throw new IllegalArgumentException("Entry metadata exceeds its text budget");
  }

  /** The same authored order and translated captions serve visible text and narration. */
  public Component caption() {
    var result = Component.empty();
    for (var fact : facts) {
      if (!result.getString().isEmpty()) result.append(" · ");
      result.append(fact.caption());
    }
    return result;
  }

  /** Metadata can describe any declared field shape; artwork has its own narrower admission. */
  static void validatePaths(DocumentDefinition<?> definition, Set<FieldPath> paths) {
    if (paths.size() > 256)
      throw new IllegalArgumentException("Too many entry metadata declarations");
    for (var path : paths) {
      if (path.equals(FieldPath.ROOT) || path.segments().size() > 128)
        throw new IllegalArgumentException("Entry metadata requires a bounded declared field path");
      DraftTypes.declaredAt(definition.type(), path);
    }
  }
}
