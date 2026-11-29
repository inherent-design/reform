package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The actual reference field, original input, and shared manual-ID disclosure. */
public final class PlatformFieldDisclosureChecks implements PlatformFormProbe.Scene {
  private static final FieldPath FIELD = FieldPath.ROOT.field("block");
  private static PlatformFieldDisclosureChecks observing;

  private record Box(int x, int y, int width, int height) {
    int right() {
      return x + width;
    }

    int bottom() {
      return y + height;
    }

    boolean contains(Box b) {
      return b.width > 0
          && b.height > 0
          && b.x >= x
          && b.y >= y
          && b.right() <= right()
          && b.bottom() <= bottom();
    }

    Box intersect(Box b) {
      int left = Math.max(x, b.x), top = Math.max(y, b.y);
      return new Box(
          left,
          top,
          Math.max(0, Math.min(right(), b.right()) - left),
          Math.max(0, Math.min(bottom(), b.bottom()) - top));
    }

    JsonObject json() {
      var j = new JsonObject();
      j.addProperty("x", x);
      j.addProperty("y", y);
      j.addProperty("width", width);
      j.addProperty("height", height);
      return j;
    }
  }

  private record Paint(Box bounds, Box clip, long frame) {
    JsonObject json() {
      var j = new JsonObject();
      j.add("bounds", bounds.json());
      if (clip != null) j.add("clip", clip.json());
      j.addProperty("frame", frame);
      return j;
    }
  }

  private static PlatformFieldDisclosureChecks paintOwner() {
    var owner = observing;
    if (owner == null
        || owner.editor == null
        || !owner.editor.isOpen()
        || owner.measurePhase == null
        || NativeScreens.current(owner.client)
            != (owner.measurePhase.equals("review")
                ? owner.diagnosticReview
                : owner.editor.screen())) return null;
    long sequence = PlatformFrameObservations.sequence();
    if (sequence != owner.paintFrame) {
      owner.paintFrame = sequence;
      owner.clips.clear();
      owner.paints.clear();
      owner.wraps.clear();
      owner.reviewLinePaints.clear();
      owner.paintCandidates = new JsonArray();
    }
    return owner;
  }

  public static void observeClip(int left, int top, int right, int bottom) {
    var owner = paintOwner();
    if (owner == null) return;
    var next = new Box(left, top, Math.max(0, right - left), Math.max(0, bottom - top));
    owner.clips.push(owner.clips.isEmpty() ? next : owner.clips.peek().intersect(next));
  }

  public static void observeUnclip() {
    var owner = paintOwner();
    if (owner != null && !owner.clips.isEmpty()) owner.clips.pop();
  }

  public static void observeText(Font font, FormattedCharSequence text, int x, int y) {
    var owner = paintOwner();
    if (owner == null) return;
    var literal = new StringBuilder();
    text.accept(
        (index, style, codePoint) -> {
          if (literal.length() >= 1024) return false;
          literal.appendCodePoint(codePoint);
          return true;
        });
    String value = literal.toString();
    if (owner.measurePhase.equals("review")) {
      var wrap = owner.wraps.get("review-error");
      if (wrap != null) {
        for (int i = 0; i < owner.reviewLineTexts.size(); i++) {
          if (value.equals(owner.reviewLineTexts.get(i))
              && x == wrap.get("x").getAsInt()
              && y == wrap.get("y").getAsInt() + i * font.lineHeight) {
            var paint =
                new Paint(
                        new Box(x, y, font.width(text), font.lineHeight),
                        owner.clips.peek(),
                        owner.paintFrame)
                    .json();
            paint.addProperty("line", i);
            paint.addProperty("text", value);
            owner.reviewLinePaints.put(i, paint);
          }
        }
      }
    }
    String key =
        value.equals(owner.error)
            ? "error"
            : value.equals(owner.neighborText)
                ? "neighbor"
                : value.equals(owner.validationSummary()) ? "document-status" : null;
    if (key == null) return;
    var at =
        new Paint(
            new Box(x, y, font.width(text), font.lineHeight), owner.clips.peek(), owner.paintFrame);
    if (owner.paintCandidates.size() < 16) {
      var j = at.json();
      j.addProperty("kind", key);
      owner.paintCandidates.add(j);
    }
    if (at.clip != null) owner.paints.putIfAbsent(key, at);
  }

