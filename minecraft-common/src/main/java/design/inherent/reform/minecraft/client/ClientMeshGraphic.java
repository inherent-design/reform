package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.graphics.GraphicCamera;
import design.inherent.reform.presentation.graphics.GraphicLedger;
import design.inherent.reform.presentation.graphics.GraphicScene;
import design.inherent.reform.presentation.graphics.RenderLifetime;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;

/**
 * Private native mesh resources, ready for a shared viewport; never registered as live game assets.
 */
public final class ClientMeshGraphic implements ClientGraphicLease {
  public enum DrawOutcome {
    RENDERED,
    EMPTY,
    WAITING
  }

  private final NativeMeshGraphic nativeGraphic;
  private final BooleanSupplier current;
  private GraphicFramePort frames;
  private design.inherent.reform.validation.ValidationReport problem;
  private Throwable failure;

  public java.util.Optional<design.inherent.reform.validation.ValidationReport> problem() {
    return java.util.Optional.ofNullable(problem);
  }

  public java.util.Optional<Throwable> failure() {
    return java.util.Optional.ofNullable(failure);
  }

  /** Explicit native-thread stage after worker-safe domain preparation and input capture. */
  public static ClientMeshGraphic prepare(
      GraphicScene scene, GraphicLedger ledger, int maximumNativeUses, BooleanSupplier current) {
    return prepare(scene, ledger, maximumNativeUses, current, ignored -> {});
  }

  static ClientMeshGraphic prepare(
      GraphicScene scene,
      GraphicLedger ledger,
      int maximumNativeUses,
      BooleanSupplier current,
      java.util.function.Consumer<RenderLifetime> observation) {
    ClientSettingsRuntime.requireClientThread();
    Objects.requireNonNull(scene).requireBudget(Objects.requireNonNull(ledger).limits());
    design.inherent.reform.presentation.graphics.GraphicProjection.requireSupported(scene);
    Objects.requireNonNull(current);
    if (!current.getAsBoolean())
      throw new PolicyRefusal("preview.stale", "The graphic input is no longer current");
    var nativeGraphic = new NativeMeshGraphic(scene, ledger, maximumNativeUses, observation);
    try {
      if (!current.getAsBoolean())
        throw new PolicyRefusal(
            "preview.stale", "The graphic input changed during native preparation");
      return new ClientMeshGraphic(nativeGraphic, current);
    } catch (RuntimeException | Error failed) {
      try {
        nativeGraphic.close();
      } catch (RuntimeException | Error cleanup) {
        failed.addSuppressed(cleanup);
      }
      throw failed;
    }
  }

  static ClientMeshGraphic prepare(
      design.inherent.reform.presentation.graphics.GraphicMotionData motion,
      GraphicLedger ledger,
      GraphicLedger outputLedger,
      int maximumNativeUses,
      BooleanSupplier current,
      java.util.function.Consumer<RenderLifetime> observation) {
    ClientSettingsRuntime.requireClientThread();
    motion.requireBudget(ledger.limits());
    design.inherent.reform.presentation.graphics.GraphicProjection.requireSupported(
        motion.scene(motion.initialMesh()));
    if (!current.getAsBoolean())
      throw new PolicyRefusal("preview.stale", "The graphic input is no longer current");
    var nativeGraphic = new NativeMeshGraphic(motion, ledger, maximumNativeUses, observation);
    try {
      if (!current.getAsBoolean())
        throw new PolicyRefusal("preview.stale", "The graphic input changed during preparation");
      var graphic = new ClientMeshGraphic(nativeGraphic, current);
      var queue =
          new design.inherent.reform.presentation.graphics.GraphicFrameQueue(
              motion,
              outputLedger,
              current,
              ClientSettingsRuntime::requireClientThread,
              new design.inherent.reform.presentation.graphics.GraphicFrameQueue.Sink() {
                public boolean idle() {
                  return nativeGraphic.frameIdle();
                }

                public void install(
                    design.inherent.reform.presentation.graphics.GraphicFrame frame) {
                  nativeGraphic.installFrame(frame);
                }
              });
      graphic.frames = new GraphicFramePort(motion, queue);
      nativeGraphic
          .releaseCompletion()
          .thenAccept(
              state -> {
                if (state.released()) queue.released();
              });
      return graphic;
    } catch (RuntimeException | Error failed) {
      try {
        nativeGraphic.close();
      } catch (RuntimeException | Error cleanup) {
        failed.addSuppressed(cleanup);
      }
      throw failed;
    }
  }

