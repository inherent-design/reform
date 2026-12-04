# Scoped presentation state

re:form provides a bounded presentation-state kernel in `design.inherent.reform.presentation.ui`. It can borrow an existing `OwnerContext` directly or open through `ClientViewContext.openScope(UiLimits)`. Neither entry creates a document, editing actor, workspace, worker pool, file, or graphics device. The caller's actual thread and lifetime checks remain authoritative.

This page owns the state/lifetime contracts. The implemented [mounted components](components.md), owner-backed field bindings, and shared picker surfaces build on this kernel; the [catalog](component-catalog.md) describes the complete API surface. The [semantic design](../design/semantic-ui/README.md) explains the implemented architecture and its ownership decisions. Source compilation and headless tests do not establish native input or rendering qualification.

Read the local-state and projection example first. Use [presentation inspection](presentation-inspection.md) for metadata capture, [time and curves](time-and-curves.md) for neutral parameters and coordinates, and [time lanes](time-lanes.md) for controlled point editing. Those guides borrow this kernel's lifetime and disclosure rules.

## Framework and selective use

A framework-owned workflow supplies its existing view context. A caller-owned native screen or other host can use `ClientViewContext.borrow(actualHostLifetime)` without creating a workflow. Closing a presentation scope retires only its own state, children, and hooks; it never closes the borrowed context. Closing that actual context retires the scope automatically. A neutral caller can instead use `UiScope.borrow(actualHostLifetime, limits)` without loading any Minecraft class.

The host must supply real executor, thread, and lifetime bindings. An always-true thread guard is not a supported substitute for native ownership. A borrowed context grants no READ/WRITE, persistence, source, or rendering authority. Optional features require explicit services when selected; the state kernel does not discover them.

## Local data and projections

```java
// actualHostLifetime is supplied by the existing host, not created by this component.
var scope = UiScope.borrow(actualHostLifetime, UiLimits.STANDARD);
var queryKey = new ViewStateKey<>(DocumentId.parse("example:query"), ValueTypes.text(256));
var captionKey = new ViewStateKey<>(DocumentId.parse("example:caption"), ValueTypes.text(512));
var query = scope.local(queryKey, "");
var caption = scope.derive(captionKey, List.of(query),
    inputs -> "Search: " + inputs.value(query));
scope.update(() -> {
  query.replace("first");
  query.replace("current");
});
var cached = caption.snapshot(); // Available, or a typed Unavailable report and retained cause.
```

Keys are stable data contracts, distinct from captions, indices, or document fields. Reusing the exact key in the same scope returns the retained cell without initializing it again. Reusing its identity with another key/type, or changing an existing derivation's declared inputs/computation, refuses with `ui.binding_mismatch`. New component lifetimes use fresh child scopes. State that intentionally survives child removal belongs in an ancestor and is borrowed by the child.

`UiRead.snapshot()` returns the cached revision-qualified observation without evaluating a projection or polling an observation getter. During current access, an attached disclosure lease can perform bounded cached authority checks and return `Unavailable` immediately. `UiObservation.value()` restores an owned bounded value through the declared `ViewStateKey`; it can fail for unavailable data and is not a paint-time decoding recommendation. Native component integration must cache its presentation projection before rendering. Null/default/false is never substituted for unavailability.

Observation revisions are freshness stamps, not per-value mutation counters. Publications share a kernel sequence, so one local cell's next changed observation may skip numbers used by other observations. Compare the actual captured stamp for currentness and inspect the actual value or owner receipt for the outcome. Do not infer edit counts or Undo boundaries from a stamp difference.

`refreshObservation(read)` polls one already admitted cached-source observation from the same kernel, outside pure projection or paint. It rejects local/derived reads, foreign kernels, and closed sources. This uses the existing publication, aggregate payload accounting, and dependent invalidation path; it creates no source or scheduler. A service can publish or refuse a newly prepared UI snapshot before returning from its update without polling unrelated fields. `refreshObservations()` remains the host's batch polling boundary.

