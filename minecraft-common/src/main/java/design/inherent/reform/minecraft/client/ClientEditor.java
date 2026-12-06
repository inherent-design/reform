package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.edit.DraftRevision;
import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import design.inherent.reform.operation.DocumentActions;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.owner.EditorActor;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.graphics.DraftPreviewInput;
import java.util.Objects;
import net.minecraft.client.gui.screens.Screen;

/** One actual client editor/session and its retained generated view; never owns its document. */
public final class ClientEditor<T> implements AutoCloseable {
  private final SettingsScreen<T> screen;
  private final DocumentActions<T> actions;
  private Screen host;
  private Runnable abandoned;
  private boolean closed;
  private final java.util.Set<ClientPreviewCapture<T>> previewCaptures =
      java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

  private ClientEditor(SettingsScreen<T> screen) {
    ClientSettingsRuntime.requireClientThread();
    this.screen = Objects.requireNonNull(screen);
    actions = screen.editingActions();
    screen.borrow(this::abandon);
    screen.content().bindRetainedEditor(this);
  }

  public static <T> ClientEditor<T> retain(SettingsScreen<T> screen) {
    ClientSettingsRuntime.requireClientThread();
    var retained = Objects.requireNonNull(screen).content().retainedEditor();
    if (retained != null) {
      if (!retained.isOpen()) throw new PolicyRefusal("editor.closed", "This editor is closed");
      return retained;
    }
    return new ClientEditor<>(screen);
  }

  public DocumentId document() {
    return actions.schema().id();
  }

  public boolean isOpen() {
    return !closed && actions.isOpen();
  }

  public DocumentActions<T> actions() {
    ClientSettingsRuntime.requireClientThread();
    if (!isOpen())
      throw new PolicyRefusal("editor.closed", "This client editing session is closed");
    return actions;
  }

  /**
   * Actual cached source view; unavailable/closed is not replaced with another editor or default.
   */
  public EditorActor.View<T> view() {
    return actions.view();
  }

  /** The actual native entry/return screen, including a workflow's shared root. */
  public Screen screen() {
    ClientSettingsRuntime.requireClientThread();
    if (!isOpen())
      throw new PolicyRefusal("editor.closed", "This client editing session is closed");
    return host == null ? screen : host;
  }

  /**
   * Opens an auxiliary native screen from this editor's actual current entry, preserving its draft,
   * native input, and original editing lifetime. Ordinary unannounced screen removal still abandons
   * editing. This handoff opens no source or editor and grants no write authority.
   *
   * <p>The caller owns the auxiliary screen and its cleanup. Return to {@link #screen()} when done,
   * or close this retained editor explicitly when its lifetime ends. The auxiliary screen does not
   * become another settings frontend or replace this editor's native entry identity.
   */
  public void openAuxiliary(Screen auxiliary) {
    ClientSettingsRuntime.requireClientThread();
    Objects.requireNonNull(auxiliary);
    var entry = screen();
    if (auxiliary == entry)
      throw new IllegalArgumentException("An auxiliary screen must differ from the editor entry");
    var client = net.minecraft.client.Minecraft.getInstance();
    if (NativeScreens.current(client) != entry)
      throw new PolicyRefusal(
          "editor.not_current", "Open the editor before entering its auxiliary screen");
    if (!(entry instanceof FormHostScreen form))
      throw new PolicyRefusal(
          "editor.host", "This editor's host does not support an auxiliary screen");
    form.externalHandoff(
        () -> {
          NativeScreens.open(client, auxiliary);
          return null;
        });
  }

  /** The same retained fields and draft, without treating their presentation as another screen. */
  public SettingsForm<T> form() {
    return presentation();
  }

  /** Canonical parts from this retained editor's actual admitted field and native input. */
  public <V> ClientFieldParts<V> field(
      design.inherent.reform.presentation.ui.UiScope scope,
      design.inherent.reform.definition.FieldRef<T, V> field) {
    return presentation().fieldParts(scope, Objects.requireNonNull(field));
  }

  SettingsView<T> presentation() {
    ClientSettingsRuntime.requireClientThread();
    if (!isOpen())
      throw new PolicyRefusal("editor.closed", "This client editing session is closed");
    return screen.content();
  }

  void bindHost(Screen root) {
    ClientSettingsRuntime.requireClientThread();
    if (!isOpen() || host != null)
      throw new IllegalStateException(
          "Bind a retained editor's native host once before presentation");
    host = Objects.requireNonNull(root);
  }

  public boolean dirty() {
    return !closed && (actions.view().dirty() || screen.retainedInput());
  }

