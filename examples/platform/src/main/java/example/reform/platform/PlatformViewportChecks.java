package example.reform.platform;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.reference.ReferenceStamp;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Original loaded-only preview, native root events, and passive draw observation. No document. */
public final class PlatformViewportChecks implements PlatformFormProbe.Scene {
  private static final DocumentId ID = DocumentId.parse("fixture:viewport_navigation");
  private static final GraphicLimits LIMITS =
      new GraphicLimits(65536, 1_048_576, 1_048_576, 16, 4_194_304);
  private static PlatformViewportChecks observing;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(),
      samples = new JsonArray(),
      inputs = new JsonArray(),
      pixels = new JsonArray();
  private final UUID source = UUID.randomUUID();
  private UUID generation = UUID.randomUUID();
  private OwnerContext owner;
  private ClientGraphicHost host;
  private ClientGraphicHost.View<Void, Integer> view;
  private AbstractWidget widget;
  private Pane screen;
  private GraphicCamera drawn, original;
  private int stage, preparations, draws, baseline, inactiveWindowTicks;
  private boolean finished, modifierExercised;
  private CompletableFuture<PixelSample> pendingPixels;

  private record PixelSample(String label, int coloredPixels, int regionPixels) {}

  /** Opaque, unlit 3D calibration data for the existing renderer, not another renderer. */
  private static GraphicScene calibrationCube() {
    var material = DocumentId.parse("fixture:viewport_cube");
    var texture = DocumentId.parse("fixture:viewport_white");
    float[][] positions = {
      {-1, -1, -1}, {1, -1, -1}, {1, 1, -1}, {-1, 1, -1},
      {-1, -1, 1}, {1, -1, 1}, {1, 1, 1}, {-1, 1, 1}
    };
    int[][] faces = {
      {0, 3, 2, 1}, {4, 5, 6, 7}, {0, 4, 7, 3}, {1, 2, 6, 5}, {0, 1, 5, 4}, {3, 7, 6, 2}
    };
    float[][] normals = {{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}};
    int[] colors = {0xfff04040, 0xff40f040, 0xff4040f0, 0xfff0f040, 0xfff040f0, 0xff40f0f0};
    var vertices = new ArrayList<GraphicMesh.Vertex>();
    var triangles = new ArrayList<GraphicMesh.Triangle>();
    var light = new GraphicLighting(GraphicLighting.Shading.UNLIT, Optional.empty(), 0, false);
    for (int face = 0; face < faces.length; face++) {
      int first = vertices.size();
      for (int corner = 0; corner < 4; corner++) {
        var p = positions[faces[face][corner]];
        var n = normals[face];
        vertices.add(
            new GraphicMesh.Vertex(
                p[0],
                p[1],
                p[2],
                corner == 1 || corner == 2 ? 1 : 0,
                corner >= 2 ? 1 : 0,
                colors[face],
                n[0],
                n[1],
                n[2]));
      }
      triangles.add(new GraphicMesh.Triangle(first, first + 1, first + 2, material, light));
      triangles.add(new GraphicMesh.Triangle(first, first + 2, first + 3, material, light));
    }
    return new GraphicScene(
        new GraphicMesh(LIMITS, vertices, triangles),
        Map.of(
            material,
            new GraphicMaterial(
                texture,
                GraphicMaterial.Alpha.OPAQUE,
                .1f,
                GraphicMaterial.Cull.NONE,
                GraphicMaterial.Filter.NEAREST,
                GraphicMaterial.Wrap.CLAMP)),
        Map.of(texture, new GraphicPixels(LIMITS, texture, 1, 1, new int[] {0xffffffff})));
  }