  public java.util.Optional<GraphicFramePort> frames() {
    ClientSettingsRuntime.requireClientThread();
    if (frames == null || !current.getAsBoolean() || nativeGraphic.state().closing())
      return java.util.Optional.empty();
    return java.util.Optional.of(frames);
  }

  void pumpFrames() {
    if (frames != null) frames.pump();
  }

  private java.util.Set<PreviewWidget> presentationWidgets;

  private ClientMeshGraphic(NativeMeshGraphic nativeGraphic, BooleanSupplier current) {
    this.nativeGraphic = nativeGraphic;
    this.current = current;
  }

  /** Actual native release observation, independent of a still-open editor executor. */
  public java.util.concurrent.CompletionStage<RenderLifetime.State> releaseCompletion() {
    return nativeGraphic.releaseCompletion();
  }

  public RenderLifetime.State state() {
    return nativeGraphic.state();
  }

  public DrawOutcome draw(
      FormCanvas canvas, int x, int y, int width, int height, GraphicCamera camera) {
    ClientSettingsRuntime.requireClientThread();
    if (!current.getAsBoolean()) {
      close();
      throw new PolicyRefusal(
          "preview.stale", "The graphic source changed; prepare the preview again");
    }
    var outcome =
        nativeGraphic.draw(
            (NativeCanvas) canvas, x, y, width, height, Objects.requireNonNull(camera));
    if (outcome == DrawOutcome.RENDERED && frames != null) frames.queue.submitted();
    if (outcome != DrawOutcome.WAITING) {
      problem = null;
      failure = null;
    }
    return outcome;
  }

  /**
   * A decorative native viewport. Named orbit/zoom/pose actions remain separate shared controls.
   */
  public PreviewWidget widget(
      Component description, Supplier<GraphicCamera> camera, PreviewPresentation presentation) {
    ClientSettingsRuntime.requireClientThread();
    Objects.requireNonNull(camera);
    var widget =
        new PreviewWidget(description, presentation, System::nanoTime) {
          private DrawOutcome lastOutcome;

          @Override
          protected Component graphicNarration() {
            var value = getMessage().copy();
            if (problem != null && !problem.issues().isEmpty())
              value.append("\n").append(problem.issues().getFirst().fallback());
            var loading =
                loadingNarration(
                    problem == null
                        && !nativeGraphic.state().closing()
                        && lastOutcome == DrawOutcome.WAITING);
            return loading.getString().isBlank() ? value : value.append("\n").append(loading);
          }

          @Override
          protected void drawGraphic(FormCanvas canvas) {
            DrawOutcome outcome = null;
            try {
              outcome =
                  ClientMeshGraphic.this.draw(
                      canvas, getX(), getY(), getWidth(), getHeight(), camera.get());
            } catch (RuntimeException failed) {
              failure = failed;
              problem =
                  failed instanceof PolicyRefusal refused
                      ? refused.report()
                      : new design.inherent.reform.validation.ValidationReport(
                          java.util.List.of(
                              design.inherent.reform.validation.Issue.error(
                                  "preview.prepare_failed",
                                  design.inherent.reform.definition.FieldPath.ROOT,
                                  "The native preview failed; prepare it again")),
                          true);
            }
            lastOutcome = outcome;
            boolean waiting = problem == null && outcome == DrawOutcome.WAITING;
            loadingFeedback(canvas, !nativeGraphic.state().closing(), waiting);
            Component feedback = null;
            if (problem != null)
              feedback = Component.literal(problem.issues().getFirst().fallback());
            else if (outcome == DrawOutcome.EMPTY)
              feedback =
                  Component.translatableWithFallback("reform.preview.empty", "No visible geometry");
            if (feedback != null) {
              canvas.enableScissor(getX(), getY(), getX() + getWidth(), getY() + getHeight());
              try {
                canvas.drawWordWrap(
                    net.minecraft.client.Minecraft.getInstance().font,
                    feedback,
                    getX() + 4,
                    getY() + 4,
                    Math.max(1, getWidth() - 8),
                    problem == null ? 0xffbbbbbb : 0xffff5555);
              } finally {
                canvas.disableScissor();
              }
            }
          }
        };
    if (presentationWidgets == null)
      presentationWidgets = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    presentationWidgets.add(widget);
    return widget;
  }

  @Override
  public void close() {
    ClientSettingsRuntime.requireClientThread();
    if (presentationWidgets != null) presentationWidgets.forEach(PreviewWidget::suspendLoading);
    if (frames != null) frames.revoke();
    nativeGraphic.close();
  }
}
