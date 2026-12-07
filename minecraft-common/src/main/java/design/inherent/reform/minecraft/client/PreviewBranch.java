package design.inherent.reform.minecraft.client;

import java.util.Objects;
import net.minecraft.network.chat.Component;

/**
 * One stable source role. Captions do not identify settings, grants, or effective input equality.
 */
public record PreviewBranch<S>(
    String key, Component title, PreviewSource<S> source, Role role, Entry entry) {
  public enum Role {
    BASELINE,
    CANDIDATE
  }

  public enum Entry {
    EXPLICIT,
    WHEN_READY_ONCE
  }

  public PreviewBranch {
    if (key == null || !key.matches("[a-zA-Z0-9_.-]{1,128}"))
      throw new IllegalArgumentException("Use a stable bounded preview branch key");
    title = ClientReferenceTask.caption(title, 1024, false);
    Objects.requireNonNull(source);
    Objects.requireNonNull(role);
    Objects.requireNonNull(entry);
  }

  public Component title() {
    return title.copy();
  }
}
