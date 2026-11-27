# Scoped presentation state

Post-release development adds `UiStatusStamp`: bounded immutable request/source identity, revision, and semantic state for cached status observations. `UiStatusStamp.key(id)` supplies a measured `UiReadKey`; it carries no operation handle, writer, or scheduling authority. The [mounted component host](components.md#polite-status-requests-and-explicit-focus-recovery) separately owns opt-in native requests and lifetime cleanup.

The revised 0.4 development line adds a bounded presentation-state kernel in `design.inherent.reform.presentation.ui`. It can borrow an existing `OwnerContext` directly or open through `ClientViewContext.openScope(UiLimits)`. Neither entry creates a document, editing actor, workspace, worker pool, file, or graphics device. The caller's actual thread and lifetime checks remain authoritative.

This is the state/lifetime foundation, not the completed semantic component runtime. [Mounted components](components.md), owner-backed field bindings, and shared picker surfaces build on this kernel; their implemented and qualified scope is documented separately. The complete [semantic design](../design/semantic-ui/README.md) remains in progress. Source compilation and headless tests do not establish native input or rendering qualification.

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

`UiRead.snapshot()` returns the cached revision-qualified observation without evaluating a projection or polling an observation getter. In post-release development, an attached disclosure lease can perform bounded cached authority checks and return `Unavailable` immediately. `UiObservation.value()` restores an owned bounded value through the declared `ViewStateKey`; it can fail for unavailable data and is not a paint-time decoding recommendation. Native component integration must cache its presentation projection before rendering. Null/default/false is never substituted for unavailability.

`refreshObservation(read)` polls one already admitted cached-source observation from the same kernel, outside pure projection or paint. It rejects local/derived reads, foreign kernels, and closed sources. This uses the existing publication, aggregate payload accounting, and dependent invalidation path; it creates no source or scheduler. A service can publish or refuse a newly prepared UI snapshot before returning from its update without polling unrelated fields. `refreshObservations()` remains the host's batch polling boundary.

Derivations declare distinct live reads from the same root. They recompute in dependency order after accepted changes, once per batched update, and propagate unavailable inputs without invoking downstream computation. A projection failure retains its actual local cause and report. Reading undeclared inputs or writing through the state/scope APIs in a pure computation refuses. This protects these services, not arbitrary trusted Java code or a foreign library's IO.

`UiRead.evaluationFailure()` exposes cached presentation-evaluation failure separately from an expected unavailable source or a failed operation carried as ordinary data. Kernel reads enforce the same lifetime, thread, and declared-dependency checks for this metadata as for `snapshot()`. Derivations and borrowed observations propagate it without replacing the original cause; a successful observation clears it. Expected source refusals and typed unavailable observations do not acquire an evaluation-failure marker merely because they have a cause. This additive metadata is in the post-release development line, not public 0.4.0.

`update` batches invalidation, not document transactions. If an event performs an accepted local change and later throws, the accepted change remains and dependents refresh. Local presentation cells never become a second document draft or save path. External domain observations and owner-backed field bindings require their own admitted adapters.

## Captured disclosure leases

The post-release development kernel provides `UiDisclosure` and additive `UiRead.disclosure()` metadata. It implements the [captured disclosure contract](../design/semantic-ui/kernel.md#cached-data-and-current-disclosure). Post-release service and mounted-host integration is version-attributed in [verification](verification.md#post-release-development-captured-disclosure-foundation); public 0.4.0 does not contain these changes.

A service-backed observation returns the exact lease belonging to its current cached publication. Its `snapshot()` and `disclosure()` must describe the same admitted value on one owner-thread update. Bind the actual admitted service/input in that lease, rather than following a mutable pointer to a newer source. `scope.captureDisclosure(actualAdmission::requireCurrent)` includes the presentation lifetime and refuses writes to this kernel while checking. The callback may inspect only cached READ/currentness and must not read a source, run validation, resolve a reference, submit an operation, or dispose resources. This is a trusted extension contract, not a Java IO sandbox. Local presentation data has no additional permission service.

Borrowed observations retain these leases. Derivations inherit the exact transitive input leases even when equal projected text has a new admission. `scope.captureDisclosure(List.of(reads))` captures a host's declared inputs and lifetime during update. `UiDisclosure.all(inputs, maximumChecks)` flattens and deduplicates the checks at publication; it refuses excess admission. The kernel bounds its flattened vectors using the existing finite scope, state, and dependency allowances. This bounds check counts, not the JVM heap size or the work inside an arbitrary trusted callback.

Failure reports and evaluation causes also retain their input admission. `evaluationFailure()` withholds its cached diagnostic while disclosure is denied; it does not expose a private cause just because evaluation failed. Observation-getter exceptions use the service's publication lease. If that metadata itself cannot be admitted, exposure fails closed while the original observation cause remains internal. Actual policy refusals, including disclosure-budget exhaustion, keep their typed reason. Excess vectors refuse before invoking their checks. Retirement propagates the already withdrawn, nonprivate unavailable state rather than inventing a retryable evaluation failure for a closed dependency.

Built-in field observations bind the actual document READ admission and renew publication metadata with its draft revision. An ordinary edit changes cached data, not document READ authority; exact edit and preview-effect stamps remain separately enforced. Pickers and ID suggestions bind their admitted reference browser, while preview captions bind their actual draft or read-only audition. A new selection or draft edit is distinct from restored READ access: normal automatic policy may process a new input, but restoration alone cannot revive old private output or schedule its replacement. Public refusal feedback can remain available after source facts are withdrawn; `Available` for that feedback does not mean the private catalogue is available. Typed cached authority refusals must carry nonprivate policy reasons. Private value or evaluation diagnostics retain their actual publication admission. Picker-local query text, caret, and selection use document READ rather than catalogue READ; an unavailable document never exposes them through a safe-feedback packet.

The mounted host retains disclosure per contribution, including inherited selectors, repeated rows, disclosure content, and loading results. READ loss removes that contribution's exposed text and controls while independent branches and local state remain. Cleanup and resource withdrawal happen during normal update, outside pure projection, paint, or reading. The mounted host drains a latched withdrawal on the normal exit path even when a sibling projection fails. Cleanup attempts continue through owned siblings; errors remain accounted and cannot turn into successful release or automatic resumption. Scoped disclosure keeps its trigger and actual retained content scope; no new content factory is required solely because access was denied. A retained row callback checks its original lease, so readmission of the same logical row cannot authorize an old callback.

The field-owned completion popup carries both its native input admission and its actual suggestion publication. Copied popup titles, feedback, active-descendant narration, drawing, and choice activation check that captured lease. These checks neither query suggestions nor replace the native edit buffer. Its buffer disclosure binds READ and the actual mounted native control; the replacement command separately compares the exact draft, buffer, caret, and selection stamp. A newer draft is not by itself loss of permission to read the retained native buffer. Arbitrary copied strings have no inferred private provenance: extension authors must declare the actual reads supplying dynamic content. Guarded kernel evaluation metadata does not establish that a custom error fallback copying a cause into a literal has retained that cause's admission.

A host retains the captured lease with its committed text/widgets and checks `allowed()` before each exposure or activation. It does not call the source getter or rebuild the component there. Denial latches and retains its actual refusal/cause; restoring the predicate cannot authorize an old publication. The host must also check the lease when no new data read has occurred. The first denied `snapshot()` latches one unavailable observation with a new revision, without recomputing projections, invalidating the graph, or refunding retained payload bytes. Later reads return that same denied observation. A normal update subsequently withdraws the cached data and propagates unavailability. A genuinely readmitted publication gets a new lease; old leases stay denied. Scope closure denies already captured leases. A wrong-thread check refuses before running or poisoning the admission.

The lease does not cancel a worker, release native use, or declare successful cleanup. Those remain actual service/controller responsibilities at the normal update boundary. Previously returned immutable snapshots cannot be recalled. No claim is made that a current native host already checks every exposure; native integration and red-to-green qualification are the next required work.

## Existing operations

`UiOperations.observe` adapts cached `OperationSnapshot` suppliers through a bounded result `UiReadKey<T>` and an actual READ/context check. It returns `UiRead<UiAsyncState<T>>`; result delivery, failure/refusal, and cancellation remain typed data. A request marked cancellation-requested remains pending until its real terminal observation. The current operation and any explicit previous completed result retain their identities, reports, and frozen result payloads. Current and previous data share the root's finite allowance. A cache hit still checks admission, and closing this read retires only UI references, not the service's request or worker. The callback contract permits cached reads only; it is not an IO sandbox for arbitrary Java suppliers. See [operation-backed loading](components.md#operation-backed-loading) for view policy and qualification.

## Limits and retirement

`UiLimits` bounds aggregate live scopes/depth, cells, derivations, dependency edges, close hooks, and encoded cached-state bytes for one root. Each `ViewStateKey` also retains its existing data/codec envelope. `usage()` reports these counts, with a final aggregate snapshot available after retirement. These are presentation-data accounting limits, not native/GPU allocations, arbitrary callback heap bounds, or a restriction on the legal document/catalogue domain.

Refusing a local replacement preserves its earlier value. A derivation that cannot fit its result reports `ui.budget_exceeded`; a later valid input can recover. Cross-root, closed, and duplicate dependency inputs refuse before admission. Structural/fatal construction failure removes only that contribution's admission.

Register `onRetire` before allocating owned work. The root installs one close hook in the actual host; the host's registration order stays intact. Internally, descendants retire first and hooks run in reverse registration order. All hooks are attempted, failure causes are retained, and old handles cannot write after retirement. Unregistering a hook does not execute it. Repeated close is inert. Existing graphics ledgers and release-completion services remain responsible for native resources; ending a state scope never certifies their release or refunds uncertain resources.

The kernel tests exercise batched dependency propagation/recovery, invalid/oversized input preservation, undeclared reads/pure writes, thread/lifetime checks, cross-root refusal, child replacement, failed construction, cleanup ordering/failure, and actual host closure during computation. The common client-context tests run in all four native target test classpaths. Actual mounted-component/native qualification remains separate.