  public static void observeWrap(
      ClientTheme theme,
      Font font,
      ClientTheme.TextRole role,
      Component source,
      int x,
      int y,
      int width) {
    var owner = paintOwner();
    if (owner == null || owner.clips.isEmpty()) return;
    boolean review = owner.measurePhase.equals("review") && source.getString().equals(owner.error);
    if (!review && !source.getString().equals(owner.descriptionText)) return;
    var j = new JsonObject();
    j.addProperty("x", x);
    j.addProperty("y", y);
    j.addProperty("width", width);
    var split = font.split(theme.text(role, source), Math.max(1, width));
    int lines = split.size();
    j.addProperty("lines", lines);
    j.add("bounds", new Box(x, y, width, lines * font.lineHeight).json());
    j.add("clip", owner.clips.peek().json());
    j.addProperty("frame", owner.paintFrame);
    if (review) {
      owner.reviewLineTexts =
          split.stream()
              .map(
                  line -> {
                    var value = new StringBuilder();
                    line.accept(
                        (index, style, codePoint) -> {
                          value.appendCodePoint(codePoint);
                          return true;
                        });
                    return value.toString();
                  })
              .toList();
      owner.wraps.put("review-error", j);
    } else owner.wraps.put("description", j);
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "FIELD_DISCLOSURE", PlatformFieldDisclosureChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject observations = new JsonObject();
  private final JsonArray reopenFrames = new JsonArray();
  private final JsonArray environments = new JsonArray();
  private final JsonArray reviewGeometry = new JsonArray();
  private final JsonArray reviewNavigation = new JsonArray();
  private JsonObject navigationAttempt;
  private int navigationTabs;
  private final Map<Integer, JsonObject> reviewLinePaints = new TreeMap<>();
  private List<String> reviewLineTexts = List.of();
  private int reviewTabs;
  private final ArrayDeque<Box> clips = new ArrayDeque<>();
  private final Map<String, Paint> paints = new HashMap<>();
  private final Map<String, JsonObject> wraps = new HashMap<>();
  private JsonArray paintCandidates = new JsonArray();
  private JsonObject geometry = new JsonObject();
  private String measurePhase, neighborText, descriptionText;
  private Screen diagnosticReview;
  private boolean reviewCauseVisible, reviewReturned;
  private long paintFrame = -1;
  private int environment, scrolls, originalScale;
  private final int[] originalWidth = {0}, originalHeight = {0};
  private String originalLanguage, originalLanguageCode;
  private CompletableFuture<Void> reload;
  private Language beforeReload;
  private boolean languageChanged, environmentRestored;
  private DraftTree invalidDraft;
  private Object originalActions;
  private ClientEditor<?> editor;
  private ClientFieldParts<?> parts;
  private UiLocal<Boolean> expanded;
  private EditBox input;
  private DraftTree originalDraft;
  private Path source;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private String original, error;
  private int stage, factories, retires;
  private long frame;
  private boolean sourceUnchanged, restored, complete;

  private PlatformFieldDisclosureChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    observing = this;
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private static Component localized(String key, String fallback) {
    return Component.translatableWithFallback("fixture.disclosure." + key, fallback);
  }

  private String trigger(boolean open) {
    return Component.translatableWithFallback(
            open ? "reform.ui.disclosure_hide" : "reform.ui.disclosure_show",
            open ? "Hide %s" : "Show %s",
            localized("id", "Model profile ID"))
        .getString();
  }

  private boolean sameSource() throws Exception {
    var after = Files.readAttributes(source, BasicFileAttributes.class);
    return Arrays.equals(bytes, Files.readAllBytes(source))
        && attributes.lastModifiedTime().equals(after.lastModifiedTime())
        && Objects.equals(attributes.fileKey(), after.fileKey());
  }

  private void requestEnvironment(int requested) {
    environment = requested;
    measurePhase = null;
    geometry = new JsonObject();
    reopenFrames.asList().clear();
    String language = requested < 2 ? "en_us" : "de_de";
    int scale = requested % 2 == 0 ? 2 : 3;
    check(
        "actual language metadata admits " + language,
        client.getLanguageManager().getLanguages().containsKey(language));
    beforeReload = Language.getInstance();
    languageChanged = !client.getLanguageManager().getSelected().equals(language);
    client.options.guiScale().set(scale);
    NativeClientProbe.resize(client, 960, 720);
    NativeClientProbe.reflow(client);
    client.getLanguageManager().setSelected(language);
    client.options.languageCode = language;
    reload =
        languageChanged ? client.reloadResourcePacks() : CompletableFuture.completedFuture(null);
    frame = PlatformFrameObservations.sequence();
  }

  private boolean environmentReady() {
    if (!reload.isDone() || PlatformFrameObservations.sequence() - frame < 8) return false;
    reload.join();
    int[] width = {0}, height = {0};
    NativeClientProbe.size(client, width, height);
    if (width[0] != 960 || height[0] != 720) return false;
    String language = environment < 2 ? "en_us" : "de_de";
    int scale = environment % 2 == 0 ? 2 : 3;
    check(
        "actual environment uses the requested native language and GUI scale",
        client.getLanguageManager().getSelected().equals(language)
            && client.options.languageCode.equals(language)
            && client.getWindow().getGuiScale() == scale
            && (!languageChanged || Language.getInstance() != beforeReload));
    neighborText = localized("art", "Artwork profile").getString();
    descriptionText =
        localized("model.help", "Choose a profile or edit its original ID.").getString();
    check(
        "actual owner captions resolve from the selected resource language",
        neighborText.equals(language.equals("en_us") ? "Artwork profile" : "Grafikprofil"));
    return true;
  }

  private void beginMeasurement(String phase, int next) {
    measurePhase = phase;
    scrolls = 0;
    frame = PlatformFrameObservations.sequence();
    paints.clear();
    wraps.clear();
    stage = next;
  }

  private boolean measure(boolean open) throws Exception {
    if (PlatformFrameObservations.sequence() - frame < 4) return false;
    var at = paints.get("error");
    var neighbor = paints.get("neighbor");
    var wrap = wraps.get("description");
    Box description = wrap == null ? null : readBox(wrap.getAsJsonObject("bounds"));
    Box descriptionClip = wrap == null ? null : readBox(wrap.getAsJsonObject("clip"));
    var control = open ? input : button(editor.screen(), trigger(false));
    var bounds = new Box(control.getX(), control.getY(), control.getWidth(), control.getHeight());
    if (at == null
        || neighbor == null
        || at.clip == null
        || neighbor.clip == null
        || !at.clip.contains(at.bounds)
        || !neighbor.clip.contains(neighbor.bounds)
        || !at.clip.contains(bounds)
        || wrap == null
        || !descriptionClip.contains(description)) {
      observations.add("paintCandidates", paintCandidates.deepCopy());
      check(
          "actual native scrolling can reveal the complete field/error/neighbor span",
          scrolls < 18);
      double direction =
          (at != null && at.clip != null && at.bounds.y < at.clip.y)
                  || (description != null && description.y < descriptionClip.y)
                  || (wrap == null && at != null && neighbor != null)
              ? 1
              : -1;
      var clip = at != null ? at.clip : neighbor != null ? neighbor.clip : null;
      double x = clip != null ? clip.x + 4 : editor.screen().width / 2.0;
      double y = clip != null ? clip.y + clip.height / 2.0 : editor.screen().height / 2.0;
      check(
          "original root handles the bounded field reveal wheel",
          editor.screen().mouseScrolled(x, y, 0, direction));
      scrolls++;
      frame = PlatformFrameObservations.sequence();
      return false;
    }
    check(
        "field geometry comes from fresh original native glyph draws",
        at.frame >= frame + 2
            && neighbor.frame >= frame + 2
            && wrap.get("frame").getAsLong() >= frame + 2);
    var documentNarration = editor.screen().getNarrationMessage().getString();
    observations.addProperty("documentNarration", documentNarration);
    observations.add("paintCandidates", paintCandidates.deepCopy());
    long footerCauses =
        java.util.stream.StreamSupport.stream(paintCandidates.spliterator(), false)
            .map(value -> value.getAsJsonObject())
            .filter(value -> value.get("kind").getAsString().equals("error") && !value.has("clip"))
            .count();
    var statusDraw =
        java.util.stream.StreamSupport.stream(paintCandidates.spliterator(), false)
            .map(value -> value.getAsJsonObject())
            .filter(value -> value.get("kind").getAsString().equals("document-status"))
            .findFirst();
    observations.addProperty("footerCausePaints", footerCauses);
    check(
        "document footer summarizes validation without repeating its field cause",
        footerCauses == 0
            && !documentNarration.contains(error)
            && documentNarration.contains(validationSummary())
            && statusDraw.isPresent());
    var statusPaint = statusDraw.orElseThrow();
    check(
        "actual validation footer is freshly painted inside the native window",
        statusPaint.get("frame").getAsLong() >= frame + 2
            && new Box(0, 0, editor.screen().width, editor.screen().height)
                .contains(readBox(statusPaint.getAsJsonObject("bounds"))));
    check(
        "document narration separates catalogue reading from its complete validation sentence",
        documentNarration.contains(validationSummary() + "\n")
            && !documentNarration.contains(validationSummary() + ". "));
    var controlNarration = NativeNarrationProbe.read(control);
    check(
        "focused original field control retains its exact validation cause: " + measurePhase,
        control.isFocused() && controlNarration.contains(error));
    check(
        "actual long translated field purpose wraps into at least two native font lines",
        wrap.get("lines").getAsInt() >= 2);
    int fieldGap = ClientTheme.standard().values().value(ThemeValues.Role.SPACE_FIELD);
    int sectionGap = ClientTheme.standard().values().value(ThemeValues.Role.SPACE_SECTION);
    int above = at.bounds.y - bounds.bottom();
    int below = neighbor.bounds.y - at.bounds.bottom();
    check(
        "manual ID content retains its declared gap before following feedback",
        above >= (open ? sectionGap : fieldGap));
    check(
        "following field retains its declared field gap after the actual error", below >= fieldGap);
    check(
        "field focus and original invalid input survive the measured reveal",
        control.isFocused()
            && raw().equals("bad id")
            && editor.actions() == originalActions
            && factories == 1
            && editor.view().snapshot().orElseThrow().draft().root().equals(invalidDraft.root()));
    if (open)
      check(
          "measured original input retains caret and selected text",
          input.getCursorPosition() == 1 && input.getHighlighted().equals("ad"));
    else
      check(
          "translated disclosure caption fits its actual native control offer",
          client.font.width(control.getMessage())
                  + ClientTheme.standard().values().value(ThemeValues.Role.CONTROL_CAPTION_PADDING)
              <= control.getWidth());
    observations.addProperty(
        open ? "expandedReading" : "collapsedReading",
        String.join("\n", measuredText(editor.screen())));
    var j = new JsonObject();
    j.addProperty("phase", open ? "expanded" : "collapsed");
    j.addProperty("requestedAfterFrame", frame);
    j.addProperty("frameSequence", PlatformFrameObservations.sequence());
    j.add("error", at.json());
    j.add("neighbor", neighbor.json());
    j.add("control", bounds.json());
    j.addProperty("aboveErrorGap", above);
    j.addProperty("followingGap", below);
    j.addProperty("requiredAboveGap", open ? sectionGap : fieldGap);
    j.addProperty("requiredFollowingGap", fieldGap);
    j.addProperty("focused", control.isFocused());
    j.addProperty("sameDraft", true);
    j.addProperty("sameOwner", true);
    j.addProperty("sourceUnchanged", sameSource());
    j.addProperty("documentNarration", documentNarration);
    j.addProperty("controlNarration", controlNarration);
    j.addProperty("validationSummary", validationSummary());
    j.addProperty("footerCausePaints", footerCauses);
    j.add("statusPaint", statusPaint.deepCopy());
    j.addProperty("scrolls", scrolls);
    j.addProperty(
        "textFits",
        open
            || client.font.width(control.getMessage())
                    + ClientTheme.standard()
                        .values()
                        .value(ThemeValues.Role.CONTROL_CAPTION_PADDING)
                <= control.getWidth());
    if (wrap != null) j.add("descriptionWrap", wrap.deepCopy());
    geometry.add(open ? "expanded" : "collapsed", j);
    return true;
  }

  private static Box readBox(JsonObject j) {
    return new Box(
        j.get("x").getAsInt(),
        j.get("y").getAsInt(),
        j.get("width").getAsInt(),
        j.get("height").getAsInt());
  }

  private String validationSummary() {
    return Component.translatableWithFallback(
            "reform.settings.invalid_values",
            "Some values are invalid. Review changes for details.")
        .getString();
  }

  private void recordEnvironment() throws Exception {
    var j = new JsonObject();
    j.addProperty("index", environment);
    j.addProperty("language", client.getLanguageManager().getSelected());
    j.addProperty("requestedScale", environment % 2 == 0 ? 2 : 3);
    j.addProperty("actualScale", client.getWindow().getGuiScale());
    j.addProperty("guiWidth", editor.screen().width);
    j.addProperty("guiHeight", editor.screen().height);
    j.addProperty("framebufferWidth", client.getWindow().getWidth());
    j.addProperty("framebufferHeight", client.getWindow().getHeight());
    j.addProperty("resourceLanguageReloaded", languageChanged);
    j.addProperty("sameInput", editor.form().fieldControl(FIELD).orElseThrow() == input);
    j.addProperty("caret", input.getCursorPosition());
    j.addProperty("selection", input.getHighlighted());
    j.addProperty("sourceUnchanged", sameSource());
    j.add("observations", observations.deepCopy());
    j.add("geometry", geometry.deepCopy());
    environments.add(j);
  }

  private void check(String label, boolean value) {
    if (!value) throw new AssertionError(label);
    checks.add(label);
  }

  private String raw() {
    return ((DraftNode.Scalar) editor.view().snapshot().orElseThrow().draft().at(FIELD)).raw();
  }

  private static boolean focusedAt(
      Screen root, net.minecraft.client.gui.components.events.GuiEventListener target) {
    net.minecraft.client.gui.components.events.GuiEventListener current = root;
    for (int depth = 0; depth < 32 && current != null; depth++) {
      if (current == target) return target.isFocused();
      current =
          current instanceof net.minecraft.client.gui.components.events.ContainerEventHandler group
              ? group.getFocused()
              : null;
    }
    return false;
  }

  private static JsonArray focusPath(Screen root) {
    var path = new JsonArray();
    net.minecraft.client.gui.components.events.GuiEventListener current = root;
    for (int depth = 0; depth < 32 && current != null; depth++) {
      var row = new JsonObject();
      row.addProperty("class", current.getClass().getName());
      row.addProperty("identity", System.identityHashCode(current));
      if (current instanceof net.minecraft.client.gui.components.AbstractWidget widget)
        row.addProperty("caption", widget.getMessage().getString());
      path.add(row);
      current =
          current instanceof net.minecraft.client.gui.components.events.ContainerEventHandler group
              ? group.getFocused()
              : null;
    }
    return path;
  }

  private static boolean contained(
      net.minecraft.client.gui.components.events.ContainerEventHandler parent,
      net.minecraft.client.gui.components.AbstractWidget target) {
    for (var child : parent.children()) {
      if (child == target) return true;
      if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler group
          && contained(group, target)) {
        if (child instanceof ScrollFrame clip)
          return clip.isMouseOver(target.getX(), target.getY())
              && clip.isMouseOver(target.getRight() - 1, target.getY())
              && clip.isMouseOver(target.getX(), target.getBottom() - 1)
              && clip.isMouseOver(target.getRight() - 1, target.getBottom() - 1);
        return true;
      }
    }
    return false;
  }

