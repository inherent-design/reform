# Measured layout and native interaction

The re:form 0.5.0 component tree uses current native font/control offers and finite logical GUI coordinates. Layout, drawing, clipping, hit testing, scrolling, focus, and narration consume the same admitted geometry.

## Geometry contract and algorithms

Parents own placement; controls supply intrinsic offers. Resolve semantic roles and declared constraints before measurement. Padding and frame edges participate once. Long content wraps or joins scrolling content; a smaller offer does not silently change a domain value or shrink native text to hide overflow.

| Primitive  | Contract                                                                                                                 |
| ---------- | ------------------------------------------------------------------------------------------------------------------------ |
| Row/column | Preserve authored order and measured minima; allocate admitted flexible offers and stack or scroll when required         |
| Actions    | Flow intrinsic native controls with bounded gaps, retaining each command and local theme                                 |
| Frame      | Apply finite width/height offers, padding, and START/CENTER/END alignment                                                |
| Grid       | Explicit bounded tracks/cells; refuse overlap and invalid spans before mounting                                          |
| Browser    | Prefer adjacent list/details when their measured width and usable height fit; otherwise retain one complete stacked flow |
| Viewport   | Allocate an explicit height to an admitted choice-list or preview leaf, including transparent theme layers               |
| Background | Paint the immediate measured child's border box without creating another control or changing its offer                   |
| Clip       | Intersect the immediate child and inherited rectangular clips without changing logical lifetime                          |

`UiLayout`, `UiGrid`, `FormGeometry`, and the mounted tree implement these contracts. Layout enters no owner edit, source read, preview preparation, or native resource allocation. [Components](../../development/components.md) owns factory shapes and limits.

## Event routing and action admission

Use the actual Minecraft screen/child event path. A caller-owned screen mounts one stable `ClientUiMount`, updates it outside paint, reflows measured bounds, and forwards captured interactions through its supplied APIs. Do not install a second input router.

An action retains its original row, owner, readiness, and current attachment admission. Harmless sibling updates do not discard a valid first activation. A retired or replaced target cannot lend its callback to another row. Command entry still rechecks the actual owner.

A captured scrollbar thumb has drag priority over a previously focused child. Pointer capture follows the original admitted control outside its rectangle. Valid reflow rebases the next pointer sample; authority/currentness loss, native focus loss, hiding, or retirement ends local capture. Escape does not imply rollback of an entered command.

## Keyboard, focus, and text

Use native button activation and keyboard traversal. Lists keep inspected/highlighted and accepted values distinct; arrows do not accept a setting implicitly. Text controls preserve exact raw input and native UTF-16 caret/anchor positions. Completion owns its own active navigation and dismissal; it cannot steal text keys or accept a stale value.

`Views.focusRegion` declares a direct real control as a fallback. Surviving valid controls retain focus; missing/decorative/nested targets refuse rather than activating an unrelated action. Focus restoration enters no command and creates no history. Hidden or fully clipped controls leave native input and current reading projections.

Global game shortcuts retain Minecraft ownership. Exact point editing uses focused Space for keyboard gesture entry; the screenshot binding remains available. Native callback tests do not establish physical HID, IME, clipboard delivery, or spoken output.

## Header, disclosure, and browser defaults

Back/Forward use glyph-only arrows with native activation, readable captions, current disabled state, tooltips, and focus. `NativeHistoryControls` aligns their text through the same `WorkspaceHeader.textY` calculation used by the location text. Their comfortable hit region remains independent of glyph width. Hierarchy and history are separate routes.

Breadcrumbs retain the complete current path in narration and technical disclosure; long paths use a Location menu. Reflow preserves required controls and authored order. Details disclosures retain raw input, visible errors, and a valid return target.

Search defaults to a 200 ms debounce and explicit preview coalescing to 120 ms. Enter flushes an admitted search immediately. These are interaction policies, not end-to-end latency guarantees. Exact timing and input behavior remain with the relevant source/control contracts.

## Adapter and verification boundary

The 1.21.1 drawing and 26.3 extraction adapters share the component/state model while retaining native event, clipping, font, and retirement seams. No browser DOM event system, transformed/world-space host, or operating-system input framework is supplied.

Check normal/narrow/high-scale offers, long labels, nested scrolling, active capture, source withdrawal, stale callbacks, and actual closure for the changed feature. Geometry tests, native callbacks, process exits, screenshots, and audible output establish different facts. [Verification](../../development/verification.md) records those scopes.
