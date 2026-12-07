# Pages, dialogs, and popovers

Use a managed page for a complete task, a compact dialog for a focused decision or edit, and an anchored popover for controls attached to a visible entry. Dialogs and popovers are modal layers in the same native screen. Their parent remains visible, but only the top layer receives input and active narration.

## Open a layer

[PopupExample](../../examples/platform/src/main/java/example/reform/platform/PopupExample.java) is a complete document-free example compiled in all four target classpaths. It creates one managed page and one accepted name, then presents that same subject in either a dialog or popover. Return its managed `screen()` from a native menu factory, or call `open()` from a guarded client entry. Do not do both.

After native initialization, `managed.popups()` supplies the page's controller. `show(title, body, options)` authors a `PopupBody` once, in its new child scope. The body receives `PopupContext.scope()` and `closeCommand()`. Reflow changes placement without recreating the body, subject, or history. A pending handle becomes ACTIVE on the next host update, after the opening event finishes. Another request while construction or activation is pending refuses before entering its body.

Choose `PopupOptions.dialog()` or `PopupOptions.popover(anchor)`. Returned options configure preferred/minimum logical size, popover side/alignment, outside dismissal, Escape, and the dismissal guard. The existing [managed screen](first-screen.md) remains the full-page route. Giving its body a smaller width does not create an overlay.

Opening or closing a layer performs no Save, Apply, Revert, or domain cancellation. Commands in its body retain their original authority and effects. A slider or text input keeps its existing acceptance/cancellation policy; dismissal is not an implicit commit or rollback.

## Keep anchors stable

Create `PopupAnchor` in the actual originating scope, and attach it with `Views.anchor(key, anchor, content)`. It consumes that node's committed logical border and ancestor clip. Scrolling, reflow, and GUI-scale changes supply fresh geometry to the same live identity. Removing the node retires its capability; a new node with the same key does not retarget an old popover.

A cooperating native host may use `PopupAnchor.cached(mount, geometry)` for its own control. Admit the cached `UiRead<Optional<PopupLayout.Anchor>>` into the mount's scope with `scope.observe` first. Supply logical geometry and its effective clip; an absent clip means no visible anchor. Use the viewport as the clip for a control that has no narrower clipping ancestor. Missing, hidden, fully clipped, denied, or retired anchors are unavailable. READ loss withdraws private input and narration immediately, then retires the layer at a safe update boundary.

Placement uses viewport margins, theme spacing, minimum chrome, and actual text direction. Popovers flip before shrinking, then clamp within the admitted offer. Content wraps, stacks, or scrolls through the existing component layout. A viewport that cannot admit usable chrome refuses with feedback; it does not shrink the font or silently truncate input.

## Borrow a settings field

Keep one retained `ClientEditor`. Enter the auxiliary page through `editor.openAuxiliary(page.screen())`, then use `PopupBody.field(editor, fieldRef)` or `fields(editor, orderedFieldRefs)`. [The packaged settings journey](../../examples/platform/src/main/java/example/reform/platform/PlatformPopupChecks.java) demonstrates the complete preferences/workflow/auxiliary path, invalid raw input, guarded original Save, and return to the same edited draft without a file write.

These helpers borrow existing scalar native inputs. Structural and adapted editors keep their original full-page navigation; borrowing them refuses before mounting. Full-page Information/availability child buttons are omitted from the compact scalar surface, which retains inline description and feedback. The helper creates no editor, source, writer, or alternate Save button.

For custom arrangement, `PopupBody.compose` returns `Content(view, fields)` with the exact canonical parts created in that popup's scope. Label, control, and feedback remain mandatory. Foreign parts, duplicate roles, and another live popup already using the same canonical field refuse. `PopupBody.scoped` additionally ties the layer to an originating branch. Document-free catalogue components and custom `ViewSpec` bodies use their original bindings without needing any preferences document.

## Dismiss, suspend, and retire

Tab and Shift-Tab remain inside the active layer. Escape first goes to the focused completion, text proposal, or captured interaction. Only an unhandled Escape requests top-layer dismissal. Outside dismissal defaults on for popovers and off for dialogs; the closing press and its release/drag tail cannot activate the background. Releasing an inner captured drag outside is not a new outside press.

`PopupDismissGuard` declares cached dependencies and returns readiness with a useful blocked reason. It performs no hidden Save or source refresh. A refusal keeps the layer and persistent feedback. Unexpected failure retains its cause and offers **Retry close**. The body Close command uses this same guard and original handle.

`PopupHandle.state()`, `closeReason()`, `lifecycleReport()`, and `failure()` distinguish pending, active, covered, suspended, and finally closed presentation. `requestClose` is guarded user dismissal; final `close()` retires owned presentation directly. Forced host, anchor, or branch retirement cannot be vetoed. Closing an ancestor retires descendants and attempts independent cleanup even when one hook fails. CLOSED does not certify external work or graphics drain.

A declared native child suspends the original managed flow. Its admitted return restores the same layers with fresh input attachments. Foreign replacement or final host closure retires them without navigating over a newer screen. One root's finite limits cover all layers, with at most eight live/pending layers; each layer cannot allocate another root budget.

## Use a caller-owned screen

[PlatformPopupBorrowedScreen](../../examples/platform/src/main/java/example/reform/platform/PlatformPopupBorrowedScreen.java) contains complete cooperating wiring for both game APIs. It binds `mount.popups(actualScreen)`, registers the stable child, updates once outside painting, forwards input before background dispatch, and renders the overlay last. It also preserves typed native events, reflows measured bounds, hides on temporary removal, and finally closes at the actual end.

Adding an ordinary child alone cannot impose modality on arbitrary foreign controls. The caller retains its own currentness checks and must suppress direct background callbacks while `hasModalLayer()` is true. Closing the mount does not close the borrowed owner or editor. Neither host path calls a removed foreign screen's renderer or double-ticks a parent.

See [verification](verification.md#modal-host-extension) for tested targets, native evidence, and limits. The API requires the host-extension candidate identified by its immutable handoff; older candidates do not gain these methods by broad runtime admission.
