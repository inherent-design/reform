package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class HostEnvironmentTest {
  private static <T> UiRead<T> declarationRead() {
    return () -> {
      throw new AssertionError("Viewport declaration entered a read");
    };
  }

  private static <T> UiCommand<T> declarationCommand() {
    return new UiCommand<>() {
      public UiAvailability availability() {
        throw new AssertionError("Viewport declaration entered a command");
      }

      public UiActionResult invoke(T value) {
        throw new AssertionError("Viewport declaration invoked a command");
      }
    };
  }

  @Test
  void viewportAdmitsTransparentThemesButStillRejectsNonleafGeometry() {
    var active =
        new UiBinding<Optional<String>>() {
          public UiRead<Optional<String>> value() {
            return declarationRead();
          }

          public UiCommand<Optional<String>> changes() {
            return declarationCommand();
          }
        };
    var list =
        Views.choiceList(
            "list",
            new ChoiceListParts(
                UiText.of(Component.literal("Choices")),
                UiText.of(Component.empty()),
                declarationRead(),
                active,
                declarationRead(),
                declarationCommand(),
                4,
                1));
    var patch = ThemePatch.empty().set(ThemeValues.Role.SPACE_INLINE, 0);
    var themed = Views.theme("outer", patch, Views.themeDefaults("defaults", patch, list));
    assertDoesNotThrow(() -> Views.viewport("height", UiLayout.Offer.flexible(20, 80), themed));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.viewport(
                "bad-group",
                UiLayout.Offer.flexible(20, 80),
                Views.theme("style", patch, Views.column("group", List.of(list)))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.viewport(
                "bad-frame",
                UiLayout.Offer.flexible(20, 80),
                Views.theme(
                    "style",
                    patch,
                    Views.viewport("nested", UiLayout.Offer.flexible(20, 80), list))));
  }

  @Test
  void scopedHostFactsWithdrawImmediatelyWithTheirBranchReadLease() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var allowed = new AtomicBoolean(true);
      var key =
          new ViewStateKey<>(
              DocumentId.parse("test:private_theme"),
              design.inherent.reform.value.ValueTypes.bool());
      var admission =
          UiDisclosure.capture(
              () -> {
                if (!allowed.get())
                  throw new PolicyRefusal("test.read_denied", "Private role access ended");
              });
      var source =
          new UiRead<Boolean>() {
            public UiObservation<Boolean> snapshot() {
              return new UiObservation.Available<>(key.capture(true), 1);
            }

            public UiDisclosure disclosure() {
              return admission;
            }
          };
      var reads = new LinkedHashMap<String, UiRead<Optional<UiHostEnvironment>>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.show(
                      "private",
                      scope.observe(key, source),
                      branch ->
                          Views.theme(
                              "private-theme",
                              ThemePatch.empty().set(ThemeValues.Role.SPACE_CONTENT, 29),
                              themeProbe("private-env", reads)),
                      branch ->
                          Views.text("closed", Component.literal("Closed"), Component.empty())),
              "fixed")) {
        tree.environment(Optional.of(host(18)));
        var borrowed = reads.get("private-env");
        assertEquals(
            29,
            borrowed.snapshot().value().orElseThrow().theme().get(ThemeValues.Role.SPACE_CONTENT));
        allowed.set(false);
        assertInstanceOf(UiObservation.Unavailable.class, borrowed.snapshot());
        tree.refresh(false);
        assertInstanceOf(UiObservation.Unavailable.class, borrowed.snapshot());
      }
    }
  }

  private static ViewSpec themeProbe(
      String key, Map<String, UiRead<Optional<UiHostEnvironment>>> reads) {
    return Views.hostEnvironment(
        key,
        (scope, environment) -> {
          reads.put(key, environment);
          return Views.text(
              "value",
              UiText.of(Component.literal(key)),
              UiText.from(
                  environment,
                  value ->
                      Component.literal(
                          value
                              .map(
                                  v ->
                                      Integer.toString(
                                          v.theme().get(ThemeValues.Role.SPACE_CONTENT)))
                              .orElse("Detached"))));
        });
  }

  private static UiHostEnvironment host(int contentGap) {
    return new UiHostEnvironment(
        new FormGeometry.Size(320, 240),
        9,
        "en_us",
        UiHostEnvironment.Direction.LEFT_TO_RIGHT,
        Optional.empty(),
        ThemeScope.root(ThemePatch.empty().set(ThemeValues.Role.SPACE_CONTENT, contentGap))
            .values()
            .snapshot(),
        Optional.empty(),
        Set.of(UiHostEnvironment.Capability.NATIVE_TEXT_INPUT));
  }

  @Test
  void subtreeRoleLayersAreIsolatedAndKeepActualHostFactsAndReadOnlyLifetime() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var reads = new LinkedHashMap<String, UiRead<Optional<UiHostEnvironment>>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var zero =
                    Views.theme(
                        "zero",
                        ThemePatch.empty().set(ThemeValues.Role.SPACE_CONTENT, 0),
                        Views.themeDefaults(
                            "defaults",
                            ThemePatch.empty().set(ThemeValues.Role.SPACE_CONTENT, 70),
                            themeProbe("explicit-zero", reads)));
                var nested =
                    Views.column(
                        "nested",
                        List.of(
                            themeProbe("overridden", reads),
                            Views.theme(
                                "inherit",
                                ThemePatch.empty().inherit(ThemeValues.Role.SPACE_CONTENT),
                                themeProbe("inherited", reads)),
                            Views.theme(
                                "reset",
                                ThemePatch.empty().libraryDefault(ThemeValues.Role.SPACE_CONTENT),
                                themeProbe("library", reads)),
                            zero));
                return Views.column(
                    "root",
                    List.of(
                        themeProbe("sibling", reads),
                        Views.theme(
                            "outer",
                            ThemePatch.empty().set(ThemeValues.Role.SPACE_CONTENT, 28),
                            nested)));
              },
              "fixed")) {
        assertTrue(reads.values().stream().allMatch(r -> r.snapshot().value().isEmpty()));
        var actual = host(18);
        tree.environment(Optional.of(actual));
        assertEquals(
            18,
            reads
                .get("sibling")
                .snapshot()
                .value()
                .orElseThrow()
                .theme()
                .get(ThemeValues.Role.SPACE_CONTENT));
        assertEquals(
            28,
            reads
                .get("overridden")
                .snapshot()
                .value()
                .orElseThrow()
                .theme()
                .get(ThemeValues.Role.SPACE_CONTENT));
        assertEquals(
            28,
            reads
                .get("inherited")
                .snapshot()
                .value()
                .orElseThrow()
                .theme()
                .get(ThemeValues.Role.SPACE_CONTENT));
        assertEquals(
            ThemeValues.standard().value(ThemeValues.Role.SPACE_CONTENT),
            reads
                .get("library")
                .snapshot()
                .value()
                .orElseThrow()
                .theme()
                .get(ThemeValues.Role.SPACE_CONTENT));
        assertEquals(
            0,
            reads
                .get("explicit-zero")
                .snapshot()
                .value()
                .orElseThrow()
                .theme()
                .get(ThemeValues.Role.SPACE_CONTENT));
        for (var read : reads.values()) {
          var value = read.snapshot().value().orElseThrow();
          assertEquals(actual.body(), value.body());
          assertEquals(actual.selectedLanguage(), value.selectedLanguage());
          assertEquals(actual.textResourceEpoch(), value.textResourceEpoch());
          assertEquals(actual.capabilities(), value.capabilities());
          assertFalse(read instanceof UiLocal<?>);
          assertThrows(UnsupportedOperationException.class, () -> value.theme().clear());
        }
        long revision = reads.get("overridden").snapshot().revision();
        tree.environment(Optional.of(actual));
        assertEquals(revision, reads.get("overridden").snapshot().revision());
        tree.hide();
        assertTrue(reads.values().stream().allMatch(r -> r.snapshot().value().isEmpty()));
      }
      for (var read : reads.values()) assertThrows(PolicyRefusal.class, read::snapshot);
    }
  }

  @Test
  void branchReplacementKeepsItsDeclaredAncestorThemeAndRetiresOldEnvironmentReads() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var reads = new LinkedHashMap<String, UiRead<Optional<UiHostEnvironment>>>();
      var visible = new AtomicReference<UiLocal<Boolean>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                visible.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("test:theme_branch"),
                            design.inherent.reform.value.ValueTypes.bool()),
                        true));
                return Views.theme(
                    "ancestor",
                    ThemePatch.empty().set(ThemeValues.Role.SPACE_CONTENT, 29),
                    Views.show(
                        "branch",
                        visible.get(),
                        branch -> themeProbe("first", reads),
                        branch -> themeProbe("second", reads)));
              },
              "fixed")) {
        tree.environment(Optional.of(host(18)));
        var old = reads.get("first");
        assertEquals(
            29, old.snapshot().value().orElseThrow().theme().get(ThemeValues.Role.SPACE_CONTENT));
        visible.get().replace(false);
        tree.refresh(false);
        assertThrows(PolicyRefusal.class, old::snapshot);
        assertEquals(
            29,
            reads
                .get("second")
                .snapshot()
                .value()
                .orElseThrow()
                .theme()
                .get(ThemeValues.Role.SPACE_CONTENT));
        assertEquals("29", tree.readingContent().entries().getFirst().body());
      }
    }
  }

  @Test
  void viewportOfferCannotAdmitAnArbitraryControlOrNestedGeometry() {
    var text = Views.text("text", Component.literal("Not a viewport"), Component.empty());
    assertThrows(
        IllegalArgumentException.class,
        () -> Views.viewport("bad", UiLayout.Offer.flexible(20, 80), text));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.viewport(
                "bad", UiLayout.Offer.flexible(20, 80), Views.column("column", List.of(text))));
  }

  @Test
  void explicitReadKeepsOneLifetimeAndWithdrawsOnHideWithoutPollingOtherSources() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var builds = new AtomicInteger();
      var polls = new AtomicInteger();
      var read = new AtomicReference<UiRead<Optional<UiHostEnvironment>>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var otherKey = UiHostEnvironment.key(DocumentId.parse("test:other_cached_source"));
                scope.observe(
                    otherKey,
                    () -> {
                      polls.incrementAndGet();
                      return new UiObservation.Available<>(otherKey.capture(Optional.empty()), 1);
                    });
                return Views.hostEnvironment(
                    "host",
                    (child, env) -> {
                      builds.incrementAndGet();
                      read.set(env);
                      return Views.text(
                          "body",
                          UiText.of(Component.literal("Host")),
                          UiText.from(
                              env,
                              value ->
                                  Component.literal(
                                      value
                                          .map(e -> e.body().width() + "x" + e.body().height())
                                          .orElse("Detached"))));
                    });
              },
              "fixed")) {
        assertTrue(read.get().snapshot().value().isEmpty());
        assertFalse(read.get() instanceof UiLocal<?>);
        int before = polls.get();
        var env =
            new UiHostEnvironment(
                new FormGeometry.Size(320, 240),
                9,
                "en_us",
                UiHostEnvironment.Direction.LEFT_TO_RIGHT,
                Optional.empty(),
                ThemeValues.standard().snapshot(),
                Optional.empty(),
                Set.of());
        tree.environment(Optional.of(env));
        assertEquals("320x240", tree.readingContent().entries().getFirst().body());
        long revision = read.get().snapshot().revision();
        tree.environment(Optional.of(env));
        assertEquals(revision, read.get().snapshot().revision());
        assertEquals(before, polls.get());
        assertEquals(1, builds.get());
        tree.hide();
        assertTrue(read.get().snapshot().value().isEmpty());
      }
      assertThrows(PolicyRefusal.class, () -> read.get().snapshot());
    }
  }
}
