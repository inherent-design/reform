package design.inherent.reform.authoring;

import java.math.BigInteger;
import java.util.Objects;

/** Exact bounded coordinates. No clock, transport, epoch conversion, or owner effects. */
public final class ExactTime implements Comparable<ExactTime> {
  public static final int MAXIMUM_COMPONENT_BITS = 128;
  private static final int INTERMEDIATE_BITS = 2 * MAXIMUM_COMPONENT_BITS + 1;

  public enum Unit {
    REPLAY_TICKS,
    SECONDS,
    WORLD_TICKS,
    OUTPUT_FRAMES,
    UI_MONOTONIC_NANOS
  }

  /** The identity names the actual time axis, not a display caption or source authority. */
  public record Domain(Unit unit, TimeCurve.Domain identity) {
    public Domain {
      Objects.requireNonNull(unit);
      Objects.requireNonNull(identity);
    }
  }

  /** Positive rational frames per second, including rates such as 30000/1001. */
  public record FrameRate(long numerator, long denominator) {
    public FrameRate {
      if (numerator <= 0 || denominator <= 0)
        throw new IllegalArgumentException("A frame rate requires positive components");
      long a = numerator, b = denominator;
      while (b != 0) {
        long remainder = a % b;
        a = b;
        b = remainder;
      }
      numerator /= a;
      denominator /= a;
    }
  }

  private final Domain domain;
  private final BigInteger numerator;
  private final BigInteger denominator;

  private ExactTime(Domain domain, BigInteger numerator, BigInteger denominator) {
    this.domain = Objects.requireNonNull(domain);
    this.numerator = numerator;
    this.denominator = denominator;
  }

  public static ExactTime of(Domain domain, long numerator, long denominator) {
    return of(domain, BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
  }

  /** Refuses oversized supplied components before performing reduction. */
  public static ExactTime of(Domain domain, BigInteger numerator, BigInteger denominator) {
    Objects.requireNonNull(numerator);
    Objects.requireNonNull(denominator);
    if (bits(numerator) > MAXIMUM_COMPONENT_BITS || bits(denominator) > MAXIMUM_COMPONENT_BITS)
      throw new IllegalArgumentException("Exact time components accept at most 128 magnitude bits");
    return normalized(domain, numerator, denominator);
  }

  /** Exact seconds at this output-frame boundary; the declared seconds axis has zero origin. */
  public static ExactTime frameBoundary(Domain seconds, long index, FrameRate rate) {
    requireSeconds(seconds);
    Objects.requireNonNull(rate);
    if (index < 0) throw new IllegalArgumentException("An output-frame index must be nonnegative");
    return normalized(
        seconds,
        BigInteger.valueOf(index).multiply(BigInteger.valueOf(rate.denominator())),
        BigInteger.valueOf(rate.numerator()));
  }

  public Domain domain() {
    return domain;
  }

  public BigInteger numerator() {
    return numerator;
  }

  public BigInteger denominator() {
    return denominator;
  }

  public ExactTime add(ExactTime other) {
    sameDomain(other);
    return normalized(
        domain,
        numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
        denominator.multiply(other.denominator));
  }

  public ExactTime subtract(ExactTime other) {
    sameDomain(other);
    return normalized(
        domain,
        numerator.multiply(other.denominator).subtract(other.numerator.multiply(denominator)),
        denominator.multiply(other.denominator));
  }

  /** A declared dimensionless factor; scaling never changes the time axis or advances a clock. */
  public ExactTime scale(long factorNumerator, long factorDenominator) {
    return normalized(
        domain,
        numerator.multiply(BigInteger.valueOf(factorNumerator)),
        denominator.multiply(BigInteger.valueOf(factorDenominator)));
  }

  /** Admission to an integer representation; fractional and out-of-long values refuse. */
  public long wholeUnitsExact() {
    if (!denominator.equals(BigInteger.ONE))
      throw new ArithmeticException("The exact time is not a whole unit");
    return numerator.longValueExact();
  }

  /**
   * Exact output index from seconds on the same zero-origin axis, with no nearest-frame rounding.
   */
  public long frameIndexExact(FrameRate rate) {
    requireSeconds(domain);
    Objects.requireNonNull(rate);
    var frame =
        normalized(
                domain,
                numerator.multiply(BigInteger.valueOf(rate.numerator())),
                denominator.multiply(BigInteger.valueOf(rate.denominator())))
            .wholeUnitsExact();
    if (frame < 0) throw new ArithmeticException("An output-frame index must be nonnegative");
    return frame;
  }

  @Override
  public int compareTo(ExactTime other) {
    sameDomain(other);
    return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof ExactTime time
        && domain.equals(time.domain)
        && numerator.equals(time.numerator)
        && denominator.equals(time.denominator);
  }

  @Override
  public int hashCode() {
    return Objects.hash(domain, numerator, denominator);
  }

  private void sameDomain(ExactTime other) {
    if (!domain.equals(Objects.requireNonNull(other).domain))
      throw new IllegalArgumentException("Exact times belong to different time axes or units");
  }

  private static void requireSeconds(Domain domain) {
    if (Objects.requireNonNull(domain).unit() != Unit.SECONDS)
      throw new IllegalArgumentException(
          "Output-frame conversion requires a declared seconds axis");
  }

  private static int bits(BigInteger value) {
    // A negative power of two has one fewer bit in BigInteger's signed bitLength convention.
    // Check signed length first; only an already bounded negative value needs the extra check.
    return value.bitLength() > MAXIMUM_COMPONENT_BITS ? value.bitLength() : value.abs().bitLength();
  }

  private static ExactTime normalized(Domain domain, BigInteger numerator, BigInteger denominator) {
    Objects.requireNonNull(domain);
    if (numerator.bitLength() > INTERMEDIATE_BITS || denominator.bitLength() > INTERMEDIATE_BITS)
      throw new ArithmeticException("Exact time arithmetic exceeds its fixed intermediate bound");
    if (denominator.signum() == 0)
      throw new IllegalArgumentException("An exact time denominator must be nonzero");
    if (denominator.signum() < 0) {
      numerator = numerator.negate();
      denominator = denominator.negate();
    }
    var divisor = numerator.gcd(denominator);
    numerator = numerator.divide(divisor);
    denominator = denominator.divide(divisor);
    if (bits(numerator) > MAXIMUM_COMPONENT_BITS || bits(denominator) > MAXIMUM_COMPONENT_BITS)
      throw new ArithmeticException("The exact time result exceeds 128 magnitude bits");
    return new ExactTime(domain, numerator, denominator);
  }
}
