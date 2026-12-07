package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.PopupLayout;
import design.inherent.reform.presentation.ui.UiDisclosure;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * A single logical anchor identity. Equal keys, captions, or recreated nodes cannot revive it.
 * Geometry is observed on the host update turn, never by a renderer or an effect callback.
 */
public final class PopupAnchor {
  record Capture(PopupLayout.Anchor geometry, UiDisclosure admission, ClientUiMount mount) {}

  record Geometry(PopupLayout.Anchor geometry, UiDisclosure admission) {}

  private final UiScope origin;
  private final boolean cached;
  private UiRead<Optional<PopupLayout.Anchor>> source;
  private Object node;
  private UiScope nodeScope;
  private ClientUiMount mount;
  private Supplier<Optional<Geometry>> geometry;
  private UiDisclosure admission = UiDisclosure.OPEN;
  private boolean revoked;

  private PopupAnchor(UiScope origin, boolean cached) {
    this.origin = Objects.requireNonNull(origin);
    this.cached = cached;
    origin.onRetire(this::withdraw);
  }

  /** Bind once through Views.anchor in this scope or one of its descendants. */
  public static PopupAnchor create(UiScope scope) {
    return new PopupAnchor(scope, false);
  }

  /**
   * Borrow an actual caller-owned control's cached GUI border and effective clip. The caller
   * publishes geometry on its update/reflow turn. The read grants no document authority.
   */
  public static PopupAnchor cached(
      ClientUiMount mount, UiRead<Optional<PopupLayout.Anchor>> geometry) {
    Objects.requireNonNull(mount);
    Objects.requireNonNull(geometry);
    mount.scope().captureDisclosure(List.of(geometry));
    var result = new PopupAnchor(mount.scope(), true);
    result.mount = mount;
    result.source = geometry;
    return result;
  }

  void bind(
      Object node,
      UiScope scope,
      ClientUiMount mounted,
      Supplier<Optional<Geometry>> geometry,
      UiDisclosure admission) {
    Objects.requireNonNull(geometry);
    Objects.requireNonNull(admission);
    validateBinding(node, scope, mounted);
    if (this.node == null) {
      this.node = Objects.requireNonNull(node);
      nodeScope = Objects.requireNonNull(scope);
      scope.onRetire(this::withdraw);
    }
    mount = Objects.requireNonNull(mounted);
    this.geometry = Objects.requireNonNull(geometry);
    this.admission = Objects.requireNonNull(admission);
  }

  void validateBinding(Object node, UiScope scope, ClientUiMount mounted) {
    origin.requireCurrent();
    if (revoked || cached || !origin.contains(scope) || !mounted.scope().contains(origin))
      throw new PolicyRefusal(
          "popup.anchor_scope", "Use an anchor from this original component scope.");
    if (this.node != null && this.node != node)
      throw new PolicyRefusal("popup.anchor_reused", "Create a new anchor for each node lifetime.");
    if (!scope.isOpen())
      throw new PolicyRefusal("popup.anchor_retired", "This anchor's node has retired.");
  }

  boolean needsBindingHook() {
    return node == null;
  }

  Optional<Capture> capture() {
    if (!origin.isOpen() || mount == null || !mount.isOpen()) return Optional.empty();
    origin.requireCurrent();
    if (cached) {
      if (source == null) return Optional.empty();
      var captured = origin.captureDisclosure(List.of(source));
      if (!captured.allowed()) return Optional.empty();
      var value =
          origin.project(
              List.of(source),
              () -> {
                var observed = source.snapshot();
                return observed
                        instanceof
                        design.inherent.reform.presentation.ui.UiObservation.Available<
                                Optional<PopupLayout.Anchor>>
                            available
                    ? available.data().value()
                    : Optional.<PopupLayout.Anchor>empty();
              });
      return value.map(bounds -> new Capture(bounds, captured, mount));
    }
    if (nodeScope == null || !nodeScope.isOpen() || geometry == null || !admission.allowed())
      return Optional.empty();
    return geometry
        .get()
        .map(
            bounds ->
                new Capture(
                    bounds.geometry(),
                    UiDisclosure.all(
                        List.of(admission, bounds.admission()), origin.disclosureLimit()),
                    mount));
  }

  private void withdraw() {
    // Keep the opaque identity tombstone; do not retain a disposed panel, widget, or read.
    mount = null;
    nodeScope = null;
    geometry = null;
    source = null;
    revoked = true;
    admission = UiDisclosure.OPEN;
  }

  @Override
  public String toString() {
    return "PopupAnchor[logical identity]";
  }
}