  private void capture(String label, Runnable after) {
    String name = "viewport-" + label + ".png";
    driver.captureAfterPaint(
        name,
        () -> view.camera().equals(drawn),
        () -> {
          double scale = client.getWindow().getGuiScale();
          int left = (int) Math.ceil(widget.getX() * scale) + 2;
          int top = (int) Math.ceil(widget.getY() * scale) + 2;
          int right = (int) Math.floor((widget.getX() + widget.getWidth()) * scale) - 2;
          int bottom = (int) Math.floor((widget.getY() + widget.getHeight()) * scale) - 2;
          Path file = client.gameDirectory.toPath().resolve("platform-" + name);
          pendingPixels =
              CompletableFuture.supplyAsync(
                  () -> {
                    try {
                      if (Files.isSymbolicLink(file) || Files.size(file) > 8 * 1024 * 1024)
                        throw new IllegalStateException(
                            "Calibration capture exceeds its file allowance");
                      var image = ImageIO.read(file.toFile());
                      if (image == null
                          || (long) image.getWidth() * image.getHeight() > 16_777_216
                          || left < 0
                          || top < 0
                          || right > image.getWidth()
                          || bottom > image.getHeight()
                          || left >= right
                          || top >= bottom)
                        throw new IllegalStateException(
                            "Calibration capture does not contain the exact viewport");
                      int colored = 0;
                      for (int y = top; y < bottom; y++)
                        for (int x = left; x < right; x++) {
                          int pixel = image.getRGB(x, y);
                          int r = pixel >>> 16 & 255, g = pixel >>> 8 & 255, b = pixel & 255;
                          int maximum = Math.max(r, Math.max(g, b)),
                              minimum = Math.min(r, Math.min(g, b));
                          if (maximum > 100 && maximum - minimum > 60) colored++;
                        }
                      return new PixelSample(label, colored, (right - left) * (bottom - top));
                    } catch (Exception failed) {
                      throw new java.util.concurrent.CompletionException(failed);
                    }
                  },
                  NativeClientProbe.ioPool());
          after.run();
        });
  }

