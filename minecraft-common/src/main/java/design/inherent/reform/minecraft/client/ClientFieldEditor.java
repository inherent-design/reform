package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.presentation.ui.UiScope;

/**
 * A typed inline editor over one actual field's existing input, validation, history, and owner.
 * Register with {@link ClientFormOptions#withFieldEditor}; no factory runs during declaration.
 */
@FunctionalInterface
public interface ClientFieldEditor<V> {
  /**
   * Arrange the original label, control, and feedback exactly once. The scope owns partial and
   * successful construction; register cleanup before acquiring resources. Raw and typed edits use
   * the field's existing binding. This grants no save, application, or replacement-owner authority.
   */
  ViewSpec build(UiScope scope, ClientFieldParts<V> field);
}
