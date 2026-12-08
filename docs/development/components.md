# Mounted native components

re:form supplies a shared component tree for framework bodies and caller-owned native screens. `design.inherent.reform.minecraft.client.ui` contains immutable declarations, measured layout, canonical field parts, choices, controlled text, loading, failure boundaries, inspection, previews, and lane/transport controls. [Scoped state](scoped-state.md) supplies the neutral data/lifetime layer. Use the original field bindings and commands; a custom layout creates no additional draft or writer.

Start with the host lifecycle below. Then choose [layout](component-layout.md), [generated field composition](field-components.md), [a source-backed picker](component-pickers.md), or [preview controls](component-previews.md). The [catalog](component-catalog.md) maps the available primitives to these tasks. The linked complete examples supply imports and actual service bindings; do not substitute placeholder owners.

## Managed screens

Use `ClientReform.screens()` when re:form should own the screen's lifecycle. `create` accepts a body or typed component/props, parent, title, and optional immutable `ManagedScreenOptions`. It performs no opening or authoring; first native initialization authors the root once. Create/open on the admitted client thread after startup. The [standalone tutorial](first-screen.md) supplies a real entry, child, and Back action.

`ManagedScreen.screen()` is the native screen for a menu factory. `open()` opens explicitly; never do both in the same factory. `openChild` declares one handoff: the parent suspends, then retains its original state on an admitted return. An unexpected foreign destination finally closes it. A child factory failure before entry leaves the current parent usable; after possible native entry the controller inspects the actual current screen without overwriting a newer transition.

`back()` closes and returns only while its own screen is current. `close()` disposes without navigating over another screen. CLOSED is final, while `lifecycleReport()` independently retains cleanup/transition failures. Independent cleanup hooks are attempted even when another fails. A suspended parent's close does not close its borrowed child, and the old child cannot revive it. Runtime shutdown retires owned presentations before final cleanup observation. A mounted root's closure does not by itself establish GPU drain or entered-work settlement.

## Dialogs and popovers

Use the original managed page controller or an explicitly cooperating borrowed mount for [dialogs and popovers](popup-hosts.md). These modal layers share the original kernel, finite limits, bindings, and native renderer. The host guide owns placement, input routing, dismissal, and complete native wiring.

## One declaration and two hosts

`UiComponent<P>.build(scope, props)` runs once per admitted component identity. It returns an immutable `ViewSpec`, assembled with `Views`. Plain props are initialization constants or explicitly borrowed bindings; supply immutable values and preserve capability identity. There is no implicit tracking of arbitrary Java record fields or factory rerun on every frame. Changing data belongs in `UiRead`, `UiLocal`, or actual service-backed bindings. `UiText.from(read, projection)` declares the cached input for dynamic text, while `UiText.of(component)` defensively captures fixed native text.

See the [complete maintained example](../../examples/starter/src/main/java/example/reform/ScreenExample.java) for construction, imports, and the actual host/service bindings.

Descriptions carry stable sibling keys, not widgets or another document draft. Duplicate sibling keys refuse. Each mounted node owns an independent child scope; native reflow retains that logical identity while replacing attachments. Conditional factories are lazy. Switching a condition admits the new branch before retiring the old branch and its local state. Ancestor state remains retained.

Factory failure attempts partial cleanup and does not close the borrowed host. A later pure-projection failure retains earlier content with disabled actions and useful feedback until a valid update recovers. Unavailable inputs, including permission/context loss, withdraw the affected contribution; independent branches remain available. They are not an offer to keep showing stale private values. Retained local state and mounted lifetimes survive READ denial; revealing source facts again requires a new actual admission.