  private PlatformViewportChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    observing = this;
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "VIEWPORT", PlatformViewportChecks::new);
  }

  public static void draw(Object value, Object outcome, GraphicCamera camera) {
    var active = observing;
    if (active != null
        && value instanceof PreparedGraphic graphic
        && graphic.stamp().provider().equals(ID)
        && outcome == ClientMeshGraphic.DrawOutcome.RENDERED) {
      active.draws++;
      active.drawn = camera;
    }
  }

  private void check(String label, boolean valid) {
    if (!valid) throw new AssertionError(label + ": " + diagnostic());
    checks.add(label);
  }

  private void near(String label, double actual, double expected) {
    check(label, Math.abs(actual - expected) < 1e-10);
  }

  private void sample(String label) {
    var row = new JsonObject();
    row.addProperty("label", label);
    row.add("camera", new Gson().toJsonTree(view.camera()));
    row.addProperty("draws", draws);
    row.addProperty("preparations", preparations);
    samples.add(row);
  }

  private ClientLoadedGraphicProvider<Integer> provider() {
    return new ClientLoadedGraphicProvider<>() {
      public DocumentId id() {
        return ID;
      }

      public ValueType<Integer> subjectType() {
        return ValueTypes.integer(0, 1);
      }

      public GraphicLimits limits() {
        return LIMITS;
      }

      public ReferenceStamp resourceStamp() {
        return new ReferenceStamp(source, ID, generation, "viewport-fixture");
      }

      public CompletionStage<GraphicScenePreparation> prepare(
          LoadedGraphicRequest<Integer> request, ClientGraphicWork work) {
        preparations++;
        check(
            "request has loaded provenance without a synthetic draft",
            request.stamp().kind() == GraphicSourceStamp.Kind.LOADED);
        return work.onWorker(
            () ->
                new GraphicScenePreparation.Ready(
                    new GraphicSceneData(
                        request.stamp(), calibrationCube(), GraphicCamera.STANDARD, List.of())));
      }
    };
  }

  private final class Pane extends NativeFormScreen {
    Pane() {
      super(Component.literal("Preview navigation"));
    }

    @Override
    protected void init() {
      widget.setX(24);
      widget.setY(36);
      widget.setWidth(Math.min(240, Math.max(64, width - 48)));
      widget.setHeight(Math.min(180, Math.max(64, height - 72)));
      addRenderableWidget(widget);
    }

    @Override
    public void render(FormCanvas canvas, int x, int y, float delta) {
      canvas.fill(0, 0, width, height, 0xff18202b);
      canvas.drawString(client.font, "Preview navigation · view only", 24, 12, 0xffffffff, false);
      // The native Screen superclass paints its menu background. This caller owns its backdrop;
      // render the original admitted widget through the public canvas, without repainting it.
      canvas.widget(widget, x, y, delta);
    }
  }

  private double x() {
    return widget.getX() + widget.getWidth() / 2.0;
  }

  private double y() {
    return widget.getY() + widget.getHeight() / 2.0;
  }

  private void begin(int button) {
    var observation = new JsonObject();
    observation.addProperty("stage", stage);
    observation.addProperty("button", button);
    observation.addProperty("windowActive", client.isWindowActive());
    observation.addProperty("sameScreen", NativeScreens.current(client) == screen);
    observation.addProperty("sameChild", screen.children().contains(widget));
    observation.addProperty("widgetActive", widget.active);
    observation.addProperty("widgetVisible", widget.visible);
    observation.addProperty("viewState", view.snapshot().state().name());
    observation.addProperty("viewVisible", view.snapshot().visible());
    observation.addProperty(
        "currentPrepared", view.preparation().orElse(null) instanceof GraphicPreparation.Ready);
    observation.add(
        "bounds",
        new Gson()
            .toJsonTree(
                new int[] {widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()}));
    observation.add("point", new Gson().toJsonTree(new double[] {x(), y()}));
    inputs.add(observation);
    boolean admitted = NativeClientProbe.pointerDown(screen, x(), y(), button);
    observation.addProperty("admitted", admitted);
    check("native root admits button " + button, admitted);
    check(
        "native root focuses original viewport",
        screen.getFocused() == widget && widget.isFocused());
  }

  private void drag(int button, double dx, double dy) {
    check(
        "native root forwards captured drag outside hit bounds",
        NativeClientProbe.drag(screen, x() + dx, y() + dy, button, dx, dy));
  }

  private void release(int button) {
    check(
        "native root releases original capture",
        NativeClientProbe.pointerUp(screen, -200, -200, button));
    check("native parent no longer dragging", !screen.isDragging());
  }

  private void key(String name) {
    check(
        "focused native key " + name, NativeClientProbe.key(screen, "key.keyboard." + name, true));
    NativeClientProbe.key(screen, "key.keyboard." + name, false);
  }

  private boolean ready() {
    var state = view.snapshot().state();
    if (state == ClientGraphicHost.State.FAILED || state == ClientGraphicHost.State.REFUSED)
      throw new AssertionError(view.snapshot().report().toString());
    return state == ClientGraphicHost.State.READY
        && draws > baseline
        && view.camera().equals(drawn);
  }

  public boolean tick() throws Exception {
    if (pendingPixels != null) {
      if (!pendingPixels.isDone()) return false;
      var observation = pendingPixels.join();
      pendingPixels = null;
      var measured = new JsonObject();
      measured.addProperty("label", observation.label());
      measured.addProperty("coloredPixels", observation.coloredPixels());
      measured.addProperty("regionPixels", observation.regionPixels());
      pixels.add(measured);
      check(
          "native capture contains visible calibration geometry: " + observation.label(),
          observation.coloredPixels() >= 128);
    }
    // Overlay readiness is not window focus. Wait for actual foreground admission, never spoof it.
    // This uses the original driver budget; a withdrawn window cannot admit test input.
    if (stage > 0 && (stage < 10 || stage == 20 || stage == 21) && !client.isWindowActive()) {
      inactiveWindowTicks++;
      return false;
    }
    switch (stage) {
      case 0 -> {
        Files.writeString(
            client.gameDirectory.toPath().resolve(".reform-viewport-pid"),
            Long.toString(ProcessHandle.current().pid()));
        owner =
            new OwnerContext(
                client::execute,
                NativeClientProbe.ioPool(),
                () -> {
                  if (!client.isSameThread())
                    throw new IllegalStateException("Native client thread required");
                },
                OwnerContext.Limits.STANDARD);
        host = ClientViewContext.borrow(owner).openGraphics(LIMITS, 1, List.of());
        view = host.openLoaded(provider());
        widget =
            view.widget(Component.literal("Navigation subject"), PreviewPresentation.standard());
        screen = new Pane();
        NativeScreens.open(client, screen);
        view.request(0);
        stage++;
      }
      case 1 -> {
        if (!ready()) return false;
        sample("initial");
        capture("initial", () -> stage++);
      }
      case 2 -> {
        if (NativeClientProbe.shiftDown()) return false;
        check(
            "viewport does not install redundant navigation tooltip",
            NativeClientProbe.tooltipAbsent(widget));
        check(
            "shared navigation help is a readable list",
            ClientGraphicHost.navigationHelp()
                .getString()
                .lines()
                .allMatch(line -> line.startsWith("• ")));
        original = view.camera();
        begin(InputConstants.MOUSE_BUTTON_LEFT);
        drag(InputConstants.MOUSE_BUTTON_LEFT, widget.getWidth() + 30, 12);
        near(
            "left drag orbits using actual viewport height",
            view.camera().yaw(),
            original.yaw() + (widget.getWidth() + 30) * 360.0 / widget.getHeight());
        release(InputConstants.MOUSE_BUTTON_LEFT);
        original = view.camera();
        begin(InputConstants.MOUSE_BUTTON_RIGHT);
        drag(InputConstants.MOUSE_BUTTON_RIGHT, widget.getWidth(), widget.getHeight());
        near("right drag pans horizontally", view.camera().panX(), original.panX() + 2);
        near("right drag pans vertically", view.camera().panY(), original.panY() - 2);
        release(InputConstants.MOUSE_BUTTON_RIGHT);
        original = view.camera();
        begin(InputConstants.MOUSE_BUTTON_MIDDLE);
        drag(InputConstants.MOUSE_BUTTON_MIDDLE, 0, -10);
        near("middle drag zooms", view.camera().zoom(), original.zoom() * Math.sqrt(1.2));
        release(InputConstants.MOUSE_BUTTON_MIDDLE);
        original = view.camera();
        check("plain wheel stays unhandled for the parent", !screen.mouseScrolled(x(), y(), 0, .5));
        check("plain wheel leaves the camera unchanged", view.camera().equals(original));
        Files.writeString(client.gameDirectory.toPath().resolve(".reform-viewport-shift"), "hold");
        stage = 20;
      }
      case 20 -> {
        if (!NativeClientProbe.shiftDown()) return false;
        original = view.camera();
        begin(InputConstants.MOUSE_BUTTON_LEFT);
        drag(InputConstants.MOUSE_BUTTON_LEFT, widget.getWidth() / 2.0, widget.getHeight() / 2.0);
        near("actual Shift-left drag pans horizontally", view.camera().panX(), original.panX() + 1);
        near("actual Shift-left drag pans vertically", view.camera().panY(), original.panY() - 1);
        near("actual Shift-left drag preserves orbit yaw", view.camera().yaw(), original.yaw());
        release(InputConstants.MOUSE_BUTTON_LEFT);
        original = view.camera();
        check("actual Shift is held for viewport wheel", NativeClientProbe.shiftDown());
        check(
            "fractional wheel is consumed once by the viewport",
            screen.mouseScrolled(
                x() + widget.getWidth() / 4.0, y() - widget.getHeight() / 4.0, 0, .5));
        double ratio = Math.sqrt(1.2);
        near(
            "wheel preserves horizontal cursor anchor",
            view.camera().panX(),
            .5 + (original.panX() - .5) * ratio);
        near(
            "wheel preserves vertical cursor anchor",
            view.camera().panY(),
            .5 + (original.panY() - .5) * ratio);
        modifierExercised = true;
        Files.writeString(
            client.gameDirectory.toPath().resolve(".reform-viewport-shift"), "release");
        stage = 21;
      }
      case 21 -> {
        if (NativeClientProbe.shiftDown()) return false;
        original = view.camera();
        check(
            "released Shift restores parent wheel admission",
            !screen.mouseScrolled(x(), y(), 0, .5));
        check("released Shift wheel preserves camera", view.camera().equals(original));
        key("f");
        near("frame clears pan", view.camera().panX(), 0);
        near("frame restores fit zoom", view.camera().zoom(), GraphicCamera.STANDARD.zoom());
        check("frame preserves orbit", view.camera().yaw() == original.yaw());
        key("r");
        check("reset restores provider camera", view.camera().equals(GraphicCamera.STANDARD));
        key("right");
        near(
            "keyboard pan uses native viewport width",
            view.camera().panX(),
            14.0 / widget.getWidth());
        original = view.camera();
        check(
            "native Shift-arrow is consumed",
            NativeClientProbe.key(screen, "key.keyboard.up", NativeClientProbe.shiftModifier()));
        near("Shift-arrow rotates vertically", view.camera().pitch(), original.pitch() - 15);
        key("keypad.add");
        key("keypad.subtract");
        near(
            "native named keypad zoom reverses",
            view.camera().zoom(),
            GraphicCamera.STANDARD.zoom());
        original = view.camera();
        NativeClientProbe.key(screen, "key.keyboard.r", NativeClientProbe.controlModifier());
        check("modified shortcut does not reset camera", view.camera().equals(original));
        check("navigation does not prepare again", preparations == 1);
        sample("navigated");
        capture("navigated", () -> stage = 3);
      }
      case 3 -> {
        original = view.camera();
        begin(InputConstants.MOUSE_BUTTON_RIGHT);
        drag(InputConstants.MOUSE_BUTTON_RIGHT, 12, 9);
        key("escape");
        check(
            "Escape discards only local proposal",
            view.camera().equals(original) && NativeScreens.current(client) == screen);
        begin(InputConstants.MOUSE_BUTTON_LEFT);
        drag(InputConstants.MOUSE_BUTTON_LEFT, 10, 10);
        view.resetCamera();
        NativeClientProbe.pointerUp(screen, x(), y(), InputConstants.MOUSE_BUTTON_LEFT);
        check("late release cannot undo newer Reset", view.camera().equals(GraphicCamera.STANDARD));
        original = view.camera();
        begin(InputConstants.MOUSE_BUTTON_LEFT);
        drag(InputConstants.MOUSE_BUTTON_LEFT, 12, 9);
        screen.setFocused(null);
        check("focus departure clears the original native left-drag flag", !screen.isDragging());
        stage++;
      }
      case 4 -> {
        if (!view.camera().equals(original)) return false;
        check("lost native focus discards proposal", !widget.isFocused());
        begin(InputConstants.MOUSE_BUTTON_RIGHT);
        drag(InputConstants.MOUSE_BUTTON_RIGHT, 12, 9);
        original = view.camera();
        NativeClientProbe.resizeScreen(screen, 200, 180);
        check("same widget retains focus across native resize", screen.getFocused() == widget);
        stage++;
      }
      case 5 -> {
        drag(InputConstants.MOUSE_BUTTON_RIGHT, 30, 20);
        check("first move rebases changed raster without jump", view.camera().equals(original));
        drag(InputConstants.MOUSE_BUTTON_RIGHT, 40, 30);
        near(
            "next move uses resized raster",
            view.camera().panX(),
            original.panX() + 20.0 / widget.getWidth());
        release(InputConstants.MOUSE_BUTTON_RIGHT);
        sample("reflow");
        capture("reflow", () -> stage++);
      }
      case 6 -> {
        begin(InputConstants.MOUSE_BUTTON_LEFT);
        original = view.camera();
        drag(InputConstants.MOUSE_BUTTON_LEFT, 20, 10);
        generation = UUID.randomUUID();
        view.refreshCurrentness();
        check("resource withdrawal clears native dragging", !screen.isDragging());
        check(
            "resource generation withdrawal marks original result stale",
            view.snapshot().state() == ClientGraphicHost.State.STALE);
        check(
            "resource withdrawal discards original camera proposal",
            view.camera().equals(original));
        baseline = draws;
        view.request(1);
        check(
            "new source discards old proposal before replacement", view.camera().equals(original));
        stage++;
      }
      case 7 -> {
        if (!ready()) return false;
        original = view.camera();
        NativeClientProbe.drag(screen, x() + 12, y(), InputConstants.MOUSE_BUTTON_LEFT, 12, 0);
        check("stale callback cannot change replacement resource", view.camera().equals(original));
        begin(InputConstants.MOUSE_BUTTON_RIGHT);
        drag(InputConstants.MOUSE_BUTTON_RIGHT, 20, 10);
        view.visible(false);
        check("hide discards proposal", view.camera().equals(original));
        view.visible(true);
        stage++;
      }
      case 8 -> {
        check("show never prepares implicitly", preparations == 2);
        check("hidden retired subject cannot accept wheel", !screen.mouseScrolled(x(), y(), 0, 1));
        baseline = draws;
        view.request(0);
        stage++;
      }
      case 9 -> {
        if (!ready()) return false;
        begin(InputConstants.MOUSE_BUTTON_RIGHT);
        original = view.camera();
        drag(InputConstants.MOUSE_BUTTON_RIGHT, 20, 10);
        host.close();
        owner.close();
        check("close discards final local proposal", view.camera().equals(original));
        NativeScreens.open(client, parent);
        stage++;
      }
      case 10 -> {
        if (host.nativeOwnership().bytes() != 0
            || host.retainedInput().bytes() != 0
            || host.retainedOutput().bytes() != 0) return false;
        check(
            "all native and retained resource counts drain",
            host.nativeOwnership().resources() == 0
                && host.retainedInput().resources() == 0
                && host.retainedOutput().resources() == 0);
        check("exactly three explicit preparations", preparations == 3);
        finished = true;
        return true;
      }
      default -> throw new AssertionError(stage);
    }
    return false;
  }

  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("passed", finished);
    result.addProperty("status", finished ? "PASS" : "INCOMPLETE");
    result.addProperty("stage", stage);
    result.addProperty("preparations", preparations);
    result.addProperty("draws", draws);
    result.addProperty("documentOwners", 0);
    result.addProperty("inactiveWindowTicks", inactiveWindowTicks);
    if (host != null) {
      result.addProperty("finalNativeBytes", host.nativeOwnership().bytes());
      result.addProperty("finalNativeResources", host.nativeOwnership().resources());
      result.addProperty("finalInputBytes", host.retainedInput().bytes());
      result.addProperty("finalInputResources", host.retainedInput().resources());
      result.addProperty("finalOutputBytes", host.retainedOutput().bytes());
      result.addProperty("finalOutputResources", host.retainedOutput().resources());
    }
    result.addProperty("physicalModifierPan", modifierExercised ? "observed" : "not exercised");
    result.addProperty("inputSource", "native Screen callbacks with OS-held Shift readback");
    result.add("checks", checks.deepCopy());
    result.add("samples", samples.deepCopy());
    result.add("inputObservations", inputs.deepCopy());
    result.add("pixelSamples", pixels.deepCopy());
    return result;
  }

  public String diagnostic() {
    return "viewport stage=" + stage + ", preparations=" + preparations + ", draws=" + draws;
  }

  public void close() {
    observing = null;
    if (host != null) host.close();
    if (owner != null) owner.close();
    if (screen != null && NativeScreens.current(client) == screen)
      NativeScreens.open(client, parent);
  }
}
