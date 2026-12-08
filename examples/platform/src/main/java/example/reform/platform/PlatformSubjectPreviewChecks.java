package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftRevision;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.operation.DocumentActions;
import design.inherent.reform.operation.DocumentBatch;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.reference.*;
import design.inherent.reform.value.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;

/**
 * Real native subject controls and mounted host viewport; no alternate actor/render coordinator.
 */
public final class PlatformSubjectPreviewChecks implements PlatformFormProbe.Scene {
  record Subject(int container, boolean looted, boolean open) {}

  record Entry(
      Subject subject,
      GraphicSourceStamp stamp,
      PlatformAuditionChecks.Profile candidate,
      long at) {}

  static final FieldKey<Integer> CONTAINER = FieldKey.of("container", ValueTypes.integer(0, 2));
  static final FieldKey<Boolean> LOOTED = FieldKey.of("looted", ValueTypes.bool()),
      OPEN = FieldKey.of("open", ValueTypes.bool());
  static final ValueType<Subject> SUBJECT =
      RecordType.<Subject>builder(v -> new Subject(v.get(CONTAINER), v.get(LOOTED), v.get(OPEN)))
          .field(CONTAINER, Subject::container)
          .field(LOOTED, Subject::looted)
          .field(OPEN, Subject::open)
          .build();
  static final DocumentId PAGE = DocumentId.parse("fixture:semantic_preview"),
      PROVIDER = DocumentId.parse("fixture:semantic_preview_provider");
  private static PlatformSubjectPreviewChecks observing;
  private static PlatformSubjectPreviewChecks returnObserving;

  /** Exact actual action-flow formatter result; no replacement, private read, or paint claim. */
  public static void observeActionHelp(Component help) {
    var scene = returnObserving;
    if (scene == null || scene.stage != 3100) return;
    var value = help.getString();
    if (value.contains("Rotate left") && value.contains("Reset view"))
      scene.waitingInspectionObservation.addProperty("cameraActionHelp", value);
  }

  /** Passive internal policy diagnostics; never changes the controller or native events. */
  public static void observeReturnPolicy(
      Object controller, String point, boolean mounted, boolean explicit, long gesture) {
    var scene = returnObserving;
    if (scene == null || scene.preview != controller) return;
    var row = new JsonObject();
    row.addProperty("stage", scene.stage);
    row.addProperty("point", point);
    row.addProperty("mounted", mounted);
    row.addProperty("explicitRequired", explicit);
    row.addProperty("inspectionGesture", gesture);
    var signature = row.toString();
    if (signature.equals(scene.lastReturnPolicy.get(point)) || scene.returnPolicy.size() >= 128)
      return;
    row.addProperty("nanos", System.nanoTime());
    scene.returnPolicy.add(row);
    scene.lastReturnPolicy.put(point, signature);
  }

  private record NativeClipDraw(
      PlatformSubjectPreviewChecks scene, int x, int y, int width, int height) {}

  private static final ThreadLocal<NativeClipDraw> nativeClipDraw = new ThreadLocal<>();

  /** Scope passive native observations to the exact fixture provider's original draw call. */
  public static Object beginNativeClip(Object graphic, int x, int y, int width, int height) {
    var prior = nativeClipDraw.get();
    var active = observing;
    if (active != null
        && active.clipMode
        && active.clipWidget != null
        && graphic instanceof PreparedGraphic prepared
        && prepared.stamp().provider().equals(PROVIDER))
      nativeClipDraw.set(new NativeClipDraw(active, x, y, width, height));
    else nativeClipDraw.remove();
    return prior;
  }

  public static void endNativeClip(Object prior) {
    if (prior == null) nativeClipDraw.remove();
    else nativeClipDraw.set((NativeClipDraw) prior);
  }

  public static boolean nativeClipActive() {
    return nativeClipDraw.get() != null;
  }

  /** Read the actual compositing scissor; never replace its rectangle or native submission. */
  public static void observeNativeClip(
      String path, boolean pixels, boolean enabled, int left, int top, int width, int height) {
    var draw = nativeClipDraw.get();
    if (draw == null) return;
    var active = draw.scene();
    var widget = active.clipWidget;
    int ex = Math.max(widget.getX() + 500, draw.x());
    int ey = Math.max(widget.getY(), draw.y());
    int ew = Math.max(0, Math.min(widget.getRight(), draw.x() + draw.width()) - ex);
    int eh = Math.max(0, Math.min(widget.getBottom(), draw.y() + draw.height()) - ey);
    if (pixels) {
      double scale = active.client.getWindow().getGuiScale();
      ex = (int) (ex * scale);
      ey = (int) (active.client.getWindow().getHeight() - (ey + eh) * scale);
      ew = (int) (ew * scale);
      eh = (int) (eh * scale);
    }
    var value = new JsonObject();
    value.addProperty("path", path);
    value.addProperty("units", pixels ? "framebuffer" : "gui");
    value.addProperty("enabled", enabled);
    value.add(
        "raster",
        new Gson().toJsonTree(new int[] {draw.x(), draw.y(), draw.width(), draw.height()}));
    value.add("actual", new Gson().toJsonTree(new int[] {left, top, width, height}));
    value.add("expected", new Gson().toJsonTree(new int[] {ex, ey, ew, eh}));
    boolean matches = enabled && left == ex && top == ey && width == ew && height == eh;
    value.addProperty("matches", matches);
    active.clipComposites++;
    if (!matches) active.clipCompositeMismatches++;
    active.clipComposite = value;
  }

  public static void observeComposedPointer(Object widget, boolean accepted) {
    PlatformComposedPreviewChecks.pointerEntry(widget, accepted);
  }

  public static boolean holdComposedRetirement() {
    return PlatformComposedPreviewChecks.holdRetirement();
  }

