package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.graphics.GraphicLimits;
import design.inherent.reform.presentation.ui.UiLimits;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;
import java.util.Objects;

/**
 * Borrowed native view lifetime. Register cleanup before allocating resources; this context grants
 * no document access, persistence operation, worker executor, or rendering authority.
 */
public final class ClientViewContext {
  private final OwnerContext owner;

  ClientViewContext(OwnerContext owner) {
    this.owner = Objects.requireNonNull(owner);
  }

  /**
   * A caller-owned native host can borrow the same view services without creating a workflow or
   * document. The supplied context must enforce the actual native thread and lifetime. This wrapper
   * does not transfer ownership or close that context.
   */
  public static ClientViewContext borrow(OwnerContext owner) {
    Objects.requireNonNull(owner).requireOwner();
    return new ClientViewContext(owner);
  }

  /** Opens one bounded presentation root, automatically retired with this borrowed lifetime. */
  public UiScope openScope(UiLimits limits) {
    requireCurrent();
    return UiScope.borrow(owner, limits);
  }

  /**
   * Opens an independent bounded graphics lane for this borrowed lifetime. Only the supplied actual
   * retained editors are admitted; their documents, sources, and editor lifetimes remain borrowed.
   * The list is copied by identity, admits at most 32 distinct open editors, and may be empty for
   * loaded-resource-only views. Opening a host does not open an editor or enter a provider.
   *
   * <p>Close the host explicitly when its interest ends. This unregisters its lifetime hook without
   * closing this context or the editors. Otherwise, closing the owner context retires the host.
   * Keep the aggregate budget explicit: each call creates an independent lane and allowance.
   */
  public ClientGraphicHost openGraphics(
      GraphicLimits limits, int maximumViews, List<? extends ClientEditor<?>> editors) {
    requireCurrent();
    return ClientGraphicHost.borrow(owner, limits, maximumViews, editors);
  }

  /** Cached lifetime observation. Activation still requires the current native owner thread. */
  public boolean isOpen() {
    return owner.isOpen();
  }

  public void requireCurrent() {
    owner.requireOwner();
  }

  /** Native-thread check that also works inside this context's actual cleanup callbacks. */
  public void checkNativeThread() {
    owner.checkOwnerThread();
  }

  /**
   * Register before entering the allocation. All registered actions are attempted on construction
   * failure and final retirement. Closing the hook unregisters it; it does not run cleanup.
   */
  public OwnerContext.CloseHook onClose(Runnable cleanup) {
    return owner.onClose(Objects.requireNonNull(cleanup));
  }
}
