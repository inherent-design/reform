package design.inherent.reform.minecraft.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.network.chat.Component;

/**
 * Bounded owner-supplied setting facts and status. These observations describe presentation, not
 * authority, a save, or runtime activation. Text is never parsed to infer a side or requirement.
 */
public record ClientEntryFacts(List<Fact> facts, Optional<Status> status) {
  public static final ClientEntryFacts EMPTY = new ClientEntryFacts(List.of(), Optional.empty());

  public enum Mode {
    QUIET_LABELS,
    LABELED_FACTS;

    public Component label() {
      return text(
          "mode." + name().toLowerCase(Locale.ROOT),
          this == QUIET_LABELS ? "Quiet labels" : "Labeled facts");
    }
  }

  /** Decorative hints supplement text; a host may omit every icon without losing meaning. */
  public enum Icon {
    NONE,
    CLIENT,
    SERVER,
    CLIENT_AND_SERVER,
    DEDICATED_SERVER,
    IMMEDIATE,
    RELOAD,
    REOPEN,
    JOIN,
    RESTART,
    NEW_WORLDS,
    UNKNOWN
  }

  public enum Applicability {
    CLIENT("Client", Icon.CLIENT),
    SERVER("Server", Icon.SERVER),
    CLIENT_AND_SERVER("Client and server", Icon.CLIENT_AND_SERVER),
    DEDICATED_SERVER("Dedicated server only", Icon.DEDICATED_SERVER);

    private final String fallback;
    private final Icon icon;

    Applicability(String fallback, Icon icon) {
      this.fallback = fallback;
      this.icon = icon;
    }
  }

  public enum Application {
    IMMEDIATE("Immediate", Icon.IMMEDIATE),
    MOD_RELOAD("Reload the owning mod", Icon.RELOAD),
    VIEW_REOPEN("Reopen this view", Icon.REOPEN),
    NEXT_JOIN("Next join", Icon.JOIN),
    WORLD_REOPEN("Reopen the world or server", Icon.REOPEN),
    MINECRAFT_RESTART("Restart Minecraft", Icon.RESTART),
    INSTALLATIONS_RESTART("Restart affected installations", Icon.RESTART),
    NEW_WORLDS_ONLY("New worlds only", Icon.NEW_WORLDS),
    UNKNOWN("Application requirement unknown", Icon.UNKNOWN),
    MIXED("Application requirements vary", Icon.UNKNOWN);

    private final String fallback;
    private final Icon icon;

    Application(String fallback, Icon icon) {
      this.fallback = fallback;
      this.icon = icon;
    }
  }

  public enum State {
    PENDING_APPLICATION,
    UNAVAILABLE,
    OFF,
    READ_ONLY,
    FAILED,
    UNKNOWN
  }

  /**
   * A routine fact; purpose and long owner diagnostics retain their existing Information surface.
   */
  public record Fact(ClientEntryMetadata.Kind kind, Icon icon, Component text, Component help) {
    public Fact {
      Objects.requireNonNull(kind);
      Objects.requireNonNull(icon);
      text = bounded(text, 1024, false);
      help = bounded(help, 2048, true);
    }

    public Fact(ClientEntryMetadata.Kind kind, Component text, Component help) {
      this(kind, Icon.NONE, text, help);
    }

    @Override
    public Component text() {
      return text.copy();
    }

    @Override
    public Component help() {
      return help.copy();
    }

    public Component label() {
      return switch (kind) {
        case APPLICABILITY -> ClientEntryFacts.text("applies_to", "Applies to");
        case EDITING_CONTEXT -> ClientEntryFacts.text("editing", "Editing");
        case APPLICATION_REQUIREMENT -> ClientEntryFacts.text("takes_effect", "Takes effect");
      };
    }

    public Component caption(Mode mode) {
      Objects.requireNonNull(mode);
      return mode == Mode.QUIET_LABELS ? text() : label().copy().append(": ").append(text());
    }

    /** A complete labeled summary for hover and focus, without supplemental owner help. */
    public Component tooltip() {
      return caption(Mode.LABELED_FACTS);
    }

    /** Detailed narration and Information retain the original declared owner help. */
    public Component explanation() {
      var result = caption(Mode.LABELED_FACTS).copy();
      if (!help.getString().isBlank()) result.append("\n").append(help());
      return result;
    }
  }

  /** One persistent local status line. Only FAILED receives error styling. */
  public record Status(State state, Component text, Component details) {
    public Status {
      Objects.requireNonNull(state);
      text = bounded(text, 1024, false);
      details = bounded(details, 4096, true);
    }

    @Override
    public Component text() {
      return text.copy();
    }

    @Override
    public Component details() {
      return details.copy();
    }

    public boolean failure() {
      return state == State.FAILED;
    }

    public Component explanation() {
      var result = text.copy();
      if (!details.getString().isBlank()) result.append("\n").append(details());
      return result;
    }
  }

  public ClientEntryFacts {
    Objects.requireNonNull(facts);
    Objects.requireNonNull(status);
    if (facts.size() > 16)
      throw new IllegalArgumentException("At most 16 setting facts are supported");
    facts = List.copyOf(new LinkedHashSet<>(facts));
    long characters =
        facts.stream()
            .mapToLong(f -> f.text.getString().length() + f.help.getString().length())
            .sum();
    if (status.isPresent()) {
      var value = status.orElseThrow();
      characters += value.text.getString().length() + value.details.getString().length();
    }
    if (characters > 16384)
      throw new IllegalArgumentException("Setting facts exceed their text budget");
  }

  public ClientEntryFacts(List<Fact> facts) {
    this(facts, Optional.empty());
  }

  public static Fact applicability(Applicability side, Component explanation) {
    Objects.requireNonNull(side);
    return new Fact(
        ClientEntryMetadata.Kind.APPLICABILITY,
        side.icon,
        text("applicability." + side.name().toLowerCase(Locale.ROOT), side.fallback),
        explanation);
  }

  public static Fact application(Application requirement, Component explanation) {
    Objects.requireNonNull(requirement);
    return new Fact(
        ClientEntryMetadata.Kind.APPLICATION_REQUIREMENT,
        requirement.icon,
        text("application." + requirement.name().toLowerCase(Locale.ROOT), requirement.fallback),
        explanation);
  }

  /**
   * Text-only public metadata remains valid; this bridge infers no icon or additional semantics.
   */
  public static ClientEntryFacts fromMetadata(ClientEntryMetadata metadata) {
    Objects.requireNonNull(metadata);
    return new ClientEntryFacts(
        metadata.facts().stream()
            .map(f -> new Fact(f.kind(), Icon.NONE, f.text(), Component.empty()))
            .toList());
  }

  /** Supplemental Information uses the very same immutable observations, never a second lookup. */
  public List<FormInformation.Fact> informationFacts() {
    var result = new ArrayList<FormInformation.Fact>();
    for (var fact : facts) {
      var value = fact.text().copy();
      if (!fact.help.getString().isBlank()) value.append("\n").append(fact.help());
      result.add(new FormInformation.Fact(fact.label(), value));
    }
    status.ifPresent(
        value ->
            result.add(new FormInformation.Fact(text("status", "Status"), value.explanation())));
    return List.copyOf(result);
  }

  private static Component bounded(Component value, int limit, boolean empty) {
    Objects.requireNonNull(value);
    var plain = value.getString();
    if ((!empty && plain.isBlank()) || plain.length() > limit)
      throw new IllegalArgumentException("Setting facts require bounded readable text");
    return value.copy();
  }

  private static Component text(String key, String fallback) {
    return Component.translatableWithFallback("reform.settings.facts." + key, fallback);
  }
}
