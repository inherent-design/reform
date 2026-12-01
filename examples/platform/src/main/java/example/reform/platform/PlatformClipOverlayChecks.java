package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.reference.*;
import design.inherent.reform.value.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Original reference input, root completion and native tooltip calls through measured clips. */
final class PlatformClipOverlayChecks implements PlatformFormProbe.Scene {
  private static final String PREFIX = "fixture:profile_00";
  private static final String SUGGEST = "Clipped ID suggestions";
  private static final String HOVER =
      "Hover this deliberately long native action through its clipped left region";
  private static final int BACKGROUND = 0xff315361, INPUT_BACKGROUND = 0xff27535f;
  private static final FieldPath FIELD = PlatformPickerChecks.ART_ROLE.field();
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final boolean completionOnly;
  private final JsonArray checks = new JsonArray(), pointerFacts = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private final JsonObject enterFacts = new JsonObject();
  private final JsonObject helpPolicy = new JsonObject();
  private int helpBaseline;
  private final int[] width = new int[1], height = new int[1];
  private final int oldScale;
  private ClientEditor<?> editor;
  private Object actions;
  private ClientFieldParts<?> parts;
  private UiScope scope;
  private ReferenceActions<String, List<String>> source;
  private ReferenceSuggestions<?> suggestions;
  private EditBox input;
  private Button hover;
  private int renderBaseline;
  private Path file;
  private byte[] bytes;
  private BasicFileAttributes attrs;
  private DraftTree original;
  private DraftTree helpDraft;
  private design.inherent.reform.operation.OperationHandle<?> helpEdit;
  private static final String INVALID_HELP_RAW = "x".repeat(129);
  private String originalRaw;
  private DraftRevision typedRevision;
  private int stage, factories, retirements, hiddenSearches, hoverBaseline, activations;
  private final AtomicInteger searches = new AtomicInteger(), lookups = new AtomicInteger();
  private long frame, quietSince, hiddenGeneration;
  private double clipX, clipRight, pointerX, pointerY;
  private boolean popupClosed,
      recoveryQuiet,
      hoverPositive,
      hoverNegative,
      complete,
      actorReady,
      clippedEnterPreserved;

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "CLIP_OVERLAYS", PlatformClipOverlayChecks::new);
  }

  private PlatformClipOverlayChecks(PlatformFormProbe.Driver driver) {
    this(driver, false);
  }

  static CompletionStage<JsonObject> runCompletion(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "CLIP_COMPLETION", driver -> new PlatformClipOverlayChecks(driver, true));
  }

  private PlatformClipOverlayChecks(PlatformFormProbe.Driver driver, boolean completionOnly) {
    this.driver = driver;
    this.completionOnly = completionOnly;
    NativeClientProbe.size(client, width, height);
    oldScale = client.options.guiScale().get();
    client.options.guiScale().set(2);
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private void check(String label, boolean value) {
    if (!value) throw new AssertionError(label + ": " + diagnostic());
    checks.add(label);
  }

  private Screen screen() {
    return editor.screen();
  }

  private DraftTree draft() {
    return editor.view().snapshot().orElseThrow().draft();
  }

  private String raw() {
    return ((DraftNode.Scalar) draft().at(FIELD)).raw();
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 6;
  }

  private void waitFrames() {
    frame = PlatformFrameObservations.sequence();
  }

  private void key(String name) {
    NativeClientProbe.key(screen(), "key.keyboard." + name, true);
    NativeClientProbe.key(screen(), "key.keyboard." + name, false);
  }

  private ReferenceActions<String, List<String>> source() {
    if (source == null) {
      source =
          PlatformPickerChecks.settings.references(
              PlatformPickerChecks.SOURCE,
              ValueTypes.text(128),
              ValueTypes.list(ValueTypes.text(128), 8).snapshotPolicy(),
              PlatformPickerChecks.LIMITS);
      source.bind(
          "clip-overlay-v1",
          stamp -> {
            var rows = new ArrayList<ReferenceIndex.Entry<String, List<String>>>();
            for (int i = 0; i < 4; i++)
              rows.add(
                  new ReferenceIndex.Entry<>(
                      PlatformPickerChecks.id(i),
                      List.of(),
                      "Profile " + i,
                      "Profile " + i,
                      Map.of()));
            var index =
                new ReferenceIndex<>(
                    stamp,
                    ValueTypes.text(128),
                    ValueTypes.list(ValueTypes.text(128), 8).snapshotPolicy(),
                    PlatformPickerChecks.LIMITS,
                    rows);
            return new ReferenceResolver<>() {
              public ReferenceStamp stamp() {
                return stamp;
              }

              public boolean supports(ReferenceQuery.Match match) {
                return index.supports(match);
              }

              public ReferencePage<String> search(ReferenceQuery query) {
                searches.incrementAndGet();
                return index.search(query);
              }

              public ReferenceResolution<List<String>> resolve(String key) {
                lookups.incrementAndGet();
                return index.resolve(key);
              }
            };
          });
    }
    return source;
  }

  private ViewSpec content(UiScope mounted, ClientFieldParts<?> field) {
    factories++;
    scope = mounted;
    parts = field;
    mounted.onRetire(() -> retirements++);
    var picker =
        ReferencePicker.open(
            mounted,
            field.binding(),
            PlatformPickerChecks.DEFINITION,
            PlatformPickerChecks.SOURCE,
            this::source,
            List.of(PlatformPickerChecks.MODEL_ROLE, PlatformPickerChecks.ART_ROLE),
            Map.of("artwork", field.frontend()),
            PlatformPickerChecks.POLICY,
            System::nanoTime);
    suggestions = picker.suggestions(ReferenceSuggestions.Policy.STANDARD);
    var expanded =
        mounted.local(
            new ViewStateKey<>(DocumentId.parse("fixture:clip_manual_id"), ValueTypes.bool()),
            true);
    var surface =
        field.controlSurface(
            "surface",
            Views.text("purpose", Component.empty(), text("Type an ID without saving.")),
            UiBindings.local(expanded),
            UiText.of(text("Artwork ID")),
            new CompletionParts(suggestions, UiText.of(text(SUGGEST)), 4));
    var action =
        Views.action(
            "hover-action",
            UiText.of(text(HOVER)),
            UiText.of(text("Native hover fixture")),
            new UiCommand<Void>() {
              public UiAvailability availability() {
                return completionOnly
                    ? UiAvailability.READY
                    : UiAvailability.blocked(
                        "fixture.hover_unavailable", "Native clipped hover detail");
              }

              public UiActionResult invoke(Void ignored) {
                activations++;
                return new UiActionResult.Applied();
              }
            });
    return Views.column(
        "field",
        List.of(
            field.label("label"),
            Views.clip(
                "input-crop",
                new UiLayout.Insets(0, 0, 0, 100),
                Views.theme(
                    "input-color",
                    ThemePatch.empty().set(ThemeValues.Role.SURFACE_SELECTED, INPUT_BACKGROUND),
                    Views.background(
                        "input-background",
                        ThemeValues.Role.SURFACE_SELECTED,
                        Views.row(
                            "responsive",
                            new UiLayout.Row(6, 6),
                            List.of(
                                Views.frame(
                                    "leading",
                                    new UiLayout.Frame(
                                        UiLayout.Offer.fixed(320), 0, UiLayout.Alignment.START),
                                    Views.text(
                                        "context",
                                        text("Original reference input"),
                                        text("The row stacks in a narrow offer."))),
                                Views.frame(
                                    "input-offer",
                                    new UiLayout.Frame(
                                        UiLayout.Offer.flexible(220, 240),
                                        0,
                                        UiLayout.Alignment.START),
                                    surface)))))),
            field.feedback("feedback"),
            Views.frame(
                "hover-width",
                new UiLayout.Frame(UiLayout.Offer.fixed(300), 0, UiLayout.Alignment.START),
                Views.clip(
                    "hover-crop",
                    new UiLayout.Insets(0, 0, 0, 60),
                    Views.theme(
                        "hover-color",
                        ThemePatch.empty().set(ThemeValues.Role.SURFACE_SELECTED, BACKGROUND),
                        Views.background(
                            "hover-background",
                            ThemeValues.Role.SURFACE_SELECTED,
                            Views.column("hover", List.of(action))))))));
  }

  private void open() throws Exception {
    file =
        client
            .gameDirectory
            .toPath()
            .resolve("config/reform_platform_example/picker_profiles.json");
    bytes = Files.readAllBytes(file);
    attrs = Files.readAttributes(file, BasicFileAttributes.class);
    NativeClientProbe.resize(client, 1280, 900);
    var options =
        new ClientFormOptions<PlatformPickerChecks.Profile>(FormPresentation.EMPTY, Map.of())
            .withComponent(FIELD, this::content);
    editor =
        PlatformPickerChecks.settings
            .form(text("Clipped completion and hover"), options)
            .open(parent);
    actions = editor.actions();
    NativeScreens.open(client, screen());
  }

  private void observe(String phase) {
    var item = new JsonObject();
    item.addProperty("screenWidth", screen().width);
    item.addProperty("screenHeight", screen().height);
    int[] nativeWidth = new int[1], nativeHeight = new int[1];
    NativeClientProbe.size(client, nativeWidth, nativeHeight);
    item.addProperty("nativeWidth", nativeWidth[0]);
    item.addProperty("nativeHeight", nativeHeight[0]);
    item.addProperty("x", input.getX());
    item.addProperty("y", input.getY());
    item.addProperty("width", input.getWidth());
    item.addProperty("focused", input.isFocused());
    item.addProperty("raw", input.getValue());
    item.addProperty("cursor", input.getCursorPosition());
    item.addProperty("selected", input.getHighlighted());
    item.addProperty("searches", searches.get());
    item.addProperty("lookups", lookups.get());
    var state = suggestions.state().snapshot().value();
    item.addProperty("generation", state.generation());
    item.addProperty("phase", state.phase().name());
    item.addProperty("narratedPopup", screen().getNarrationMessage().getString().contains(SUGGEST));
    item.addProperty(
        "inputNarratedPopup",
        NativeClientProbe.narration(input::updateNarration).contains(SUGGEST));
    item.addProperty("tooltipSchedules", PlatformClipOverlayObservations.count());
    facts.add(phase, item);
  }

  private void capture(String phase, int next) {
    driver.capture("clip-overlay-" + phase + ".png", () -> stage = next);
    stage = -1;
  }

  private void popupBounds(String phase, boolean partial) {
    try {
      var image =
          javax.imageio.ImageIO.read(
              client
                  .gameDirectory
                  .toPath()
                  .resolve("platform-clip-overlay-" + phase + ".png")
                  .toFile());
      int left = image.getWidth(), right = -1, top = image.getHeight(), bottom = -1;
      for (int y = 0; y < image.getHeight(); y++)
        for (int x = 0; x < image.getWidth(); x++)
          if (image.getRGB(x, y) == INPUT_BACKGROUND) {
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
          }
      check(
          "actual input crop has native painted bounds: " + phase, right >= left && bottom >= top);
      double x = (double) left * screen().width / image.getWidth(),
          r = (double) (right + 1) * screen().width / image.getWidth();
      double y = (double) top * screen().height / image.getHeight(),
          b = (double) (bottom + 1) * screen().height / image.getHeight();
      var observed = facts.getAsJsonObject(phase);
      observed.addProperty("clipLeft", x);
      observed.addProperty("clipRight", r);
      observed.addProperty("clipTop", y);
      observed.addProperty("clipBottom", b);
      check(
          "native input is " + (partial ? "partly clipped" : "wholly contained") + ": " + phase,
          (partial ? input.getX() < x && input.getRight() > x : input.getX() >= x)
              && input.getRight() <= r
              && input.getY() >= y
              && input.getY() + input.getHeight() <= b);
    } catch (Exception failed) {
      throw new AssertionError(failed);
    }
  }

  private void move(double x, double y) {
    pointerX = x;
    pointerY = y;
    rememberPointer(pointerObservation("before move"));
    NativeClientProbe.movePointer(client, screen(), x, y);
    renderBaseline = PlatformClipOverlayObservations.renderCount();
    waitFrames();
  }

  private void rememberPointer(JsonObject sample) {
    if (pointerFacts.size() == 16) pointerFacts.remove(0);
    pointerFacts.add(sample);
  }

  private JsonObject pointerObservation(String phase) {
    var r = new JsonObject();
    var pos = NativeClientProbe.cursorPosition(client);
    var window = client.getWindow();
    r.addProperty("phase", phase);
    r.addProperty("stage", stage);
    r.addProperty("activeWindow", client.isWindowActive());
    r.addProperty("requestedX", pointerX);
    r.addProperty("requestedY", pointerY);
    r.addProperty("backendX", Double.isFinite(pos[0]) ? Double.toString(pos[0]) : "unavailable");
    r.addProperty("backendY", Double.isFinite(pos[1]) ? Double.toString(pos[1]) : "unavailable");
    r.addProperty("handlerX", client.mouseHandler.xpos());
    r.addProperty("handlerY", client.mouseHandler.ypos());
    r.addProperty(
        "scaledHandlerX", client.mouseHandler.xpos() * screen().width / window.getScreenWidth());
    r.addProperty(
        "scaledHandlerY", client.mouseHandler.ypos() * screen().height / window.getScreenHeight());
    r.addProperty("screenWidth", screen().width);
    r.addProperty("screenHeight", screen().height);
    r.addProperty("windowWidth", window.getScreenWidth());
    r.addProperty("windowHeight", window.getScreenHeight());
    r.addProperty("clipLeft", clipX);
    r.addProperty("clipRight", clipRight);
    if (hover != null) {
      r.addProperty("hoverX", hover.getX());
      r.addProperty("hoverY", hover.getY());
      r.addProperty("hoverWidth", hover.getWidth());
      r.addProperty("hoverHeight", hover.getHeight());
      r.addProperty("hovered", hover.isHovered());
    }
    return r;
  }

  private boolean hoverFramesReady() {
    if (!painted() || PlatformClipOverlayObservations.renderCount() <= renderBaseline) return false;
    if (cursorArrived()) return true;
    if (PlatformFrameObservations.sequence() - frame < 30) return false;
    rememberPointer(pointerObservation("native cursor did not arrive"));
    throw new AssertionError(
        "Original native movement handler did not retain its event: "
            + pointerFacts.get(pointerFacts.size() - 1));
  }

  private boolean nativeSize(int w, int h) {
    int[] actualWidth = new int[1], actualHeight = new int[1];
    NativeClientProbe.size(client, actualWidth, actualHeight);
    return actualWidth[0] == w && actualHeight[0] == h;
  }

  private boolean cursorArrived() {
    var window = client.getWindow();
    return Math.abs(
                client.mouseHandler.xpos() * screen().width / window.getScreenWidth() - pointerX)
            < 3
        && Math.abs(
                client.mouseHandler.ypos() * screen().height / window.getScreenHeight() - pointerY)
            < 3;
  }

  @Override
  public boolean tick() throws Exception {
    if (editor != null && editor.isOpen() && editor.actions() != actions)
      throw new AssertionError("Original editor actions changed");
    if (stage >= 7 && stage <= 11) hover = button(screen(), HOVER);
    switch (stage) {
      case 0 -> {
        if (PlatformPickerChecks.settings.runtime().isEmpty()) return false;
        open();
        stage = 1;
      }
      case 1 -> {
        if (!actorReady) {
          if (editor.view().availability()
                  != design.inherent.reform.owner.EditorActor.Availability.READY
              || editor.busy()) return false;
          original = draft();
          originalRaw = raw();
          actorReady = true;
          waitFrames();
          return false;
        }
        if (!painted() || parts == null) return false;
        input = input(screen(), "Artwork");
        check("one original field component mounted", factories == 1);
        replace(screen(), input, PREFIX);
        stage = 2;
      }
      case 2 -> {
        if (editor.busy() || !raw().equals(PREFIX)) return false;
        if (suggestions.state().snapshot().value().phase() != PickerState.Phase.READY) return false;
        check(
            "actual prefix source supplies four suggestions",
            suggestions.state().snapshot().value().choices().size() == 4);
        key("down");
        input.setCursorPosition(2);
        input.setHighlightPos(5);
        key("left.shift");
        typedRevision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        waitFrames();
        stage = 3;
      }
      case 3 -> {
        if (!painted()) return false;
        check(
            "current wholly visible original input exposes its native popup",
            input.isFocused() && screen().getNarrationMessage().getString().contains(SUGGEST));
        observe("wide");
        driver.capture(
            "clip-overlay-wide.png",
            () -> {
              popupBounds("wide", false);
              NativeClientProbe.resize(client, 480, 900);
              waitFrames();
              stage = 4;
            });
        stage = -1;
      }
      case 4 -> {
        if (!painted() || !nativeSize(480, 900)) return false;
        observe("partial");
        check(
            "partial crop preserves the original focused field and buffer",
            input.isFocused()
                && input.getValue().equals(PREFIX)
                && input.getCursorPosition() == 2
                && input.getHighlighted().equals(PREFIX.substring(2, 5)));
        driver.capture(
            "clip-overlay-partial.png",
            () -> {
              popupBounds("partial", true);
              check(
                  "clipped anchor closes popup without accepting its active suggestion",
                  !screen().getNarrationMessage().getString().contains(SUGGEST)
                      && !NativeClientProbe.narration(input::updateNarration).contains(SUGGEST)
                      && DraftRevision.of(editor.view().snapshot().orElseThrow())
                          .equals(typedRevision));
              popupClosed = true;
              hiddenSearches = searches.get();
              hiddenGeneration = suggestions.state().snapshot().value().generation();
              enterFacts.addProperty("pressed", true);
              enterFacts.addProperty(
                  "handled", NativeClientProbe.key(screen(), "key.keyboard.enter", true));
              NativeClientProbe.key(screen(), "key.keyboard.enter", false);
              quietSince = System.nanoTime();
              waitFrames();
              stage = 41;
            });
        stage = -1;
      }
      case 41 -> {
        if (!painted() || editor.busy() || System.nanoTime() - quietSince < 350_000_000L)
          return false;
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        enterFacts.addProperty("raw", input.getValue());
        enterFacts.addProperty("cursor", input.getCursorPosition());
        enterFacts.addProperty("selected", input.getHighlighted());
        enterFacts.addProperty("focused", input.isFocused());
        enterFacts.addProperty(
            "wholeDraftUnchanged",
            DraftRevision.of(editor.view().snapshot().orElseThrow()).equals(typedRevision));
        enterFacts.addProperty("sameOwner", editor.actions() == actions);
        enterFacts.addProperty(
            "sourceUnchanged",
            Arrays.equals(bytes, Files.readAllBytes(file))
                && attrs.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attrs.fileKey(), after.fileKey()));
        enterFacts.addProperty("searches", searches.get());
        enterFacts.addProperty("generation", suggestions.state().snapshot().value().generation());
        enterFacts.addProperty(
            "rootPopup", screen().getNarrationMessage().getString().contains(SUGGEST));
        enterFacts.addProperty(
            "inputPopup", NativeClientProbe.narration(input::updateNarration).contains(SUGGEST));
        check(
            "native Enter on the clipped anchor preserves the whole draft and source",
            enterFacts.get("wholeDraftUnchanged").getAsBoolean()
                && enterFacts.get("sameOwner").getAsBoolean()
                && enterFacts.get("sourceUnchanged").getAsBoolean()
                && input.getValue().equals(PREFIX)
                && input.isFocused()
                && input.getCursorPosition() == 2
                && input.getHighlighted().equals(PREFIX.substring(2, 5)));
        check(
            "clipped Enter neither exposes the offer nor starts source work",
            !enterFacts.get("rootPopup").getAsBoolean()
                && !enterFacts.get("inputPopup").getAsBoolean()
                && searches.get() == hiddenSearches
                && suggestions.state().snapshot().value().generation() == hiddenGeneration);
        clippedEnterPreserved = true;
        NativeClientProbe.resize(client, 1280, 900);
        quietSince = System.nanoTime();
        waitFrames();
        stage = 5;
      }
      case 5 -> {
        if (!painted() || !nativeSize(1280, 900) || System.nanoTime() - quietSince < 350_000_000L)
          return false;
        observe("returned");
        check(
            "geometry recovery alone does not start a new suggestion demand",
            searches.get() == hiddenSearches
                && suggestions.state().snapshot().value().generation() == hiddenGeneration);
        recoveryQuiet = true;
        check(
            "same native input owner caret selection and draft survived crop recovery",
            input == input(screen(), "Artwork")
                && input.isFocused()
                && input.getCursorPosition() == 2
                && input.getHighlighted().equals(PREFIX.substring(2, 5))
                && DraftRevision.of(editor.view().snapshot().orElseThrow()).equals(typedRevision));
        driver.capture(
            "clip-overlay-returned.png",
            () -> {
              key("down");
              stage = 6;
            });
        stage = -1;
      }
      case 6 -> {
        if (suggestions.state().snapshot().value().phase() != PickerState.Phase.READY
            || !screen().getNarrationMessage().getString().contains(SUGGEST)) return false;
        check(
            "explicit native Down reopens current source-stamped suggestions without accepting",
            raw().equals(PREFIX));
        key("escape");
        if (completionOnly) {
          replace(screen(), input, originalRaw);
          stage = 12;
          return false;
        }
        hover = button(screen(), HOVER);
        check("declared action has its actual unavailable-state tooltip", !hover.active);
        PlatformClipOverlayObservations.watch(HOVER, screen());
        check("hover target is not keyboard focused", !hover.isFocused());
        move(2, 2);
        stage = 7;
      }
      case 7 -> {
        if (!hoverFramesReady()) return false;
        driver.capture(
            "clip-overlay-hover-baseline.png",
            () -> {
              try {
                var image =
                    javax.imageio.ImageIO.read(
                        client
                            .gameDirectory
                            .toPath()
                            .resolve("platform-clip-overlay-hover-baseline.png")
                            .toFile());
                int min = image.getWidth(), max = -1;
                for (int y = 0; y < image.getHeight(); y++)
                  for (int x = 0; x < image.getWidth(); x++)
                    if (image.getRGB(x, y) == BACKGROUND) {
                      min = Math.min(min, x);
                      max = Math.max(max, x);
                    }
                check("actual native crop paints a nonempty bounded hover region", max >= min);
                clipX = (double) min * screen().width / image.getWidth();
                clipRight = (double) (max + 1) * screen().width / image.getWidth();
                check(
                    "native target spans both clipped and visible pointer regions",
                    hover.getX() + 3 < clipX && hover.getRight() > clipX + 5);
                hoverBaseline = PlatformClipOverlayObservations.count();
                move(
                    Math.min(hover.getRight() - 3, clipRight - 3),
                    hover.getY() + hover.getHeight() / 2.0);
                stage = 8;
              } catch (Exception failed) {
                throw new AssertionError(failed);
              }
            });
        stage = -1;
      }
      case 8 -> {
        if (!hoverFramesReady()) return false;
        check(
            "visible native pointer acquires the current declared action",
            PlatformClipOverlayObservations.hovered());
        if (PlatformClipOverlayObservations.count() <= hoverBaseline) return false;
        check("visible native pointer hover schedules the actual tooltip", true);
        hoverPositive = true;
        observe("hover-visible");
        driver.capture(
            "clip-overlay-hover-visible.png",
            () -> {
              move(hover.getX() + 3, hover.getY() + hover.getHeight() / 2.0);
              stage = 9;
            });
        stage = -1;
      }
      case 9 -> {
        if (!hoverFramesReady()) return false;
        check(
            "clipped pointer cannot acquire native hover",
            !PlatformClipOverlayObservations.hovered());
        hoverBaseline = PlatformClipOverlayObservations.count();
        renderBaseline = PlatformClipOverlayObservations.renderCount();
        waitFrames();
        stage = 10;
      }
      case 10 -> {
        if (!hoverFramesReady()) return false;
        check(
            "settled clipped pointer schedules no native tooltip",
            !PlatformClipOverlayObservations.hovered()
                && PlatformClipOverlayObservations.count() == hoverBaseline);
        hoverNegative = true;
        observe("hover-clipped");
        driver.capture(
            "clip-overlay-hover-clipped.png",
            () -> {
              move(
                  Math.min(hover.getRight() - 3, clipRight - 3),
                  hover.getY() + hover.getHeight() / 2.0);
              stage = 11;
            });
        stage = -1;
      }
      case 11 -> {
        if (!hoverFramesReady()) return false;
        if (PlatformClipOverlayObservations.count() <= hoverBaseline) return false;
        check(
            "visible pointer recovery restores original tooltip without activation",
            PlatformClipOverlayObservations.hovered()
                && PlatformClipOverlayObservations.count() > hoverBaseline
                && activations == 0);
        observe("hover-returned");
        driver.capture(
            "clip-overlay-hover-returned.png",
            () -> {
              replace(screen(), input, originalRaw);
              stage = 12;
            });
        stage = -1;
      }
      case 12 -> {
        if (editor.busy() || !raw().equals(originalRaw)) return false;
        check("whole original draft restored without saving", draft().sameValue(original));
        var now = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "source bytes timestamp and nullable identity unchanged",
            Arrays.equals(bytes, Files.readAllBytes(file))
                && now.lastModifiedTime().equals(attrs.lastModifiedTime())
                && Objects.equals(now.fileKey(), attrs.fileKey()));
        if (completionOnly) finish();
        else {
          hover = button(screen(), HOVER);
          hover.setTooltipDelay(java.time.Duration.ofMillis(300));
          move(2, 2);
          waitFrames();
          stage = 120;
        }
      }
      case 120 -> {
        if (!painted()) return false;
        PlatformHelpObservations.watch(hover, screen());
        move(Math.min(hover.getRight() - 3, clipRight - 3), hover.getY() + hover.getHeight() / 2.0);
        stage = 121;
      }
      case 121 -> {
        if (PlatformHelpObservations.count() == 0) return false;
        var observed = PlatformHelpObservations.snapshot();
        check(
            "native tooltip scheduling respects explicit review-local 300 ms delay",
            observed.getAsJsonObject("first").get("elapsedMillis").getAsLong() >= 300);
        helpPolicy.add("delayedHover", observed);
        move(2, 2);
        waitFrames();
        stage = 122;
      }
      case 122 -> {
        if (!painted()) return false;
        helpBaseline = PlatformHelpObservations.count();
        waitFrames();
        stage = 123;
      }
      case 123 -> {
        if (!painted()) return false;
        check(
            "native tooltip leaving has no deferred scheduling grace",
            PlatformHelpObservations.count() == helpBaseline);
        helpPolicy.addProperty("leaveQuiet", true);
        PlatformHelpObservations.watch(hover, screen());
        move(Math.min(hover.getRight() - 3, clipRight - 3), hover.getY() + hover.getHeight() / 2.0);
        stage = 124;
      }
      case 124 -> {
        if (PlatformHelpObservations.count() == 0) return false;
        var observed = PlatformHelpObservations.snapshot();
        check(
            "native tooltip rehover starts a fresh 300 ms delay",
            observed.getAsJsonObject("first").get("elapsedMillis").getAsLong() >= 300);
        helpPolicy.add("rehover", observed);
        helpEdit =
            editor
                .actions()
                .edit(
                    design.inherent.reform.operation.OperationDescriptor.EntryPoint.COMMAND,
                    new DraftEdit(
                        editor.view().snapshot().orElseThrow().target(FIELD),
                        new DraftEdit.SetRaw(INVALID_HELP_RAW)));
        stage = 1241;
      }
      case 1241 -> {
        if (!helpEdit.completion().toCompletableFuture().isDone()
            || editor.busy()
            || !raw().equals(INVALID_HELP_RAW)) return false;
        check(
            "original COMMAND stages an actual over-limit invalid text draft",
            helpEdit.snapshot().state()
                == design.inherent.reform.operation.OperationSnapshot.State.COMPLETED);
        helpDraft = draft();
        click(screen(), input);
        NativeClientProbe.keyboardEvent(client, screen(), "key.keyboard.right");
        check(
            "actual native keyboard handler preserves original input focus",
            input.isFocused() && client.getLastInputType().isKeyboard());
        PlatformHelpObservations.watch(input, screen());
        move(Math.min(hover.getRight() - 3, clipRight - 3), hover.getY() + hover.getHeight() / 2.0);
        waitFrames();
        stage = 125;
      }
      case 125 -> {
        if (!painted() || PlatformHelpObservations.count() == 0) return false;
        var observed = PlatformHelpObservations.snapshot();
        var first = observed.getAsJsonObject("first");
        check(
            "keyboard-focused help still schedules with pointer over unrelated action",
            input.isFocused()
                && first.get("focused").getAsBoolean()
                && first.get("keyboard").getAsBoolean()
                && !first.get("hovered").getAsBoolean());
        helpPolicy.add("keyboardFocus", observed);
        check(
            "help and native keyboard navigation preserve the actual invalid draft",
            draft().sameValue(helpDraft));
        helpPolicy.addProperty("helpNavigationPreservedDraft", true);
        replace(screen(), input, originalRaw);
        waitFrames();
        stage = 126;
      }
      case 126 -> {
        if (!painted() || editor.busy() || !raw().equals(originalRaw)) return false;
        helpBaseline = PlatformHelpObservations.count();
        waitFrames();
        stage = 127;
      }
      case 127 -> {
        if (!painted()) return false;
        check(
            "repaired validation cannot schedule late error help for the retained control",
            PlatformHelpObservations.count() == helpBaseline);
        check(
            "explicit repair restores the whole original draft after help checks",
            draft().sameValue(original));
        var now = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "help leaves original source bytes time and identity unchanged",
            Arrays.equals(bytes, Files.readAllBytes(file))
                && now.lastModifiedTime().equals(attrs.lastModifiedTime())
                && Objects.equals(now.fileKey(), attrs.fileKey()));
        helpPolicy.addProperty("removedQuiet", true);
        helpPolicy.addProperty("restoredOwner", true);
        helpPolicy.addProperty("complete", true);
        finish();
      }
      default -> {}
    }
    return complete;
  }

  private void finish() {
    editor.close();
    if (source != null) source.close();
    check(
        "actual field scope and owned source close once",
        !scope.isOpen() && retirements == 1 && source != null && !source.isOpen());
    complete = true;
    stage = 13;
  }

  @Override
  public void close() {
    PlatformHelpObservations.clear();
    PlatformClipOverlayObservations.clear();
    if (editor != null && editor.isOpen()) editor.close();
    if (source != null) source.close();
    NativeScreens.open(client, parent);
    client.options.guiScale().set(oldScale);
    NativeClientProbe.resize(client, width[0], height[0]);
  }

  @Override
  public JsonObject report() {
    var r = new JsonObject();
    r.addProperty("scopeMode", completionOnly ? "completion-only" : "completion-and-hover");
    r.addProperty("passed", complete);
    r.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    r.addProperty("factories", factories);
    r.addProperty("retirements", retirements);
    r.addProperty("searches", searches.get());
    r.addProperty("lookups", lookups.get());
    r.addProperty("activations", activations);
    r.addProperty("popupClosed", popupClosed);
    r.addProperty("recoveryQuiet", recoveryQuiet);
    r.addProperty("clippedEnterPreserved", clippedEnterPreserved);
    r.add("enter", enterFacts.deepCopy());
    r.addProperty("hoverPositive", hoverPositive);
    r.addProperty("hoverNegative", hoverNegative);
    r.addProperty("hoverAttachments", PlatformClipOverlayObservations.attachments());
    r.addProperty("nativeHoverRenderCalls", PlatformClipOverlayObservations.renderCount());
    r.addProperty("tooltipSchedules", PlatformClipOverlayObservations.count());
    r.addProperty("lastTooltipFrame", PlatformClipOverlayObservations.lastFrame());
    r.add("checks", checks.deepCopy());
    r.add("pointerFacts", pointerFacts.deepCopy());
    r.add("nativeHoverRenders", PlatformClipOverlayObservations.renders());
    r.add("facts", facts.deepCopy());
    r.add("helpPolicy", helpPolicy.deepCopy());
    r.add("helpCurrent", PlatformHelpObservations.snapshot());
    r.addProperty(
        "scope",
        completionOnly
            ? "Original standalone reference editor/completion only; actual resize/painted anchor bounds/root and input narration/cache recovery, draft and source restoration, real scope/source close. No hover, OS/IME/audio, READ revocation, entered-work, prepared graphics, GPU completion or consumer/full54 claim."
            : "Original standalone reference editor/completion; real resize and explicit original MouseHandler movement events on a declared unavailable action; passive current native widget/tooltip-holder observation, original tooltip delay and fresh actual render. Backend event delivery remains unqualified. No physical HID/IME/audio, READ revocation, prepared graphics, GPU completion or consumer/full54 claim.");
    return r;
  }

  @Override
  public String diagnostic() {
    return "clip overlays stage="
        + stage
        + " gui="
        + (editor == null || !editor.isOpen()
            ? "unmounted"
            : screen().width + "x" + screen().height)
        + " factories="
        + factories
        + " searches="
        + searches
        + " hidden="
        + hiddenSearches
        + " tooltip="
        + PlatformClipOverlayObservations.count()
        + (input == null
            ? ""
            : " input="
                + input.getX()
                + ","
                + input.getY()
                + ","
                + input.getWidth()
                + " focused="
                + input.isFocused()
                + " raw="
                + input.getValue())
        + (suggestions == null || !scope.isOpen()
            ? ""
            : " suggestions=" + suggestions.state().snapshot().value().phase());
  }
}
