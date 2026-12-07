package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual catalogue inputs under a borrowed native host. No settings document backs the subject. */
final class PlatformSubjectCatalogueChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "SUBJECT_CATALOGUE", PlatformSubjectCatalogueChecks::new);
  }

  record Subject(boolean enabled, int kind, String caption, double amount) {}

  private static final FieldKey<Boolean> ENABLED = FieldKey.of("enabled", ValueTypes.bool());
  private static final FieldKey<Integer> KIND = FieldKey.of("kind", ValueTypes.integer(0, 1));
  private static final FieldKey<String> CAPTION = FieldKey.of("caption", ValueTypes.text(32));
  private static final ValueType<Double> AMOUNT_TYPE =
      ValueTypes.numericDisplay(
          ValueTypes.decimal(0, 1),
          new NumericDisplay(
                  "ratio",
                  List.of(new NumericDisplay.Unit("ratio", "Fraction", java.math.BigDecimal.ONE)),
                  new java.math.BigDecimal("0.001"),
                  Optional.empty(),
                  design.inherent.reform.serialization.DecimalText.Limits.CONFIGURATION)
              .withSlider());
  private static final FieldKey<Double> AMOUNT = FieldKey.of("amount", AMOUNT_TYPE);
  private static final ValueType<Subject> TYPE =
      RecordType.<Subject>builder(
              value ->
                  new Subject(
                      value.get(ENABLED), value.get(KIND), value.get(CAPTION), value.get(AMOUNT)))
          .field(ENABLED, Subject::enabled)
          .field(KIND, Subject::kind)
          .field(CAPTION, Subject::caption)
          .field(AMOUNT, Subject::amount)
          .build();
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private CallerScreen caller;
  private SubjectForms.Form<Subject> form;
  private EditBox retiredNumber;
  private Button retiredAction;
  private int stage, authors, customAuthors, originalWidth, originalHeight;
  private long frame;
  private Map<String, String> source;
  private boolean closed;

  private PlatformSubjectCatalogueChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private static UiText text(String value) {
    return UiText.of(Component.literal(value));
  }

  private void check(String name, boolean result) {
    if (!result) throw new AssertionError(name);
    checks.add(name);
  }

  private Subject value() {
    return form.value().snapshot().value();
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
    observe();
  }

  private void observe() {
    if (form != null && caller != null && caller.mount != null && caller.mount.isOpen()) {
      var observed = new JsonObject();
      observed.add("accepted", new Gson().toJsonTree(value()));
      observed.add("display", new Gson().toJsonTree(form.displayValue().snapshot().value()));
      var inputs = new JsonObject();
      for (var widget : widgets(caller))
        if (widget instanceof EditBox input)
          inputs.addProperty(input.getMessage().getString(), input.getValue());
      observed.add("inputs", inputs);
      observed.addProperty("authors", authors);
      observed.addProperty("customAuthors", customAuthors);
      observed.addProperty("reading", caller.mount.readingContent().narrationMessage().getString());
      observed.addProperty("currentScreen", NativeScreens.current(client) == caller);
      observed.addProperty(
          "lastAction",
          caller.mount.lastAction().map(value -> value.getClass().getSimpleName()).orElse("none"));
      facts.add("stage-" + stage, observed);
    }
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private void key(String key) {
    NativeClientProbe.key(caller, "key.keyboard." + key, true);
    NativeClientProbe.key(caller, "key.keyboard." + key, false);
  }

  private Checkbox toggle() {
    return widgets(caller).stream()
        .filter(Checkbox.class::isInstance)
        .map(Checkbox.class::cast)
        .filter(control -> control.getMessage().getString().equals("Enabled"))
        .findFirst()
        .orElseThrow();
  }

  private Map<String, String> sources() throws Exception {
    var result = new TreeMap<String, String>();
    var directory = client.gameDirectory.toPath().resolve("config/reform_platform_example");
    if (!Files.isDirectory(directory)) return result;
    try (var paths = Files.walk(directory)) {
      for (var path : paths.filter(Files::isRegularFile).toList()) {
        if (result.size() >= 64 || Files.size(path) > 1_048_576)
          throw new AssertionError("Fixture source inventory exceeds its bound");
        result.put(
            directory.relativize(path).toString(),
            HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))));
      }
    }
    return Map.copyOf(result);
  }

  public boolean tick() throws Exception {
    if (stage > 0 && stage < 20 && stage != 12 && !painted()) return false;
    observe();
    switch (stage) {
      case 0 -> {
        source = sources();
        originalWidth = client.getWindow().getWidth();
        originalHeight = client.getWindow().getHeight();
        caller = new CallerScreen();
        NativeScreens.open(client, caller);
        next(1);
      }
      case 1 -> {
        if (!client.isWindowActive()) {
          NativeClientProbe.requestWindowFocus(client);
          return false;
        }
        geometry(caller);
        check(
            "same subject type and one author supply all four control families",
            form.type() == TYPE && authors == 1 && customAuthors == 1);
        check(
            "subject screen exposes no persistence control",
            widgets(caller).stream()
                .noneMatch(control -> control.getMessage().getString().startsWith("Save")));
        retiredNumber = input(caller, "Amount");
        replace(caller, retiredNumber, "1e-");
        check(
            "current raw input does not reject its own native buffer event",
            caller.mount.lastAction().orElseThrow() instanceof UiActionResult.Applied);
        key("enter");
        next(2);
      }
      case 2 -> {
        check(
            "incomplete exact number stays raw without changing the subject",
            input(caller, "Amount").getValue().equals("1e-") && value().amount() == .2);
        driver.capture("subject-catalogue-invalid.png", () -> next(3));
        stage = 20;
      }
      case 3 -> {
        replace(caller, input(caller, "Amount"), "0.371");
        key("enter");
        next(4);
      }
      case 4 -> {
        check(
            "non-preset number accepts through the original complete subject",
            value().amount() == .371 && form.displayValue().snapshot().value().equals(value()));
        check("exact numeric input has native focus", focus(caller, input(caller, "Amount")));
        key("up");
        next(16);
      }
      case 16 -> {
        check(
            "native numeric step remains raw until explicit submission",
            input(caller, "Amount").getValue().equals("0.372") && value().amount() == .371);
        key("escape");
        retiredAction = button(caller, "Reset amount");
        click(caller, retiredAction);
        next(14);
      }
      case 14 -> {
        check(
            "guarded catalogue action edits only the original subject part",
            value().equals(new Subject(true, 0, "demo", .2)));
        replace(caller, input(caller, "Amount"), "0.371");
        key("enter");
        next(15);
      }
      case 15 -> {
        check(
            "exact numeric resubmission uses the same accepted subject", value().amount() == .371);
        replace(caller, input(caller, "Caption"), "pending");
        key("escape");
        next(5);
      }
      case 5 -> {
        check(
            "Escape discards only the pending caption",
            value().caption().equals("demo") && input(caller, "Caption").getValue().equals("demo"));
        replace(caller, input(caller, "Caption"), "reviewed");
        key("enter");
        next(6);
      }
      case 6 -> {
        check(
            "explicit text submission preserves unrelated properties",
            value().equals(new Subject(true, 0, "reviewed", .371)));
        click(caller, toggle());
        next(7);
      }
      case 7 -> {
        check(
            "conditional controls withdraw from the actual native tree",
            !value().enabled()
                && !widgets(caller).contains(retiredNumber)
                && widgets(caller).stream()
                    .noneMatch(
                        widget ->
                            widget instanceof EditBox
                                && widget.getMessage().getString().equals("Amount")));
        retiredNumber.insertText("9");
        NativeClientProbe.pressRetired(retiredAction);
        check("retired input callback cannot alter accepted state", value().amount() == .371);
        click(caller, toggle());
        next(8);
      }
      case 8 -> {
        check(
            "conditional remount retains the accepted number without reauthoring",
            value().enabled()
                && input(caller, "Amount").getValue().equals("0.371")
                && authors == 1
                && customAuthors == 1);
        var choice =
            widgets(caller).stream()
                .filter(widget -> widget.getMessage().getString().equals("Kind"))
                .filter(widget -> !(widget instanceof Button))
                .findFirst()
                .orElseThrow();
        check("choice is in the actual native focus path", focus(caller, choice));
        key("home");
        key("down");
        check("choice navigation does not accept", value().kind() == 0);
        key("enter");
        next(9);
      }
      case 9 -> {
        check(
            "choice accepts its typed value and preserves the same subject",
            value().equals(new Subject(true, 1, "reviewed", .371)));
        var caption = input(caller, "Caption");
        check("caption receives native focus", focus(caller, caption));
        caption.setCursorPosition(2);
        caption.setHighlightPos(5);
        NativeClientProbe.resize(client, 720, 480);
        next(10);
      }
      case 10 -> {
        var caption = input(caller, "Caption");
        geometry(caller);
        check(
            "native resize retains text selection and root identity",
            caption.getCursorPosition() == 2
                && caption.getHighlighted().equals("vie")
                && authors == 1
                && customAuthors == 1
                && value().caption().equals("reviewed"));
        NativeClientProbe.resize(client, originalWidth, originalHeight);
        next(11);
      }
      case 11 -> {
        check(
            "current reading has no stale invalid-input diagnostic",
            !caller.mount.readingContent().narrationMessage().getString().contains("incomplete"));
        check(
            "successful native edits leave no stale-event warning",
            caller.mount.lastAction().filter(UiActionResult.Refused.class::isInstance).isEmpty());
        driver.capture("subject-catalogue-ready.png", () -> next(12));
        stage = 20;
      }
      case 12 -> {
        check(
            "subject interactions leave registered fixture sources unchanged",
            source.equals(sources()));
        caller.closeHost();
        closed = !caller.mount.isOpen() && !caller.owner.isOpen();
        check("borrowed host explicitly closes its owned presentation", closed);
        NativeScreens.open(client, parent);
        stage = 13;
        return true;
      }
      default -> {}
    }
    return false;
  }

  private final class CallerScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Actual client thread required");
            },
            OwnerContext.Limits.STANDARD);
    ClientUiMount mount;

    CallerScreen() {
      super(Component.literal("Subject catalogue"));
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component(
                    (scope, unused) -> {
                      form =
                          SubjectForms.of(
                              scope,
                              DocumentId.parse("example:catalogue_subject"),
                              TYPE,
                              new Subject(true, 0, "demo", .2),
                              ui -> {
                                authors++;
                                ui.row(
                                    "identity",
                                    row -> {
                                      row.toggle(
                                              "enabled",
                                              new UiLens<>(
                                                  Subject::enabled,
                                                  (before, value) ->
                                                      new Subject(
                                                          value,
                                                          before.kind(),
                                                          before.caption(),
                                                          before.amount())))
                                          .label(text("Enabled"));
                                      row.choice(
                                              "kind",
                                              KIND.type(),
                                              new UiLens<>(
                                                  Subject::kind,
                                                  (before, value) ->
                                                      new Subject(
                                                          before.enabled(),
                                                          value,
                                                          before.caption(),
                                                          before.amount())),
                                              List.of(
                                                  new ControlChoice<>("first", text("First"), 0),
                                                  new ControlChoice<>("second", text("Second"), 1)))
                                          .label(text("Kind"));
                                    });
                                ui.text(
                                        "caption",
                                        CAPTION.type(),
                                        new UiLens<>(
                                            Subject::caption,
                                            (before, value) ->
                                                new Subject(
                                                    before.enabled(),
                                                    before.kind(),
                                                    value,
                                                    before.amount())))
                                    .label(text("Caption"));
                                var enabled =
                                    ui.context()
                                        .equalTo(
                                            "enabled-condition",
                                            ENABLED.type(),
                                            new UiLens<>(
                                                Subject::enabled,
                                                (before, value) ->
                                                    new Subject(
                                                        value,
                                                        before.kind(),
                                                        before.caption(),
                                                        before.amount())),
                                            true);
                                var reset =
                                    ui.context()
                                        .binding(
                                            "reset-amount-binding",
                                            AMOUNT_TYPE,
                                            new UiLens<>(
                                                Subject::amount,
                                                (before, value) ->
                                                    new Subject(
                                                        before.enabled(),
                                                        before.kind(),
                                                        before.caption(),
                                                        value)));
                                ui.when(
                                    "details",
                                    enabled,
                                    details -> {
                                      details.group(
                                          "amount-group",
                                          Component.literal("Numeric controls"),
                                          group ->
                                              group
                                                  .number(
                                                      "amount",
                                                      AMOUNT_TYPE,
                                                      new UiLens<>(
                                                          Subject::amount,
                                                          (before, value) ->
                                                              new Subject(
                                                                  before.enabled(),
                                                                  before.kind(),
                                                                  before.caption(),
                                                                  value)))
                                                  .label(text("Amount"))
                                                  .help(text("Fraction from zero to one"))
                                                  .presentation(
                                                      NumberControlMode.SLIDER_WITH_INPUT));
                                      details.action(
                                          "reset-amount",
                                          text("Reset amount"),
                                          text("Set this subject's amount to 0.2"),
                                          new UiCommand<Void>() {
                                            public List<UiRead<?>> dependencies() {
                                              return reset.changes().dependencies();
                                            }

                                            public UiAvailability availability() {
                                              return reset.changes().availability();
                                            }

                                            public UiActionResult invoke(Void ignored) {
                                              return reset.changes().invoke(.2);
                                            }
                                          });
                                    });
                                ui.information(
                                    "purpose",
                                    text("Subject controls"),
                                    text(
                                        "Edits apply only to this local subject. Enter accepts an exact input; Escape discards it."));
                                ui.custom(
                                    "accepted",
                                    context -> {
                                      customAuthors++;
                                      return Views.text(
                                          "value",
                                          text("Accepted caption"),
                                          UiText.from(
                                              context.value(),
                                              value -> Component.literal(value.caption())));
                                    });
                              });
                      return form.content();
                    },
                    "catalogue")
                .bounds(bounds)
                .theme(theme())
                .build();
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public void removed() {
      if (mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null) mount.close();
      if (owner.isOpen()) owner.close();
    }
  }

  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("status", stage == 13 && closed ? "PASS" : "INCOMPLETE");
    result.addProperty("stage", stage);
    result.add("checks", checks.deepCopy());
    result.add("facts", facts.deepCopy());
    result.addProperty("authors", authors);
    result.addProperty("customAuthors", customAuthors);
    result.addProperty("presentationClosed", closed);
    result.addProperty(
        "scope",
        "Fixture-dispatched actual native controls and borrowed host; no physical keyboard, preview/GPU preparation, managed-host or settings-owner claim");
    return result;
  }

  public void close() {
    if (caller != null) caller.closeHost();
    if (originalWidth > 0 && originalHeight > 0)
      NativeClientProbe.resize(client, originalWidth, originalHeight);
    NativeScreens.open(client, parent);
  }
}