  private void press(String title) {
    var target = button(editor.screen(), title);
    check(
        "original disclosure accepts native focus: " + title,
        target.active && focus(editor.screen(), target));
    check(
        "original disclosure accepts native Enter: " + title,
        NativeClientProbe.key(editor.screen(), "key.keyboard.enter", true));
    NativeClientProbe.key(editor.screen(), "key.keyboard.enter", false);
  }

  private ClientFormOptions<PlatformReferenceExample.Profile> options() {
    var presentation =
        FormPresentation.EMPTY.withFieldText(
            List.of(
                new FormPresentation.FieldText(
                    FIELD,
                    "fixture.disclosure.model",
                    "Model profile",
                    "fixture.disclosure.model.help",
                    "Choose a profile or edit its original ID."),
                new FormPresentation.FieldText(
                    FieldPath.ROOT.field("resource"),
                    "fixture.disclosure.art",
                    "Artwork profile",
                    "fixture.disclosure.art.help",
                    "This following field keeps its own value.")));
    return new ClientFormOptions<PlatformReferenceExample.Profile>(presentation, Map.of())
        .withComponent(
            FIELD,
            (scope, field) -> {
              factories++;
              scope.onRetire(() -> retires++);
              parts = field;
              expanded =
                  scope.local(
                      new ViewStateKey<>(
                          DocumentId.parse("fixture:field_disclosure_open"), ValueTypes.bool()),
                      false);
              return Views.column(
                  "profile",
                  List.of(
                      field.label("label"),
                      field.description("description"),
                      field.controlSurface(
                          "surface",
                          Views.text(
                              "choices",
                              UiText.of(text("Profile choices")),
                              UiText.of(text("Edit the same field through its original input."))),
                          UiBindings.local(expanded),
                          UiText.of(localized("id", "Model profile ID"))),
                      field.feedback("feedback")));
            });
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (PlatformReferenceExample.settings().runtime().isEmpty()) return false;
        source =
            client.gameDirectory.toPath().resolve("config/reform_platform_example/references.json");
        if (!Files.isRegularFile(source)) return false;
        bytes = Files.readAllBytes(source);
        attributes = Files.readAttributes(source, BasicFileAttributes.class);
        NativeClientProbe.size(client, originalWidth, originalHeight);
        originalScale = client.options.guiScale().get();
        originalLanguage = client.getLanguageManager().getSelected();
        originalLanguageCode = client.options.languageCode;
        editor =
            PlatformReferenceExample.settings()
                .form(text("Profile ID feedback"), options())
                .open(parent);
        NativeScreens.open(client, editor.screen());
        requestEnvironment(0);
        stage = 1;
      }
      case 1 -> {
        if (editor.busy()
            || editor.view().snapshot().isEmpty()
            || parts == null
            || !environmentReady()) return false;
        originalActions = editor.actions();
        originalDraft = editor.view().snapshot().orElseThrow().draft();
        original = raw();
        check(
            "collapsed field owns exactly one component",
            factories == 1 && !expanded.snapshot().value());
        press(trigger(false));
        stage = 2;
      }
      case 2 -> {
        var widget = editor.form().fieldControl(FIELD);
        if (widget.isEmpty() || !(widget.orElseThrow() instanceof EditBox)) return false;
        input = (EditBox) widget.orElseThrow();
        check("disclosure reveals its original native field input", focus(editor.screen(), input));
        input.setValue("bad id");
        stage = 3;
      }
      case 3 -> {
        if (editor.busy() || !raw().equals("bad id")) return false;
        var report = parts.binding().state().snapshot().value().validation();
        check("original native reference codec retains an invalid draft", !report.valid());
        error = report.issues().getFirst().fallback();
        observations.addProperty("error", error);
        observations.addProperty(
            "expandedReading", String.join("\n", measuredText(editor.screen())));
        check(
            "expanded field keeps its actual error visible in text",
            measuredText(editor.screen()).contains(error));
        invalidDraft = editor.view().snapshot().orElseThrow().draft();
        input.setCursorPosition(1);
        input.setHighlightPos(3);
        NativeClientProbe.key(editor.screen(), "key.keyboard.left.shift", true);
        NativeClientProbe.key(editor.screen(), "key.keyboard.left.shift", false);
        beginMeasurement("expanded", 30);
      }
      case 4 -> {
        if (expanded.snapshot().value() || PlatformFrameObservations.sequence() - frame < 8)
          return false;
        var trigger = button(editor.screen(), trigger(false));
        observations.addProperty(
            "collapsedReading", String.join("\n", measuredText(editor.screen())));
        observations.addProperty("collapsedNarration", NativeNarrationProbe.read(trigger));
        observations.addProperty("focused", trigger.isFocused());
        observations.addProperty("inputHidden", !widgets(editor.screen()).contains(input));
        observations.addProperty("raw", raw());
        check(
            "collapsed field keeps its invalid draft and hides the original input",
            raw().equals("bad id") && !widgets(editor.screen()).contains(input));
        check(
            "collapsed ID trigger retains its original field error in focused narration",
            trigger.isFocused() && NativeNarrationProbe.read(trigger).contains(error));
        beginMeasurement("collapsed", 31);
      }
      case 5 -> {
        var widget = editor.form().fieldControl(FIELD);
        if (widget.isEmpty() || !(widget.orElseThrow() instanceof EditBox next)) return false;
        boolean attached = widgets(editor.screen()).contains(next);
        boolean admitted =
            parts
                .input()
                .map(port -> port.state().snapshot() instanceof UiObservation.Available<?>)
                .orElse(false);
        var observation = new JsonObject();
        observation.addProperty("frame", PlatformFrameObservations.sequence());
        observation.addProperty("attached", attached);
        observation.addProperty("inputAdmitted", admitted);
        observation.addProperty("active", next.active);
        observation.addProperty("visible", next.visible);
        observation.addProperty("expanded", expanded.snapshot().value());
        if (reopenFrames.size() < 32) reopenFrames.add(observation);
        observations.add("reopenReadiness", reopenFrames);
        if (!attached || !admitted) {
          check(
              "reopened original input reaches its native mount within thirty frames",
              PlatformFrameObservations.sequence() - frame <= 30);
          return false;
        }
        check(
            "reopening retains the same original input and invalid raw text",
            next == input && next.getValue().equals("bad id"));
        check("reopened input is in the actual focus tree", focus(editor.screen(), next));
        check(
            "original caret and selected text survive field collapse/reopen",
            next.getCursorPosition() == 1 && next.getHighlighted().equals("ad"));
        recordEnvironment();
        if (environment < 3) {
          requestEnvironment(environment + 1);
          stage = 10;
        } else {
          measurePhase = null;
          next.setValue(original);
          stage = 6;
        }
      }
      case 6 -> {
        if (editor.busy() || !raw().equals(original)) return false;
        restored =
            editor.view().snapshot().orElseThrow().draft().root().equals(originalDraft.root());
        check("repair restores the complete original draft without saving", restored);
        press(trigger(true));
        frame = PlatformFrameObservations.sequence();
        stage = 7;
      }
      case 7 -> {
        if (expanded.snapshot().value() || PlatformFrameObservations.sequence() - frame < 8)
          return false;
        var narration = NativeNarrationProbe.read(button(editor.screen(), trigger(false)));
        observations.addProperty("repairedNarration", narration);
        observations.addProperty("repairedErrorCleared", !narration.contains(error));
        var documentNarration = editor.screen().getNarrationMessage().getString();
        observations.addProperty("repairedDocumentNarration", documentNarration);
        observations.addProperty(
            "repairedFooterCleared",
            !documentNarration.contains(error) && !documentNarration.contains(validationSummary()));
        check(
            "repair removes the old error from collapsed trigger and measured field feedback",
            !narration.contains(error)
                && measuredText(editor.screen()).stream().noneMatch(error::equals));
        check(
            "repair clears the document validation summary without saving",
            !documentNarration.contains(error) && !documentNarration.contains(validationSummary()));
        driver.capture("field-disclosure-repaired.png", () -> stage = 8);
        stage = 9;
      }
      case 8 -> {
        measurePhase = null;
        beforeReload = Language.getInstance();
        languageChanged = !client.getLanguageManager().getSelected().equals(originalLanguage);
        client.getLanguageManager().setSelected(originalLanguage);
        client.options.languageCode = originalLanguageCode;
        client.options.guiScale().set(originalScale);
        NativeClientProbe.resize(client, originalWidth[0], originalHeight[0]);
        NativeClientProbe.reflow(client);
        reload =
            languageChanged
                ? client.reloadResourcePacks()
                : CompletableFuture.completedFuture(null);
        frame = PlatformFrameObservations.sequence();
        stage = 11;
      }
      case 11 -> {
        if (!reload.isDone() || PlatformFrameObservations.sequence() - frame < 8) return false;
        reload.join();
        int[] width = {0}, height = {0};
        NativeClientProbe.size(client, width, height);
        environmentRestored =
            width[0] == originalWidth[0]
                && height[0] == originalHeight[0]
                && client.options.guiScale().get() == originalScale
                && client.getLanguageManager().getSelected().equals(originalLanguage)
                && client.options.languageCode.equals(originalLanguageCode)
                && (!languageChanged || Language.getInstance() != beforeReload);
        check(
            "actual original language, scale, and window are restored before owner retirement",
            environmentRestored);
        editor.close();
        NativeScreens.open(client, parent);
        var after = Files.readAttributes(source, BasicFileAttributes.class);
        sourceUnchanged =
            Arrays.equals(bytes, Files.readAllBytes(source))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey());
        check(
            "explicit close preserves the original source identity and retires one component",
            !editor.isOpen() && sourceUnchanged && retires == 1);
        complete = true;
        return true;
      }
      case 10 -> {
        if (!environmentReady() || editor.busy() || !widgets(editor.screen()).contains(input))
          return false;
        check(
            "language/scale reflow retains original focused input, caret, selection, and draft",
            editor.form().fieldControl(FIELD).orElseThrow() == input
                && input.isFocused()
                && input.getCursorPosition() == 1
                && input.getHighlighted().equals("ad")
                && raw().equals("bad id")
                && editor.actions() == originalActions
                && editor.view().snapshot().orElseThrow().draft().root().equals(invalidDraft.root())
                && factories == 1);
        beginMeasurement("expanded", 30);
      }
      case 30 -> {
        if (!measure(true)) return false;
        driver.capture(
            "field-disclosure-" + environment + "-expanded.png",
            () -> {
              press(trigger(true));
              frame = PlatformFrameObservations.sequence();
              stage = 4;
            });
        stage = 9;
      }
      case 31 -> {
        if (!measure(false)) return false;
        driver.capture(
            "field-disclosure-" + environment + "-collapsed.png",
            () -> {
              measurePhase = null;
              press("Review changes…");
              diagnosticReview = NativeScreens.current(client);
              frame = PlatformFrameObservations.sequence();
              stage = 32;
            });
        stage = 9;
      }
      case 32 -> {
        if (!(NativeScreens.current(client) instanceof ClientInspection inspection)
            || inspection.reviewedInput().isEmpty()) return false;
        var review = inspection.reviewedInput().orElseThrow();
        var report = review.comparison().report();
        var texts = measuredText(diagnosticReview);
        observations.addProperty("reviewReading", String.join("\n", texts));
        reviewCauseVisible =
            report.issues().stream()
                    .anyMatch(issue -> issue.path().equals(FIELD) && issue.fallback().equals(error))
                && texts.contains(error);
        check(
            "Review changes retains the exact original field diagnostic and invalid draft",
            reviewCauseVisible
                && editor.isOpen()
                && editor.actions() == originalActions
                && editor.view().snapshot().orElseThrow().draft().root().equals(invalidDraft.root())
                && raw().equals("bad id")
                && sameSource());
        measurePhase = "review";
        NativeClientProbe.key(diagnosticReview, "key.keyboard.tab", true);
        NativeClientProbe.key(diagnosticReview, "key.keyboard.tab", false);
        reviewTabs = 1;
        scrolls = 0;
        frame = PlatformFrameObservations.sequence();
        stage = 34;
      }
      case 34 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        var target =
            button(
                diagnosticReview,
                Component.translatableWithFallback("reform.review.go_to", "Go to field")
                    .getString());
        if (!target.isFocused()) {
          check("native Tab can reach the diagnostic field link", reviewTabs < 128);
          NativeClientProbe.key(diagnosticReview, "key.keyboard.tab", true);
          NativeClientProbe.key(diagnosticReview, "key.keyboard.tab", false);
          reviewTabs++;
          frame = PlatformFrameObservations.sequence();
          return false;
        }
        var wrap = wraps.get("review-error");
        boolean fits =
            wrap != null
                && readBox(wrap.getAsJsonObject("clip"))
                    .contains(readBox(wrap.getAsJsonObject("bounds")))
                && !reviewLineTexts.isEmpty()
                && reviewLineTexts.size() <= 32
                && reviewLinePaints.size() == reviewLineTexts.size();
        for (var paint : reviewLinePaints.values())
          fits &=
              paint.has("clip")
                  && readBox(paint.getAsJsonObject("clip"))
                      .contains(readBox(paint.getAsJsonObject("bounds")));
        if (!fits) {
          observations.add("reviewLastWrap", wrap == null ? new JsonObject() : wrap.deepCopy());
          check("native wheel can reveal the complete diagnostic", scrolls < 18);
          var clip = wrap == null ? null : readBox(wrap.getAsJsonObject("clip"));
          double direction = wrap != null && wrap.get("y").getAsInt() < clip.y ? 1 : -1;
          check(
              "original Review root handles bounded diagnostic scrolling",
              diagnosticReview.mouseScrolled(
                  clip == null ? target.getX() + target.getWidth() / 2.0 : clip.x + 4,
                  clip == null
                      ? target.getY() + target.getHeight() / 2.0
                      : clip.y + clip.height / 2.0,
                  0,
                  direction));
          scrolls++;
          frame = PlatformFrameObservations.sequence();
          return false;
        }
        var bounds = new Box(target.getX(), target.getY(), target.getWidth(), target.getHeight());
        var window = new Box(0, 0, diagnosticReview.width, diagnosticReview.height);
        check(
            "actual Review paints every diagnostic line freshly inside its native clip",
            wrap.get("frame").getAsLong() >= frame + 2
                && window.contains(readBox(wrap.getAsJsonObject("bounds")))
                && reviewLinePaints.values().stream()
                    .allMatch(
                        paint ->
                            paint.get("frame").getAsLong() >= frame + 2
                                && window.contains(readBox(paint.getAsJsonObject("bounds")))));
        check(
            "original diagnostic link remains focused and wholly visible",
            target.active
                && window.contains(bounds)
                && readBox(wrap.getAsJsonObject("clip")).contains(bounds));
        check(
            "wrapped native diagnostic text preserves its complete original cause",
            String.join("", reviewLineTexts)
                .replaceAll("\\s+", "")
                .equals(error.replaceAll("\\s+", "")));
        check(
            "Review visibility preserves the same invalid draft and saved source",
            editor.actions() == originalActions
                && editor.view().snapshot().orElseThrow().draft().root().equals(invalidDraft.root())
                && raw().equals("bad id")
                && sameSource());
        var sample = new JsonObject();
        sample.addProperty("index", environment);
        sample.addProperty("language", client.getLanguageManager().getSelected());
        sample.addProperty("actualScale", client.getWindow().getGuiScale());
        sample.addProperty("guiWidth", diagnosticReview.width);
        sample.addProperty("guiHeight", diagnosticReview.height);
        sample.addProperty("error", error);
        sample.addProperty("requestedAfterFrame", frame);
        sample.addProperty("nativeTabs", reviewTabs);
        sample.addProperty("nativeScrolls", scrolls);
        sample.addProperty("focused", target.isFocused());
        sample.addProperty("sameOwner", true);
        sample.addProperty("sameDraft", true);
        sample.addProperty("sourceUnchanged", true);
        sample.addProperty("controlNarration", NativeNarrationProbe.read(target));
        sample.add("control", bounds.json());
        sample.add("wrap", wrap.deepCopy());
        var lines = new JsonArray();
        reviewLinePaints.values().forEach(paint -> lines.add(paint.deepCopy()));
        sample.add("glyphLines", lines);
        String capture = "field-disclosure-review-" + environment + ".png";
        sample.addProperty("capture", "platform-" + capture);
        reviewGeometry.add(sample);
        driver.capture(
            capture,
            () -> {
              measurePhase = null;
              check(
                  "native Escape returns from the actual diagnostic review",
                  NativeClientProbe.key(diagnosticReview, "key.keyboard.escape", true));
              NativeClientProbe.key(diagnosticReview, "key.keyboard.escape", false);
              stage = 33;
            });
        stage = 9;
      }
      case 33 -> {
        if (NativeScreens.current(client) != editor.screen() || editor.busy()) return false;
        reviewReturned =
            editor.actions() == originalActions
                && factories == 1
                && !expanded.snapshot().value()
                && raw().equals("bad id")
                && editor.view().snapshot().orElseThrow().draft().root().equals(invalidDraft.root())
                && editor.form().fieldControl(FIELD).orElseThrow() == input
                && sameSource();
        check("return from diagnostic review retains the original collapsed field", reviewReturned);
        press("Review changes…");
        diagnosticReview = NativeScreens.current(client);
        navigationTabs = 0;
        frame = PlatformFrameObservations.sequence();
        stage = 40;
      }
      case 40 -> {
        if (!(NativeScreens.current(client) instanceof ClientInspection inspection)
            || inspection.reviewedInput().isEmpty()
            || PlatformFrameObservations.sequence() - frame < 4) return false;
        var target =
            button(
                diagnosticReview,
                Component.translatableWithFallback("reform.review.go_to", "Go to field")
                    .getString());
        if (!focusedAt(diagnosticReview, target)) {
          check("native Tab reaches the actual diagnostic link focus path", navigationTabs < 128);
          NativeClientProbe.key(diagnosticReview, "key.keyboard.tab", true);
          NativeClientProbe.key(diagnosticReview, "key.keyboard.tab", false);
          navigationTabs++;
          frame = PlatformFrameObservations.sequence();
          return false;
        }
        check(
            "diagnostic link is attached, enabled and contained before native Enter",
            target.active && contained(diagnosticReview, target));
        navigationAttempt = new JsonObject();
        navigationAttempt.addProperty("index", environment);
        navigationAttempt.addProperty("language", client.getLanguageManager().getSelected());
        navigationAttempt.addProperty("actualScale", client.getWindow().getGuiScale());
        navigationAttempt.addProperty("targetField", FIELD.toString());
        navigationAttempt.addProperty("nativeTabs", navigationTabs);
        navigationAttempt.addProperty("beforeFocusMatched", true);
        navigationAttempt.addProperty("beforeContained", true);
        navigationAttempt.addProperty("goToCaption", target.getMessage().getString());
        navigationAttempt.addProperty("beforeTargetIdentity", System.identityHashCode(target));
        navigationAttempt.addProperty("triggerCaption", trigger(false));
        navigationAttempt.add("beforePath", focusPath(diagnosticReview));
        var counter =
            Component.translatableWithFallback(
                    "reform.review.page", "Page %s of %s · Diagnostics: %s", 1, 1, 1)
                .getString();
        var reading = measuredText(diagnosticReview);
        navigationAttempt.addProperty("neutralCounter", reading.contains(counter));
        navigationAttempt.addProperty("expectedCounter", counter);
        navigationAttempt.addProperty("reviewReading", String.join("\n", reading));
        navigationAttempt.addProperty(
            "enterHandled", NativeClientProbe.key(diagnosticReview, "key.keyboard.enter", true));
        NativeClientProbe.key(diagnosticReview, "key.keyboard.enter", false);
        frame = PlatformFrameObservations.sequence();
        stage = 41;
      }
      case 41 -> {
        if (NativeScreens.current(client) != editor.screen()
            || editor.busy()
            || PlatformFrameObservations.sequence() - frame < 4) return false;
        var target =
            widgets(editor.screen()).stream()
                .filter(widget -> widget.getMessage().getString().equals(trigger(false)))
                .findFirst();
        boolean matched = target.isPresent() && focusedAt(editor.screen(), target.orElseThrow());
        boolean visible = target.isPresent() && contained(editor.screen(), target.orElseThrow());
        boolean sameOwner = editor.actions() == originalActions && factories == 1;
        boolean sameDraft =
            editor.view().snapshot().orElseThrow().draft().root().equals(invalidDraft.root())
                && raw().equals("bad id");
        boolean sourceStable = sameSource();
        var returnedReading = editor.screen().getNarrationMessage().getString();
        var unavailable =
            Component.translatableWithFallback(
                    "reform.settings.inspect_field_unavailable",
                    "That field is unavailable in the current draft.")
                .getString();
        boolean refused =
            returnedReading.contains(unavailable)
                || measuredText(editor.screen()).contains(unavailable);
        navigationAttempt.addProperty("afterFocusMatched", matched);
        navigationAttempt.addProperty("afterContained", visible);
        navigationAttempt.addProperty(
            "afterTargetIdentity", target.map(System::identityHashCode).orElse(0));
        navigationAttempt.addProperty("sameOwner", sameOwner);
        navigationAttempt.addProperty("sameDraft", sameDraft);
        navigationAttempt.addProperty("sourceUnchanged", sourceStable);
        navigationAttempt.addProperty("returnRefused", refused);
        navigationAttempt.addProperty("collapsed", !expanded.snapshot().value());
        navigationAttempt.addProperty("raw", raw());
        navigationAttempt.addProperty("requestedAfterFrame", frame);
        navigationAttempt.addProperty("frame", PlatformFrameObservations.sequence());
        navigationAttempt.addProperty("returnedReading", returnedReading);
        navigationAttempt.add("afterPath", focusPath(editor.screen()));
        String capture = "field-disclosure-navigation-" + environment + ".png";
        navigationAttempt.addProperty("capture", "platform-" + capture);
        reviewNavigation.add(navigationAttempt);
        driver.capture(
            capture,
            () -> {
              var capturedTarget =
                  widgets(editor.screen()).stream()
                      .filter(widget -> widget.getMessage().getString().equals(trigger(false)))
                      .findFirst();
              boolean retained =
                  NativeScreens.current(client) == editor.screen()
                      && capturedTarget.isPresent()
                      && focusedAt(editor.screen(), capturedTarget.orElseThrow())
                      && contained(editor.screen(), capturedTarget.orElseThrow());
              navigationAttempt.addProperty("afterCaptureFocusMatched", retained);
              navigationAttempt.addProperty(
                  "afterCaptureTargetIdentity",
                  capturedTarget.map(System::identityHashCode).orElse(0));
              navigationAttempt.addProperty(
                  "afterCaptureFrame", PlatformFrameObservations.sequence());
              navigationAttempt.add("afterCapturedPath", focusPath(editor.screen()));
              check(
                  "native diagnostic link reveals its original collapsed field trigger",
                  matched
                      && visible
                      && sameOwner
                      && sameDraft
                      && sourceStable
                      && retained
                      && !refused
                      && !expanded.snapshot().value());
              press(trigger(false));
              frame = PlatformFrameObservations.sequence();
              stage = 5;
            });
        stage = 9;
      }
      case 9 -> {}
      default -> throw new AssertionError("Unknown field disclosure stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var value = new JsonObject();
    value.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    value.addProperty("geometryVersion", 1);
    value.addProperty("footerVersion", 1);
    value.addProperty("readingVersion", 1);
    value.addProperty("reviewGeometryVersion", 1);
    value.add("reviewGeometry", reviewGeometry.deepCopy());
    value.addProperty("reviewNavigationVersion", 1);
    value.addProperty("reviewNavigationTarget", FIELD.toString());
    value.add("reviewNavigation", reviewNavigation.deepCopy());
    if (navigationAttempt != null)
      value.add("pendingReviewNavigation", navigationAttempt.deepCopy());
    value.addProperty("reviewCauseVisible", reviewCauseVisible);
    value.addProperty("reviewReturned", reviewReturned);
    value.addProperty("environmentRestored", environmentRestored);
    value.add("environments", environments.deepCopy());
    value.addProperty("passed", complete);
    value.addProperty("stage", stage);
    value.addProperty("restored", restored);
    value.addProperty("sourceUnchanged", sourceUnchanged);
    value.addProperty("factories", factories);
    value.addProperty("retires", retires);
    value.add("observations", observations.deepCopy());
    value.add("checks", checks.deepCopy());
    return value;
  }

  public String diagnostic() {
    return "field-disclosure stage=" + stage + " factories=" + factories + " retires=" + retires;
  }

  public int tickBudget() {
    return 1200;
  }

  public void close() {
    observing = null;
    if (editor != null && editor.isOpen()) editor.close();
    if (NativeScreens.current(client) != parent) NativeScreens.open(client, parent);
    if (originalLanguage != null) {
      client.getLanguageManager().setSelected(originalLanguage);
      client.options.languageCode = originalLanguageCode;
      client.options.guiScale().set(originalScale);
      NativeClientProbe.resize(client, originalWidth[0], originalHeight[0]);
      NativeClientProbe.reflow(client);
    }
  }
}
