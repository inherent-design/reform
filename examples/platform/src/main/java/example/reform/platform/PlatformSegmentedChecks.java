package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** Scoped native input, reflow, retirement, and retained translated-heading checks. */
final class PlatformSegmentedChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "SEGMENTED", driver -> new PlatformSegmentedChecks(registration, driver));
  }

  private static final Schema<PlatformData.Values> SCHEMA = PlatformData.definition("segmented");
  private static ClientPreferences<PlatformData.Values> registered;

  static void register(ClientRegistration registration) {
    registered = ClientReform.using(registration).preferences(SCHEMA);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonArray observations = new JsonArray();
  private final Language originalLanguage = Language.getInstance();
  private final ClientPreferences<PlatformData.Values> preferences;
  private final FormSpec<PlatformData.Values> spec;
  private ManagedScreen host;
  private SettingsScreen<?> settings;
  private UiLocal<Integer> accepted;
  private UiLocal<Boolean> visible, ready;
  private AbstractWidget retired;
  private int stage, authors, calls, originalWidth, originalHeight;
  private long frame;
  private boolean admitThree, closed;

  private PlatformSegmentedChecks(
      ClientRegistration registration, PlatformFormProbe.Driver driver) {
    this.driver = driver;
    var schema = SCHEMA;
    preferences = Objects.requireNonNull(registered, "Register preferences at mod startup");
    spec =
        FormSpec.forSchema(schema)
            .options(
                new ClientFormOptions<>(
                    FormPresentation.EMPTY.withCatalog(
                        new FormCatalog(
                            List.of(
                                new FormCatalog.Section(
                                    FieldPath.ROOT,
                                    "fixture.segmented.root",
                                    "All settings",
                                    "")))),
                    Map.of()))
            .title(Component.literal("Retained heading"))
            .section(
                "general",
                Component.translatable("fixture.segmented.section", "value"),
                FieldViews.number(schema.field("distance", Integer.class))
                    .label(Component.literal("Distance")))
            .build(); // Deliberately before this fixture's language is available.
    host =
        ClientReform.using(registration)
            .screens()
            .create(
                parent,
                Component.literal("Segmented choice"),
                scope -> {
                  authors++;
                  accepted =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:segmented_accepted"),
                              ValueTypes.integer(0, 9)),
                          1);
                  visible =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:segmented_visible"), ValueTypes.bool()),
                          true);
                  ready =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:segmented_ready"), ValueTypes.bool()),
                          true);
                  var binding =
                      new UiBinding<Integer>() {
                        public UiRead<Integer> value() {
                          return accepted;
                        }

                        public UiCommand<Integer> changes() {
                          return new UiCommand<>() {
                            public List<UiRead<?>> dependencies() {
                              return List.of(ready);
                            }

                            public UiAvailability availability() {
                              scope.requireCurrent();
                              return ready.snapshot().value()
                                  ? UiAvailability.READY
                                  : UiAvailability.blocked(
                                      "test.unavailable", "This command is unavailable.");
                            }

                            public UiActionResult invoke(Integer next) {
                              scope.requireCurrent();
                              calls++;
                              if (!ready.snapshot().value() || next == 3 && !admitThree)
                                return new UiActionResult.Refused(
                                    new PolicyRefusal(
                                            "test.refused",
                                            "The original owner refused this value.")
                                        .report(),
                                    Optional.empty());
                              accepted.replace(next);
                              return new UiActionResult.Applied();
                            }
                          };
                        }
                      };
                  var parts =
                      new SegmentedChoiceParts<>(
                          text("Missing limit"),
                          text("Select a value from zero to three."),
                          ValueTypes.integer(0, 9),
                          binding,
                          java.util.stream.IntStream.range(0, 4)
                              .mapToObj(i -> new ControlChoice<>("v" + i, text("" + i), i))
                              .toList());
                  return Views.column(
                      "body",
                      List.of(
                          Views.text(
                              "accepted",
                              UiText.from(
                                  accepted, value -> Component.literal("Accepted: " + value)),
                              text("")),
                          Views.show(
                              "visible",
                              visible,
                              ignored -> Views.segmentedChoice("limit", parts),
                              ignored -> Views.column("hidden", List.of())),
                          Views.action(
                              "hide",
                              text("Hide choice"),
                              text("Retire only the choice branch."),
                              action(scope, () -> visible.replace(false))),
                          Views.action(
                              "disable",
                              text("Withdraw command"),
                              text("Keep the original value."),
                              action(scope, () -> ready.replace(false)))));
                });
  }

  private static UiText text(String value) {
    return UiText.of(Component.literal(value));
  }

  private static UiCommand<Void> action(UiScope scope, Runnable work) {
    return new UiCommand<>() {
      public UiAvailability availability() {
        scope.requireCurrent();
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        scope.requireCurrent();
        work.run();
        return new UiActionResult.Applied();
      }
    };
  }

  private void check(String name, boolean valid) {
    if (!valid) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int step) {
    stage = step;
    frame = PlatformFrameObservations.sequence();
  }

  private AbstractWidget choice() {
    return widgets(host.screen()).stream()
        .filter(w -> w.getMessage().getString().equals("Missing limit"))
        .findFirst()
        .orElseThrow();
  }

  private void focusChoice() {
    check("segmented row is an actual native focus target", focus(host.screen(), choice()));
  }

  private void key(Screen screen, String key) {
    NativeClientProbe.key(screen, "key.keyboard." + key, true);
    NativeClientProbe.key(screen, "key.keyboard." + key, false);
  }

  private void observe(String name) {
    var row = new JsonObject();
    row.addProperty("stage", name);
    row.addProperty("accepted", accepted.snapshot().value());
    row.addProperty("calls", calls);
    row.addProperty("authors", authors);
    row.addProperty("width", host.screen().width);
    observations.add(row);
  }

  private void language(String prefix) {
    Language.inject(
        new Language() {
          public String getOrDefault(String key, String fallback) {
            return key.equals("fixture.segmented.section")
                ? prefix + " %s"
                : originalLanguage.getOrDefault(key, fallback);
          }

          public boolean has(String key) {
            return key.equals("fixture.segmented.section") || originalLanguage.has(key);
          }

          public boolean isDefaultRightToLeft() {
            return originalLanguage.isDefaultRightToLeft();
          }

          public net.minecraft.util.FormattedCharSequence getVisualOrder(
              net.minecraft.network.chat.FormattedText text) {
            return originalLanguage.getVisualOrder(text);
          }
        });
  }

  public boolean tick() throws Exception {
    if (stage > 0 && stage != 99 && PlatformFrameObservations.sequence() - frame < 4) return false;
    switch (stage) {
      case 0 -> {
        originalWidth = client.getWindow().getWidth();
        originalHeight = client.getWindow().getHeight();
        host.open();
        next(1);
      }
      case 1 -> {
        if (!client.isWindowActive()) {
          NativeClientProbe.requestWindowFocus(client);
          return false;
        }
        geometry(host.screen());
        focusChoice();
        check(
            "original accepted value starts at one",
            accepted.snapshot().value() == 1 && calls == 0 && authors == 1);
        accepted.replace(9);
        key(host.screen(), "right");
        check(
            "stale callback refuses changed accepted source",
            accepted.snapshot().value() == 9 && calls == 0);
        accepted.replace(8);
        key(host.screen(), "left");
        check(
            "two unrepresented values cannot share an old command offer",
            accepted.snapshot().value() == 8 && calls == 0);
        accepted.replace(1);
        next(16);
      }
      case 16 -> {
        focusChoice();
        key(host.screen(), "right");
        key(host.screen(), "left");
        key(host.screen(), "right");
        check(
            "successive native keys use original accepted readback before remount",
            accepted.snapshot().value() == 2 && calls == 3);
        observe("successive");
        next(2);
      }
      case 2 -> {
        focusChoice();
        key(host.screen(), "end");
        check(
            "refusal retains the actual accepted value",
            accepted.snapshot().value() == 2 && calls == 4);
        observe("refused");
        next(3);
      }
      case 3 -> {
        admitThree = true;
        focusChoice();
        key(host.screen(), "end");
        check(
            "End requests the final value through the same owner",
            accepted.snapshot().value() == 3);
        key(host.screen(), "right");
        check("right endpoint clamps without repeating an effect", calls == 5);
        key(host.screen(), "home");
        key(host.screen(), "left");
        check(
            "Home and left endpoint preserve zero without wrap",
            accepted.snapshot().value() == 0 && calls == 6);
        observe("endpoints");
        driver.capture("segmented-wide.png", () -> next(4));
        stage = 99;
      }
      case 4 -> {
        NativeClientProbe.resize(client, 620, 560);
        next(5);
      }
      case 5 -> {
        geometry(host.screen());
        check(
            "responsive reflow keeps original accepted state and author",
            accepted.snapshot().value() == 0 && authors == 1);
        focusChoice();
        key(host.screen(), "right");
        check(
            "reflowed native row still requests the original value",
            accepted.snapshot().value() == 1);
        var row = choice();
        double x = row.getX() + row.getWidth() / 8.0, y = row.getY() + row.getHeight() / 2.0;
        check(
            "native narrow pointer reaches the first actual segment",
            NativeClientProbe.pointerDown(host.screen(), x, y));
        NativeClientProbe.pointerUp(host.screen(), x, y, 0);
        check(
            "native pointer requests the original accepted zero", accepted.snapshot().value() == 0);
        focusChoice();
        key(host.screen(), "right");
        check(
            "pointer and keyboard share original readback",
            accepted.snapshot().value() == 1 && calls == 9);
        observe("narrow");
        driver.capture("segmented-narrow.png", () -> next(6));
        stage = 99;
      }
      case 6 -> {
        retired = choice();
        click(host.screen(), button(host.screen(), "Withdraw command"));
        next(7);
      }
      case 7 -> {
        int previous = calls;
        focusChoice();
        key(host.screen(), "end");
        check(
            "withdrawn command cannot change accepted state",
            calls == previous && accepted.snapshot().value() == 1);
        click(host.screen(), button(host.screen(), "Hide choice"));
        next(8);
      }
      case 8 -> {
        if (preferences.status().lifecycle() != ClientFileSettings.Lifecycle.READY) return false;
        int previous = calls;
        retired.setFocused(true);
        NativeClientProbe.key(retired, "key.keyboard.end", true);
        NativeClientProbe.key(retired, "key.keyboard.end", false);
        check(
            "retired branch is absent from native focus children",
            !widgets(host.screen()).contains(retired));
        check(
            "retired branch never enters an old change command",
            calls == previous && accepted.snapshot().value() == 1);
        host.back();
        check(
            "managed Back closes the original presentation",
            !host.isOpen() && NativeScreens.current(client) == parent);
        NativeClientProbe.resize(client, originalWidth, originalHeight);
        language("Localized");
        var screen = preferences.screen(parent, spec);
        if (!(screen instanceof SettingsScreen<?> form))
          throw new AssertionError("The original settings screen is required");
        settings = form;
        NativeScreens.open(client, settings);
        next(9);
      }
      case 9 -> {
        if (settings.editorView().availability() != EditorActor.Availability.READY
            || settings.editorView().snapshot().isEmpty()) return false;
        driver.capture("segmented-heading.png", () -> next(10));
        stage = 99;
      }
      case 10 -> {
        geometry(settings);
        check(
            "same original editor renders the retained section",
            settings.editorView().availability() == EditorActor.Availability.READY);
        check(
            "late-loaded section title reaches native navigation",
            navigation(settings, "Localized value") != null);
        click(settings, navigation(settings, "Localized value"));
        next(11);
      }
      case 11 -> {
        language("Reloaded");
        NativeClientProbe.resize(client, originalWidth, originalHeight);
        next(12);
      }
      case 12 -> {
        check(
            "language reload relabels native navigation",
            navigation(settings, "Reloaded value") != null);
        driver.capture("segmented-heading-reloaded.png", () -> next(13));
        stage = 99;
      }
      case 13 -> {
        settings.onClose();
        languageRestore();
        closed = !host.isOpen() && NativeScreens.current(client) == parent;
        check("original settings close returns to the original parent", closed);
        next(14);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private void languageRestore() {
    Language.inject(originalLanguage);
  }

  public void close() {
    languageRestore();
    if (host != null) host.close();
    if (settings != null && NativeScreens.current(client) == settings) settings.onClose();
  }

  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("status", stage == 14 ? "PASS" : "RUNNING");
    result.addProperty("stage", stage);
    result.addProperty("closed", closed);
    result.addProperty("authors", authors);
    result.addProperty("calls", calls);
    result.add("checks", checks);
    result.add("observations", observations);
    return result;
  }
}