Derivations declare distinct live reads from the same root. They recompute in dependency order after accepted changes, once per batched update, and propagate unavailable inputs without invoking downstream computation. A projection failure retains its actual local cause and report. Reading undeclared inputs or writing through the state/scope APIs in a pure computation refuses. This protects these services, not arbitrary trusted Java code or a foreign library's IO. The API extends the active callback's declared-read admission across UI kernels on the same owner thread: a callback cannot hide another kernel's cached snapshot/disclosure read, write its state, expand a nested projection's inputs, or create another root and lifetime hook. Explicitly observing an original cached source remains supported; its exact read and disclosure form the declared boundary. The active guard is restored after the callback or its failure.

`UiRead.evaluationFailure()` exposes cached presentation-evaluation failure separately from an expected unavailable source or a failed operation carried as ordinary data. Kernel reads enforce the same lifetime, thread, and declared-dependency checks for this metadata as for `snapshot()`. Derivations and borrowed observations propagate it without replacing the original cause; a successful observation clears it. Expected source refusals and typed unavailable observations do not acquire an evaluation-failure marker merely because they have a cause.

`update` batches invalidation, not document transactions. If an event performs an accepted local change and later throws, the accepted change remains and dependents refresh. Local presentation cells never become a second document draft or save path. External domain observations and owner-backed field bindings require their own admitted adapters.

## Captured disclosure leases

