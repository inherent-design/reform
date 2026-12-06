package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.Schema;
import design.inherent.reform.owner.EditorActor;
import design.inherent.reform.owner.PolicyRefusal;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;

/** Read-only setting presentation over the actual editor's immutable, cached authoring view. */
public final class FormEntryFacts<T> {
  private final Schema<T> definition;
  private final Set<FieldPath> paths;
  private final BiFunction<FieldPath, EditorActor.View<T>, ClientEntryFacts> describe;

  private FormEntryFacts(
      Schema<T> definition,
      Set<FieldPath> paths,
      BiFunction<FieldPath, EditorActor.View<T>, ClientEntryFacts> describe) {
    this.definition = Objects.requireNonNull(definition);
    this.paths = Set.copyOf(paths);
    ClientEntryMetadata.validatePaths(definition, this.paths);
    this.describe = Objects.requireNonNull(describe);
  }

  /**
   * Invoked on the admitted native owner thread outside rendering, search, and narration. Read only
   * the supplied view and other already-published owner observations; enter no IO, validation,
   * write, or runtime application. Declared paths retain their original codecs, history and
   * authority.
   */
  public static <T> FormEntryFacts<T> of(
      Schema<T> definition,
      Set<FieldPath> paths,
      BiFunction<FieldPath, EditorActor.View<T>, ClientEntryFacts> describe) {
    return new FormEntryFacts<>(definition, paths, describe);
  }

  public Set<FieldPath> paths() {
    return paths;
  }

  Schema<T> schema() {
    return definition;
  }

  ClientEntryFacts capture(FieldPath path, EditorActor.View<T> view) {
    if (!paths.contains(path))
      throw new IllegalArgumentException("Setting facts need a declared path");
    if (view.snapshot().filter(snapshot -> snapshot.schema() == definition).isEmpty())
      throw new PolicyRefusal("entry_facts.stale", "Refresh setting facts for the current editor");
    return Objects.requireNonNull(describe.apply(path, view));
  }
}
