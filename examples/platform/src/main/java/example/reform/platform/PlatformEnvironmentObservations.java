package example.reform.platform;

/** Passive constructed-snapshot counts during the owned browser journey, not heap accounting. */
public final class PlatformEnvironmentObservations {
  private static boolean active;
  private static int count;

  static void begin() {
    count = 0;
    active = true;
  }

  static void end() {
    active = false;
  }

  static int count() {
    return count;
  }

  public static void constructed() {
    if (!active) return;
    if (++count > 1024) throw new AssertionError("Host snapshot observation allowance exceeded");
  }

  private PlatformEnvironmentObservations() {}
}
