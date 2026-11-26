package design.inherent.reform.presentation;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import java.util.*;
import org.junit.jupiter.api.Test;

class UiHostEnvironmentTest {
  @Test
  void immutableFiniteHostFactsKeepUnknownMotionAndTextEpochSeparate() {
    var map = new EnumMap<>(ThemeValues.standard().snapshot());
    var capabilities = EnumSet.of(UiHostEnvironment.Capability.NATIVE_TEXT_INPUT);
    var env =
        new UiHostEnvironment(
            new FormGeometry.Size(320, 240),
            9,
            "en_us",
            UiHostEnvironment.Direction.LEFT_TO_RIGHT,
            Optional.empty(),
            map,
            Optional.empty(),
            capabilities);
    map.put(ThemeValues.Role.TEXT, 0);
    capabilities.clear();
    assertEquals(
        ThemeValues.standard().value(ThemeValues.Role.TEXT),
        env.theme().get(ThemeValues.Role.TEXT));
    assertTrue(env.capabilities().contains(UiHostEnvironment.Capability.NATIVE_TEXT_INPUT));
    assertTrue(env.motion().isEmpty());
    assertThrows(UnsupportedOperationException.class, () -> env.theme().clear());
    var key = UiHostEnvironment.key(DocumentId.parse("test:host_environment"));
    assertTrue(key.capture(Optional.of(env)).retainedBytes() <= 4096);
    assertTrue(
        key.capture(Optional.empty()).retainedBytes()
            < key.capture(Optional.of(env)).retainedBytes());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new UiHostEnvironment(
                new FormGeometry.Size(320, 240),
                9,
                "en_us",
                UiHostEnvironment.Direction.LEFT_TO_RIGHT,
                Optional.empty(),
                Map.of(),
                Optional.empty(),
                Set.of()));
  }
}