  public boolean busy() {
    return !closed
        && (screen.pendingWork()
            || actions.hasActiveOperations()
            || actions.view().pending().isPresent());
  }

  /**
   * Client-thread presentation guard for a custom submission action. Unaccepted native input,
   * pending edits and required review refuse submission rather than saving only the actor's draft.
   * This performs no flush, validation, IO or authorization; check again immediately before using
   * the actual actions. A true result never replaces their owner and source checks.
   */
  public boolean canSubmit() {
    ClientSettingsRuntime.requireClientThread();
    return isOpen() && !busy() && screen.canSubmit();
  }

  /** Cached native-input preflight for an explicit field edit; actual owner checks still apply. */
  public boolean canStage(design.inherent.reform.definition.FieldPath path) {
    ClientSettingsRuntime.requireClientThread();
    return isOpen() && !busy() && presentation().canStage(path);
  }

  /** Capture one complete READ-authorized draft, independent of required save-review scope. */
  public ClientPreviewCapture<T> capturePreview(EntryPoint entry, DraftRevision expected) {
    ClientSettingsRuntime.requireClientThread();
    var view = presentation();
    var stamp = view.previewInputStamp(Objects.requireNonNull(expected));
    var references = view.previewReferenceStamps();
    var capture =
        new ClientPreviewCapture<>(
            actions.capturePreview(entry, expected),
            captured -> {
              if (!isOpen())
                throw new PolicyRefusal("editor.closed", "This client editor is closed");
              var current = view.previewInputStamp(expected);
              if (!stamp.equals(current) || !references.equals(view.previewReferenceStamps()))
                throw new PolicyRefusal(
                    "preview.stale", "Native input or reference sources changed during capture");
              return new DraftPreviewInput<>(
                  stamp,
                  captured.candidate().orElseThrow(),
                  captured.observation().provenance(),
                  references);
            });
    previewCaptures.add(capture);
    capture.completion().whenComplete((ignored, failed) -> previewCaptures.remove(capture));
    return capture;
  }

  /**
   * Start the actual READ audition operation only after native input admission. Its completion is
   * the backend receipt, not native delivery; callers must recheck the captured input epoch and
   * references on the client thread before borrowing/publishing it. The workflow host does this.
   */
  public design.inherent.reform.operation.AuditionCapture<T> captureAudition(
      EntryPoint entry,
      DraftRevision expected,
      design.inherent.reform.reference.ReferenceAudition<T> reference,
      design.inherent.reform.presentation.graphics.GraphicLedger inputs) {
    ClientSettingsRuntime.requireClientThread();
    presentation().previewInputStamp(Objects.requireNonNull(expected));
    return actions.captureAudition(entry, expected, reference, inputs);
  }

  /** Budgeted host draft input; completion is backend data, not native delivery admission. */
  public design.inherent.reform.operation.DraftGraphicCapture<T> captureGraphicDraft(
      EntryPoint entry,
      DraftRevision expected,
      design.inherent.reform.presentation.graphics.GraphicLedger inputs) {
    ClientSettingsRuntime.requireClientThread();
    presentation().previewInputStamp(Objects.requireNonNull(expected));
    return actions.captureGraphicDraft(entry, expected, inputs);
  }

  /** Cached client-thread freshness and actual READ checks, without IO, capture, or validation. */
  public boolean isPreviewCurrent(DraftPreviewInput<?> input) {
    ClientSettingsRuntime.requireClientThread();
    Objects.requireNonNull(input);
    if (!isOpen()) return false;
    try {
      var view = presentation();
      return input.stamp().equals(view.previewInputStamp(input.stamp().draft()))
          && input.observedReferences().equals(view.previewReferenceStamps());
    } catch (PolicyRefusal unavailable) {
      return false;
    }
  }

  void onAbandoned(Runnable owner) {
    ClientSettingsRuntime.requireClientThread();
    if (closed || abandoned != null)
      throw new IllegalStateException("Editor ownership is already transferred or closed");
    abandoned = Objects.requireNonNull(owner);
  }

  private void abandon() {
    var owner = abandoned;
    close();
    if (owner != null) owner.run();
  }

  @Override
  public void close() {
    ClientSettingsRuntime.requireClientThread();
    if (closed) return;
    closed = true;
    for (var capture : java.util.List.copyOf(previewCaptures)) capture.abandon();
    previewCaptures.clear();
    abandoned = null;
    host = null;
    try {
      // Context closure already closes its actor/scope; its old native executor may be gone.
      if (actions.isOpen()) actions.close();
    } finally {
      screen.releaseBorrowed();
    }
  }
}
