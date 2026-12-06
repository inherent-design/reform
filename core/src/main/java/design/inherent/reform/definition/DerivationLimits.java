package design.inherent.reform.definition;

/** Finite record derivation allowances, independent of owner, source, and UI limits. */
public record DerivationLimits(
    int maximumDepth, int maximumFields, int textLength, int collectionSize) {
  public static final DerivationLimits CONFIGURATION = new DerivationLimits(32, 1024, 4096, 256);

  public DerivationLimits {
    new RecordTypes.Limits(maximumDepth, maximumFields, textLength, collectionSize);
  }

  RecordTypes.Limits original() {
    return new RecordTypes.Limits(maximumDepth, maximumFields, textLength, collectionSize);
  }
}