The kernel provides `UiDisclosure` and additive `UiRead.disclosure()` metadata. It implements the [captured disclosure contract](../design/semantic-ui/kernel.md#cached-data-and-current-disclosure). Service and mounted-host integration is version-attributed in [verification](verification.md#preview-resources-and-inspection).

A service-backed observation returns the exact lease belonging to its current cached publication. Its `snapshot()` and `disclosure()` must describe the same admitted value on one owner-thread update. Bind the actual admitted service/input in that lease, rather than following a mutable pointer to a newer source. `scope.captureDisclosure(actualAdmission::requireCurrent)` includes the presentation lifetime and refuses writes to this kernel while checking. The callback may inspect only cached READ/currentness and must not read a source, run validation, resolve a reference, submit an operation, or dispose resources. This is a trusted extension contract, not a Java IO sandbox. Local presentation data has no additional permission service.

Borrowed observations retain these leases. Derivations inherit the exact transitive input leases even when equal projected text has a new admission. `scope.captureDisclosure(List.of(reads))` captures a host's declared inputs and lifetime during update. `UiDisclosure.all(inputs, maximumChecks)` flattens and deduplicates the checks at publication; it refuses excess admission. The kernel bounds its flattened vectors using the existing finite scope, state, and dependency allowances. This bounds check counts, not the JVM heap size or the work inside an arbitrary trusted callback.

Failure reports and evaluation causes also retain their input admission. `evaluationFailure()` withholds its cached diagnostic while disclosure is denied; it does not expose a private cause just because evaluation failed. Observation-getter exceptions use the service's publication lease. If that metadata itself cannot be admitted, exposure fails closed while the original observation cause remains internal. Actual policy refusals, including disclosure-budget exhaustion, keep their typed reason. Excess vectors refuse before invoking their checks. Retirement propagates the already withdrawn, nonprivate unavailable state rather than inventing a retryable evaluation failure for a closed dependency.

Built-in field observations bind the actual document READ admission and renew publication metadata with its draft revision. An ordinary edit changes cached data, not document READ authority; exact edit and preview-effect stamps remain separately enforced. Pickers and ID suggestions bind their admitted reference browser, while preview captions bind their actual draft or read-only audition. A new selection or draft edit is distinct from restored READ access: normal automatic policy may process a new input, but restoration alone cannot revive old private output or schedule its replacement. Public refusal feedback can remain available after source facts are withdrawn; `Available` for that feedback does not mean the private catalogue is available. Typed cached authority refusals must carry nonprivate policy reasons. Private value or evaluation diagnostics retain their actual publication admission. Picker-local query text, caret, and selection use document READ rather than catalogue READ; an unavailable document never exposes them through a safe-feedback packet.

The mounted host retains disclosure per contribution. Declared text/command inputs, disclosure content, and loading results have version-attributed coverage; custom conditional and repeated compositions require their own changed-boundary checks. READ loss removes that contribution's exposed text and controls while independent branches and local state remain. Cleanup and resource withdrawal happen during normal update, outside pure projection, paint, or reading. The mounted host drains a latched withdrawal on the normal exit path even when a sibling projection fails. Cleanup attempts continue through owned siblings; errors remain accounted and cannot turn into successful release or automatic resumption. Scoped disclosure keeps its trigger and actual retained content scope; no new content factory is required solely because access was denied. A retained row callback checks its original lease, so readmission of the same logical row cannot authorize an old callback.

The field-owned completion popup carries both its native input admission and its actual suggestion publication. Copied popup titles, feedback, active-descendant narration, drawing, and choice activation check that captured lease. These checks neither query suggestions nor replace the native edit buffer. Its buffer disclosure binds READ and the actual mounted native control; the replacement command separately compares the exact draft, buffer, caret, and selection stamp. A newer draft is not by itself loss of permission to read the retained native buffer. Arbitrary copied strings have no inferred private provenance: extension authors must declare the actual reads supplying dynamic content. The local error boundary carries captured failure admission into its fallback subtree, including copied literals; its contract and qualification are separate in [components](components.md#local-error-boundaries).

A host retains the captured lease with its committed text/widgets and checks `allowed()` before each exposure or activation. It does not call the source getter or rebuild the component there. Denial latches its typed policy reason; unexpected private causes remain internal. Restoring the predicate cannot authorize an old publication. The host must also check the lease when no new data read has occurred. The first denied `snapshot()` latches one unavailable observation with a new revision, without recomputing projections, invalidating the graph, or refunding retained payload bytes. Later reads return that same denied observation. A normal update subsequently withdraws the cached data and propagates unavailability. A genuinely readmitted publication gets a new lease; old leases stay denied. Scope closure denies already captured leases. A wrong-thread check refuses before running or poisoning the admission.

The lease does not cancel a worker, release native use, or declare successful cleanup. Those remain actual service/controller responsibilities at the normal update boundary. Previously returned immutable snapshots cannot be recalled. Native hosts apply the captured disclosure gate at their current exposure/activation boundaries; [verification](verification.md) records the tested scopes and limitations.

## Guarded projection attempts and failure ownership

The scope provides `scope.attemptProjection(inputs, callback)`. It captures the exact cached input admission and returns `UiProjectionAttempt.Value` or `Failed` with the original runtime exception. Current `value()` and `cause()` access checks that admission; `toString()` omits both. A denied input never invokes the callback. A nested attempt can narrow the enclosing declared read set, never add an undeclared input. The callback remains pure with respect to this kernel. This is not a Java IO sandbox, an operation retry, or an inferred provenance service for arbitrary captured objects.

`reportingScope.retireForFailure(failedChild, admission)` consumes only an actual owned descendant on the normal update phase. It attempts real child retirement before returning diagnostic metadata. It removes only this kernel's tagged lifetime checks inside the consumed UI subtree; actual source, host, foreign, and opaque service checks remain. The reporting scope supplies the replacement lifetime. A cleanup failure propagates and cannot return a successful transfer or certify release. An oversized diagnostic admission still retires that owned subtree, then returns a finite denied admission with `ui.budget_exceeded`; it never substitutes an unguarded private cause. A pure callback, foreign root, ancestor, or self cannot request this transfer.

Unexpected cached-authority exceptions remain internal to their gate. The public `ui.disclosure_unavailable` refusal no longer chains the unexpected exception, which may contain private input. Authored typed policy reasons must still be nonprivate. A previously returned immutable value or exception cannot be recalled from its caller; the contract guards current library access and publications, not arbitrary Java references.

## Read-only developer inspection

See [read-only developer inspection](presentation-inspection.md#read-only-developer-inspection).

### Opt-in native inspection panel

See [opt-in native inspection panel](presentation-inspection.md#opt-in-native-inspection-panel).

## Subtree semantic roles

The API provides immutable `Views.theme(key, patch, content)` and `Views.themeDefaults(key, patch, content)` declarations. An override layer applies semantic roles to its subtree; component defaults fill otherwise unauthored roles. An inherited explicit choice, including zero or a transparent color, is not an absent value. `inherit(role)` keeps the inherited role, while `libraryDefault(role)` deliberately selects the library value. Duplicate operations for one role in the same `ThemePatch` refuse. Ordered nesting does not mutate parents or siblings, create a settings source, or grant service authority.

The mounted tree carries those role layers through components, branches, repeated rows, loading content, and field surfaces. The API admits transparent theme layers inside a viewport and forwards the height offer to its actual choice-list or preview leaf. Themed groups, nested viewports, and arbitrary widget factories remain outside that leaf admission. Native rows use their resolved theme for both measurement and controls. An action flow retains each control's local theme while its parent still owns group placement and spacing. Layer resolution checks the declaration's captured READ/lifetime admission before using cached role values, including when a public unavailable row retains an older node identity.

A nested `Views.hostEnvironment` read receives the resolved subtree role map and the actual host facts. Its body size remains the borrowed native host's body offer, not a fabricated child-frame measurement. Locale, direction, font-resource revision, motion availability, and native capabilities are copied from that host; a theme layer cannot manufacture them. While its captured READ/lifetime admission remains valid, the observation is empty before native attachment and after hide. The API binds that admission to the borrowed getter itself: READ withdrawal returns an unavailable observation immediately; retirement still refuses access to the ended scope. A detached complete host-facts value is authoritative for its supplied role values. Neither lookup nor formatting opens another source or performs an operation.

## Ordered padding

The API provides `Views.padding(key, edges, content)` with immutable `UiLayout.Insets(top, right, bottom, left)`. These are physical logical-GUI-unit edges, each from zero through 1,024; they do not silently flip with language direction. Padding is a distinct measured wrapper. `Padding(Frame(content))` and `Frame(Padding(content))` keep their declared order, and each edge participates once in the child proposal, intrinsic width offer, placement, and resulting scroll extent. Existing `Frame` and `HeightFrame` record shapes remain unchanged.

The neutral `UiLayout.padding` plan uses the child's measured minimum width. Horizontal spacing that cannot fit returns `PaddingRefused` instead of reducing the declared edges. The host projects local, recoverable feedback, excludes that subtree's controls from native traversal, and omits its hidden authored text from current reading. Widening the offer can recover the same mounted child state. Vertical excess contributes to ordinary scrolling. Measurement creates no owner operation, source read, or native input receipt.

Padding is not transparent leaf admission. Wrap a viewport or an entire action flow with padding; use measured row cells for independently padded actions. A padding-wrapped control is not an intrinsic `Actions` part, and a padding-wrapped group cannot masquerade as a direct viewport leaf. Theme layers remain the explicitly transparent wrappers at those boundaries. Packaged native initial/reopen pairs now qualify ordinary query/action geometry, local refusal, focus/input recovery, and cached-refusal READ withdrawal on all four targets. Exact scope and remaining clip/background/semantics, graphics, budget, and broader consumer work are recorded in [verification](verification.md#qualification-scope).

## Decorative backgrounds

The API provides `Views.background(key, colorRole, content)`. The role must be a `ThemeValues.Role` color; resolve it at the background's own position in the scoped theme path. Put a theme outside the background to affect its paint. An inner theme affects its own descendants. An ARGB role remains an ARGB color rather than an implicit opaque RGB value.

This ordered wrapper paints a rectangle behind its original child over the wrapper's measured width and natural height. It does not change the child's offer, add padding, clip overflow, create a control, or contribute a reading entry. `Background(Padding(content))` includes the padding, while `Padding(Background(content))` leaves it outside the paint. Nested backgrounds paint parent before child; remeasurement and vertical alignment use the same retained geometry as controls. The existing host scroll clip still applies.

Painting checks the wrapper's current captured READ admission. A hidden or refused child contributes no descendant background geometry. This does not turn a decorative surface into an owner, effect, native resource, or focus target. Backgrounds are not transparent admission for intrinsic action or viewport parts; wrap the complete component or a measured cell instead. Packaged native initial/reopen pairs qualify opaque rectangular paint bounds, ordinary reflow/input, and withdrawal from visible cached geometry on all four targets. Exact scope and remaining work are recorded in [verification](verification.md#qualification-scope).

The API forwards the completed child's horizontal border box through those wrappers. A frame contributes its own measured width and alignment; padding includes its declared edges once; a background uses the resulting child position and width. Completing a container replaces its descendant width records, so an outer wrapper observes its immediate child. Provisional width records roll back with the existing layout slice when a browser or flexible column is measured again. This changes decoration geometry without replacing native controls, input, or vertical allocation. Qualification remains bounded to the actual cases in [verification](verification.md); the supplied wrappers retain their explicit rectangular contracts.

`UiStatusStamp` provides bounded immutable request/source identity, revision, and semantic state for cached status observations. `UiStatusStamp.key(id)` supplies a measured `UiReadKey`; it carries no operation handle, writer, or scheduling authority. The [mounted component host](components.md#polite-status-requests-and-explicit-focus-recovery) separately owns opt-in native requests and lifetime cleanup.

## Existing operations

`UiOperations.observe` adapts cached `OperationSnapshot` suppliers through a bounded result `UiReadKey<T>` and an actual READ/context check. It returns `UiRead<UiAsyncState<T>>`; result delivery, failure/refusal, and cancellation remain typed data. A request marked cancellation-requested remains pending until its real terminal observation. The current operation and any explicit previous completed result retain their identities, reports, and frozen result payloads. Current and previous data share the root's finite allowance. A cache hit still checks admission, and closing this read retires only UI references, not the service's request or worker. The callback contract permits cached reads only; it is not an IO sandbox for arbitrary Java suppliers. See [operation-backed loading](components.md#operation-backed-loading) for view policy and qualification.

## Owner-backed editing gestures

The API provides `UiGestures.owner(scope, source, type, command)` over an original non-settings owner. `source` is a same-root cached `UiRead<UiValueGesture.OwnedValue<S, V>>`, normally borrowed through `scope.observe`. Its `UiReadKey` freezes and bounds both the actual owner stamp `S` and accepted value `V`; equality includes the original target and revision. The stamp is owned data, not authority or a portable bookmark. This creates neither a settings document nor another accepted draft, history, persistence lane, or observation poller.

Begin retains that exact owned snapshot and current disclosure. Updates change only the bounded typed local proposal. The complete `ValueType<V>` codec admits scalar or structured proposals, so a time/value change can reach the owner as one edit. Retaining the original stamp/value also counts against the existing 16,384-byte gesture allowance and the root's aggregate allowance. A changed owner stamp or accepted value withdraws the old proposal, including an equal displayed value with a changed actual owner revision. Republished equivalent owned data preserves capture while retaining its original disclosure; it grants no new authority and cannot revive an observed denial. The capture key's equality must include the complete original stamp and value.

Commit invokes the supplied command once with `UiValueGesture.OwnerEdit<S, V>` containing the original stamp and final proposal. The owner must recheck the original target, source/revision, authority, and complete domain under its actual thread and locking rules before entering its history command. UI checks do not replace that final admission. Commands declare the finite cached dependencies used by availability; the gesture admits only those reads and refuses presentation writes during the check. The host publishes and refreshes changed cached inputs outside paint.

`COMMITTED` means the command returned `Applied`; it establishes no save or runtime-application result. A real pending operation remains `SUBMITTED`. An exception after command entry retains an incomplete `SUBMITTING` outcome and blocks automatic retry or cancellation-as-Undo. Cancel before entry discards only the proposal. Scope retirement ends old callbacks without cancelling an owner's entered operation or inventing rollback.

## Custom JSON input

The API provides `DraftEdit.SetCustomJson(text)` for an explicitly declared `ValueShape.Custom`. It replaces that value's opaque draft with exact JSON text, including invalid input. The original `ValueType` codec, snapshot policy, complete document validation, target/currentness checks, and editor history remain authoritative. The action cannot replace a declared scalar or record. Existing `SetRaw` keeps its scalar/reference meaning and existing command tags retain their order; the new wire tag is `custom_json`.

`FieldBinding.edits().invoke(new FieldEdit.Raw<>(text))` selects this action only for the binding's actual custom shape. It enters the original editor's guarded command and typing group; invalid text remains editable without becoming an accepted value. READ and edit permission remain separate, and editing never saves or applies. Typed replacement of an opaque custom value is not inferred from a codec because it could discard data retained only in the raw draft.

Native forms keep custom values unsupported unless the caller explicitly registers an inline control or field component. For multiline JSON, use `ClientFormOptions.withControl(path, ClientControlAdapter.customJson(visibleLines))` with 2–16 visible lines. The adapter reuses the existing native multiline buffer, caret, selection, scrolling, layout, admission, and retirement paths. `ClientControlAdapter.multiline(lines)` continues to require an actual text scalar. A custom field remains a leaf for catalog search; declaring it does not expose codec internals as editable child paths or catalog sections.

The shared command codec and native input allow 32,768 UTF-16 code units. Local draft and JSON limits remain separately declared and can refuse smaller inputs. Direct Java action construction does not enforce the wire allowance; it preserves exact input for the existing local draft admission. Oversized or invalid input is not silently truncated into a valid replacement. The packaged `CustomJsonEditing` example uses only the neutral public draft API; native and real consumer qualification have separate scope.

Saving uses the original owner's codec and source format and can acknowledge a normalized JSON representation. Exact JSON draft whitespace is distinct from persisted codec data. The native buffer retains exact input during editing; this adapter does not declare byte-preserving whole-file storage or replace the owner's serialization policy.

## Shared typed parameters

See [shared typed parameters](time-and-curves.md#shared-typed-parameters).

## Immutable time curves

See [immutable time curves](time-and-curves.md#immutable-time-curves).

## Finite lane snapshots

See [finite lane snapshots](time-lanes.md#finite-lane-snapshots).

### Controlled owner selection

See [controlled owner selection](time-lanes.md#controlled-owner-selection).

### Selected-point editing

See [selected-point editing](time-lanes.md#selected-point-editing).

### Controlled raw text

See [controlled raw text](time-lanes.md#controlled-raw-text).

### Guarded window navigation

See [guarded window navigation](time-lanes.md#guarded-window-navigation).

## Exact time coordinates

See [exact time coordinates](time-and-curves.md#exact-time-coordinates).

## Original transport observations and requests

See [original transport observations and requests](time-and-curves.md#original-transport-observations-and-requests).

## Limits and retirement

`UiLimits` bounds aggregate live scopes/depth, cells, derivations, dependency edges, close hooks, and encoded cached-state bytes for one root. Each `ViewStateKey` also retains its existing data/codec envelope. `usage()` reports these counts, with a final aggregate snapshot available after retirement. These are presentation-data accounting limits, not native/GPU allocations, arbitrary callback heap bounds, or a restriction on the legal document/catalogue domain.

Refusing a local replacement preserves its earlier value. A derivation that cannot fit its result reports `ui.budget_exceeded`; a later valid input can recover. Cross-root, closed, and duplicate dependency inputs refuse before admission. Structural/fatal construction failure removes only that contribution's admission.

Register `onRetire` before allocating owned work. The root installs one close hook in the actual host; the host's registration order stays intact. Internally, descendants retire first and hooks run in reverse registration order. All hooks are attempted, failure causes are retained, and old handles cannot write after retirement. Unregistering a hook does not execute it. Repeated close is inert. Existing graphics ledgers and release-completion services remain responsible for native resources; ending a state scope never certifies their release or refunds uncertain resources.

The kernel tests exercise batched dependency propagation/recovery, invalid/oversized input preservation, undeclared reads/pure writes, thread/lifetime checks, cross-root refusal, child replacement, failed construction, cleanup ordering/failure, and actual host closure during computation. The common client-context tests run in all four native target test classpaths. Actual mounted-component/native qualification remains separate.

## Verification

[Verification](verification.md#gestures-and-controlled-text) records model, native binding, and original-owner interaction evidence. Test the actual source stamp, READ/readiness withdrawal, validation, entered outcomes, capture, and cleanup when changing a binding.