A caller-owned screen adds one stable `ClientUiMount` as a native child, calls `update()` on its host turn, and calls `reflow(bounds, theme)` on resize. Action-driven layout changes are deferred to that update boundary, after native pointer dispatch finishes admitting focus and drag capture. Reaffirming the same panel must not clear its focused child. Replacement retains drag only when the same actual child remains admitted and focused; it does not transfer a drag to another control or revive an old scrollbar capture. Actual outer focus loss cancels the focused local proposal and clears its native focus/drag path. Hide, withdrawal, and retirement retain their cancellation rules. See [verification](verification.md#gestures-and-controlled-text) for measured input and capture scopes.

Captured [disclosure leases](scoped-state.md#captured-disclosure-leases) also accompany committed native rows and reading entries. Exposure checks run against those cached leases before drawing, narration, native traversal/focus, or callback dispatch. They do not refresh sources or dispose resources.

A denied row's old callback stays denied after a new row is admitted. Expected READ loss is distinct from an unexpected component failure, so it does not disable independent commands or create an error fallback. During update, the host drains latched READ withdrawals after the projection phase even when another declaration or projection fails. It attempts every owned suspension and remaining sibling withdrawal before propagating a cleanup error. Denied input/work interests cannot update again merely because the old permission predicate returns. A failed cleanup keeps its own cause and the original projection failure, blocks further managed work, and does not establish that the resource was released. Native qualification is version- and scenario-specific in [verification](verification.md#preview-resources-and-inspection).

### Authored reading content

The API exposes committed authored text through `UiReadingContent`: sections are headings, `Views.text` supplies ordinary text, and `Views.status` and `Views.alert` declare persistent status and failure text. These declarations do not create actions, focus targets, timers, or automatic live announcements. Standard loading status uses the same status role. Entries retain logical reading order and their inherited availability; availability is not proof of domain success or current runtime application.

`ClientUiMount.readingContent()` and `ClientEditingWorkflow.componentReadingContent(destination)` read already admitted component content. Neither method opens a component or document, polls observations, invokes text projections, or enters work. Framework screen narration includes the active component's reading content; an unfocused caller-owned mount supplies it through its native narration entry. Focused native controls retain their own value, usage, and contextual help. Caller screens can also use the immutable reading content for a deliberate reading command. Choose one narration route rather than repeating the same content in both the screen and its child.

This is a reading projection, not the complete semantic action tree or an OS accessibility bridge. It includes authored text and shared text feedback, not scraped field buffers, action labels, tooltips, layout wrappers, or arbitrary native widgets. Field privacy and value/error narration remain with their actual native controls. Each authored text retains the existing 4096-character admission limit, and tree scopes remain bounded by the host's `UiLimits`. No text is silently truncated. Hidden and closed mounts return no reading content. An observed READ loss withdraws private text at the update boundary, just as it withdraws native rows; previously returned immutable snapshots cannot be recalled from a caller.

`viewFailure()` on a caller-owned mount and `componentFailure(destination)` on a workflow expose an original local failure and its structured report without minting a retry. Expected READ/context unavailability is not an unexpected local failure. Failed retirement has the stable `ui.cleanup_failed` diagnostic, withdraws old content, and tells the reader to close the workspace or screen before trying again. Its raw exception is available only through explicit diagnostics, not inserted into ordinary narration. This does not prove that a failed cleanup released its resources.

Complete control relationships/state/geometry, protected-input policies beyond the existing native controls, physical audio, and a full accessibility audit remain open. The bounded status and focus primitives below are separately qualified; they are not completion of that audit.

### Polite status requests and explicit focus recovery

`Views.liveStatus(key, stamp, title, body)` adds opt-in polite announcements to persistent text. Its cached `UiRead<UiStatusStamp>` supplies an actual request/source identity, nonnegative revision, and semantic state. `UiStatusStamp.key(id)` captures bounded immutable metadata without an operation handle or authority. Producers must distinguish meaningful states through that stamp rather than infer them from translated labels. Ordinary `Views.status` and `Views.alert` remain persistent text without automatic speech.

The host observes only committed reading entries on its existing update turn. It retains one latest pending offer per current region, under the root's finite scope allowance. Full admission precedes mutation of pending interests. A new offer settles for 250ms; requests are spaced by at least one second within that mounted root. Same-identity/state progress does not speak every revision, older revisions cannot replace a pending or requested state, and rapid transitions coalesce to the latest current offer. These are interaction policies, not latency guarantees. Text editing defers requests until focus leaves the actual native input, including a caller-owned sibling input. Reflow retains delivery identity; hidden, withdrawn, background, and closed interests cannot request queued content later.

The API keeps an internal admission envelope around each queued status; the public `UiReadingContent` snapshot remains immutable text. Settling and polling are not a native request. Delivery rechecks the exact captured row/source admission immediately before the native handoff, and a denied or cleared polled offer cannot consume another region's delivery interval or revive later. The queue retains at most one provisional delivery. A new admitted observation or hide/close invalidates it. Deduplication also checks the original delivered admission before suppressing a fresh admitted offer. A native exception may follow an accepted request, so that attempt is not automatically repeated.

The current editing check recognizes native `EditBox` controls and their subclasses along the focused path. Other native or custom text-control families still need activity integration and qualification; this is not a universal input-method or accessibility claim.

Framework components use their actual current workflow screen. A selective caller enables this feature with `mount.statusAnnouncements(screen)` after adding the mount as a normal screen child, then continues calling `update()` outside paint. Repeating that binding for the same screen does not reset deduplication. A background screen or a mount removed from that screen's children cannot request speech. A caller presenting a same-screen modal overlay suspends its inactive mount with the existing `visible(false)` boundary. Minecraft's existing narrator options and non-interrupting system-request path remain authoritative; no narrator manager, option, worker, or timer is created or replaced.

A native request entry is not proof of audible output. Content already handed to the native narrator cannot be recalled per message; the library does not clear unrelated narration. Persistent reading content remains available independently of any announcement.

`LoadingParts.standard(ready)` supplies typed request-state status, including **Result available** for delivery. It never interprets the delivered domain value as successful saving or application. Custom `LoadingParts` can omit the optional `readyStatus` presentation; the original four-part constructor retains that behavior.

`Views.focusRegion(key, fallbackChildKey, children)` declares a safe focus return target without invoking it. The fallback must be a direct child with an actual native control, not a label or arbitrary descendant. A surviving available control retains exact focus; otherwise the closest surviving eligible declared region target is revealed after layout. Disclosure collapse retains its explicit trigger policy. Focus recovery does not run commands, change a draft, add history, or move focus into another owner. With no eligible declared target, it does not choose an unrelated action. This primitive complements native caret/bookmark retention; a general logical-focus request service is not supplied.

An intrinsic preview slot maintains its controller under the slot's admitted lifetime before checking the old private frame's publication admission. That maintenance can withdraw expired work and publish nonprivate recovery state; existing editor/source preflight still guards every preparation. Otherwise, a READ-expired frame could prevent the controller from publishing the controls needed for recovery. This does not admit private preview data, bypass an ancestor's withdrawal, or permit denied authored `UiMountLifecycle` callbacks to resume. Hiding or closing the contribution still ends its preview interest through the original lifecycle.

Unavailable service observations carry their own captured READ admission with their report and original cause. Public columns, sections, and disclosure triggers cannot authorize a nested source diagnostic. Current root reading content and retained disclosure packets check that original admission without polling the source; fresh source admission does not revive a denied old packet. Successful error-boundary retirement may transfer the owned child lifetime under the existing retirement contract, while retaining external READ guards.

If an unavailable list also fails to retire an owned row, the host reports a cleanup failure and withdraws its controls. The nonprivate cleanup summary remains available; private details may remain denied when retirement could not transfer their lifetime. Neither an attempted cleanup nor cache withdrawal proves resource release.

### Keyed and positional flow

`Views.forEach(key, items, itemType, maximumRows, itemKey, row)` borrows a cached immutable list read and the exact element `ValueType`. The explicit finite row allowance is presentation admission, not a restriction on the domain or a silent truncation policy. `itemKey` returns a stable nonempty string of at most 256 characters. The complete key vector and element snapshots are validated before row reconciliation. Duplicate, missing, or over-budget keys retain the previous row offer with feedback and disabled row actions; controls outside that collection remain available for repair.

The row factory receives its own scope, stable key, a current item read, and a current logical-index read. It runs once for that key's admitted lifetime. Move/update retains the scope and its local state while publishing current item/index observations. Removing a key retires its scope; reintroducing it creates a fresh lifetime. Do not capture the initial item as if it were permanently current. Row data lives in an internal child scope, so runtime state keys do not collide with authored row locals.

A failed row factory releases partial state and offers a feedback row without an action in that same slot, without shifting later values. `ClientUiMount.rowFailures()` exposes guarded `UiRowFailure` packets. `summary()` retains the nonprivate `ui.row_failed` outcome; collection identity, row key, report, and cause require the actual captured admission. The failure preserves source admission while retiring its partial child state. Current enumeration omits unavailable packets, and a retained old packet cannot borrow a later source admission. A new source observation retries failed rows while preserving healthy siblings.

Cleanup failures remain failures; they are not recast as successful fallback retirement. If the admitted source becomes unavailable, copied item/index state and row scopes retire before recovery. No earlier private row is retained as an available offer.

`Views.switchOn(key, cases, fallback, exclusive)` selects cases in authored order using cached boolean reads. Each case has a unique stable key and a lazy branch factory. Ordinary mode selects the first match; exclusive mode refuses ambiguity before changing the current branch. Switching retires old branch state and preserves ancestor state.

The selected branch retains every evaluated selector admission, including earlier false tests. Unvisited tests in ordinary mode do not gate it. `Views.show` retains its actual condition admission, and keyed rows retain the admitted source vector even when their factories copy literal captions. Current reading and native offers check those guards without polling sources. Restoring a denied predicate does not revive a retired admission; a fresh admitted source observation can rebuild the same selected key while retaining ancestor state.

`Views.repeat(key, count, from, maximumSlots, row)` is for fixed positional decoration or skeleton slots. Counts must be nonnegative and within the explicit finite allowance; the declared index range must not overflow. Surviving slots retain their scopes, removed slots retire, and an unavailable/invalid count withdraws the slot offer with feedback. Use keyed `forEach`, not positional repetition, for editable persistent rows.

Native action dispatch refreshes admitted cached observations before invocation. An unrelated kernel revision may preserve the exact cached action/disclosure offer when all of its declared inputs remain unchanged and it is still in the active tree. Changed, removed, or blocked offers refuse; a replaced attachment cannot become current merely because it still holds a button reference. Current command readiness is checked again before invocation. This freshness check does not replace actual owner authority checks.

### Operation-backed loading

The API `Views.loading(key, state, valueKey, parts, previousPolicy)` borrows a `UiRead<UiAsyncState<T>>` and the exact result-copy contract. `LoadingParts.standard(ready)` supplies typed pending/failure/cancelled status text; custom parts can add actual service-bound commands. The ready factory receives its own scope and a cached `UiRead<T>`, not a mutable result or another writer. Internal result reads use a separate child namespace, so they cannot occupy authored local-state keys.

`UiOperations.observe(scope, id, valueKey, current, previous, requireRead)` adapts existing cached operation snapshots. Both suppliers must be read-only; they never submit work. The service/caller explicitly chooses a previous completed result. Role, context, and target must match the current request. Result data is frozen through `UiReadKey<T>` and current/previous payloads share the same finite root allowance. Cache hits still require READ admission; cache headers include request identity, context, role, target, state, and revision. The adapter has no strong payload cache outside the charged observation and clears borrowed suppliers on retirement.

READY means an operation delivered a result. That result may describe a refused domain action, saved-but-not-applied state, or another partial outcome. READY and a matching request identity do not certify that the result still matches a subsequently changed draft or resource generation. Result actions retain their actual service-specific permission, revision, and generation preflight. Cancellation requested remains pending until actual drain; a terminal cancelled state is never presented as rollback. The boundary does not own a request, retry, cancellation, history, or worker. Closing the UI leaves the service's entered work and completion receipts alone.

With `SHOW_STALE`, explicitly supplied previous content has a visible **Previous result (not current)** heading and disabled controls. Retained input polling and managed work interests are suspended. Its result scope survives while that same previous request is displayed. A new completed request gets fresh content/action closures even for an equal value. `HIDE` retires the previous content branch. Expected READ/context loss removes both current and previous private rows without creating a new owner. Content factories should label the observed value without assuming it is current; the boundary supplies currentness.

An attached loading tree performs a bounded cached-observation prepass before managed updates and the ordinary observation sweep afterward. Painting still reads committed rows only. Canonical field parts remain mandatory: hiding a required field inside initial loading is not a substitute for its actual label/control/feedback. Define those required parts outside optional loading content.

### Local error boundaries

The API `Views.errored(key, content, fallback)` contains failures of child declaration construction, cached derivations, and text projection. The fallback receives its own scope, a `UiViewFailure` with the original cause and useful report, and a guarded `UiCommand<Void>` for **Reset view**. Both content and fallback use the same bounded root as their siblings.

The API guards current `UiViewFailure.report()` and `.cause()` access with `.disclosure()`. Its nonprivate `.summary()` classifies VIEW, PROJECTION, or CLEANUP even after private details withdraw. A fallback subtree inherits the failed input admission, including copied literals, nested fallbacks, and actions. Failed child UI scopes retire before diagnostic transfer; actual source guards remain required. READ restoration alone cannot revive that fallback or retry its factory. A separately declared independent recovery command can request a view-only reset after actual fresh input admission; a stale private fallback callback remains refused. This does not infer provenance from arbitrary Java closures.

Use `Views.errored(key, inputs, content, fallback)` to declare cached inputs consumed by a construction-time factory. The existing three-argument overload declares none. Projection-time reads retain their own explicit dependencies; unrelated private siblings must not hide a public failure. `UiViewFailure` and `ViewSpec.Errored` declare their actual input dependency lists; use the current record shapes. Earlier constructors remain available for source callers; the two-argument `UiViewFailure` constructor is for authored nonprivate diagnostics.

On failure, the child scope retires before the fallback mounts. Ancestor state and borrowed document ownership remain intact. Ordinary refreshes and unrelated changes do not rerun the failed factory. Reset requests one new child construction at the next update boundary; a still-failing construction returns to fallback without an automatic retry loop. Old reset commands refuse after a reset request, recovery, branch removal, or host closure. A fallback failure propagates to an enclosing boundary or the host. Cleanup failures propagate rather than becoming successful recovery. A failed retirement latches the mounted tree in failure until closure; neither an unrelated refresh nor Reset can erase it or run further managed updates.

This boundary does not handle failed operations as exceptions: their observations remain typed data, including confirmed saves and uncertain application. Expected source unavailability, including READ/context loss, still withdraws private rows through the host's existing unavailable path and never becomes a resettable declaration error. Required actual field parts are validated after composition; a decorative fallback cannot replace a missing control or its feedback. Factories must remain declarations, not effect handlers. Rebuilding a factory does not grant it permission to repeat IO; arbitrary trusted Java callbacks remain responsible for their own effects.

The API preserves the admission of every failed cleanup contribution, including suppressed causes, while leaving unrelated healthy siblings out of that diagnostic. Hidden caller mounts use the same current guarded failure metadata. If the aggregate diagnostic exceeds its allowance, details refuse with `ui.budget_exceeded`; all owned cleanup attempts still run, the original causes remain retained, and the nonprivate cleanup summary stays available. A failed earlier reconciliation cannot skip an unvisited sibling whose committed cached admission is already denied. These checks do not poll sources or run cleanup in paint. Their actual scenario and target coverage remain in [verification](verification.md#preview-resources-and-inspection).

### Framework body

`ClientCustomView.component(viewKey, initialState, limits, component)` binds the same component runtime to an existing workflow category. Its props are the actual `ClientViewState<S>`, not a second owner. Borrow its cached data with `scope.observe(stateKey, currentState)`. Deliberate `currentState.replace` still changes only presentation state. The host drains observations and rebuilds outside the action's in-progress edit and outside painting. `currentState.refresh()` advances its cached observation for an explicit refresh of related cached facts.

Metadata admission opens no factory or editor. Native entry constructs the component once; Home/return retains its admitted view state and creates fresh native attachments. Hiding retires the attachment's callbacks. Closing the workflow closes owned component scopes through the actual existing lifetime. The ordinary generated editor, save path, and owner services remain separate and authoritative.

### Caller-owned native screen

`ClientUiMount.builder(viewContext).component(component, props).limits(limits).bounds(bounds).theme(theme).build()` returns one stable native `Renderable`/input/narration viewport. Add it as a normal child of the caller's screen. Supply `ClientViewContext.borrow(actualHostLifetime)` with real native-thread and lifetime enforcement. No document, workflow, navigation shell, executor, source, or graphics device is created to obtain this host.

Call `mount.update()` on the host's update turn and `mount.reflow(bounds, theme)` on resize/font/layout changes. Reflow preserves the logical tree and relative viewport/focus identity; the surrounding screen remains responsible for restoring its own focused child after its native `init` clears/rebuilds children. `mount.visible(false)` removes its native input/narration/render participation and clears capture; resuming retains local data. `mount.close()` closes its scopes, not the borrowed lifetime. The actual host must close its own context at its real end.

Rendering/extraction uses the prepared native panel only. It does not invoke component factories, text projection functions, source refresh, document actions, or worker entry. Stale, hidden, or retired attachment callbacks refuse; native activation rechecks current command readiness before invoking that same command. Native keyboard, pointer, focus, narration, clipping, scrolling, and geometry reuse the existing game adapters and `FormPanel`.

## List, query, and attached work

See [list, query, and attached work](component-pickers.md#list-query-and-attached-work).

### Source-backed picker assembly

See [source-backed picker assembly](component-pickers.md#source-backed-picker-assembly).

## Measured blocks and action rows

See [measured blocks and action rows](component-layout.md#measured-blocks-and-action-rows).

### Nested rows and width frames

See [nested rows and width frames](component-layout.md#nested-rows-and-width-frames).

### Height-aware browser rows

See [height-aware browser rows](component-layout.md#height-aware-browser-rows).

### Vertical frames and host observations

See [vertical frames and host observations](component-layout.md#vertical-frames-and-host-observations).

### Flexible viewports and the standard browser

See [flexible viewports and the standard browser](component-layout.md#flexible-viewports-and-the-standard-browser).

### Explicit grid tracks and spans

See [explicit grid tracks and spans](component-layout.md#explicit-grid-tracks-and-spans).

## Cached reads and actual commands

See [cached reads and actual commands](field-components.md#cached-reads-and-actual-commands).

### Actual field bindings

See [actual field bindings](field-components.md#actual-field-bindings).

## Actual text input commands

See [actual text input commands](field-components.md#actual-text-input-commands).

### ID suggestion port

See [id suggestion port](field-components.md#id-suggestion-port).

### Native completion offer

See [native completion offer](field-components.md#native-completion-offer).

### Owned list position

See [owned list position](field-components.md#owned-list-position).

## Original transport ruler

Unpublished development-31 source adds `TimeTransportParts` and `Views.timeTransport` as a separate native leaf. It uses the original cached `UiTimeTransport` source and command, an explicit measured time window, positive exact ordinary/fine keyboard steps, and a declared display-to-target mapper. The mapper supplies native quantization and validation outside paint; the library does not silently round an exact seek. Source, window, and step units must agree.

Dragging offers continuous interactive targets. Only the newest unentered sample is retained; release keeps the final sample unless a newer gesture or withdrawal retires it before entry. Left/Right use the declared exact steps, Shift uses the fine step, and Home/End map the visible endpoints. Capture survives vertical movement outside the ruler; horizontal movement outside its displayed time span offers no new target and does not clamp to an endpoint. Horizontal reflow rebases the next delta without ending capture. Escape, focus/window loss, source replacement, and suspension discard unentered input without cancelling or reversing an entered seek.

The ruler joins existing native mount, disclosure, focus, and pointer-capture routing. Update prepares processed and requested markers; painting uses that cached geometry. Text distinguishes processed position, latest native request, and a separate owned outcome when needed. [Four-target native qualification](verification.md#components-and-layout) covers its independent owner, keyboard/pointer routing, retained capture, and explicit focus-region composition. This does not establish physical input, application seek completion, or export safety. Those application services remain with their original owners; they are not prerequisites for the library control. The [transport contract](../design/interaction-services.md#interactive-transport-and-observed-playhead) retains the source, request, and observation semantics.

## Composed form fields

See [composed form fields](field-components.md#composed-form-fields).

### Composing an adapted native control

See [composing an adapted native control](field-components.md#composing-an-adapted-native-control).

### Typed inline field editors

See [typed inline field editors](field-components.md#typed-inline-field-editors).

### Canonical generated sections

See [canonical generated sections](field-components.md#canonical-generated-sections).

## Disclosure

`Views.disclosure(key, expanded, parts)` uses an actual controlled `UiBinding<Boolean>`. `DisclosureParts` names the label, description, collapsed summary, lazy content factory, and explicit `RETAIN` or `DISPOSE` policy. `DisclosureParts.retained` preserves the admitted content scope and its local state while collapsed; `disposable` retires it and creates a new scope on reopening. Neither policy mounts hidden controls or invokes the content factory before first expansion. Retained observations share the existing aggregate limits and may still refresh on host turns; collapsing is not permission revocation.

The native trigger uses Enter/Space, reports expanded/collapsed state, and includes the collapsed summary in its narration. Collapsing removes descendant input participation, rejects stale callbacks, and redirects a previously focused descendant to the live trigger. The caller-owned host still owns its surrounding screen focus and native resize lifecycle.

Content failures clear projected content and leave the trigger available. `ClientUiMount.disclosureFailures()` reports the boundary identity, structured report, and actual cause. A failed construction is retried only after explicit collapse/reopen; an existing content source can recover through a fresh observation without recreating its scope. Failed cleanup remains a failed retirement. `UiBindings.toggle` invokes the current controlled value's actual command and never writes an optimistic expansion state after a pending or refused result.

An ordinary Disclosure does not replace a field's mandatory label/control/feedback family. Hiding a required field part still fails that field's composition contract. `controlSurface` instead declares control ownership explicitly and keeps the original native input reachable through its own retained disclosure. Its collapsed native-input trigger links the current field validation message in focused narration. The mandatory feedback part retains its visible message; the link paints no additional copy. Repair clears the linked message, and READ withdrawal removes its admission. This uses the exact field-owned disclosure and existing `FieldBinding` observation, without changing public declaration shapes or assigning another field's error to an unrelated disclosure.

## Local subject controls and previews

See [local subject controls and previews](component-previews.md#local-subject-controls-and-previews).

## Verification

[Verification](verification.md#components-and-layout) records model, packaged, native-input, and retirement scopes. For a changed binding, check currentness, unavailable/invalid state, focus, reflow, capture, and closure at its actual host.
