package design.inherent.reform.migration;

/** A bounded, deterministic, side-effect-free transformation of one historical draft. */
@FunctionalInterface
public interface MigrationTransform<A, B> {
  MigratedValue<B> transform(MigrationInput<A> input, MigrationTarget<B> target);
}