  public static void draw(
      Object graphic, Object outcome, GraphicCamera camera, int x, int y, int width, int height) {
    PlatformSubjectProposalChecks.draw(graphic, outcome);
    PlatformComposedPreviewChecks.draw(graphic, outcome, camera);
    var active = observing;
    if (active != null
        && graphic instanceof PreparedGraphic prepared
        && prepared.stamp().provider().equals(PROVIDER)) {
      if (active.clipMode) {
        active.clipAttempts++;
        active.clipGraphic = prepared;
      }
      if (outcome != ClientMeshGraphic.DrawOutcome.RENDERED) return;
      active.draws++;
      active.lastDraw = prepared.stamp();
      active.drawCamera = camera;
      active.viewportX = x;
      active.viewportY = y;
      active.viewportWidth = width;
      active.viewportHeight = height;
    }
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "PREVIEWS", PlatformSubjectPreviewChecks::new);
  }

  static CompletionStage<JsonObject> runClip(ClientRegistration registration) {
    return runClip(registration, false);
  }

  static CompletionStage<JsonObject> runClip(ClientRegistration registration, boolean caller) {
    return PlatformFormProbe.run(
        registration,
        "CLIP_PREVIEW",
        driver -> {
          var scene = new PlatformSubjectPreviewChecks(driver);
          scene.clipMode = true;
          scene.callerMode = caller;
          return scene;
        });
  }

  private boolean clipMode,
      clipQuiet,
      clipResourcesRetained,
      clipRecovered,
      clipReleased,
      clipBorrowedEditorRetained;
  private int clipAttempts,
      clipAttemptBaseline,
      clipDrawBaseline,
      clipComposites,
      clipCompositeMismatches;
  private JsonObject clipComposite;
  private long clipQuietSince, clipOutputBaseline;
  private PreparedGraphic clipGraphic, clipOriginal;
  private AbstractWidget clipWidget;
  private Object clipOwner;
  private final JsonObject clipSamples = new JsonObject();
  private static final int CLIP_COLOR = 0xff3f554e;

  private ViewSpec clippedPreviewContent() {
    var content = preview.content(PreviewPresentation.standard());
    if (!(content instanceof ViewSpec.Section section)
        || section.children().stream().filter(ViewSpec.Preview.class::isInstance).count() != 1)
      throw new AssertionError("Expected one typed public preview leaf in the standard section");
    return Views.section(
        section.key(),
        section.title(),
        section.children().stream()
            .map(
                child ->
                    child instanceof ViewSpec.Preview
                        ? Views.clip(
                            "graphic-crop",
                            new UiLayout.Insets(0, 0, 0, 500),
                            Views.theme(
                                "graphic-color",
                                ThemePatch.empty()
                                    .set(ThemeValues.Role.SURFACE_SELECTED, CLIP_COLOR),
                                Views.background(
                                    "graphic-background",
                                    ThemeValues.Role.SURFACE_SELECTED,
                                    Views.viewport(
                                        "graphic-height", UiLayout.Offer.fixed(160), child))))
                        : child)
            .toList());
  }

  private boolean clipSize(int width, int height) {
    int[] w = new int[1], h = new int[1];
    NativeClientProbe.size(client, w, h);
    return w[0] == width && h[0] == height;
  }

  private long clipPaint(String phase) {
    try {
      var image =
          javax.imageio.ImageIO.read(
              client
                  .gameDirectory
                  .toPath()
                  .resolve("platform-clip-preview-" + phase + ".png")
                  .toFile());
      long count = 0;
      for (int y = 0; y < image.getHeight(); y++)
        for (int x = 0; x < image.getWidth(); x++) if (image.getRGB(x, y) == CLIP_COLOR) count++;
      clipSamples.getAsJsonObject(phase).addProperty("markerPixels", count);
      double scaleX = (double) image.getWidth() / screen().width;
      double scaleY = (double) image.getHeight() / screen().height;
      int x0 = (int) (clipWidget.getX() * scaleX);
      int x1 = (int) ((clipWidget.getX() + clipWidget.getWidth()) * scaleX);
      int edge = (int) ((clipWidget.getX() + 500) * scaleX);
      int y0 = (int) (clipWidget.getY() * scaleY);
      int y1 = (int) ((clipWidget.getY() + clipWidget.getHeight()) * scaleY);
      long inside = 0, outside = 0;
      for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++)
        for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++) {
          int color = image.getRGB(x, y);
          if (color == 0xffff0000
              || color == 0xff00ff00
              || color == 0xff0000ff
              || color == 0xffffff00) {
            if (x >= edge) inside++;
            else outside++;
          }
        }
      clipSamples.getAsJsonObject(phase).addProperty("meshInsidePixels", inside);
      clipSamples.getAsJsonObject(phase).addProperty("meshOutsidePixels", outside);
      check("native mesh paint stays inside the declared clip", outside == 0);
      check(
          "native mesh paint has the expected visible intersection",
          phase.equals("empty") ? inside == 0 : inside > 32);
      return count;
    } catch (Exception failed) {
      throw new AssertionError(failed);
    }
  }

  private void sampleClip(String phase) {
    var value = new JsonObject();
    value.addProperty("guiWidth", screen().width);
    value.addProperty("guiHeight", screen().height);
    value.addProperty("widgetWidth", clipWidget == null ? -1 : clipWidget.getWidth());
    value.addProperty("widgetHeight", clipWidget == null ? -1 : clipWidget.getHeight());
    value.addProperty("widgetX", clipWidget == null ? -1 : clipWidget.getX());
    value.addProperty("widgetY", clipWidget == null ? -1 : clipWidget.getY());
    value.addProperty("guiScale", client.getWindow().getGuiScale());
    value.addProperty("framebufferHeight", client.getWindow().getHeight());
    value.addProperty("componentOpen", componentScope != null && componentScope.isOpen());
    value.addProperty("draws", draws);
    value.addProperty("attempts", clipAttempts);
    value.addProperty("prepares", entries.size());
    value.addProperty("inputBytes", host.retainedInput().bytes());
    value.addProperty("outputBytes", host.retainedOutput().bytes());
    value.addProperty("nativeBytes", host.nativeOwnership().bytes());
    value.addProperty("phase", preview.state().snapshot().value().phase().name());
    value.addProperty("closing", clipOriginal.state().closing());
    value.addProperty("outstandingUses", clipOriginal.state().outstandingUses());
    value.addProperty("released", clipOriginal.state().released());
    value.addProperty("nativeComposites", clipComposites);
    value.addProperty("nativeClipMismatches", clipCompositeMismatches);
    if (clipComposite != null) value.add("nativeComposite", clipComposite.deepCopy());
    clipSamples.add(phase, value);
  }

  private boolean tickClip() throws Exception {
    if (editor != null && editor.isOpen() && clipOwner != null && editor.actions() != clipOwner)
      throw new AssertionError("Actual preview editor changed");
    switch (stage) {
      case 2 -> {
        if (!arrived()
            || preview == null
            || preview.state().snapshot().value().phase() != PreviewController.Phase.IDLE
            || editor.busy()) return false;
        clipOwner = editor.actions();
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/audition_profiles.json");
        bytes = Files.readAllBytes(file);
        attributes = Files.readAttributes(file, BasicFileAttributes.class);
        press("Prepare preview");
        focusPreview();
        stage = 3;
      }
      case 3 -> {
        if (!ready(1) || draws < 2) return false;
        clipOriginal = clipGraphic;
        clipWidget =
            widgets(screen()).stream()
                .filter(w -> w.getMessage().getString().equals("Subject preview"))
                .findFirst()
                .orElseThrow();
        check(
            "actual prepared graphic owns resident scene/native resources",
            host.retainedOutput().bytes() > 0
                && host.nativeOwnership().bytes() > 0
                && !clipOriginal.state().closing());
        camera = drawCamera;
        clipDrawBaseline = draws;
        press("Rotate right");
        focusPreview();
        stage = 4;
      }
      case 4 -> {
        if (draws <= clipDrawBaseline || drawCamera.equals(camera)) return false;
        camera = drawCamera;
        check(
            "native camera edit reuses the original prepared scene",
            clipGraphic == clipOriginal && entries.size() == 1);
        sampleClip("visible");
        check(
            "actual native composite uses the inherited partial clip intersection",
            clipComposites > 0 && clipCompositeMismatches == 0);
        driver.capture(
            "clip-preview-visible.png",
            () -> {
              check(
                  "wide native preview clip has a painted intersection", clipPaint("visible") > 64);
              NativeClientProbe.resize(client, 480, 900);
              frames = PlatformFrameObservations.sequence();
              stage = 5;
            });
        stage = -1;
      }
      case 5 -> {
        if (!clipSize(480, 900) || PlatformFrameObservations.sequence() - frames < 8) return false;
        check(
            "compact native geometry consumes the entire declared crop without unmounting",
            clipWidget.getWidth() <= 500 && componentScope.isOpen() && editor.isOpen());
        sampleClip("empty");
        driver.capture(
            "clip-preview-empty.png",
            () -> {
              check("actual compact preview clip is entirely empty", clipPaint("empty") == 0);
              clipAttemptBaseline = clipAttempts;
              clipDrawBaseline = draws;
              clipOutputBaseline = host.retainedOutput().bytes();
              frames = PlatformFrameObservations.sequence();
              clipQuietSince = System.nanoTime();
              stage = 6;
            });
        stage = -1;
      }
      case 6 -> {
        if (PlatformFrameObservations.sequence() - frames < 12
            || System.nanoTime() - clipQuietSince < 500_000_000L) return false;
        check(
            "empty drawing clip submits no new prepared draw attempt",
            clipAttempts == clipAttemptBaseline && draws == clipDrawBaseline);
        clipQuiet = true;
        check(
            "clipping retains the logical prepared scene and charged resources",
            preview.state().snapshot().value().phase() == PreviewController.Phase.READY
                && !clipOriginal.state().closing()
                && host.retainedOutput().bytes() == clipOutputBaseline
                && clipOutputBaseline > 0
                && host.nativeOwnership().bytes() > 0
                && entries.size() == 1);
        clipResourcesRetained = true;
        sampleClip("settled-empty");
        check(
            "already submitted native uses drain without a new draw",
            clipOriginal.state().outstandingUses() == 0);
        NativeClientProbe.resize(client, 1280, 900);
        frames = PlatformFrameObservations.sequence();
        stage = 7;
      }
      case 7 -> {
        if (!clipSize(1280, 900)
            || PlatformFrameObservations.sequence() - frames < 8
            || draws <= clipDrawBaseline) return false;
        check(
            "geometric recovery draws the same scene and edited camera without preparation",
            clipGraphic == clipOriginal
                && drawCamera.equals(camera)
                && entries.size() == 1
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        check(
            "native recovery retains its original viewport attachment",
            widgets(screen()).contains(clipWidget));
        check(
            "native compositing recovers the same partial intersection",
            clipComposites > 0 && clipCompositeMismatches == 0);
        clipRecovered = true;
        sampleClip("returned");
        driver.capture(
            "clip-preview-returned.png",
            () -> {
              check(
                  "returned native preview clip paints its intersection",
                  clipPaint("returned") > 64);
              closeHost();
              stage = 8;
            });
        stage = -1;
      }
      case 8 -> {
        if (!empty() || !clipOriginal.state().released()) return false;
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        if (callerMode) {
          check(
              "caller mount close preserves its borrowed actual editor",
              !caller.owner.isOpen()
                  && editor.isOpen()
                  && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
          clipBorrowedEditorRetained = true;
        }
        check(
            "real close retires the prepared lease and every ledger",
            (callerMode ? !caller.owner.isOpen() : !editor.isOpen() && !workflow.isOpen())
                && clipOriginal.state().outstandingUses() == 0
                && host.releaseFailure().isEmpty());
        check(
            "clip and camera journey preserve source bytes time identity and whole draft",
            Arrays.equals(bytes, Files.readAllBytes(file))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey()));
        clipReleased = true;
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  static CompletionStage<JsonObject> runBrowser(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PROFILE_BROWSER",
        driver -> {
          var scene = new PlatformSubjectPreviewChecks(driver, true);
          scene.browserJourney = true;
          return scene;
        });
  }

  static CompletionStage<JsonObject> runCallerBrowser(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "CALLER_BROWSER",
        driver -> {
          var scene = new PlatformSubjectPreviewChecks(driver, true);
          scene.browserJourney = true;
          scene.callerMode = true;
          return scene;
        });
  }

  static CompletionStage<JsonObject> runBasis(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "PREVIEW_BASIS", driver -> new PlatformSubjectPreviewChecks(driver, true));
  }

  static CompletionStage<JsonObject> runReturn(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_RETURN",
        driver -> {
          var scene = new PlatformSubjectPreviewChecks(driver, true);
          scene.returnJourney = true;
          returnObserving = scene;
          return scene;
        });
  }

  static CompletionStage<JsonObject> runReadOnly(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_READONLY",
        driver -> {
          var scene = new PlatformSubjectPreviewChecks(driver);
          scene.readOnlyMode = true;
          return scene;
        });
  }

  static CompletionStage<JsonObject> runCancellation(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_CANCELLATION",
        driver -> {
          var scene = new PlatformSubjectPreviewChecks(driver);
          scene.cancellationMode = true;
          return scene;
        });
  }

  static CompletionStage<JsonObject> runKeyboard(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_KEYBOARD",
        driver -> {
          var scene = new PlatformSubjectPreviewChecks(driver);
          scene.keyboardMode = true;
          return scene;
        });
  }

  private boolean keyboardMode, keyboardWaiting, keyboardSourceUnchanged;
  private String keyboardPhase;
  private int keyboardSize,
      keyboardTargetIndex,
      keyboardTabs,
      keyboardNext,
      keyboardEntries,
      keyboardDrawBaseline;
  private long keyboardFrame;
  private GraphicCamera keyboardCamera;
  private List<String> keyboardTargets;
  private final JsonArray keyboardSamples = new JsonArray();

  private void beginKeyboard(String phase, int next) {
    keyboardPhase = phase;
    keyboardNext = next;
    keyboardSize = 0;
    keyboardEntries = entries.size();
    keyboardCamera = drawCamera == null ? new GraphicCamera(0, 0, 0.8, 0, 0) : drawCamera;
    resizeKeyboard();
    stage = 710;
  }

  private void resizeKeyboard() {
    NativeClientProbe.resize(client, keyboardSize == 0 ? 960 : 854, keyboardSize == 0 ? 720 : 480);
    keyboardTargets = null;
    keyboardTargetIndex = 0;
    keyboardTabs = 0;
    keyboardWaiting = false;
    keyboardDrawBaseline = draws;
    keyboardFrame = PlatformFrameObservations.sequence();
  }

  private boolean keyboardFocused(AbstractWidget target) {
    net.minecraft.client.gui.components.events.GuiEventListener current = screen();
    while (current instanceof net.minecraft.client.gui.components.events.ContainerEventHandler c) {
      current = c.getFocused();
      if (current == target) return target.isFocused();
    }
    return false;
  }

  private boolean keyboardContained(
      net.minecraft.client.gui.components.events.ContainerEventHandler parent,
      AbstractWidget target) {
    for (var child : parent.children()) {
      if (child == target) return true;
      if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler nested
          && keyboardContained(nested, target)) {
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

  private boolean tickKeyboard() throws Exception {
    switch (stage) {
      case 2 -> {
        if (!arrived() || preview == null) return false;
        check("keyboard begins with original idle preview", entries.isEmpty());
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/audition_profiles.json");
        bytes = Files.readAllBytes(file);
        attributes = Files.readAttributes(file, BasicFileAttributes.class);
        beginKeyboard("IDLE", 711);
      }
      case 710 -> {
        if (PlatformFrameObservations.sequence() - keyboardFrame < 4) return false;
        check(
            "Tab traversal retains the complete settings draft",
            revision.matches(editor.view().snapshot().orElseThrow()));
        check(
            "Tab traversal does not prepare or rotate",
            entries.size() == keyboardEntries
                && (drawCamera == null || Objects.equals(drawCamera, keyboardCamera)));
        check(
            "Tab traversal retains its actual task phase",
            preview.state().snapshot().value().phase().name().equals(keyboardPhase));
        if (keyboardTargets == null) {
          var targets = new ArrayList<String>();
          targets.add("Subject preview");
          for (var caption : List.of("Rotate right", "Prepare preview", "Cancel preparation"))
            if (button(screen(), caption).active) targets.add(caption);
          keyboardTargets = List.copyOf(targets);
          check(
              "only entered work offers Cancel",
              button(screen(), "Cancel preparation").active == keyboardPhase.equals("PREPARING"));
        }
        if (keyboardTargetIndex == keyboardTargets.size()) {
          if (++keyboardSize < 2) resizeKeyboard();
          else stage = keyboardNext;
          return false;
        }
        var caption = keyboardTargets.get(keyboardTargetIndex);
        var target =
            caption.equals("Subject preview") ? namedControl(caption) : button(screen(), caption);
        if (!keyboardFocused(target)) {
          check(
              "native Tab reaches bounded target " + keyboardPhase + "/" + caption,
              ++keyboardTabs <= 128);
          NativeClientProbe.key(screen(), "key.keyboard.tab", true);
          NativeClientProbe.key(screen(), "key.keyboard.tab", false);
          keyboardWaiting = false;
          return false;
        }
        if (!keyboardWaiting) {
          keyboardFrame = PlatformFrameObservations.sequence();
          keyboardWaiting = true;
          return false;
        }
        var sample = new JsonObject();
        sample.addProperty("phase", keyboardPhase);
        sample.addProperty("size", keyboardSize == 0 ? "regular" : "compact");
        sample.addProperty("target", caption);
        sample.addProperty("tabs", keyboardTabs);
        sample.addProperty("frame", PlatformFrameObservations.sequence());
        sample.add(
            "bounds",
            new Gson()
                .toJsonTree(
                    new int[] {
                      target.getX(), target.getY(), target.getWidth(), target.getHeight()
                    }));
        sample.addProperty("focused", keyboardFocused(target));
        sample.addProperty("contained", keyboardContained(screen(), target));
        sample.addProperty("narration", NativeNarrationProbe.read(target));
        sample.addProperty("rootNarration", screen().getNarrationMessage().getString());
        sample.addProperty("prepares", entries.size());
        sample.addProperty("draws", draws);
        int[] windowWidth = new int[1], windowHeight = new int[1];
        NativeClientProbe.size(client, windowWidth, windowHeight);
        sample.addProperty("windowWidth", windowWidth[0]);
        sample.addProperty("windowHeight", windowHeight[0]);
        sample.addProperty("guiWidth", screen().width);
        sample.addProperty("guiHeight", screen().height);
        sample.addProperty("configuredGuiScale", client.options.guiScale().get());
        sample.addProperty("rasterGuiScale", client.getWindow().getGuiScale());
        check(
            "keyboard sample uses its requested actual window",
            windowWidth[0] == (keyboardSize == 0 ? 960 : 854)
                && windowHeight[0] == (keyboardSize == 0 ? 720 : 480));
        if (keyboardPhase.equals("READY") && caption.equals("Subject preview"))
          check(
              "keyboard reveal redraws the actual ready scene at the retained camera",
              draws > keyboardDrawBaseline
                  && lastDraw != null
                  && lastDraw.request().equals(entries.getLast().stamp().request())
                  && Objects.equals(drawCamera, keyboardCamera));
        keyboardSamples.add(sample);
        check(
            "focused native target is wholly revealed " + keyboardPhase + "/" + caption,
            sample.get("contained").getAsBoolean());
        check(
            "focused native target retains its title in narration " + caption,
            sample.get("narration").getAsString().contains(caption));
        keyboardWaiting = false;
        keyboardTabs = 0;
        keyboardTargetIndex++;
        if (caption.equals("Subject preview"))
          driver.capture(
              "preview-keyboard-"
                  + keyboardPhase.toLowerCase(Locale.ROOT)
                  + "-"
                  + keyboardSize
                  + ".png",
              () -> {});
      }
      case 711 -> {
        // The last active idle action is Prepare; activate through the actual retained focus.
        check(
            "idle keyboard ends on Prepare", keyboardFocused(button(screen(), "Prepare preview")));
        key("space");
        stage = 712;
      }
      case 712 -> {
        // Keyboard reveal must work even when the prepared pane starts below the fold.
        if (entries.size() != 1
            || preview.state().snapshot().value().phase() != PreviewController.Phase.READY)
          return false;
        beginKeyboard("READY", 713);
      }
      case 713 -> {
        check(
            "ready keyboard ends on Prepare", keyboardFocused(button(screen(), "Prepare preview")));
        blockNext.set(true);
        drain = null;
        key("space");
        stage = 714;
      }
      case 714 -> {
        if (drain == null || entries.size() != 2) return false;
        held = preview.attempt().orElseThrow();
        if (preview.state().snapshot().value().phase() != PreviewController.Phase.PREPARING)
          return false;
        beginKeyboard("PREPARING", 715);
      }
      case 715 -> {
        check(
            "entered keyboard ends on Cancel",
            keyboardFocused(button(screen(), "Cancel preparation")));
        key("space");
        check(
            "native cancellation does not refund entered work",
            !held.completion().toCompletableFuture().isDone() && host.retainedInput().bytes() > 0);
        drain.complete(null);
        stage = 716;
      }
      case 716 -> {
        if (!held.completion().toCompletableFuture().isDone()
            || !empty()
            || preview.state().snapshot().value().phase() != PreviewController.Phase.CANCELLED)
          return false;
        beginKeyboard("CANCELLED", 717);
      }
      case 717 -> {
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        keyboardSourceUnchanged =
            Arrays.equals(bytes, Files.readAllBytes(file))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey());
        check(
            "keyboard journey preserves original source bytes and identity",
            keyboardSourceUnchanged);
        closeHost();
        stage = 718;
      }
      case 718 -> {
        if (!empty()) return false;
        check(
            "keyboard workflow closes its actual editor and all ledgers",
            !editor.isOpen() && !workflow.isOpen());
        complete = true;
        NativeScreens.open(client, parent);
        return true;
      }
      default -> throw new AssertionError("Unexpected keyboard stage " + stage);
    }
    return false;
  }

  private boolean cancellationMode, cancellationSourceUnchanged;
  private final JsonObject cancellationObservations = new JsonObject();
  private final JsonObject feedbackObservations = new JsonObject();
  private final List<String> feedbackTexts = new ArrayList<>();
  private long feedbackFrame = -1;
  private AbstractWidget feedbackViewport;
  private ClientGraphicHost.View<Void, Subject> idleFeedbackView;
  private IdleFeedbackScreen idleFeedbackScreen;
  private int unexpectedIdleSourceCalls;
  private boolean feedbackRescheduled;
  private ClientGraphicHost.Attempt cancelledQueued;
  private long cancellationCharge, cancellationQuietAt;
  private boolean readOnlyMode,
      reviewPreviewVerified,
      readOnlyPreviewVerified,
      readOnlySourceUnchanged;
  private final AtomicBoolean readOnlyWritable = new AtomicBoolean(true);
  private OwnerContext readOnlyOwner;
  private OwnerContext.Access readOnlyAccess;
  private DocumentSession<PlatformAuditionChecks.Profile> readOnlySession;
  private Schema<PlatformAuditionChecks.Profile> readOnlyDefinition;
  private CompletableFuture<?> readOnlyInitialization, readOnlyEdit;
  private int readOnlyEditorOpens;
  private final JsonArray readOnlyProviderFacts = new JsonArray();

  private void initializeReadOnlySource() {
    readOnlyDefinition =
        Schema.of(
            DocumentId.parse("reform_platform_example:readonly_preview"),
            1,
            PlatformAuditionChecks.DEFINITION.type(),
            PlatformAuditionChecks.DEFINITION::defaults);
    readOnlyOwner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread()) throw new IllegalStateException("Client thread required");
            },
            OwnerContext.Limits.STANDARD);
    readOnlyAccess = readOnlyOwner.access(() -> true, readOnlyWritable::get);
    var json =
        new design.inherent.reform.serialization.JsonLimits(262144, 128, 16384, 32768, 128, 4096);
    var config = client.gameDirectory.toPath().toAbsolutePath().resolve("config");
    var binding =
        design.inherent.reform.storage.StorageBinding.newJson(config, readOnlyDefinition.id());
    file = binding.path();
    var store =
        new design.inherent.reform.storage.JsonStore<>(
            readOnlyDefinition,
            new design.inherent.reform.storage.OwnedFile(binding, json.maximumBytes()),
            design.inherent.reform.storage.JsonStore.Format.NEW_ENVELOPE,
            json,
            design.inherent.reform.edit.DraftLimits.CONFIGURATION);
    var owner =
        FileOwner.stagedFile(
            readOnlyOwner,
            store,
            32,
            FileOwner.Initialization.CREATE_DEFAULTS,
            ApplicationEffects.root(
                ApplicationEffects.Timing.OWNER_MANAGED, "Fixture settings are not applied."));
    var session = owner.open(readOnlyAccess);
    readOnlySession = session;
    readOnlyInitialization = session.initialize().toCompletableFuture();
  }

  private ClientForm readOnlyForm() {
    return ClientForm.of(
        readOnlyDefinition.id(),
        text("Protected preview settings"),
        () -> new ClientForm.Availability(readOnlyOwner.isOpen(), false, Component.empty()),
        from -> {
          check("protected form opens exactly one original editor", ++readOnlyEditorOpens == 1);
          var json =
              new design.inherent.reform.serialization.JsonLimits(
                  262144, 128, 16384, 32768, 128, 4096);
          return ClientEditors.open(
              readOnlyOwner,
              readOnlyAccess,
              readOnlySession,
              readOnlyDefinition,
              json,
              actions ->
                  new ClientFormOptions<PlatformAuditionChecks.Profile>(
                          FormPresentation.EMPTY, Map.of())
                      .open(
                          from,
                          text("Protected preview settings"),
                          text("Owned fixture source"),
                          readOnlyDefinition,
                          actions,
                          new SettingsScreen.SubmissionLabels(
                              text("Save fixture settings"),
                              text("Save reviewed fixture settings"),
                              text("Save fixture settings and close"))));
        },
        Optional.empty());
  }

  private boolean tickReadOnly() throws Exception {
    switch (stage) {
      case 1 -> {
        if (PlatformFrameObservations.sequence() - frames < 8) return false;
        check(
            "protected Home admits no editor controller or provider",
            readOnlyEditorOpens == 0 && preview == null && entries.isEmpty());
        navigate(previewDestination(), 2);
      }
      case 2 -> {
        if (!arrived() || preview == null || editor.busy()) return false;
        editor.actions().requireEditing();
        check(
            "required save review alone blocks ordinary submit but not preview admission",
            readOnlyWritable.get()
                && editor.view().validation().valid()
                && !editor.canSubmit()
                && entries.isEmpty()
                && !button(screen(), "Cancel preparation").active);
        readOnlyEdit =
            DocumentActions.result(editor.actions().edit(EntryPoint.GUI, "distance", "77"))
                .toCompletableFuture();
        stage = 300;
      }
      case 300 -> {
        if (!readOnlyEdit.isDone() || editor.busy()) return false;
        readOnlyEdit.join();
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        check(
            "protected preview retains a valid unsaved complete candidate",
            editor
                        .view()
                        .snapshot()
                        .orElseThrow()
                        .inspect()
                        .candidate()
                        .orElseThrow()
                        .value()
                        .distance()
                    == 77
                && editor.view().dirty()
                && !editor.canSubmit());
        press("Prepare preview");
        focusPreview();
        stage = 301;
      }
      case 301 -> {
        if (!ready(1)) return false;
        reviewPreviewVerified = true;
        driver.capture(
            "preview-readonly-review.png",
            () -> {
              pixels("preview-readonly-review.png");
              stage = 302;
            });
        stage = -1;
      }
      case 302 -> {
        readOnlyWritable.set(false);
        boolean refused = false;
        try {
          editor.actions().requireEditing();
        } catch (PolicyRefusal expected) {
          refused = true;
        }
        check(
            "actual owner refuses WRITE while the retained editor remains readable",
            refused && editor.isOpen());
        toggle("Open", true);
        check(
            "read-only subject gesture is local and leaves the complete draft unchanged",
            value().open()
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        press("Prepare preview");
        focusPreview();
        stage = 303;
      }
      case 303 -> {
        if (!ready(2)) return false;
        readOnlyPreviewVerified = true;
        check(
            "both protected preparations use the same complete unsaved draft",
            entries.stream()
                .allMatch(
                    e ->
                        e.candidate()
                                .equals(
                                    new PlatformAuditionChecks.Profile(
                                        "fixture:base", "fixture:base", 77))
                            && e.stamp().kind() == GraphicSourceStamp.Kind.DRAFT));
        driver.capture(
            "preview-readonly-nowrite.png",
            () -> {
              pixels("preview-readonly-nowrite.png");
              stage = 304;
            });
        stage = -1;
      }
      case 304 -> {
        check(
            "protected preparations leave original draft and source unchanged",
            revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow()))
                && Arrays.equals(bytes, Files.readAllBytes(file)));
        workflow.close();
        stage = 305;
      }
      case 305 -> {
        if (!empty()) return false;
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "protected native closure drains without source changes or borrowing owner lifetime",
            !workflow.isOpen()
                && !editor.isOpen()
                && !componentScope.isOpen()
                && readOnlyOwner.isOpen()
                && host.releaseFailure().isEmpty()
                && Arrays.equals(bytes, Files.readAllBytes(file))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey()));
        readOnlySourceUnchanged = true;
        readOnlyOwner.close();
        complete = true;
        NativeScreens.open(client, parent);
        return true;
      }
      default -> throw new AssertionError("Unexpected protected preview stage " + stage);
    }
    return false;
  }

  static CompletionStage<JsonObject> runSelections(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_SELECTIONS",
        driver -> new PlatformSubjectPreviewChecks(driver, false, true));
  }

  static CompletionStage<JsonObject> runLayout(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_LAYOUT",
        driver -> new PlatformSubjectPreviewChecks(driver, false, true, true));
  }

  static CompletionStage<JsonObject> runGrid(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_GRID",
        driver -> new PlatformSubjectPreviewChecks(driver, false, true, true, true));
  }

  static CompletionStage<JsonObject> runSection(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_SECTION",
        driver -> new PlatformSubjectPreviewChecks(driver, false, true, true, false, true));
  }

  static CompletionStage<JsonObject> runEditorClose(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "PREVIEW_EDITOR_CLOSE",
        driver -> {
          var scene = new PlatformSubjectPreviewChecks(driver, false, true, true, false, true);
          scene.editorCloseMode = true;
          return scene;
        });
  }

  private boolean editorCloseMode, editorClosedFirst;
  private String closePhase;
  private int closeCase, homeProviderBaseline;
  private final JsonArray closeCases = new JsonArray();
  private long closeDraws, closeOutputBytes, closeNativeBytes;

  private boolean tickEditorClose() throws Exception {
    if (stage == 4) {
      if (!empty()) return false;
      check("retirement preserves genuine cleanup failures", host.releaseFailure().isEmpty());
      var after = Files.readAttributes(file, BasicFileAttributes.class);
      check(
          "closing does not write the settings file",
          Arrays.equals(bytes, Files.readAllBytes(file))
              && attributes.lastModifiedTime().equals(after.lastModifiedTime())
              && Objects.equals(attributes.fileKey(), after.fileKey()));
      var result = new JsonObject();
      result.addProperty("phase", closePhase);
      result.addProperty("editorClosed", editorClosedFirst);
      result.addProperty("scopeClosed", !componentScope.isOpen());
      result.addProperty("workflowClosed", !workflow.isOpen());
      result.addProperty("fileUnchanged", true);
      result.addProperty("inputBytes", host.retainedInput().bytes());
      result.addProperty("outputBytes", host.retainedOutput().bytes());
      result.addProperty("nativeBytes", host.nativeOwnership().bytes());
      result.addProperty("drawsBeforeClose", closeDraws);
      result.addProperty("outputBytesBeforeClose", closeOutputBytes);
      result.addProperty("nativeBytesBeforeClose", closeNativeBytes);
      result.addProperty("providerEntries", entries.size());
      closeCases.add(result);
      if (closeCase++ == 0) {
        if (sourceContext != null) sourceContext.close();
        sourceContext = null;
        workflow = null;
        preview = null;
        editor = null;
        componentScope = null;
        editorClosedFirst = false;
        homeProviderBaseline = entries.size();
        host = null;
        stage = 0;
        NativeScreens.open(client, parent);
        return false;
      }
      complete = true;
      return true;
    }
    if (!arrived() || preview == null) return false;
    var state = preview.state().snapshot().value();
    if (closeCase == 1 && stage == 2) {
      if (state.phase() != PreviewController.Phase.IDLE) return false;
      press("Prepare preview");
      focusPreview();
      stage = 3;
      return false;
    }
    if (closeCase == 0 && state.phase() != PreviewController.Phase.IDLE
        || closeCase == 1 && !ready(1)) return false;
    closePhase = state.phase().name();
    check(
        "actual section preview is mounted at its declared closure phase",
        editor.isOpen()
            && componentScope.isOpen()
            && entries.size() == closeCase
            && widgets(screen()).stream()
                .anyMatch(w -> w.getMessage().getString().equals("Subject preview")));
    closeDraws = draws;
    closeOutputBytes = host.retainedOutput().bytes();
    closeNativeBytes = host.nativeOwnership().bytes();
    check(
        "ready closure starts with actual drawn output and native ownership",
        closeCase == 0 || closeDraws > 0 && closeOutputBytes > 0 && closeNativeBytes > 0);
    file =
        client
            .gameDirectory
            .toPath()
            .resolve("config/reform_platform_example/audition_profiles.json");
    bytes = Files.readAllBytes(file);
    attributes = Files.readAttributes(file, BasicFileAttributes.class);
    editor.close();
    editorClosedFirst = true;
    check(
        "editor-first closure retires its original presentation scope",
        !editor.isOpen() && !componentScope.isOpen());
    try {
      editor.actions();
      throw new AssertionError("A closed editor must not reopen its actor");
    } catch (PolicyRefusal refused) {
      check(
          "closed editor retains its actual refusal",
          refused.report().issues().getFirst().code().equals("editor.closed"));
    }
    workflow.close();
    check(
        "subsequent workflow close stays idempotent",
        !workflow.isOpen() && entries.size() == closeCase);
    stage = 4;
    return false;
  }

  private UiScope componentScope;
  private boolean observingRevocation, immediateRevocationRecorded;
  private long revocationFrame;
  private int revocationUpdates;
  private final JsonArray revocationSamples = new JsonArray();
  private final JsonObject revocationState = new JsonObject();
  private String revocationObserverFailure;

  public static void observedHostUpdate(UiScope root, boolean observed) {
    var active = observing;
    if (active != null && active.observingRevocation && root == active.componentScope && observed)
      active.revocationUpdates++;
  }

  public static void observedOverviewRender(Object rendered) {
    var active = observing;
    if (active == null
        || !active.observingRevocation
        || active.callerMode
        || active.workflow == null
        || rendered != active.screen()) return;
    try {
      active.sampleRevocation("rendered");
    } catch (RuntimeException | AssertionError failed) {
      active.revocationObserverFailure = failed.toString();
    }
  }

  private void sampleRevocation(String kind) {
    if (revocationSamples.size() >= 64) return;
    var sample = new JsonObject();
    sample.addProperty("kind", kind);
    sample.addProperty("loop", PlatformFrameObservations.sequence());
    sample.addProperty("hostUpdates", revocationUpdates);
    sample.addProperty(
        "privateSummary", screen().getNarrationMessage().getString().contains("Private inherited"));
    sample.addProperty(
        "previewAvailable", preview.state().snapshot() instanceof UiObservation.Available<?>);
    var observed = picker.state().snapshot();
    boolean readable = observed instanceof UiObservation.Available<?>;
    sample.addProperty("pickerAvailable", readable);
    sample.addProperty(
        "pickerSource", readable ? observed.value().source().name() : "OBSERVATION_UNAVAILABLE");
    sample.addProperty("inspection", readable && observed.value().inspection().isPresent());
    sample.addProperty("choices", readable ? observed.value().window().choices().size() : 0);
    revocationSamples.add(sample);
  }

  private final boolean basisMode, inlineMode, layoutMode, gridMode, sectionMode;
  private boolean returnJourney, returnPreludeComplete;
  private final AtomicBoolean holdNextReference = new AtomicBoolean();
  private final AtomicReference<Runnable> heldReference = new AtomicReference<>();
  private final JsonObject waitingInspectionObservation = new JsonObject();
  private design.inherent.reform.operation.OperationHandle<?> waitingInspectionHandle;
  private final JsonArray returnObservations = new JsonArray();
  private final JsonArray returnPolicy = new JsonArray();
  private final Map<String, String> lastReturnPolicy = new java.util.HashMap<>();
  private String lastReturnObservation;
  private boolean browserJourney,
      browserQueryNative,
      browserChoiceNative,
      browserRoleNative,
      browserCameraRetained;
  private EditBox browserQuery;
  private int browserCaret;
  private String browserSelected;
  private ClientSectionParts<PlatformAuditionChecks.Profile> sectionParts;
  private int sectionFactories;
  private boolean canonicalOwner, invalidSiblingRetained, nativeInputRetained;
  private EditBox originalNativeInput;
  private AbstractWidget metadataInputBefore;
  private final JsonObject metadataInputObservations = new JsonObject();
  private String manualRaw;
  private static final FieldPath MODELS_PATH = FieldPath.ROOT.field("models"),
      ARTWORK_PATH = FieldPath.ROOT.field("artwork");
  private design.inherent.reform.presentation.ui.UiLocal<Boolean> modelVisible;
  private AbstractWidget originalList, originalViewport;
  private final int[] originalWidth = {0}, originalHeight = {0};
  private final int[] startingWidth = {0}, startingHeight = {0};
  private int startingScale;
  private boolean viewportJourney;
  private int widePreviewHeight, wideListHeight;
  private boolean wideLayout, compactLayout, returnedLayout, retiredSelection;
  private final JsonObject layoutObservations = new JsonObject();
  private final AtomicBoolean sourceRead = new AtomicBoolean(true);
  private OwnerContext sourceContext;
  private ReferenceActions<String, List<String>> source;
  private ReferencePicker<PlatformAuditionChecks.Profile, List<String>> picker, artworkPicker;
  private boolean firstSelectionActivated,
      inspectionDidNotEdit,
      combinedDraft,
      sameValueActivated,
      restored;
  private static final PickerRole<PlatformAuditionChecks.Profile> MODELS_ROLE =
      new PickerRole<>("models", FieldPath.ROOT.field("models"));
  private static final PickerRole<PlatformAuditionChecks.Profile> ARTWORK_ROLE =
      new PickerRole<>("artwork", FieldPath.ROOT.field("artwork"));
  private boolean privateWithdrawn, explicitRecovery, noReturnPrepare;
  private boolean sectionMetadataOwner, sectionMetadataReturn;
  private final PlatformFormProbe.Driver driver;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray();
  private final CopyOnWriteArrayList<Entry> entries = new CopyOnWriteArrayList<>();
  private final AtomicBoolean blockNext = new AtomicBoolean();
  private final AtomicBoolean delayDeliveryNext = new AtomicBoolean();
  private volatile CompletableFuture<GraphicScenePreparation> lateDelivery;
  private volatile GraphicScenePreparation latePrepared;
  private volatile boolean lateClosing;
  private final JsonObject lateReadObservation = new JsonObject();
  private int lateDraws;
  private boolean lateReadVerified;
  private final Set<Subject> combinations = new HashSet<>();
  private volatile CompletableFuture<Void> drain;
  private ClientEditingWorkflow workflow;
  private boolean callerMode, callerSelfRefused, callerHandoffGuards, callerReturned;
  private CallerScreen caller;
  private boolean callerExpectedVisible;
  private ClientEditor<PlatformAuditionChecks.Profile> editor;
  private ClientGraphicHost host;
  private PreviewController<PlatformAuditionChecks.Profile, Subject> preview;
  private SubjectForms.Form<Subject> subjects;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private ClientGraphicHost.Attempt held;
  private ClientGraphicHost.Attempt replacementB, replacementC;
  private Subject latestSubject;
  private final JsonObject replacementObservations = new JsonObject();
  private int stage, draws, viewportX, viewportY, viewportWidth, viewportHeight, combination;
  private long visiblePixels;
  private long frames, gesture, stoppedFrames = -1;
  private GraphicSourceStamp lastDraw;
  private GraphicCamera drawCamera, camera;
  private DraftRevision revision;
  private Path file;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private boolean complete;

  private PlatformSubjectPreviewChecks(PlatformFormProbe.Driver driver) {
    this(driver, false, false);
  }

  private PlatformSubjectPreviewChecks(PlatformFormProbe.Driver driver, boolean basisMode) {
    this(driver, basisMode, false);
  }

  private PlatformSubjectPreviewChecks(
      PlatformFormProbe.Driver driver, boolean basisMode, boolean inlineMode) {
    this(driver, basisMode, inlineMode, false);
  }

  private PlatformSubjectPreviewChecks(
      PlatformFormProbe.Driver driver, boolean basisMode, boolean inlineMode, boolean layoutMode) {
    this(driver, basisMode, inlineMode, layoutMode, false);
  }

  private PlatformSubjectPreviewChecks(
      PlatformFormProbe.Driver driver,
      boolean basisMode,
      boolean inlineMode,
      boolean layoutMode,
      boolean gridMode) {
    this(driver, basisMode, inlineMode, layoutMode, gridMode, false);
  }

  private PlatformSubjectPreviewChecks(
      PlatformFormProbe.Driver driver,
      boolean basisMode,
      boolean inlineMode,
      boolean layoutMode,
      boolean gridMode,
      boolean sectionMode) {
    this.sectionMode = sectionMode;
    this.gridMode = gridMode;
    this.layoutMode = layoutMode;
    this.basisMode = basisMode;
    this.inlineMode = inlineMode;
    this.driver = driver;
    observing = this;
  }

  private Component text(String value) {
    return Component.literal(value);
  }

  private UiText label(String value) {
    return UiText.of(text(value));
  }

  private void check(String description, boolean valid) {
    if (!valid) throw new AssertionError(description);
    checks.add(description);
  }

  private void key(String value) {
    check(
        "native key reaches current control: " + value,
        NativeClientProbe.key(screen(), "key.keyboard." + value, true));
    NativeClientProbe.key(screen(), "key.keyboard." + value, false);
  }

  private void press(String caption) {
    var control = button(screen(), caption);
    check("actual control is enabled: " + caption, control.active);
    check("actual control accepts focus: " + caption, focus(screen(), control));
    key("space");
  }

  private Checkbox toggle(String caption) {
    return widgets(screen()).stream()
        .filter(Checkbox.class::isInstance)
        .map(Checkbox.class::cast)
        .filter(widget -> widget.getMessage().getString().equals(caption))
        .findFirst()
        .orElseThrow();
  }

  private Subject value() {
    return subjects.value().snapshot().value();
  }

  private void toggle(String caption, boolean selected) {
    var control = toggle(caption);
    if (control.selected() != selected) {
      check("native checkbox accepts focus: " + caption, focus(screen(), control));
      key("space");
    }
  }

  private void select(int container) {
    var control =
        widgets(screen()).stream()
            .filter(w -> w.getMessage().getString().equals("Container"))
            .filter(w -> !(w instanceof Button))
            .findFirst()
            .orElseThrow();
    check("subject list accepts native focus", focus(screen(), control));
    int before = value().container();
    key("home");
    for (int i = 0; i < container; i++) key("down");
    check("list navigation does not accept a subject", value().container() == before);
    key("enter");
  }

  private void focusPreview() {
    var widget =
        widgets(screen()).stream()
            .filter(w -> w.getMessage().getString().equals("Subject preview"))
            .findFirst()
            .orElseThrow();
    check("actual shared viewport accepts focus", focus(screen(), widget));
    if (cancellationMode) feedbackViewport = widget;
  }

  private boolean ready(int count) {
    return entries.size() == count
        && preview.state().snapshot().value().phase() == PreviewController.Phase.READY
        && lastDraw != null
        && lastDraw.request().equals(entries.getLast().stamp().request());
  }

  private Screen screen() {
    return callerMode ? caller : workflow.screen();
  }

  private void closeHost() {
    if (callerMode) caller.closeHost();
    else workflow.close();
  }

  private void navigate(ClientDestination target, int next) {
    if (callerMode) {
      callerExpectedVisible = !(target instanceof ClientDestination.Home);
      if (!callerExpectedVisible && caller.mount != null) caller.mount.visible(false);
      if (callerExpectedVisible && NativeScreens.current(client) == editor.screen()) {
        editor.openAuxiliary(caller);
        check("explicit caller handoff retains the original editor", editor.isOpen());
      } else NativeScreens.open(client, callerExpectedVisible ? caller : parent);
      stage = next;
      return;
    }
    navigation = workflow.navigation().open(target).completion().toCompletableFuture();
    stage = next;
  }

  private boolean arrived() {
    if (callerMode) {
      check(
          "caller reveals its own native host without workflow navigation",
          NativeScreens.current(client) == (callerExpectedVisible ? caller : parent));
      return true;
    }
    if (!navigation.isDone()) return false;
    check(
        "actual navigation reveals target: " + navigation.join(),
        navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
    return true;
  }

  private boolean empty() {
    return host.retainedInput().bytes() == 0
        && host.retainedOutput().bytes() == 0
        && host.nativeOwnership().bytes() == 0;
  }

  private ViewSpec component(UiScope scope, ClientEditor<PlatformAuditionChecks.Profile> admitted) {
    editor = admitted;
    componentScope = scope;
    subjects =
        SubjectForms.of(
            scope,
            DocumentId.parse("fixture:preview_subject"),
            SUBJECT,
            new Subject(0, false, false),
            List.of(
                new SubjectForms.Select<>(
                    "container",
                    label("Container"),
                    label(""),
                    CONTAINER.type(),
                    new UiLens<>(
                        Subject::container, (s, v) -> new Subject(v, s.looted(), s.open())),
                    List.of(
                        new ControlChoice<>("chest", label("Chest"), 0),
                        new ControlChoice<>("trapped", label("Trapped chest"), 1),
                        new ControlChoice<>("barrel", label("Barrel"), 2)),
                    3),
                new SubjectForms.Toggle<>(
                    "looted",
                    label("Looted"),
                    label(""),
                    new UiLens<>(
                        Subject::looted, (s, v) -> new Subject(s.container(), v, s.open()))),
                new SubjectForms.Toggle<>(
                    "open",
                    label("Open"),
                    label(""),
                    new UiLens<>(
                        Subject::open, (s, v) -> new Subject(s.container(), s.looted(), v)))));
    host =
        callerMode
            ? ClientViewContext.borrow(caller.owner)
                .openGraphics(PlatformAuditionChecks.LIMITS, 1, List.of(admitted))
            : sectionParts == null
                ? workflow.graphics(PlatformAuditionChecks.LIMITS, 1)
                : sectionParts.graphics(PlatformAuditionChecks.LIMITS, 1);
    if (sectionParts != null) {
      canonicalOwner =
          workflow.editor(PlatformAuditionChecks.DEFINITION.id()) == admitted
              && sectionParts.fields().equals(List.of(MODELS_PATH, ARTWORK_PATH));
      check(
          "section borrows the one actual workflow editor and its canonical field order",
          canonicalOwner);
    }
    var context = UUID.randomUUID();
    var generation = UUID.randomUUID();
    var provider =
        new ClientCapturedGraphicProvider<PlatformAuditionChecks.Profile, Subject>() {
          public Inputs inputs() {
            return Inputs.DRAFT_AND_AUDITION;
          }

          public DocumentId id() {
            return PROVIDER;
          }

          public ValueType<Subject> subjectType() {
            return SUBJECT;
          }

          public GraphicLimits limits() {
            return PlatformAuditionChecks.LIMITS;
          }

          public ReferenceStamp resourceStamp() {
            return new ReferenceStamp(context, PROVIDER, generation, "static-fixture");
          }

          public CompletionStage<GraphicScenePreparation> prepareCaptured(
              CapturedGraphicRequest<PlatformAuditionChecks.Profile, Subject> request,
              ClientGraphicWork work) {
            check("provider entry stays on native thread", client.isSameThread());
            if (readOnlyMode) {
              var observed = new JsonObject();
              observed.addProperty("writable", readOnlyWritable.get());
              observed.addProperty("inputBytes", host.retainedInput().bytes());
              observed.addProperty("distance", request.input().candidate().value().distance());
              observed.addProperty("basis", request.input().basis().kind().name());
              readOnlyProviderFacts.add(observed);
              check(
                  "protected provider receives a budgeted current DRAFT input",
                  host.retainedInput().bytes() > 0
                      && request.input().basis().kind() == GraphicSourceStamp.Kind.DRAFT);
            }
            var preparation =
                work.<GraphicScenePreparation>onWorker(
                    () -> {
                      if (client.isSameThread())
                        throw new AssertionError("Material work entered native thread");
                      if (readOnlyMode) {
                        if (!request
                            .input()
                            .candidate()
                            .value()
                            .equals(
                                new PlatformAuditionChecks.Profile(
                                    "fixture:base", "fixture:base", 77)))
                          throw new AssertionError(
                              "Protected preview lost the actual complete unsaved candidate");
                      } else if (inlineMode) {
                        if (request.input().basis().kind() != GraphicSourceStamp.Kind.DRAFT)
                          throw new AssertionError(
                              "Inline selection must prepare the actual DRAFT");
                        if (request.input().candidate().value().distance() != 64)
                          throw new AssertionError("Selection discarded an unrelated draft field");
                      } else if (basisMode) {
                        var basis = request.input().basis();
                        if (!(basis instanceof GraphicInputBasis.Audition audition))
                          throw new AssertionError(
                              "A followed profile must not fall back to DRAFT");
                        var expected =
                            audition.role().equals("models")
                                ? new PlatformAuditionChecks.Profile(
                                    "fixture:alternate", "fixture:base", 64)
                                : new PlatformAuditionChecks.Profile(
                                    "fixture:base", "fixture:alternate", 64);
                        if (!request.input().candidate().value().equals(expected))
                          throw new AssertionError(
                              "Audition must overlay only its actual declared field");
                      } else if (!request
                          .input()
                          .candidate()
                          .value()
                          .equals(PlatformAuditionChecks.DEFINITION.defaults()))
                        throw new AssertionError(
                            "Subject controls changed complete settings input");
                      entries.add(
                          new Entry(
                              request.subject(),
                              request.stamp(),
                              request.input().candidate().value(),
                              System.nanoTime()));
                      if (blockNext.getAndSet(false)) {
                        var held = new CompletableFuture<Void>();
                        drain = held;
                        held.get(keyboardMode ? 90 : 15, TimeUnit.SECONDS);
                      }
                      work.checkpoint();
                      return new GraphicScenePreparation.Ready(
                          new GraphicSceneData(
                              request.stamp(),
                              PlatformMeshChecks.pattern(),
                              new GraphicCamera(0, 0, 0.8, 0, 0),
                              List.of(
                                  new GraphicSceneData.Fact(
                                      DocumentId.parse("fixture:subject"),
                                      "Subject",
                                      request.subject().toString()))));
                    });
            if (delayDeliveryNext.getAndSet(false)) {
              var delivery = new CompletableFuture<GraphicScenePreparation>();
              lateDelivery = delivery;
              preparation.whenComplete(
                  (prepared, failed) -> {
                    if (failed != null) delivery.completeExceptionally(failed);
                    else {
                      latePrepared = prepared;
                      if (lateClosing) delivery.complete(prepared);
                    }
                  });
              return delivery;
            }
            return preparation;
          }
        };
    preview =
        PreviewController.open(
            scope,
            admitted,
            host,
            provider,
            subjects,
            text("Subject preview"),
            readOnlyMode || keyboardMode
                ? PreviewController.Automatic.DISABLED
                : PreviewController.Automatic.ACCEPTED_CHANGES);
    if (keyboardMode)
      return preview.content(
          PreviewPresentation.standard().withViewportHeight(new UiLayout.Offer(48, 96, 160, 1, 1)));
    if (clipMode) return clippedPreviewContent();
    if (!basisMode && !inlineMode) return preview.content(PreviewPresentation.standard());
    sourceContext =
        new OwnerContext(
            client::execute,
            work -> {
              if (returnJourney && holdNextReference.getAndSet(false)) {
                if (!heldReference.compareAndSet(null, work))
                  throw new IllegalStateException("One owned reference worker at a time");
              } else NativeClientProbe.ioPool().execute(work);
            },
            () -> {
              if (!client.isSameThread()) throw new IllegalStateException("Client thread required");
            },
            OwnerContext.Limits.STANDARD);
    source =
        new ReferenceActions<>(
            sourceContext,
            sourceContext.access(sourceRead::get, () -> false),
            PlatformAuditionChecks.SOURCE,
            ValueTypes.text(128),
            ValueTypes.list(ValueTypes.text(128), 4).snapshotPolicy(),
            ReferenceLimits.STANDARD);
    bindSource();
    if (inlineMode) {
      picker = inlinePicker(scope, admitted, MODELS_ROLE);
      artworkPicker = inlinePicker(scope, admitted, ARTWORK_ROLE);
      preview.activateAfterSelection(List.of(picker, artworkPicker));
      if (layoutMode) {
        modelVisible =
            scope.local(
                new ViewStateKey<>(DocumentId.parse("fixture:model_visible"), ValueTypes.bool()),
                true);
        var left =
            new design.inherent.reform.presentation.UiLayout.Frame(
                design.inherent.reform.presentation.UiLayout.Offer.flexible(180, 280),
                4,
                design.inherent.reform.presentation.UiLayout.Alignment.START);
        var right =
            new design.inherent.reform.presentation.UiLayout.Frame(
                design.inherent.reform.presentation.UiLayout.Offer.flexible(220, 280),
                4,
                design.inherent.reform.presentation.UiLayout.Alignment.START);
        if (gridMode) {
          var grid =
              new design.inherent.reform.presentation.UiGrid.Grid(
                  List.of(
                      design.inherent.reform.presentation.UiGrid.Track.fraction(
                          180, 280, 1000000, 1),
                      design.inherent.reform.presentation.UiGrid.Track.fraction(
                          220, 280, 1000000, 1)),
                  3,
                  12,
                  12);
          return Views.grid(
              "browser-preview",
              grid,
              List.of(
                  Views.cell(
                      0,
                      0,
                      1,
                      1,
                      Views.frame(
                          "models",
                          left,
                          Views.show(
                              "visible",
                              modelVisible,
                              branch ->
                                  selectionView(branch, picker, MODELS_ROLE, "Model profiles"),
                              branch ->
                                  Views.text(
                                      "closed", text("Model choices closed"), Component.empty())))),
                  Views.cell(
                      2,
                      0,
                      1,
                      2,
                      Views.frame(
                          "artwork",
                          left,
                          selectionView(scope, artworkPicker, ARTWORK_ROLE, "Artwork profiles"))),
                  Views.cell(
                      0,
                      1,
                      2,
                      1,
                      Views.frame(
                          "preview", right, preview.content(PreviewPresentation.standard())))));
        }
        return Browsers.withPreview(
            "browser-preview",
            Views.column(
                "selectors",
                List.of(
                    sectionMode
                        ? selectionView(scope, picker, MODELS_ROLE, "Model profiles")
                        : Views.show(
                            "models",
                            modelVisible,
                            branch -> selectionView(branch, picker, MODELS_ROLE, "Model profiles"),
                            branch ->
                                Views.text(
                                    "closed", text("Model choices closed"), Component.empty())),
                    selectionView(scope, artworkPicker, ARTWORK_ROLE, "Artwork profiles"))),
            preview);
      }
      return Views.column(
          "inline-selections",
          List.of(
              selectionView(scope, picker, MODELS_ROLE, "Model profiles"),
              selectionView(scope, artworkPicker, ARTWORK_ROLE, "Artwork profiles"),
              preview.content(PreviewPresentation.standard())));
    }
    picker =
        ReferencePicker.open(
            scope,
            admitted.actions(),
            PlatformAuditionChecks.SOURCE,
            () -> source,
            List.of(MODELS_ROLE, ARTWORK_ROLE),
            Map.of(),
            ReferencePicker.Policy.STANDARD,
            System::nanoTime);
    check(
        "shared follow binding does not stage or admit a source",
        preview.follow(picker, MODELS_ROLE, text("Models")) instanceof UiActionResult.Applied
            && entries.isEmpty());
    return Browsers.profileTask(
        scope,
        picker,
        new ReferencePickerView.Presentation<>(
            label("Profiles"),
            label("Try a profile without editing settings."),
            label("Available profiles"),
            label("Search profiles"),
            List.of(
                new ReferencePickerView.RoleAction<>(MODELS_ROLE, label("Use for Models")),
                new ReferencePickerView.RoleAction<>(ARTWORK_ROLE, label("Use for Artwork"))),
            4,
            2),
        browserJourney
            ? Views.actions(
                "role",
                List.of(browserRole(MODELS_ROLE, "Models"), browserRole(ARTWORK_ROLE, "Artwork")))
            : Views.text(
                "purpose",
                text("Preview role"),
                text("The inspected model profile is auditioned without editing the draft.")),
        preview);
  }

  private ViewSpec browserRole(PickerRole<PlatformAuditionChecks.Profile> role, String title) {
    return Views.action(
        "audition-" + role.id(),
        label("Audition " + title),
        label("Try the inspected profile without changing the draft."),
        new UiCommand<Void>() {
          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(Void ignored) {
            return preview.follow(picker, role, text(title));
          }
        });
  }

  private ViewSpec selectionView(
      UiScope scope,
      ReferencePicker<PlatformAuditionChecks.Profile, List<String>> selection,
      PickerRole<PlatformAuditionChecks.Profile> role,
      String caption) {
    if (sectionParts != null) {
      var field = sectionParts.field(role.field(), PlatformAuditionChecks.MODELS.type());
      var expanded =
          scope.local(
              new ViewStateKey<>(
                  DocumentId.parse("fixture:native_" + role.id()), ValueTypes.bool()),
              false);
      var content =
          role == MODELS_ROLE
              ? Views.show(
                  "visible",
                  modelVisible,
                  branch -> contentForSelection(branch, selection, role, caption),
                  branch -> Views.text("closed", text("Model choices closed"), Component.empty()))
              : contentForSelection(scope, selection, role, caption);
      return Views.column(
          role.id(),
          List.of(
              field.label("label"),
              field.description("description"),
              field.controlSurface(
                  "control",
                  content,
                  UiBindings.local(expanded),
                  label("Edit " + (role == MODELS_ROLE ? "Models" : "Artwork") + " ID")),
              field.feedback("feedback")));
    }
    return Views.column(
        role.id(),
        List.of(
            ReferencePickerView.build(
                scope,
                selection,
                new ReferencePickerView.Presentation<>(
                    label(caption),
                    label("Choose a value for this draft."),
                    label(caption),
                    label("Search profiles"),
                    List.of(new ReferencePickerView.RoleAction<>(role, label("Use selection"))),
                    4,
                    2),
                Optional.of(role),
                new UiLayout.Offer(40, 80, 240, 1, 1))));
  }

  private void bindSource() {
    source.bind(
        "same-display-revision",
        stamp ->
            new ReferenceIndex<>(
                stamp,
                ValueTypes.text(128),
                ValueTypes.list(ValueTypes.text(128), 4).snapshotPolicy(),
                ReferenceLimits.STANDARD,
                List.of(
                    new ReferenceIndex.Entry<>(
                        "fixture:base", List.of("base"), "Base", "Base", Map.of()),
                    new ReferenceIndex.Entry<>(
                        "fixture:alternate",
                        List.of(),
                        "Private inherited",
                        "Private inherited",
                        Map.of()))));
  }

  public boolean tick() throws Exception {
    if (keyboardMode && stage >= 2) return tickKeyboard();
    if (cancellationMode && stage >= 2) return tickCancellation();
    if (readOnlyMode && stage > 0) return tickReadOnly();
    if (clipMode && stage >= 2) return tickClip();
    if (editorCloseMode && stage == 1) {
      if (PlatformFrameObservations.sequence() - frames < 8) return false;
      check(
          "new Home admits no section controller or provider work",
          preview == null && entries.size() == homeProviderBaseline);
      navigate(previewDestination(), 2);
      return false;
    }
    if (editorCloseMode && stage >= 2) return tickEditorClose();
    if (sectionMode && stage >= 80) return tickNativeSection();
    if (layoutMode && stage >= 70) return tickLayout();
    if (inlineMode && stage > 0) return tickSelections();
    if (basisMode && stage > 0) return tickBasis();
    switch (stage) {
      case 0 -> {
        if (readOnlyMode) {
          if (readOnlyInitialization == null) {
            initializeReadOnlySource();
            return false;
          }
          if (!readOnlyInitialization.isDone()) return false;
          readOnlyInitialization.join();
          bytes = Files.readAllBytes(file);
          attributes = Files.readAttributes(file, BasicFileAttributes.class);
        }
        if (keyboardMode || clipMode || browserJourney || layoutMode && !gridMode && !sectionMode) {
          viewportJourney = true;
          NativeClientProbe.size(client, startingWidth, startingHeight);
          startingScale = client.options.guiScale().get();
          client.options.guiScale().set(keyboardMode || clipMode ? 2 : 1);
          NativeClientProbe.resize(client, 1280, clipMode ? 900 : 1000);
        }
        if (callerMode) {
          if (PlatformAuditionChecks.settings.status().lifecycle()
              != ClientFileSettings.Lifecycle.READY) return false;
          var original =
              PlatformAuditionChecks.settings.screen(parent, text("Original caller editor"));
          if (!(original instanceof SettingsScreen<?> actual))
            throw new AssertionError("Original generated editor unavailable");
          @SuppressWarnings("unchecked")
          var typed = (SettingsScreen<PlatformAuditionChecks.Profile>) actual;
          editor = ClientEditor.retain(typed);
          caller = new CallerScreen();
          NativeScreens.open(client, editor.screen());
          frames = PlatformFrameObservations.sequence();
          stage = 1;
          return false;
        }
        var form =
            readOnlyMode
                ? readOnlyForm()
                : sectionMode
                    ? PlatformAuditionChecks.settings.form(
                        text("Preview settings"), sectionOptions())
                    : PlatformAuditionChecks.settings.form(text("Preview settings"));
        var layout =
            new ClientWorkflowLayout(
                List.of(
                    new ClientWorkflowLayout.Group(
                        List.of(
                            new ClientWorkflowLayout.Category(
                                PAGE, text("Preview controls"), Component.empty())),
                        List.of(),
                        List.of()),
                    new ClientWorkflowLayout.Group(
                        List.of(
                            new ClientWorkflowLayout.Category(
                                DocumentId.parse("fixture:preview_settings"),
                                text("Settings"),
                                Component.empty())),
                        List.of(
                            new ClientWorkflowLayout.Placement(
                                form.route(), form.route(), form.title(), Optional.empty())),
                        List.of())),
                readOnlyMode
                    ? List.of(
                        new ClientWorkflowLayout.ReviewScope(
                            DocumentId.parse("fixture:protected_preview_review"),
                            text("Protected preview settings"),
                            Set.of(form.route()),
                            Set.of(),
                            true,
                            ignored -> DocumentBatch.Check.VALID))
                    : List.of());
        var body =
            ClientCustomView.documentComponent(
                new ViewKey<>(
                    new DestinationId(PAGE),
                    new ViewStateKey<>(
                        DocumentId.parse("fixture:preview_page"), ValueTypes.integer(0, 1))),
                0,
                UiLimits.STANDARD,
                form.route(),
                readOnlyMode ? readOnlyDefinition : PlatformAuditionChecks.DEFINITION,
                (scope, owner, state) -> {
                  if (!sectionMode) return component(scope, owner);
                  sectionMetadataOwner = owner == editor;
                  check(
                      "owner-associated view borrows the original section editor",
                      sectionMetadataOwner);
                  return Views.text("owner", text("Shared owner details"), Component.empty());
                });
        var metadata =
            ClientWorkspacePresentation.standard(
                new WorkspaceIdentity(
                    DocumentId.parse("fixture:preview_workspace"), text("Typed preview controls")));
        metadata = metadata.withView(body);
        workflow = ClientEditingWorkflow.open(parent, List.of(form), layout, metadata);
        NativeScreens.open(client, screen());
        frames = PlatformFrameObservations.sequence();
        stage++;
      }
      case 1 -> {
        if (PlatformFrameObservations.sequence() - frames < 8) return false;
        check("Home admits no subject controller or prepare", preview == null && entries.isEmpty());
        navigate(previewDestination(), 2);
      }
      case 2 -> {
        if (!arrived()
            || preview == null
            || preview.state().snapshot().value().phase() != PreviewController.Phase.IDLE)
          return false;
        check(
            "preview entry is idle and cancel inactive",
            entries.isEmpty() && !button(screen(), "Cancel preparation").active);
        check(
            "redundant Show preview is absent",
            widgets(screen()).stream()
                .noneMatch(w -> w.getMessage().getString().equals("Show preview")));
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/audition_profiles.json");
        bytes = Files.readAllBytes(file);
        attributes = Files.readAttributes(file, BasicFileAttributes.class);
        gesture = System.nanoTime();
        toggle("Open", true);
        toggle("Looted", true);
        focusPreview();
        check(
            "accepted checkbox gestures change one complete local subject",
            value().equals(new Subject(0, true, true)));
        stage++;
      }
      case 3 -> {
        if (!ready(1)) return false;
        check(
            "automatic input is debounced and coalesced on actual provider lane",
            entries.getFirst().subject().equals(new Subject(0, true, true))
                && entries.getFirst().at() - gesture >= 120_000_000L);
        check("READY cancel is inactive", !button(screen(), "Cancel preparation").active);
        camera = drawCamera;
        press("Rotate right");
        focusPreview();
        stage++;
      }
      case 4 -> {
        if (drawCamera.yaw() != camera.yaw() + 15) return false;
        check("camera gesture redraws without preparing", entries.size() == 1);
        camera = drawCamera;
        select(2);
        focusPreview();
        stage++;
      }
      case 5 -> {
        if (!ready(2)) return false;
        check(
            "accepted list selection retains independent flags and camera",
            value().equals(new Subject(2, true, true)) && drawCamera.equals(camera));
        driver.capture(
            "previews-ready.png",
            () -> {
              pixels("previews-ready.png");
              stage = 6;
            });
        stage = -1;
      }
      case 6 -> {
        int container = combination / 4;
        boolean looted = (combination % 4) / 2 == 1, open = combination % 2 == 1;
        select(container);
        toggle("Looted", looted);
        toggle("Open", open);
        focusPreview();
        stage = 7;
      }
      case 7 -> {
        if (!ready(3 + combination)) return false;
        var expected =
            new Subject(combination / 4, (combination % 4) / 2 == 1, combination % 2 == 1);
        check(
            "all typed state factors reach actual native drawing: " + expected,
            entries.getLast().subject().equals(expected)
                && value().equals(expected)
                && drawCamera.equals(camera));
        combinations.add(expected);
        combination++;
        stage = combination == 12 ? 8 : 6;
      }
      case 8 -> {
        blockNext.set(true);
        toggle("Open", !value().open());
        stage++;
      }
      case 9 -> {
        if (drain == null) return false;
        held = preview.attempt().orElseThrow();
        check(
            "entered automatic prepare remains input charged",
            host.retainedInput().bytes() > 0 && !held.completion().toCompletableFuture().isDone());
        press("Cancel preparation");
        stage++;
      }
      case 10 -> {
        check(
            "cancel is inactive while actual preparation drains",
            !button(screen(), "Cancel preparation").active
                && host.retainedInput().bytes() > 0
                && !held.completion().toCompletableFuture().isDone());
        drain.complete(null);
        stage++;
      }
      case 11 -> {
        if (!held.completion().toCompletableFuture().isDone() || !empty()) return false;
        if (stoppedFrames < 0) {
          stoppedFrames = PlatformFrameObservations.sequence();
          return false;
        }
        if (PlatformFrameObservations.sequence() - stoppedFrames < 4) return false;
        check(
            "cancelled operation has a freshly rendered terminal offer",
            preview.state().snapshot().value().phase() == PreviewController.Phase.CANCELLED);
        press("Prepare preview");
        check(
            "actual Prepare dispatch replaces the cancelled attempt",
            preview.attempt().orElseThrow() != held);
        focusPreview();
        stage++;
      }
      case 12 -> {
        if (!ready(16)) return false;
        navigate(new ClientDestination.Home(), 13);
        frames = PlatformFrameObservations.sequence();
      }
      case 13 -> {
        if (!arrived() || !empty() || PlatformFrameObservations.sequence() - frames < 8)
          return false;
        check(
            "hidden preview retires native/output/input without new prepares",
            entries.size() == 16);
        navigate(previewDestination(), 14);
      }
      case 14 -> {
        if (!arrived()
            || preview.state().snapshot().value().phase() != PreviewController.Phase.IDLE)
          return false;
        check(
            "return preserves local flags and owner without automatic preparation",
            entries.size() == 16
                && empty()
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        press("Prepare preview");
        focusPreview();
        stage++;
      }
      case 15 -> {
        if (!ready(17)) return false;
        check("explicit return preparation keeps user camera", drawCamera.equals(camera));
        driver.capture(
            "previews-returned.png",
            () -> {
              pixels("previews-returned.png");
              stage = 16;
            });
        stage = -1;
      }
      case 16 -> {
        drain = null;
        blockNext.set(true);
        toggle("Open", !value().open());
        stage++;
      }
      case 17 -> {
        if (drain == null) return false;
        held = preview.attempt().orElseThrow();
        check(
            "replacement control holds one actually entered worker",
            entries.size() == 18
                && host.retainedInput().bytes() > 0
                && !held.completion().toCompletableFuture().isDone());
        var sample = new JsonObject();
        sample.addProperty("entries", entries.size());
        sample.addProperty("inputBytes", host.retainedInput().bytes());
        sample.addProperty("enteredDone", held.completion().toCompletableFuture().isDone());
        replacementObservations.add("held", sample);
        toggle("Looted", !value().looted());
        focusPreview();
        stage = 19;
      }
      case 19 -> {
        var next = preview.attempt().orElseThrow();
        if (next == held
            || preview.state().snapshot().value().phase() != PreviewController.Phase.QUEUED)
          return false;
        replacementB = next;
        check(
            "first replacement stays unentered behind the charged worker",
            entries.size() == 18
                && replacementB.operation().isEmpty()
                && !replacementB.completion().toCompletableFuture().isDone()
                && !held.completion().toCompletableFuture().isDone()
                && host.retainedInput().bytes() > 0);
        toggle("Open", !value().open());
        latestSubject = value();
        focusPreview();
        stage = 20;
      }
      case 20 -> {
        var next = preview.attempt().orElseThrow();
        if (next == held
            || next == replacementB
            || preview.state().snapshot().value().phase() != PreviewController.Phase.QUEUED)
          return false;
        replacementC = next;
        var sample = new JsonObject();
        sample.addProperty("entries", entries.size());
        sample.addProperty("inputBytes", host.retainedInput().bytes());
        sample.addProperty("enteredDone", held.completion().toCompletableFuture().isDone());
        sample.addProperty("bEntered", replacementB.operation().isPresent());
        sample.addProperty("cEntered", replacementC.operation().isPresent());
        sample.addProperty("bDone", replacementB.completion().toCompletableFuture().isDone());
        if (replacementB.completion().toCompletableFuture().isDone())
          sample.addProperty(
              "bState", replacementB.completion().toCompletableFuture().join().state().name());
        replacementObservations.add("queued", sample);
        check(
            "latest replacement retires only the unentered middle demand",
            entries.size() == 18
                && sample.get("bDone").getAsBoolean()
                && sample.get("bState").getAsString().equals("STALE")
                && !sample.get("bEntered").getAsBoolean()
                && !sample.get("cEntered").getAsBoolean()
                && !sample.get("enteredDone").getAsBoolean()
                && host.retainedInput().bytes() > 0);
        frames = PlatformFrameObservations.sequence();
        stage = 21;
      }
      case 21 -> {
        if (PlatformFrameObservations.sequence() - frames < 6) return false;
        check(
            "entered charge and single latest queue survive native update turns",
            entries.size() == 18
                && !held.completion().toCompletableFuture().isDone()
                && replacementC.operation().isEmpty()
                && host.retainedInput().bytes() > 0);
        drain.complete(null);
        stage = 22;
      }
      case 22 -> {
        if (!ready(19) || !held.completion().toCompletableFuture().isDone()) return false;
        var sample = new JsonObject();
        sample.addProperty("entries", entries.size());
        sample.addProperty("enteredDone", held.completion().toCompletableFuture().isDone());
        sample.addProperty(
            "oldState", held.completion().toCompletableFuture().join().state().name());
        sample.addProperty("currentIsC", preview.attempt().orElseThrow() == replacementC);
        sample.addProperty("candidateMatches", entries.getLast().subject().equals(latestSubject));
        sample.addProperty("cameraMatches", drawCamera.equals(camera));
        replacementObservations.add("drained", sample);
        check(
            "after actual drain only latest subject enters and draws",
            sample.get("currentIsC").getAsBoolean()
                && sample.get("candidateMatches").getAsBoolean()
                && sample.get("cameraMatches").getAsBoolean()
                && List.of("CANCELLED", "STALE", "REFUSED")
                    .contains(sample.get("oldState").getAsString()));
        drain = null;
        blockNext.set(true);
        toggle("Looted", !value().looted());
        focusPreview();
        stage = 23;
      }
      case 23 -> {
        if (drain == null) return false;
        held = preview.attempt().orElseThrow();
        closeHost();
        var sample = new JsonObject();
        sample.addProperty("entries", entries.size());
        sample.addProperty("inputBytes", host.retainedInput().bytes());
        sample.addProperty("enteredDone", held.completion().toCompletableFuture().isDone());
        sample.addProperty("ownerClosed", !workflow.isOpen() && !editor.isOpen());
        replacementObservations.add("close", sample);
        check(
            "closing mounted preview does not refund entered worker",
            !workflow.isOpen()
                && !editor.isOpen()
                && host.retainedInput().bytes() > 0
                && !held.completion().toCompletableFuture().isDone());
        drain.complete(null);
        stage = 18;
      }
      case 18 -> {
        if (!held.completion().toCompletableFuture().isDone() || !empty()) return false;
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "typed preview controls do not edit or persist settings",
            Arrays.equals(bytes, Files.readAllBytes(file))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey()));
        check(
            "exact bounded provider entries and all twelve factor combinations",
            entries.size() == 20 && combinations.size() == 12 && host.releaseFailure().isEmpty());
        complete = true;
        NativeScreens.open(client, parent);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private JsonObject cancellationSample(String name) {
    var state = preview.state().snapshot().value();
    var value = new JsonObject();
    value.addProperty("phase", state.phase().name());
    value.addProperty("host", state.host().name());
    value.addProperty("pending", state.pending());
    value.addProperty("cancelable", state.cancelable());
    value.addProperty("cancelActive", button(screen(), "Cancel preparation").active);
    value.addProperty("prepares", entries.size());
    value.addProperty("inputBytes", host.retainedInput().bytes());
    value.addProperty("nativeBytes", host.nativeOwnership().bytes());
    value.addProperty("sceneBytes", host.retainedOutput().bytes());
    if (state.phase() == PreviewController.Phase.DEBOUNCING) {
      value.addProperty("rootNarration", screen().getNarrationMessage().getString());
      var codes = new JsonArray();
      for (var issue : state.report().issues()) codes.add(issue.code());
      value.add("issueCodes", codes);
    }
    cancellationObservations.add(name, value);
    return value;
  }

  /** Observe only this fixture's actual viewport at its original native text bounds. */
  public static void observeFeedback(FormattedText text, int x, int y, int width) {
    var active = observing;
    if (active == null || !active.cancellationMode || active.feedbackViewport == null) return;
    Screen expected =
        active.idleFeedbackScreen == null ? active.screen() : active.idleFeedbackScreen;
    var widget = active.feedbackViewport;
    if (NativeScreens.current(active.client) != expected
        || x != widget.getX() + 4
        || y != widget.getY() + 4
        || width != Math.max(1, widget.getWidth() - 8)) return;
    long frame = PlatformFrameObservations.sequence();
    if (active.feedbackFrame != frame) {
      active.feedbackFrame = frame;
      active.feedbackTexts.clear();
    }
    if (active.feedbackTexts.size() >= 16)
      throw new AssertionError("Unexpected unbounded viewport feedback draws");
    active.feedbackTexts.add(text.getString());
  }

  private JsonObject feedbackSample(String name) {
    var sample = new JsonObject();
    sample.addProperty("frame", feedbackFrame);
    sample.addProperty("requestedAfterFrame", frames);
    sample.addProperty("frameSequence", PlatformFrameObservations.sequence());
    sample.add("paneTexts", new Gson().toJsonTree(feedbackTexts));
    sample.addProperty("narration", NativeNarrationProbe.read(feedbackViewport));
    sample.addProperty(
        "rootNarration", NativeScreens.current(client).getNarrationMessage().getString());
    if (idleFeedbackScreen == null) {
      var state = preview.state().snapshot().value();
      sample.addProperty("taskPhase", state.phase().name());
      sample.addProperty("hostPhase", state.host().name());
      if (name.equals("pending")) sample.addProperty("newDemandReset", feedbackRescheduled);
      var issues = new JsonArray();
      for (var issue : state.report().issues()) {
        var problem = new JsonObject();
        problem.addProperty("code", issue.code());
        problem.addProperty("text", issue.fallback());
        issues.add(problem);
      }
      sample.add("issues", issues);
    }
    feedbackObservations.add(name, sample);
    return sample;
  }

  private void checkComposedFeedback(String name) {
    var sample = feedbackSample(name);
    check("composed feedback has a fresh native pane draw: " + name, feedbackFrame >= frames + 2);
    var report = preview.state().snapshot().value().report();
    var expected =
        report.issues().isEmpty() ? "No prepared preview." : report.issues().getFirst().fallback();
    check(
        "terminal viewport retains its actual immediate cause: " + name,
        !feedbackTexts.isEmpty() && feedbackTexts.stream().allMatch(expected::equals));
    var reading = sample.get("rootNarration").getAsString();
    check(
        "composed task status acknowledges cancellation in native reading: " + name,
        reading.contains("Preview preparation cancelled."));
    if (!report.issues().isEmpty())
      check(
          "complete cause remains in task reading and viewport narration: " + name,
          report.issues().stream()
              .allMatch(
                  issue ->
                      reading.contains(issue.fallback())
                          && sample.get("narration").getAsString().contains(issue.fallback())));
  }

  private boolean tickCancellation() throws Exception {
    switch (stage) {
      case 2 -> {
        if (!arrived()
            || preview == null
            || preview.state().snapshot().value().phase() != PreviewController.Phase.IDLE)
          return false;
        cancellationSample("idle");
        check(
            "idle has no cancelable work or provider entry",
            entries.isEmpty() && !button(screen(), "Cancel preparation").active);
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/audition_profiles.json");
        bytes = Files.readAllBytes(file);
        attributes = Files.readAttributes(file, BasicFileAttributes.class);
        press("Prepare preview");
        focusPreview();
        stage++;
      }
      case 3 -> {
        if (!ready(1)) return false;
        cancellationSample("ready");
        check("drawn READY is not cancelable work", !button(screen(), "Cancel preparation").active);
        camera = drawCamera;
        press("Rotate right");
        focusPreview();
        stage = 30;
      }
      case 30 -> {
        if (drawCamera.yaw() != camera.yaw() + 15) return false;
        check("edited camera redraws without another provider entry", entries.size() == 1);
        camera = drawCamera;
        gesture = System.nanoTime();
        toggle("Open", true);
        stage = 4;
      }
      case 4 -> {
        var state = preview.state().snapshot().value();
        var sample = cancellationSample("debounceBefore");
        sample.addProperty("gestureElapsedNanos", System.nanoTime() - gesture);
        check("real pending subject update has not entered its provider", entries.size() == 1);
        if (state.phase() != PreviewController.Phase.DEBOUNCING
            || !button(screen(), "Cancel preparation").active) return false;
        check(
            "native Cancel is available during the real debounce window",
            state.pending() && state.cancelable() && button(screen(), "Cancel preparation").active);
        check(
            "pending automatic update does not ask for an unnecessary manual preparation",
            state.report().issues().stream()
                    .noneMatch(issue -> issue.code().equals("preview.stale"))
                && !sample.get("rootNarration").getAsString().contains("Preview update pending…")
                && !sample.get("rootNarration").getAsString().contains("prepare it again"));
        press("Cancel preparation");
        cancellationQuietAt = System.nanoTime();
        frames = PlatformFrameObservations.sequence();
        stage++;
      }
      case 5 -> {
        if (System.nanoTime() - cancellationQuietAt < 240_000_000L
            || PlatformFrameObservations.sequence() - frames < 8
            || !empty()) return false;
        var sample = cancellationSample("debounceAfter");
        sample.addProperty(
            "quietMillis", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancellationQuietAt));
        check(
            "cancelled debounce enters no provider and leaves no pending demand",
            entries.size() == 1
                && !preview.state().snapshot().value().pending()
                && !button(screen(), "Cancel preparation").active);
        focusPreview();
        frames = PlatformFrameObservations.sequence();
        stage = 50;
      }
      case 50 -> {
        if (PlatformFrameObservations.sequence() - frames < 4) return false;
        feedbackSample("pending");
        check(
            "cancelled pending demand has an explicit task acknowledgement",
            preview.state().snapshot().value().phase() == PreviewController.Phase.CANCELLED);
        checkComposedFeedback("pending");
        if (!feedbackRescheduled) {
          select(1);
          stage = 51;
          return false;
        }
        driver.capture(
            "preview-cancellation-debounced.png",
            () -> {
              press("Prepare preview");
              focusPreview();
              stage = 6;
            });
        stage = 80;
      }
      case 51 -> {
        if (preview.state().snapshot().value().phase() != PreviewController.Phase.DEBOUNCING
            || !button(screen(), "Cancel preparation").active) return false;
        check(
            "new accepted subject gesture replaces the cancelled task status", entries.size() == 1);
        feedbackRescheduled = true;
        press("Cancel preparation");
        cancellationQuietAt = System.nanoTime();
        frames = PlatformFrameObservations.sequence();
        stage = 52;
      }
      case 52 -> {
        if (System.nanoTime() - cancellationQuietAt < 240_000_000L
            || PlatformFrameObservations.sequence() - frames < 8
            || !empty()) return false;
        check(
            "second pending cancellation does not enter the provider",
            entries.size() == 1
                && preview.state().snapshot().value().phase() == PreviewController.Phase.CANCELLED);
        focusPreview();
        frames = PlatformFrameObservations.sequence();
        stage = 50;
      }
      case 6 -> {
        if (!ready(2)) return false;
        check("explicit recovery retains the original camera", drawCamera.equals(camera));
        blockNext.set(true);
        drain = null;
        toggle("Open", false);
        stage++;
      }
      case 7 -> {
        if (drain == null || entries.size() != 3) return false;
        held = preview.attempt().orElseThrow();
        cancellationCharge = host.retainedInput().bytes();
        check(
            "original worker is entered and input charged",
            cancellationCharge > 0 && !held.completion().toCompletableFuture().isDone());
        toggle("Looted", true);
        stage++;
      }
      case 8 -> {
        var next = preview.attempt().orElseThrow();
        if (next == held || !button(screen(), "Cancel preparation").active) return false;
        cancelledQueued = next;
        var sample = cancellationSample("queuedBefore");
        sample.addProperty("oldDone", held.completion().toCompletableFuture().isDone());
        sample.addProperty("queuedDone", next.completion().toCompletableFuture().isDone());
        check(
            "latest queued successor has not entered behind the held worker",
            entries.size() == 3
                && !held.completion().toCompletableFuture().isDone()
                && !next.completion().toCompletableFuture().isDone()
                && host.retainedInput().bytes() == cancellationCharge);
        check(
            "native Cancel is available for the queued successor",
            preview.state().snapshot().value().phase() == PreviewController.Phase.QUEUED
                && button(screen(), "Cancel preparation").active);
        driver.capture(
            "preview-cancellation-queued.png",
            () -> {
              press("Cancel preparation");
              stage = 9;
            });
        stage = 80;
      }
      case 9 -> {
        if (!cancelledQueued.completion().toCompletableFuture().isDone()) return false;
        var sample = cancellationSample("queuedAfter");
        sample.addProperty("oldDone", held.completion().toCompletableFuture().isDone());
        sample.addProperty("queuedDone", true);
        sample.addProperty(
            "queuedState",
            cancelledQueued.completion().toCompletableFuture().join().state().name());
        check(
            "explicit queued cancellation has its own cancelled acknowledgement",
            cancelledQueued.completion().toCompletableFuture().join().state()
                == ClientGraphicHost.State.CANCELLED);
        check(
            "queued cancellation neither enters work nor refunds the older worker",
            entries.size() == 3
                && !held.completion().toCompletableFuture().isDone()
                && host.retainedInput().bytes() == cancellationCharge
                && !button(screen(), "Cancel preparation").active);
        drain.complete(null);
        stage++;
      }
      case 10 -> {
        if (!held.completion().toCompletableFuture().isDone() || !empty()) return false;
        var sample = cancellationSample("queuedDrained");
        sample.addProperty("oldDone", true);
        sample.addProperty(
            "oldState", held.completion().toCompletableFuture().join().state().name());
        check(
            "actual old worker drains without entering the cancelled successor",
            entries.size() == 3
                && held.completion().toCompletableFuture().join().state()
                    == ClientGraphicHost.State.CANCELLED);
        press("Prepare preview");
        focusPreview();
        stage++;
      }
      case 11 -> {
        if (!ready(4)) return false;
        check("queued cancellation requires explicit fresh preparation", drawCamera.equals(camera));
        blockNext.set(true);
        drain = null;
        toggle("Open", true);
        stage++;
      }
      case 12 -> {
        if (drain == null || entries.size() != 5) return false;
        held = preview.attempt().orElseThrow();
        cancellationCharge = host.retainedInput().bytes();
        var sample = cancellationSample("enteredBefore");
        sample.addProperty("attemptDone", held.completion().toCompletableFuture().isDone());
        check(
            "entered preparation exposes the actual enabled Cancel",
            cancellationCharge > 0
                && !held.completion().toCompletableFuture().isDone()
                && button(screen(), "Cancel preparation").active);
        press("Cancel preparation");
        stage++;
      }
      case 13 -> {
        var sample = cancellationSample("enteredAfter");
        sample.addProperty("attemptDone", held.completion().toCompletableFuture().isDone());
        check(
            "draining cancellation is disabled while real input stays charged",
            preview.state().snapshot().value().phase() == PreviewController.Phase.CANCELLING
                && !button(screen(), "Cancel preparation").active
                && !held.completion().toCompletableFuture().isDone()
                && host.retainedInput().bytes() == cancellationCharge);
        drain.complete(null);
        stage++;
      }
      case 14 -> {
        if (!held.completion().toCompletableFuture().isDone() || !empty()) return false;
        if (preview.state().snapshot().value().phase() != PreviewController.Phase.CANCELLED)
          return false;
        frames = PlatformFrameObservations.sequence();
        stage = 140;
      }
      case 140 -> {
        if (PlatformFrameObservations.sequence() - frames < 4) return false;
        checkComposedFeedback("terminal");
        var sample = cancellationSample("terminal");
        sample.addProperty("attemptDone", true);
        check(
            "terminal cancellation is inactive without a new provider entry",
            entries.size() == 5 && !button(screen(), "Cancel preparation").active);
        cancellationSourceUnchanged =
            revision.matches(editor.view().snapshot().orElseThrow())
                && Arrays.equals(bytes, Files.readAllBytes(file));
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        cancellationSourceUnchanged &=
            attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey());
        check(
            "cancellation preserves the complete original draft and source identity",
            cancellationSourceUnchanged);
        driver.capture(
            "preview-cancellation-terminal.png",
            () -> {
              frames = PlatformFrameObservations.sequence();
              navigate(new ClientDestination.Home(), 81);
            });
        stage = 15;
      }
      case 81 -> {
        if (!arrived() || PlatformFrameObservations.sequence() - frames < 8 || !empty())
          return false;
        idleFeedbackView =
            host.openLoaded(
                new ClientLoadedGraphicProvider<Subject>() {
                  public DocumentId id() {
                    return DocumentId.parse("fixture:idle_feedback");
                  }

                  public ValueType<Subject> subjectType() {
                    return SUBJECT;
                  }

                  public GraphicLimits limits() {
                    return PlatformAuditionChecks.LIMITS;
                  }

                  public ReferenceStamp resourceStamp() {
                    unexpectedIdleSourceCalls++;
                    throw new AssertionError("Idle widget must not read resources");
                  }

                  public CompletionStage<GraphicScenePreparation> prepare(
                      LoadedGraphicRequest<Subject> request, ClientGraphicWork work) {
                    unexpectedIdleSourceCalls++;
                    throw new AssertionError("Idle widget must not prepare resources");
                  }
                });
        idleFeedbackScreen = new IdleFeedbackScreen();
        editor.openAuxiliary(idleFeedbackScreen);
        check(
            "announced auxiliary handoff retains the original workflow and idle view",
            workflow.isOpen()
                && editor.isOpen()
                && idleFeedbackView.snapshot().state() == ClientGraphicHost.State.IDLE);
        check(
            "original standalone widget accepts native focus",
            focus(idleFeedbackScreen, feedbackViewport));
        frames = PlatformFrameObservations.sequence();
        stage = 82;
      }
      case 82 -> {
        if (PlatformFrameObservations.sequence() - frames < 4) return false;
        var sample = feedbackSample("standalone");
        sample.addProperty("unexpectedSourceCalls", unexpectedIdleSourceCalls);
        sample.addProperty("hostPhase", idleFeedbackView.snapshot().state().name());
        check(
            "standalone viewport retains its original visible idle status",
            feedbackFrame >= frames + 2
                && !feedbackTexts.isEmpty()
                && feedbackTexts.stream().allMatch("Prepare a preview"::equals)
                && sample.get("narration").getAsString().contains("Prepare a preview"));
        check(
            "standalone idle display admits no resource read or preparation",
            unexpectedIdleSourceCalls == 0 && entries.size() == 5 && empty());
        driver.capture(
            "preview-cancellation-standalone.png",
            () -> {
              idleFeedbackView.close();
              sample.addProperty(
                  "viewClosed",
                  idleFeedbackView.snapshot().state() == ClientGraphicHost.State.CLOSED);
              sample.addProperty("editorStillOpen", editor.isOpen());
              check(
                  "standalone view close leaves its borrowed editor open",
                  editor.isOpen()
                      && idleFeedbackView.snapshot().state() == ClientGraphicHost.State.CLOSED);
              NativeScreens.open(client, workflow.screen());
              closeHost();
              stage = 16;
            });
        stage = 15;
      }
      case 15, 80 -> {}
      case 16 -> {
        if (!empty()) return false;
        check(
            "explicit workflow close retires the original owner and all ledgers",
            !editor.isOpen() && !workflow.isOpen());
        complete = true;
        NativeScreens.open(client, parent);
        return true;
      }
      default -> throw new AssertionError("Unknown preview cancellation stage " + stage);
    }
    return false;
  }

  private AbstractWidget namedControl(String caption) {
    return widgets(screen()).stream()
        .filter(w -> w.getMessage().getString().equals(caption) && !(w instanceof Button))
        .findFirst()
        .orElseThrow();
  }

  private void observeLayout(String key) {
    var list = namedControl("Model profiles");
    var viewport = namedControl("Subject preview");
    var item = new JsonObject();
    for (var pair :
        List.of(
            Map.entry("list", list),
            Map.entry("artwork", namedControl("Artwork profiles")),
            Map.entry("preview", viewport))) {
      var box = new JsonObject();
      box.addProperty("x", pair.getValue().getX());
      box.addProperty("y", pair.getValue().getY());
      box.addProperty("width", pair.getValue().getWidth());
      box.addProperty("height", pair.getValue().getHeight());
      item.add(pair.getKey(), box);
    }
    item.addProperty("previewNarration", NativeNarrationProbe.read(viewport));
    layoutObservations.add(key, item);
  }

  private boolean tickLayout() throws Exception {
    switch (stage) {
      case 70 -> {
        originalList = namedControl("Model profiles");
        originalViewport = namedControl("Subject preview");
        NativeClientProbe.size(client, originalWidth, originalHeight);
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        camera = drawCamera;
        press("Rotate right");
        focusPreview();
        stage++;
      }
      case 71 -> {
        if (drawCamera.yaw() != camera.yaw() + 15) return false;
        camera = drawCamera;
        wideLayout =
            originalList.getRight() <= originalViewport.getX() && originalList.getWidth() > 0;
        check("measured wide row places choices and preview in nonoverlapping columns", wideLayout);
        widePreviewHeight = originalViewport.getHeight();
        wideListHeight = originalList.getHeight();
        check(
            "standard browser allocates spare height to actual list and preview",
            !viewportJourney || (widePreviewHeight > 120 && wideListHeight > 40));
        check(
            "explicit flexible preview fills its measured column width",
            !viewportJourney || originalViewport.getWidth() > 220);
        check(
            "constrained actual native preview narration explains the smaller draw area",
            !viewportJourney
                || NativeNarrationProbe.read(originalViewport).contains("smaller draw area"));
        observeLayout("wide");
        driver.capture(
            "preview-layout-wide.png",
            () -> {
              NativeClientProbe.resize(client, 320, 240);
              frames = PlatformFrameObservations.sequence();
              stage = 72;
            });
        stage = -1;
      }
      case 72 -> {
        int[] w = {0}, h = {0};
        NativeClientProbe.size(client, w, h);
        if (w[0] != 320 || h[0] != 240 || PlatformFrameObservations.sequence() - frames < 8)
          return false;
        var list = namedControl("Model profiles");
        var viewport = namedControl("Subject preview");
        compactLayout =
            Math.abs(list.getX() - viewport.getX()) <= 16
                && viewport.getY() > namedControl("Artwork profiles").getBottom();
        check("actual compact window stacks the same reading order", compactLayout);
        check(
            "reflow retains both native instances and complete draft without preparing",
            list == originalList
                && viewport == originalViewport
                && entries.size() == 4
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        focusPreview();
        check(
            "short host shrinks flexible viewport but keeps usable minima",
            !viewportJourney
                || (viewport.getHeight() >= 120
                    && viewport.getHeight() < widePreviewHeight
                    && list.getHeight() >= 20
                    && list.getHeight() <= wideListHeight));
        frames = PlatformFrameObservations.sequence();
        stage = 720;
      }
      case 720 -> {
        var viewport = namedControl("Subject preview");
        if (PlatformFrameObservations.sequence() - frames < 4
            || viewportWidth > viewport.getWidth()
            || viewportHeight > viewport.getHeight()
            || viewportX < viewport.getX()
            || viewportY < viewport.getY()) return false;
        check(
            "unconstrained compact native narration does not claim reduced draw area",
            !viewportJourney || !NativeNarrationProbe.read(viewport).contains("smaller draw area"));
        observeLayout("compact");
        driver.capture(
            "preview-layout-compact.png",
            () -> {
              NativeClientProbe.resize(client, originalWidth[0], originalHeight[0]);
              frames = PlatformFrameObservations.sequence();
              stage = 73;
            });
        stage = -1;
      }
      case 73 -> {
        int[] w = {0}, h = {0};
        NativeClientProbe.size(client, w, h);
        if (w[0] != originalWidth[0]
            || h[0] != originalHeight[0]
            || PlatformFrameObservations.sequence() - frames < 8) return false;
        focusPreview();
        var list = namedControl("Model profiles");
        var viewport = namedControl("Subject preview");
        returnedLayout =
            list == originalList
                && viewport == originalViewport
                && list.getRight() <= viewport.getX()
                && camera.equals(drawCamera)
                && entries.size() == 4
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow()));
        check(
            "real window return restores adjacency, camera and exact retained owner state",
            returnedLayout);
        check(
            "return restores exact offered viewport heights without new preparation",
            !viewportJourney
                || (viewport.getHeight() == widePreviewHeight
                    && list.getHeight() == wideListHeight));
        check(
            "returned constrained native narration preserves the sizing explanation",
            !viewportJourney || NativeNarrationProbe.read(viewport).contains("smaller draw area"));
        observeLayout("returned");
        driver.capture("preview-layout-returned.png", () -> stage = 8);
        stage = -1;
      }
      case 75 -> {
        if (PlatformFrameObservations.sequence() - frames < 4
            || widgets(screen()).stream()
                .anyMatch(w -> w.getMessage().getString().equals("Model profiles"))) return false;
        picker.close();
        frames = PlatformFrameObservations.sequence();
        stage++;
      }
      case 76 -> {
        if (PlatformFrameObservations.sequence() - frames < 8) return false;
        retiredSelection =
            preview.state().snapshot().value().phase() == PreviewController.Phase.READY
                && entries.size() == 6
                && !editor.dirty()
                && host.nativeOwnership().bytes() > 0;
        check(
            "retiring an optional detached selector does not retire the valid draft preview",
            retiredSelection);
        if (sectionMode) {
          press("Show Edit Models ID");
          frames = PlatformFrameObservations.sequence();
          stage = 80;
        } else {
          closeHost();
          stage = 13;
        }
      }
      default -> throw new IllegalStateException("Unexpected measured layout stage " + stage);
    }
    return false;
  }

  private boolean tickNativeSection() throws Exception {
    switch (stage) {
      case 80 -> {
        if (PlatformFrameObservations.sequence() - frames < 4) return false;
        var actual = editor.form().fieldControl(MODELS_PATH).orElseThrow();
        if (!(actual instanceof EditBox input) || !widgets(screen()).contains(input)) return false;
        originalNativeInput = input;
        manualRaw = "fixture:manual";
        check("actual canonical input accepts focus", focus(screen(), input));
        replace(screen(), input, manualRaw);
        stage = 800;
      }
      case 800 -> {
        if (editor.busy()) return false;
        check(
            "unknown manual Models ID is admitted without coercion",
            originalNativeInput.getValue().equals(manualRaw) && editor.view().validation().valid());
        var sibling =
            (EditBox) editor.form().fieldControl(FieldPath.ROOT.field("distance")).orElseThrow();
        replace(screen(), sibling, "broken");
        stage = 81;
      }
      case 81 -> {
        if (editor.busy() || editor.view().validation().valid()) return false;
        check(
            "canonical manual ID stays intact while invalid native distance blocks saving",
            originalNativeInput.getValue().equals(manualRaw) && !editor.canSubmit());
        check(
            "valid Artwork sibling remains stageable beside admitted invalid native distance",
            editor.canStage(ARTWORK_PATH));
        choose(artworkPicker, "Artwork profiles", "fixture:alternate");
        frames = PlatformFrameObservations.sequence();
        stage++;
      }
      case 82 -> {
        if (editor.busy() || PlatformFrameObservations.sequence() - frames < 12) return false;
        var accepted = artworkPicker.state().snapshot().value().accepted();
        if (accepted.isEmpty()
            || !accepted.orElseThrow().after().matches(editor.view().snapshot().orElseThrow()))
          return false;
        invalidSiblingRetained =
            originalNativeInput.getValue().equals(manualRaw)
                && !editor.view().validation().valid()
                && entries.size() == 6;
        check(
            "real Artwork acceptance preserves manual Models and invalid distance without a partial preview",
            invalidSiblingRetained);
        var prior = preview.attempt().orElseThrow();
        check(
            "explicit Prepare starts its actual operation for the admitted invalid draft",
            preview.prepare().invoke(null) instanceof UiActionResult.Applied
                && preview.attempt().orElseThrow() != prior);
        held = preview.attempt().orElseThrow();
        stage = 820;
      }
      case 820 -> {
        if (!held.completion().toCompletableFuture().isDone()) return false;
        var result = held.completion().toCompletableFuture().join();
        check(
            "complete owner preflight refuses the explicit invalid attempt before material work",
            result.state() == ClientGraphicHost.State.REFUSED
                && result.report().issues().stream()
                    .anyMatch(issue -> issue.code().equals("preview.input_invalid"))
                && entries.size() == 6
                && empty());
        check(
            "canonical native input refocuses before window change",
            focus(screen(), originalNativeInput));
        originalNativeInput.setCursorPosition(3);
        originalNativeInput.setHighlightPos(5);
        NativeClientProbe.resize(client, 320, 240);
        frames = PlatformFrameObservations.sequence();
        stage = 83;
      }
      case 83 -> {
        int[] width = {0}, height = {0};
        NativeClientProbe.size(client, width, height);
        if (width[0] != 320
            || height[0] != 240
            || PlatformFrameObservations.sequence() - frames < 8) return false;
        check(
            "compact window keeps the same canonical field buffer caret selection and focus",
            editor.form().fieldControl(MODELS_PATH).orElseThrow() == originalNativeInput
                && originalNativeInput.getValue().equals(manualRaw)
                && originalNativeInput.getCursorPosition() == 3
                && originalNativeInput.getHighlighted().equals(manualRaw.substring(3, 5))
                && originalNativeInput.isFocused());
        NativeClientProbe.resize(client, originalWidth[0], originalHeight[0]);
        frames = PlatformFrameObservations.sequence();
        stage++;
      }
      case 84 -> {
        int[] width = {0}, height = {0};
        NativeClientProbe.size(client, width, height);
        if (width[0] != originalWidth[0]
            || height[0] != originalHeight[0]
            || PlatformFrameObservations.sequence() - frames < 8) return false;
        nativeInputRetained =
            editor.form().fieldControl(MODELS_PATH).orElseThrow() == originalNativeInput
                && originalNativeInput.getValue().equals(manualRaw)
                && originalNativeInput.getCursorPosition() == 3
                && originalNativeInput.getHighlighted().equals(manualRaw.substring(3, 5))
                && originalNativeInput.isFocused()
                && sectionFactories == 1;
        check("return retains one section factory and original native input", nativeInputRetained);
        driver.capture(
            "preview-section-input.png",
            () -> {
              replace(screen(), originalNativeInput, "fixture:base");
              stage = 85;
            });
        stage = -1;
      }
      case 85 -> {
        if (editor.busy()) return false;
        replace(
            screen(),
            (EditBox) editor.form().fieldControl(FieldPath.ROOT.field("distance")).orElseThrow(),
            "64");
        stage = 850;
      }
      case 850 -> {
        if (editor.busy() || !editor.canSubmit() || !editor.view().validation().valid())
          return false;
        choose(artworkPicker, "Artwork profiles", "fixture:base");
        stage = 86;
      }
      case 86 -> {
        if (!ready(7) || editor.dirty()) return false;
        check(
            "explicit canonical repair and final sibling choice restore all saved values",
            entries
                    .getLast()
                    .candidate()
                    .equals(new PlatformAuditionChecks.Profile("fixture:base", "fixture:base", 64))
                && sectionFactories == 1);
        metadataInputBefore = editor.form().fieldControl(MODELS_PATH).orElseThrow();
        metadataInputObservations.addProperty(
            "beforeSameAsEarlierInput", metadataInputBefore == originalNativeInput);
        metadataInputObservations.addProperty(
            "beforeMounted", widgets(screen()).contains(metadataInputBefore));
        metadataInputObservations.addProperty(
            "beforeRaw", ((EditBox) metadataInputBefore).getValue());
        metadataInputObservations.addProperty(
            "beforeCursor", ((EditBox) metadataInputBefore).getCursorPosition());
        metadataInputObservations.addProperty(
            "beforeSelection", ((EditBox) metadataInputBefore).getHighlighted());
        metadataInputObservations.addProperty("beforeFocused", metadataInputBefore.isFocused());
        navigate(new ClientDestination.View(new DestinationId(PAGE)), 870);
        frames = PlatformFrameObservations.sequence();
      }
      case 870 -> {
        if (!arrived() || !empty() || PlatformFrameObservations.sequence() - frames < 8)
          return false;
        check(
            "owner-associated view retires the section without preparing or replacing its owner",
            sectionMetadataOwner && entries.size() == 7 && !editor.dirty());
        navigate(previewDestination(), 871);
        frames = PlatformFrameObservations.sequence();
      }
      case 871 -> {
        if (!arrived() || PlatformFrameObservations.sequence() - frames < 8) return false;
        var currentInput = editor.form().fieldControl(MODELS_PATH).orElseThrow();
        metadataInputObservations.addProperty("ownerSame", sectionMetadataOwner);
        metadataInputObservations.addProperty("prepares", entries.size());
        metadataInputObservations.addProperty("empty", empty());
        metadataInputObservations.addProperty("dirty", editor.dirty());
        metadataInputObservations.addProperty("factories", sectionFactories);
        metadataInputObservations.addProperty(
            "currentSameAsEarlierInput", currentInput == originalNativeInput);
        metadataInputObservations.addProperty(
            "currentSameAsBefore", currentInput == metadataInputBefore);
        metadataInputObservations.addProperty(
            "earlierInputMounted", widgets(screen()).contains(originalNativeInput));
        metadataInputObservations.addProperty(
            "beforeInputMounted", widgets(screen()).contains(metadataInputBefore));
        metadataInputObservations.addProperty(
            "currentInputMounted", widgets(screen()).contains(currentInput));
        metadataInputObservations.addProperty("earlierRaw", originalNativeInput.getValue());
        metadataInputObservations.addProperty("currentRaw", ((EditBox) currentInput).getValue());
        metadataInputObservations.addProperty(
            "currentCursor", ((EditBox) currentInput).getCursorPosition());
        metadataInputObservations.addProperty(
            "currentSelection", ((EditBox) currentInput).getHighlighted());
        metadataInputObservations.addProperty("currentFocused", currentInput.isFocused());
        sectionMetadataReturn =
            sectionMetadataOwner
                && entries.size() == 7
                && empty()
                && !editor.dirty()
                && sectionFactories == 1
                && widgets(screen()).contains(currentInput)
                && (currentInput == metadataInputBefore
                    || !widgets(screen()).contains(metadataInputBefore))
                && ((EditBox) currentInput)
                    .getValue()
                    .equals(metadataInputObservations.get("beforeRaw").getAsString())
                && ((EditBox) currentInput).getCursorPosition()
                    == metadataInputObservations.get("beforeCursor").getAsInt()
                && ((EditBox) currentInput)
                    .getHighlighted()
                    .equals(metadataInputObservations.get("beforeSelection").getAsString())
                && currentInput.isFocused();
        check(
            "same-owner view roundtrip restores logical native input without replaying preparation",
            sectionMetadataReturn);
        closeHost();
        stage = 13;
      }
      default -> throw new IllegalStateException("Unexpected native section input stage " + stage);
    }
    return false;
  }

  private boolean choicesReady(ReferencePicker<?, ?> selection) {
    var state = selection.state().snapshot().value();
    return state.source() == PickerState.Source.READY && state.window().choices().size() == 2;
  }

  private void choose(
      ReferencePicker<PlatformAuditionChecks.Profile, List<String>> selection,
      String caption,
      String keyValue) {
    var choices = selection.state().snapshot().value().window().choices();
    int index =
        java.util.stream.IntStream.range(0, choices.size())
            .filter(i -> choices.get(i).key().equals(keyValue))
            .findFirst()
            .orElseThrow();
    var before = DraftRevision.of(editor.view().snapshot().orElseThrow());
    var list =
        widgets(screen()).stream()
            .filter(w -> w.getMessage().getString().equals(caption) && !(w instanceof Button))
            .findFirst()
            .orElseThrow();
    check("native inline list accepts focus: " + caption, focus(screen(), list));
    key("home");
    for (int i = 0; i < index; i++) key("down");
    check(
        "native list activates exact admitted key: " + keyValue,
        selection.state().snapshot().value().active().filter(keyValue::equals).isPresent());
    check(
        "inline list focus/navigation does not stage a value",
        before.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
    key("enter");
    focusPreview();
  }

  private boolean tickSelections() throws Exception {
    switch (stage) {
      case 1 -> {
        if (PlatformFrameObservations.sequence() - frames < 8) return false;
        check(
            "unopened Home has no selection controller or preparation",
            picker == null && entries.isEmpty());
        navigate(previewDestination(), 2);
      }
      case 2 -> {
        if (sectionMode && editor != null && editor.form().controlFailure().isPresent())
          throw new AssertionError(
              "Canonical section admission failed", editor.form().controlFailure().orElseThrow());
        if (!arrived() || picker == null || !choicesReady(picker) || !choicesReady(artworkPicker))
          return false;
        check(
            "two inline choices share one idle complete-draft preview",
            entries.isEmpty() && !editor.dirty());
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/audition_profiles.json");
        bytes = Files.readAllBytes(file);
        attributes = Files.readAttributes(file, BasicFileAttributes.class);
        choose(picker, "Model profiles", "fixture:alternate");
        stage++;
      }
      case 3 -> {
        if (!ready(1)) return false;
        firstSelectionActivated =
            entries
                .getLast()
                .candidate()
                .equals(
                    new PlatformAuditionChecks.Profile("fixture:alternate", "fixture:base", 64));
        check(
            "first accepted inline choice activates complete DRAFT without prior Prepare",
            firstSelectionActivated
                && preview.state().snapshot().value().basis() == GraphicSourceStamp.Kind.DRAFT);
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        artworkPicker.inspect().invoke("fixture:alternate");
        frames = PlatformFrameObservations.sequence();
        stage++;
      }
      case 4 -> {
        if (artworkPicker.state().snapshot().value().inspecting() != PickerState.Phase.READY
            || PlatformFrameObservations.sequence() - frames < 12) return false;
        inspectionDidNotEdit =
            entries.size() == 1
                && artworkPicker.state().snapshot().value().accepted().isEmpty()
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow()));
        check(
            "inspection alone neither stages Artwork nor activates draft preview",
            inspectionDidNotEdit);
        choose(artworkPicker, "Artwork profiles", "fixture:alternate");
        stage++;
      }
      case 5 -> {
        if (!ready(2)) return false;
        combinedDraft =
            entries
                .getLast()
                .candidate()
                .equals(
                    new PlatformAuditionChecks.Profile(
                        "fixture:alternate", "fixture:alternate", 64));
        check("independent Artwork selection prepares both current draft fields", combinedDraft);
        choose(picker, "Model profiles", "fixture:base");
        stage++;
      }
      case 6 -> {
        if (!ready(3)) return false;
        check(
            "changing Models preserves staged Artwork",
            entries
                .getLast()
                .candidate()
                .equals(
                    new PlatformAuditionChecks.Profile("fixture:base", "fixture:alternate", 64)));
        choose(picker, "Model profiles", "fixture:base");
        stage++;
      }
      case 7 -> {
        if (!ready(4)) return false;
        sameValueActivated =
            entries.getLast().candidate().equals(entries.get(entries.size() - 2).candidate());
        check(
            "deliberate same-value acceptance is a new explicit preview gesture",
            sameValueActivated);
        driver.capture(
            "preview-selections-ready.png",
            () -> {
              pixels("preview-selections-ready.png");
              stage = layoutMode ? 70 : 8;
            });
        stage = -1;
      }
      case 8 -> {
        navigate(new ClientDestination.Home(), 9);
        frames = PlatformFrameObservations.sequence();
      }
      case 9 -> {
        if (!arrived() || !empty() || PlatformFrameObservations.sequence() - frames < 8)
          return false;
        navigate(previewDestination(), 10);
        frames = PlatformFrameObservations.sequence();
      }
      case 10 -> {
        if (!arrived()
            || !choicesReady(picker)
            || !choicesReady(artworkPicker)
            || PlatformFrameObservations.sequence() - frames < 20) return false;
        noReturnPrepare = entries.size() == 4 && empty();
        check("return cannot replay an old successful selection", noReturnPrepare);
        press("Prepare preview");
        focusPreview();
        stage++;
      }
      case 11 -> {
        if (!ready(5)) return false;
        choose(artworkPicker, "Artwork profiles", "fixture:base");
        stage++;
      }
      case 12 -> {
        if (!ready(6)) return false;
        restored =
            entries.getLast().candidate().equals(PlatformAuditionChecks.DEFINITION.defaults())
                && !editor.dirty();
        check("explicit actual selection restores the saved values without writing", restored);
        if (layoutMode) {
          modelVisible.replace(false);
          frames = PlatformFrameObservations.sequence();
          stage = 75;
        } else {
          closeHost();
          stage++;
        }
      }
      case 13 -> {
        if (!empty()) return false;
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "inline selection does not persist settings",
            Arrays.equals(bytes, Files.readAllBytes(file))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey()));
        check(
            "six exact complete-draft preparations retire without failure",
            entries.size() == (sectionMode ? 7 : 6) && host.releaseFailure().isEmpty());
        complete = true;
        NativeScreens.open(client, parent);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private boolean inspectionReady() {
    var observed = picker.state().snapshot();
    return observed instanceof UiObservation.Available<PickerState>
        && observed.value().source() == PickerState.Source.READY
        && observed.value().inspecting() == PickerState.Phase.READY;
  }

  private void observeBrowser(String name) {
    var row = new JsonObject();
    for (var entry :
        List.of(
            Map.entry("list", namedControl("Available profiles")),
            Map.entry("preview", namedControl("Subject preview")),
            Map.entry("query", namedControl("Search profiles")))) {
      var box = new JsonObject();
      var widget = entry.getValue();
      box.addProperty("x", widget.getX());
      box.addProperty("y", widget.getY());
      box.addProperty("width", widget.getWidth());
      box.addProperty("height", widget.getHeight());
      row.add(entry.getKey(), box);
    }
    row.addProperty("prepares", entries.size());
    row.addProperty("draws", draws);
    row.addProperty("cameraYaw", drawCamera.yaw());
    layoutObservations.add(name, row);
  }

  private boolean tickBasis() throws Exception {
    if (returnJourney && preview != null) {
      var row = new JsonObject();
      row.addProperty("stage", stage);
      row.addProperty("prepares", entries.size());
      try {
        var current = preview.state().snapshot().value();
        row.addProperty("phase", current.phase().name());
        row.addProperty("pending", current.pending());
        row.addProperty("basis", current.basisLabel());
        row.addProperty("report", current.report().toString());
        row.addProperty("inspectionGesture", picker.inspectionGestures().snapshot().value());
      } catch (PolicyRefusal refused) {
        row.addProperty("readRefusal", refused.report().toString());
      }
      var signature = row.toString();
      if (!signature.equals(lastReturnObservation) && returnObservations.size() < 64) {
        row.addProperty("nanos", System.nanoTime());
        returnObservations.add(row);
        lastReturnObservation = signature;
      }
    }
    switch (stage) {
      case 1 -> {
        if (PlatformFrameObservations.sequence() - frames < 8) return false;
        check("Home has no audition source or provider", picker == null && entries.isEmpty());
        if (callerMode) {
          try {
            editor.openAuxiliary(editor.screen());
            throw new AssertionError("Same-entry auxiliary unexpectedly admitted");
          } catch (IllegalArgumentException expected) {
            callerSelfRefused = NativeScreens.current(client) == editor.screen() && editor.isOpen();
            check("same-entry auxiliary refuses without abandoning the editor", callerSelfRefused);
          }
        }
        navigate(previewDestination(), 2);
      }
      case 2 -> {
        if (!arrived()
            || picker == null
            || picker.state().snapshot().value().source() != PickerState.Source.READY) return false;
        check("opening the browser does not prepare", entries.isEmpty());
        if (returnJourney && !returnPreludeComplete) {
          navigate(new ClientDestination.Home(), 3000);
          return false;
        }
        if (callerMode) {
          try {
            editor.openAuxiliary(parent);
            throw new AssertionError("Noncurrent editor handoff unexpectedly admitted");
          } catch (PolicyRefusal refused) {
            callerHandoffGuards =
                callerSelfRefused
                    && NativeScreens.current(client) == caller
                    && editor.isOpen()
                    && refused.report().issues().stream()
                        .anyMatch(i -> i.code().equals("editor.not_current"));
            check("noncurrent entry refuses without replacing caller screen", callerHandoffGuards);
          }
        }
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/audition_profiles.json");
        bytes = Files.readAllBytes(file);
        attributes = Files.readAttributes(file, BasicFileAttributes.class);
        if (browserJourney) {
          browserQuery = (EditBox) namedControl("Search profiles");
          check("actual shared search takes focus", focus(screen(), browserQuery));
          gesture = System.nanoTime();
          for (char value : "inherited".toCharArray())
            check("native search character accepted", NativeClientProbe.character(screen(), value));
          frames = PlatformFrameObservations.sequence();
          stage = 200;
        } else {
          if (returnJourney) holdNextReference.set(true);
          var inspection = picker.inspect().invoke("fixture:alternate");
          focusPreview();
          if (returnJourney) {
            check(
                "actual reference inspection is admitted as pending",
                inspection instanceof UiActionResult.Pending);
            waitingInspectionHandle = ((UiActionResult.Pending) inspection).operation();
            frames = PlatformFrameObservations.sequence();
            stage = 3100;
          } else stage++;
        }
      }
      case 3100 -> {
        if (PlatformFrameObservations.sequence() - frames < 4) return false;
        var state = preview.state().snapshot().value();
        var reference = picker.state().snapshot().value();
        var reading = screen().getNarrationMessage().getString();
        waitingInspectionObservation.addProperty("phase", state.phase().name());
        waitingInspectionObservation.addProperty("host", state.host().name());
        waitingInspectionObservation.addProperty("basis", state.basisLabel());
        waitingInspectionObservation.addProperty("report", state.report().toString());
        waitingInspectionObservation.addProperty("rootReading", reading);
        waitingInspectionObservation.addProperty("providerInputs", entries.size());
        waitingInspectionObservation.addProperty("referencePhase", reference.inspecting().name());
        waitingInspectionObservation.addProperty(
            "operationState", waitingInspectionHandle.snapshot().state().name());
        check(
            "held original reference lookup remains pending without preview preparation",
            heldReference.get() != null
                && !waitingInspectionHandle.snapshot().terminal()
                && reference.source() == PickerState.Source.READY
                && reference.inspecting() == PickerState.Phase.RUNNING
                && entries.isEmpty()
                && preview.attempt().isEmpty());
        check(
            "pending inspection remains typed and does not announce routine waiting",
            state.phase() == PreviewController.Phase.WAITING_INSPECTION
                && state.report().valid()
                && !reading.contains("Waiting for profile inspection")
                && !reading.contains("Preview preparation refused")
                && !reading.contains("Inspect a resolved profile before preparing it"));
        var actionHelp = waitingInspectionObservation.get("cameraActionHelp");
        check(
            "mounted camera help retains five action names and one shared reason",
            actionHelp != null
                && actionHelp
                    .getAsString()
                    .equals(
                        "Rotate left, Rotate right, Zoom in, Zoom out, Reset view: Prepare a preview first."));
        var availability = preview.prepare().availability();
        var attempted = preview.prepare().invoke(null);
        check(
            "pending Prepare refuses with a truthful wait result and no provider entry",
            !availability.available()
                && availability.report().issues().stream()
                    .anyMatch(i -> i.code().equals("preview.reference_pending"))
                && attempted instanceof UiActionResult.Refused
                && preview.state().snapshot().value().phase()
                    == PreviewController.Phase.WAITING_INSPECTION
                && entries.isEmpty());
        check(
            "waiting inspection preserves complete draft and source identity",
            revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow()))
                && Arrays.equals(bytes, Files.readAllBytes(file))
                && attributes
                    .lastModifiedTime()
                    .equals(
                        Files.readAttributes(file, BasicFileAttributes.class).lastModifiedTime())
                && Objects.equals(
                    attributes.fileKey(),
                    Files.readAttributes(file, BasicFileAttributes.class).fileKey()));
        driver.capture(
            "preview-waiting-inspection.png",
            () -> {
              var work = heldReference.getAndSet(null);
              if (work == null)
                throw new IllegalStateException("Missing admitted reference worker");
              NativeClientProbe.ioPool().execute(work);
              stage = 3;
            });
      }
      case 3000 -> {
        if (!arrived() || !empty()) return false;
        navigate(new ClientDestination.Document(PlatformAuditionChecks.DEFINITION.id()), 3001);
      }
      case 3001 -> {
        if (!arrived() || editor.busy()) return false;
        var path = FieldPath.ROOT.field("distance");
        if (editor.form().fieldControl(path).isEmpty()) return false;
        check("ordinary-return edit uses the actual native field", editor.form().focusField(path));
        replace(screen(), (EditBox) editor.form().fieldControl(path).orElseThrow(), "65");
        stage = 3002;
      }
      case 3002 -> {
        if (editor.busy() || !editor.dirty()) return false;
        var path = FieldPath.ROOT.field("distance");
        replace(screen(), (EditBox) editor.form().fieldControl(path).orElseThrow(), "64");
        stage = 3003;
      }
      case 3003 -> {
        if (editor.busy() || editor.dirty()) return false;
        check(
            "hidden controller does not prepare after ordinary draft roundtrip", entries.isEmpty());
        navigate(new ClientDestination.Home(), 3004);
      }
      case 3004 -> {
        if (!arrived() || !empty()) return false;
        navigate(previewDestination(), 3005);
        frames = PlatformFrameObservations.sequence();
      }
      case 3005 -> {
        if (!arrived() || PlatformFrameObservations.sequence() - frames < 12) return false;
        check("ordinary return alone does not audition", entries.isEmpty());
        returnPreludeComplete = true;
        stage = 2;
      }
      case 200 -> {
        var current = picker.state().snapshot().value();
        if (!current.query().text().equals("inherited")
            || current.searching() != PickerState.Phase.READY
            || current.window().choices().size() != 1) return false;
        check(
            "automatic shared search filters without Enter or preparation",
            entries.isEmpty()
                && current.window().choices().getFirst().key().equals("fixture:alternate")
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        browserQueryNative = true;
        choose(picker, "Available profiles", "fixture:alternate");
        check(
            "task Enter pins without staging",
            revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        browserChoiceNative = true;
        stage = 3;
      }
      case 3 -> {
        if (!ready(1)) return false;
        check(
            "resolved inspection automatically auditions Models with a guarded title",
            preview.state().snapshot().value().basis() == GraphicSourceStamp.Kind.AUDITION
                && preview
                    .state()
                    .snapshot()
                    .value()
                    .basisLabel()
                    .equals("Trying Private inherited for Models")
                && !editor.dirty());
        if (browserJourney) {
          camera = drawCamera;
          press("Rotate right");
          focusPreview();
          frames = PlatformFrameObservations.sequence();
          stage = 201;
        } else {
          check(
              "role switch is explicit and does not stage",
              preview.follow(picker, ARTWORK_ROLE, text("Artwork"))
                  instanceof UiActionResult.Applied);
          stage++;
        }
      }
      case 201 -> {
        if (PlatformFrameObservations.sequence() - frames < 6
            || drawCamera.yaw() != camera.yaw() + 15) return false;
        camera = drawCamera;
        originalList = namedControl("Available profiles");
        originalViewport = namedControl("Subject preview");
        NativeClientProbe.size(client, originalWidth, originalHeight);
        wideListHeight = originalList.getHeight();
        widePreviewHeight = originalViewport.getHeight();
        wideLayout =
            originalList.getRight() <= originalViewport.getX()
                && wideListHeight > 40
                && widePreviewHeight > 120;
        check("standard task fits measured adjacent list and preview", wideLayout);
        check("native camera gesture never prepares", entries.size() == 1);
        browserQuery.setCursorPosition(4);
        browserQuery.setHighlightPos(1);
        check("query focus can be retained through reflow", focus(screen(), browserQuery));
        browserCaret = browserQuery.getCursorPosition();
        browserSelected = browserQuery.getHighlighted();
        observeBrowser("wide");
        driver.capture(
            "profile-browser-wide.png",
            () -> {
              NativeClientProbe.resize(client, 320, 240);
              frames = PlatformFrameObservations.sequence();
              stage = 202;
            });
        stage = -1;
      }
      case 202 -> {
        int[] w = {0}, h = {0};
        NativeClientProbe.size(client, w, h);
        if (w[0] != 320 || h[0] != 240 || PlatformFrameObservations.sequence() - frames < 8)
          return false;
        var list = namedControl("Available profiles");
        var viewport = namedControl("Subject preview");
        compactLayout =
            Math.abs(list.getX() - viewport.getX()) <= 16 && viewport.getY() > list.getBottom();
        check("compact standard task stacks its original list before preview", compactLayout);
        check(
            "query text caret selection and native focus survive compact reflow",
            namedControl("Search profiles") == browserQuery
                && browserQuery.getValue().equals("inherited")
                && browserQuery.getCursorPosition() == browserCaret
                && browserQuery.getHighlighted().equals(browserSelected)
                && browserQuery.isFocused());
        check(
            "compact reflow keeps source owner native instances and draft",
            list == originalList
                && viewport == originalViewport
                && entries.size() == 1
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        focusPreview();
        frames = PlatformFrameObservations.sequence();
        stage = 203;
      }
      case 203 -> {
        if (PlatformFrameObservations.sequence() - frames < 6 || !camera.equals(drawCamera))
          return false;
        observeBrowser("compact");
        driver.capture(
            "profile-browser-compact.png",
            () -> {
              NativeClientProbe.resize(client, originalWidth[0], originalHeight[0]);
              frames = PlatformFrameObservations.sequence();
              stage = 204;
            });
        stage = -1;
      }
      case 204 -> {
        int[] w = {0}, h = {0};
        NativeClientProbe.size(client, w, h);
        if (w[0] != originalWidth[0]
            || h[0] != originalHeight[0]
            || PlatformFrameObservations.sequence() - frames < 8) return false;
        focusPreview();
        frames = PlatformFrameObservations.sequence();
        stage = 205;
      }
      case 205 -> {
        if (PlatformFrameObservations.sequence() - frames < 6 || !camera.equals(drawCamera))
          return false;
        var list = namedControl("Available profiles");
        var viewport = namedControl("Subject preview");
        returnedLayout =
            list == originalList
                && viewport == originalViewport
                && list.getRight() <= viewport.getX()
                && list.getHeight() == wideListHeight
                && viewport.getHeight() == widePreviewHeight;
        check(
            "standard task restores adjacent offers and edited camera without preparing",
            returnedLayout
                && entries.size() == 1
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        observeBrowser("returned");
        driver.capture(
            "profile-browser-returned.png",
            () -> {
              press("Audition Artwork");
              focusPreview();
              browserRoleNative = true;
              stage = 4;
            });
        stage = -1;
      }
      case 4 -> {
        if (!ready(2)) return false;
        check(
            "role switch retains complete staged base",
            preview
                    .state()
                    .snapshot()
                    .value()
                    .basisLabel()
                    .equals("Trying Private inherited for Artwork")
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        if (browserJourney)
          check("native role replacement keeps edited camera", camera.equals(drawCamera));
        sourceRead.set(false);
        observingRevocation = true;
        revocationFrame = PlatformFrameObservations.sequence();
        stage++;
      }
      case 5 -> {
        if (!empty()) return false;
        if (!immediateRevocationRecorded) {
          sampleRevocation("first-empty");
          immediateRevocationRecorded = true;
        }
        long paints =
            java.util.stream.StreamSupport.stream(revocationSamples.spliterator(), false)
                .filter(x -> x.getAsJsonObject().get("kind").getAsString().equals("rendered"))
                .count();
        if (PlatformFrameObservations.sequence() - revocationFrame < 4
            || revocationUpdates == 0
            || paints < 4) return false;
        check(
            "passive READ observer stays outside product behavior",
            revocationObserverFailure == null);
        check(
            "first and later completed Overview renders withdraw private cached source text",
            java.util.stream.StreamSupport.stream(revocationSamples.spliterator(), false)
                .filter(x -> x.getAsJsonObject().get("kind").getAsString().equals("rendered"))
                .noneMatch(x -> x.getAsJsonObject().get("privateSummary").getAsBoolean()));
        var publicState = preview.state().snapshot();
        privateWithdrawn = publicState instanceof UiObservation.Unavailable<?>;
        if (publicState instanceof UiObservation.Available<?>) {
          var refusal = publicState.value();
          revocationState.addProperty("phase", refusal.phase().name());
          revocationState.addProperty("pending", refusal.pending());
          revocationState.addProperty("cancelable", refusal.cancelable());
          revocationState.addProperty("basis", refusal.basis().name());
          revocationState.addProperty("label", refusal.basisLabel());
          var reasons = new JsonArray();
          for (var issue : refusal.report().issues()) {
            var reason = new JsonObject();
            reason.addProperty("code", issue.code());
            reason.addProperty("text", issue.fallback());
            reasons.add(reason);
          }
          revocationState.add("reasons", reasons);
          privateWithdrawn =
              refusal.phase() == PreviewController.Phase.REFUSED
                  && !refusal.pending()
                  && !refusal.cancelable()
                  && refusal.basis()
                      == design.inherent.reform.presentation.graphics.GraphicSourceStamp.Kind
                          .AUDITION
                  && !refusal.basisLabel().contains("Private inherited")
                  && refusal.report().issues().stream()
                      .anyMatch(
                          issue ->
                              issue.code().equals("owner.permission")
                                  || issue.code().equals("preview.reference_unavailable"))
                  && refusal.report().issues().stream()
                      .noneMatch(issue -> issue.fallback().contains("Private inherited"));
        }
        check(
            "typed public refusal is distinct from private source observation availability",
            privateWithdrawn);
        check(
            "READ revocation withdraws cached audition title, native output and source facts",
            privateWithdrawn
                && picker.state().snapshot().value().source() == PickerState.Source.UNAVAILABLE
                && picker.state().snapshot().value().inspection().isEmpty()
                && picker.state().snapshot().value().window().choices().isEmpty()
                && entries.size() == 2);
        observingRevocation = false;
        if (browserJourney) {
          int before = entries.size();
          var rejected = preview.prepare().invoke(null);
          check(
              "READ-denied explicit preparation refuses before provider or allocation",
              rejected instanceof UiActionResult.Refused && entries.size() == before && empty());
        }
        sourceRead.set(true);
        picker.refresh().invoke(null);
        stage++;
      }
      case 6 -> {
        if (picker.state().snapshot().value().source() != PickerState.Source.READY) return false;
        picker.inspect().invoke("fixture:alternate");
        frames = PlatformFrameObservations.sequence();
        stage++;
      }
      case 7 -> {
        if (!inspectionReady() || PlatformFrameObservations.sequence() - frames < 12) return false;
        explicitRecovery = entries.size() == 2 && empty();
        check("read recovery cannot auto prepare or substitute a draft", explicitRecovery);
        press("Prepare preview");
        focusPreview();
        stage++;
      }
      case 8 -> {
        if (!ready(3)) return false;
        bindSource();
        stage++;
      }
      case 9 -> {
        if (!empty()) return false;
        check(
            "same text revision with a new source generation withdraws the old preview",
            entries.size() == 3);
        picker.refresh().invoke(null);
        stage++;
      }
      case 10 -> {
        if (picker.state().snapshot().value().source() != PickerState.Source.READY) return false;
        picker.inspect().invoke("fixture:alternate");
        frames = PlatformFrameObservations.sequence();
        stage++;
      }
      case 11 -> {
        if (!inspectionReady() || PlatformFrameObservations.sequence() - frames < 12) return false;
        check(
            "new source admission still requires explicit preparation",
            entries.size() == 3 && empty());
        press("Prepare preview");
        focusPreview();
        stage++;
      }
      case 12 -> {
        if (!ready(4)) return false;
        driver.capture(
            "preview-basis-ready.png",
            () -> {
              pixels("preview-basis-ready.png");
              stage = 13;
            });
        stage = -1;
      }
      case 13 -> {
        navigate(new ClientDestination.Home(), 14);
        frames = PlatformFrameObservations.sequence();
      }
      case 14 -> {
        if (!arrived() || !empty() || PlatformFrameObservations.sequence() - frames < 8)
          return false;
        navigate(previewDestination(), 15);
        frames = PlatformFrameObservations.sequence();
      }
      case 15 -> {
        if (!arrived() || !inspectionReady() || PlatformFrameObservations.sequence() - frames < 20)
          return false;
        noReturnPrepare = entries.size() == 4 && empty();
        check(
            "asynchronous pinned inspection restoration is not an audition gesture",
            noReturnPrepare);
        press("Prepare preview");
        focusPreview();
        stage++;
      }
      case 16 -> {
        if (!ready(5)) return false;
        if (browserJourney) {
          browserCameraRetained = camera.equals(drawCamera);
          check("camera survives role source replacement and hidden return", browserCameraRetained);
        }
        check(
            "complete original settings and revision survive all auditions",
            !editor.dirty()
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        if (!browserJourney && !callerMode) {
          delayDeliveryNext.set(true);
          press("Prepare preview");
          focusPreview();
          held = preview.attempt().orElseThrow();
          stage = 180;
          return false;
        }
        closeHost();
        if (callerMode) NativeScreens.open(client, editor.screen());
        stage++;
      }
      case 17 -> {
        if (!empty()) return false;
        if (callerMode) {
          callerReturned =
              editor.isOpen()
                  && NativeScreens.current(client) == editor.screen()
                  && editor.form().fieldControl(FieldPath.ROOT.field("distance")).isPresent()
                  && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow()));
          check(
              "caller returns to original native editor and same draft after graphics retirement",
              callerReturned);
        }
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "audition never writes settings",
            Arrays.equals(bytes, Files.readAllBytes(file))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey()));
        check(
            "exact bounded audition entries and no cleanup failure",
            entries.size() == (!browserJourney && !callerMode ? 6 : 5)
                && host.releaseFailure().isEmpty());
        complete = true;
        NativeScreens.open(client, parent);
        return true;
      }
      case 180 -> {
        if (latePrepared == null || lateDelivery == null) return false;
        if (host.nativeOwnership().bytes() != 0 || host.retainedOutput().bytes() != 0) return false;
        check(
            "real provider produced a bounded result before withheld delivery",
            entries.size() == 6
                && latePrepared instanceof GraphicScenePreparation.Ready
                && !lateDelivery.isDone()
                && !held.completion().toCompletableFuture().isDone()
                && host.retainedInput().bytes() > 0);
        lateReadObservation.addProperty("producedBeforeWithdrawal", true);
        lateReadObservation.addProperty("inputBytesHeld", host.retainedInput().bytes());
        lateDraws = draws;
        lateReadObservation.addProperty("drawsBefore", lateDraws);
        sourceRead.set(false);
        frames = PlatformFrameObservations.sequence();
        stage = 181;
      }
      case 181 -> {
        if (PlatformFrameObservations.sequence() - frames < 6
            || held.operation().isEmpty()
            || !held.operation().orElseThrow().snapshot().cancellationRequested()) return false;
        check(
            "source READ loss cancels interest without refunding pending provider delivery",
            !lateDelivery.isDone()
                && !held.completion().toCompletableFuture().isDone()
                && host.retainedInput().bytes() > 0
                && host.nativeOwnership().bytes() == 0
                && host.retainedOutput().bytes() == 0
                && draws == lateDraws
                && picker.state().snapshot().value().source() == PickerState.Source.UNAVAILABLE);
        lateReadObservation.addProperty("cancelledBeforeDelivery", true);
        lateReadObservation.addProperty("chargedBeforeDelivery", host.retainedInput().bytes());
        lateReadObservation.addProperty("nativeBeforeDelivery", host.nativeOwnership().bytes());
        lateReadObservation.addProperty("outputBeforeDelivery", host.retainedOutput().bytes());
        check(
            "withheld provider stage really returns its produced late result",
            lateDelivery.complete(latePrepared));
        lateReadObservation.addProperty("returnedLateResult", true);
        frames = PlatformFrameObservations.sequence();
        stage = 182;
      }
      case 182 -> {
        if (!held.completion().toCompletableFuture().isDone()
            || !empty()
            || PlatformFrameObservations.sequence() - frames < 4) return false;
        var result = held.completion().toCompletableFuture().join();
        check(
            "late READ-denied result drains without a new native draw or owner edit",
            List.of(
                        ClientGraphicHost.State.CANCELLED,
                        ClientGraphicHost.State.REFUSED,
                        ClientGraphicHost.State.STALE)
                    .contains(result.state())
                && draws == lateDraws
                && preview.attempt().orElseThrow() == held
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        lateReadObservation.addProperty("resultState", result.state().name());
        lateReadObservation.addProperty("drawsAfter", draws);
        lateReadObservation.addProperty("inputAfterDrain", host.retainedInput().bytes());
        lateReadObservation.addProperty("nativeAfterDrain", host.nativeOwnership().bytes());
        lateReadObservation.addProperty("outputAfterDrain", host.retainedOutput().bytes());
        lateReadObservation.addProperty("sameAttempt", true);
        lateReadObservation.addProperty("sameDraft", true);
        latePrepared = null;
        lateDelivery = null;
        sourceRead.set(true);
        frames = PlatformFrameObservations.sequence();
        stage = 183;
      }
      case 183 -> {
        if (PlatformFrameObservations.sequence() - frames < 8) return false;
        check(
            "READ restoration does not revive or automatically replace the denied result",
            entries.size() == 6
                && empty()
                && draws == lateDraws
                && preview.attempt().orElseThrow() == held);
        lateReadObservation.addProperty("restoreDidNotPrepare", true);
        lateReadVerified = true;
        closeHost();
        stage = 17;
      }
      default -> {}
    }
    return false;
  }

  private void pixels(String filename) {
    try {
      var image =
          javax.imageio.ImageIO.read(
              client.gameDirectory.toPath().resolve("platform-" + filename).toFile());
      double sx = (double) image.getWidth() / screen().width;
      double sy = (double) image.getHeight() / screen().height;
      var counts = new long[4];
      for (int y = Math.max(0, (int) Math.ceil((viewportY + 4) * sy));
          y < Math.min(image.getHeight(), (int) Math.floor((viewportY + viewportHeight - 4) * sy));
          y++)
        for (int x = Math.max(0, (int) Math.ceil((viewportX + 4) * sx));
            x < Math.min(image.getWidth(), (int) Math.floor((viewportX + viewportWidth - 4) * sx));
            x++) {
          int pixel = image.getRGB(x, y),
              r = (pixel >>> 16) & 255,
              g = (pixel >>> 8) & 255,
              b = pixel & 255;
          if (r > 240 && g < 16 && b < 16) counts[0]++;
          if (r < 16 && g > 240 && b < 16) counts[1]++;
          if (r < 16 && g < 16 && b > 240) counts[2]++;
          if (r > 240 && g > 240 && b < 16) counts[3]++;
        }
      check(
          "actual viewport image contains all four fixture colors: " + filename,
          java.util.Arrays.stream(counts).allMatch(count -> count >= 16));
      visiblePixels += java.util.Arrays.stream(counts).sum();
    } catch (java.io.IOException failed) {
      throw new AssertionError("Cannot inspect actual preview image", failed);
    }
  }

  private ReferencePicker<PlatformAuditionChecks.Profile, List<String>> inlinePicker(
      UiScope scope,
      ClientEditor<PlatformAuditionChecks.Profile> admitted,
      PickerRole<PlatformAuditionChecks.Profile> role) {
    if (sectionParts == null)
      return ReferencePicker.open(
          scope,
          admitted.actions(),
          PlatformAuditionChecks.SOURCE,
          () -> source,
          List.of(role),
          Map.of(),
          ReferencePicker.Policy.STANDARD,
          System::nanoTime);
    var field = sectionParts.field(role.field(), PlatformAuditionChecks.MODELS.type());
    return ReferencePicker.open(
        scope,
        field.binding(),
        PlatformAuditionChecks.DEFINITION,
        PlatformAuditionChecks.SOURCE,
        () -> source,
        List.of(role),
        Map.of(role.id(), field.frontend()),
        ReferencePicker.Policy.STANDARD,
        System::nanoTime);
  }

  private ClientFormOptions<PlatformAuditionChecks.Profile> sectionOptions() {
    var presentation =
        FormPresentation.EMPTY.withLayout(
            new FormLayout(
                List.of(),
                List.of(
                    new FormLayout.Group(
                        "profiles",
                        "fixture.profiles",
                        "Profile selection",
                        "",
                        List.of(MODELS_PATH, ARTWORK_PATH)))));
    return new ClientFormOptions<PlatformAuditionChecks.Profile>(presentation, Map.of())
        .withSection(
            new FormTarget.Section("group:profiles"),
            (scope, parts) -> {
              sectionFactories++;
              sectionParts = parts;
              return component(scope, parts.editor().orElseThrow());
            });
  }

  private ClientDestination previewDestination() {
    return sectionMode
        ? new ClientDestination.Document(PlatformAuditionChecks.DEFINITION.id())
        : new ClientDestination.View(new DestinationId(PAGE));
  }

  private ViewSpec contentForSelection(
      UiScope scope,
      ReferencePicker<PlatformAuditionChecks.Profile, List<String>> selection,
      PickerRole<PlatformAuditionChecks.Profile> role,
      String caption) {
    return ReferencePickerView.build(
        scope,
        selection,
        new ReferencePickerView.Presentation<>(
            label(caption),
            label("Choose a value for this draft."),
            label(caption),
            label("Search profiles"),
            List.of(new ReferencePickerView.RoleAction<>(role, label("Use selection"))),
            4,
            2),
        Optional.of(role));
  }

  private boolean gridSpans() {
    for (String mode : List.of("wide", "returned")) {
      if (!layoutObservations.has(mode)) return false;
      var data = layoutObservations.getAsJsonObject(mode);
      var models = data.getAsJsonObject("list");
      var artwork = data.getAsJsonObject("artwork");
      var viewport = data.getAsJsonObject("preview");
      if (artwork.get("width").getAsInt() <= models.get("width").getAsInt()
          || artwork.get("x").getAsInt() != models.get("x").getAsInt()
          || artwork.get("y").getAsInt()
              <= viewport.get("y").getAsInt() + viewport.get("height").getAsInt()) return false;
    }
    return true;
  }

  public JsonObject report() {
    if (keyboardMode) {
      var result = new JsonObject();
      result.addProperty("status", complete ? "PASS" : "INCOMPLETE");
      result.addProperty("passed", complete);
      result.addProperty("stage", stage);
      result.addProperty("prepares", entries.size());
      result.addProperty("sourceUnchanged", keyboardSourceUnchanged);
      result.addProperty(
          "scopesRetired",
          editor != null && !editor.isOpen() && workflow != null && !workflow.isOpen());
      result.addProperty("inputBytes", host == null ? 0 : host.retainedInput().bytes());
      result.addProperty("nativeBytes", host == null ? 0 : host.nativeOwnership().bytes());
      result.addProperty("sceneBytes", host == null ? 0 : host.retainedOutput().bytes());
      result.add("samples", keyboardSamples.deepCopy());
      result.add("checks", checks.deepCopy());
      result.addProperty(
          "scope",
          "Native Tab only in original composed preview, regular/compact IDLE/READY/PREPARING/CANCELLED, focused target clip and narration, unchanged draft/camera/preparation count during traversal, original native Prepare/Cancel and real close. English/GUI2; no physical speech, OS/IME, READ withdrawal, failed/unavailable states or actual consumer claim.");
      return result;
    }
    if (cancellationMode) {
      var result = new JsonObject();
      result.addProperty("feedbackVersion", 3);
      result.addProperty("status", complete ? "PASS" : "INCOMPLETE");
      result.addProperty("passed", complete);
      result.addProperty("stage", stage);
      result.addProperty("prepares", entries.size());
      result.addProperty("sourceUnchanged", cancellationSourceUnchanged);
      result.addProperty(
          "scopesRetired",
          editor != null && !editor.isOpen() && workflow != null && !workflow.isOpen());
      result.addProperty("inputBytes", host == null ? 0 : host.retainedInput().bytes());
      result.addProperty("nativeBytes", host == null ? 0 : host.nativeOwnership().bytes());
      result.addProperty("sceneBytes", host == null ? 0 : host.retainedOutput().bytes());
      result.add("cancellation", cancellationObservations.deepCopy());
      result.add("feedback", feedbackObservations.deepCopy());
      result.add("checks", checks.deepCopy());
      return result;
    }
    if (clipMode) {
      var result = new JsonObject();
      result.addProperty("status", complete ? "PASS" : "INCOMPLETE");
      result.addProperty("passed", complete);
      result.addProperty("prepares", entries.size());
      result.addProperty("callerOwned", callerMode);
      result.addProperty("noWorkflow", workflow == null);
      result.addProperty("borrowedEditorRetained", clipBorrowedEditorRetained);
      result.addProperty("nativeComposites", clipComposites);
      result.addProperty("nativeClipMismatches", clipCompositeMismatches);
      if (clipComposite != null) result.add("lastNativeComposite", clipComposite.deepCopy());
      result.addProperty("clipQuiet", clipQuiet);
      result.addProperty("resourcesRetained", clipResourcesRetained);
      result.addProperty("recovered", clipRecovered);
      result.addProperty("released", clipReleased);
      result.addProperty("inputBytes", host == null ? 0 : host.retainedInput().bytes());
      result.addProperty("nativeBytes", host == null ? 0 : host.nativeOwnership().bytes());
      result.addProperty("sceneBytes", host == null ? 0 : host.retainedOutput().bytes());
      result.add("samples", clipSamples.deepCopy());
      result.add("checks", checks.deepCopy());
      result.addProperty(
          "scope",
          "Actual selected framework or caller/editor/captured provider/prepared graphic; passive native composite scissor, native resize/painted empty clip, no new prepared draw attempts, charged scene/resources, edited-camera recovery and real close/ledger drain. No physical GPU completion, entered-worker/READ revocation or all native raster paths claim.");
      return result;
    }
    if (editorCloseMode) {
      var out = new JsonObject();
      out.addProperty("passed", complete);
      out.addProperty("status", complete ? "PASS" : "INCOMPLETE");
      out.add("cases", closeCases.deepCopy());
      out.addProperty("currentPhaseBeforeClose", closePhase);
      out.addProperty("currentEditorClosed", editorClosedFirst);
      out.addProperty("currentStage", stage);
      out.add("checks", checks.deepCopy());
      out.addProperty(
          "scope",
          "Two actual mounted section previews: IDLE and drawn READY, editor-first then idempotent workflow closure, unchanged files and eventual zero ledgers. Completed output only, not entered-worker cancellation, GPU presentation, or whole-consumer acceptance.");
      return out;
    }
    var result = new JsonObject();
    result.addProperty("lateReadVerified", lateReadVerified);
    result.addProperty("reviewPreviewVerified", reviewPreviewVerified);
    result.addProperty("readOnlyPreviewVerified", readOnlyPreviewVerified);
    result.addProperty("readOnlySourceUnchanged", readOnlySourceUnchanged);
    result.addProperty("readOnlyEditorOpens", readOnlyEditorOpens);
    result.add("readOnlyProviderFacts", readOnlyProviderFacts.deepCopy());
    result.add("lateRead", lateReadObservation.deepCopy());
    result.addProperty("status", complete ? "PASS" : "FAIL");
    result.addProperty("passed", complete);
    result.add("checks", checks.deepCopy());
    result.addProperty("stage", stage);
    result.addProperty("prepares", entries.size());
    var candidates = new JsonArray();
    for (var entry : entries) {
      var value = new JsonObject();
      value.addProperty("models", entry.candidate().models());
      value.addProperty("artwork", entry.candidate().artwork());
      value.addProperty("distance", entry.candidate().distance());
      value.addProperty("basis", entry.stamp().kind().name());
      candidates.add(value);
    }
    result.add("candidates", candidates);
    result.addProperty("subjects", combinations.size());
    if (sectionMode && editor != null && editor.isOpen()) {
      editor
          .form()
          .controlFailure()
          .ifPresent(
              cause -> {
                var text = new java.io.StringWriter();
                cause.printStackTrace(new java.io.PrintWriter(text));
                result.addProperty(
                    "sectionCause",
                    text.toString().substring(0, Math.min(8192, text.toString().length())));
              });
    }
    result.addProperty("sectionMode", sectionMode);
    if (sectionMode) {
      result.addProperty("nativeField", "models");
      result.addProperty("invalidSibling", "distance");
      result.addProperty("manualRaw", manualRaw);
    }
    result.addProperty("sectionFactories", sectionFactories);
    result.add("ordinaryReturn", returnObservations.deepCopy());
    result.add("ordinaryReturnInternalPolicy", returnPolicy.deepCopy());
    result.addProperty("canonicalOwner", canonicalOwner);
    result.addProperty("invalidSiblingRetained", invalidSiblingRetained);
    result.addProperty("nativeInputRetained", nativeInputRetained);
    result.addProperty("sectionMetadataReturn", sectionMetadataReturn);
    result.add("metadataInputObservations", metadataInputObservations.deepCopy());
    result.addProperty("gridMode", gridMode);
    result.addProperty("gridSpans", !gridMode || gridSpans());
    result.addProperty("callerOwned", callerMode);
    result.addProperty("callerHandoffGuards", callerHandoffGuards);
    result.addProperty("callerReturned", callerReturned);
    result.addProperty("noWorkflow", callerMode && workflow == null);
    result.addProperty("browserJourney", browserJourney);
    result.addProperty("browserQueryNative", browserQueryNative);
    result.addProperty("browserChoiceNative", browserChoiceNative);
    result.addProperty("browserRoleNative", browserRoleNative);
    result.addProperty("browserCameraRetained", browserCameraRetained);
    result.addProperty("wideLayout", wideLayout);
    result.addProperty("compactLayout", compactLayout);
    result.addProperty("returnedLayout", returnedLayout);
    result.addProperty("retiredSelection", retiredSelection);
    result.add("layoutObservations", layoutObservations.deepCopy());
    result.addProperty("firstSelectionActivated", firstSelectionActivated);
    result.addProperty("inspectionDidNotEdit", inspectionDidNotEdit);
    result.addProperty("combinedDraft", combinedDraft);
    result.addProperty("sameValueActivated", sameValueActivated);
    result.addProperty("restored", restored);
    result.addProperty("privateWithdrawn", privateWithdrawn);
    result.add("revocationSamples", revocationSamples.deepCopy());
    result.add("revocationState", revocationState.deepCopy());
    result.addProperty("revocationObserverFailure", revocationObserverFailure);
    result.addProperty("explicitRecovery", explicitRecovery);
    result.addProperty("noReturnPrepare", noReturnPrepare);
    result.addProperty("draws", draws);
    result.add("replacement", replacementObservations.deepCopy());
    result.add("waitingInspection", waitingInspectionObservation.deepCopy());
    result.addProperty("viewportX", viewportX);
    result.addProperty("viewportY", viewportY);
    result.addProperty("visiblePixels", visiblePixels);
    result.addProperty("viewportWidth", viewportWidth);
    result.addProperty("viewportHeight", viewportHeight);
    result.addProperty("rasterScale", client.getWindow().getGuiScale());
    if (host != null) {
      result.addProperty("nativePeakBytes", host.nativeOwnership().peakBytes());
      result.addProperty("nativeAllowance", host.limits().nativeBytes());
    }
    result.addProperty("inputBytes", host == null ? 0 : host.retainedInput().bytes());
    result.addProperty("nativeBytes", host == null ? 0 : host.nativeOwnership().bytes());
    result.addProperty("sceneBytes", host == null ? 0 : host.retainedOutput().bytes());
    return result;
  }

  public String diagnostic() {
    return "stage="
        + stage
        + " prepares="
        + entries.size()
        + " draws="
        + draws
        + " phase="
        + (preview == null ? "none" : observationDiagnostic());
  }

  public int tickBudget() {
    return keyboardMode ? 2000 : PlatformFormProbe.Scene.super.tickBudget();
  }

  private String observationDiagnostic() {
    if ((callerMode ? caller == null || !caller.owner.isOpen() : !workflow.isOpen())
        || !editor.isOpen()) return "closed";
    try {
      var observed = preview.state().snapshot();
      return observed instanceof UiObservation.Available<?>
          ? observed.value().toString()
          : observed.toString();
    } catch (RuntimeException ended) {
      return "observation unavailable: " + ended;
    }
  }

  private final class IdleFeedbackScreen extends NativeFormScreen {
    private AbstractWidget widget;

    IdleFeedbackScreen() {
      super(text("Standalone preview feedback"));
    }

    protected void init() {
      if (widget == null)
        widget =
            idleFeedbackView.widget(text("Standalone preview"), PreviewPresentation.standard());
      widget.setX(20);
      widget.setY(40);
      widget.setWidth(240);
      widget.setHeight(120);
      feedbackViewport = widget;
      addRenderableWidget(widget);
    }
  }

  private final class CallerScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Actual native thread required");
            },
            OwnerContext.Limits.STANDARD);
    ClientUiMount mount;

    CallerScreen() {
      super(text("Caller-owned profile browser"));
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
      if (mount == null) {
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component((scope, ignored) -> component(scope, editor), "browser")
                .bounds(bounds)
                .theme(ClientTheme.standard())
                .build();
      } else mount.reflow(bounds, ClientTheme.standard());
      mount.visible(true);
      addRenderableWidget(mount);
      mount.statusAnnouncements(this);
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public Component getNarrationMessage() {
      return mount == null || !mount.isOpen()
          ? getTitle()
          : getTitle().copy().append("\n").append(mount.readingContent().narrationMessage());
    }

    public void render(FormCanvas canvas, int x, int y, float delta) {
      super.render(canvas, x, y, delta);
      if (observingRevocation) {
        try {
          sampleRevocation("rendered");
        } catch (RuntimeException | AssertionError failure) {
          revocationObserverFailure = failure.toString();
        }
      }
    }

    public void removed() {
      if (owner.isOpen() && mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null) mount.close();
      owner.close();
    }
  }

  public void close() {
    var referenceWork = heldReference.getAndSet(null);
    if (referenceWork != null) NativeClientProbe.ioPool().execute(referenceWork);
    // Restore a live parent before GLFW can synchronously resize a just-retired workflow.
    if (viewportJourney) NativeScreens.open(client, parent);
    observing = null;
    if (returnObserving == this) returnObserving = null;
    if (idleFeedbackView != null) idleFeedbackView.close();
    if (drain != null) drain.complete(null);
    lateClosing = true;
    if (lateDelivery != null && latePrepared != null) lateDelivery.complete(latePrepared);
    if (caller != null) caller.closeHost();
    if (callerMode && editor != null) editor.close();
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (sourceContext != null) sourceContext.close();
    if (readOnlyOwner != null) readOnlyOwner.close();
    if (viewportJourney) {
      client.options.guiScale().set(startingScale);
      NativeClientProbe.resize(client, startingWidth[0], startingHeight[0]);
      NativeClientProbe.reflow(client);
    }
  }
}
