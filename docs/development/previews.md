# Preview preparation

The [planned preview composition and changing-pose contract](../design/preview-composition.md) specifies independently admitted source branches, reusable frame submission, and a small semantic description. Those extensions are not implemented by the APIs described here. Prepare graphics from an explicit captured input, then display them through an owned graphics host. This guide covers capture, scheduling, budgets, and retirement. Use [rendering adapters](preview-rendering.md) for frozen data and native contributions, or [mounted preview controls](component-previews.md) for component wiring. A preview does not save or apply the settings it displays.

Prepare previews from an explicit draft, read-only audition, or loaded resource. Bind the actual provider and finite limits to a shared graphics host, then mount the controller's content. [Construction and lifecycle](../design/presentation-api.md) connects input capture, native use, and retirement.

## Caller-owned graphics lifetime

`ClientViewContext.openGraphics(limits, maximumViews, editors)` opens an explicit independent graphics lane without creating a workflow. Borrow a native-thread `OwnerContext` and supply the actual retained `ClientEditor` identities. The host copies at most 32 distinct open editors; mutating the supplied list cannot change admission. The existing limits admit between 1 and 16 views. Each host has its own aggregate allowance, so callers must account for every host they open rather than treating separate hosts as one shared budget.

Use an empty editor list with `openLoaded(provider)` for loaded-resource inspection. It does not manufacture a document or grant draft capture. A draft view still captures through its admitted editor's original form and actions; the same pending-input, revision, validation, source, and READ checks apply. Admission does not prepare a preview or save a draft.

The host reserves an owner-close hook before subscribing to native updates. Explicit `close()` unregisters that hook and retires its own views and preparation interests; it does not close the borrowed editors, sources, or context. Closing the owner context also closes the host. Entered provider work must still drain, and late results cannot revive a closed view. The caller owns closing each retained editor at the end of its actual editing lifetime. Use one host when multiple views must share one bounded preparation lane.

Explicitly cancelling queued preparation completes that request as `CANCELLED`; replacing queued preparation completes the replaced request as `STALE`. Neither outcome means an earlier entered provider has stopped. Its copied input and native resources remain charged until their actual users drain. Cancelling entered preparation reports `CANCELLING` until its operation finishes. The mounted controller also permits cancellation during its automatic debounce window, before provider entry; idle or ready output alone does not enable Cancel.

While an accepted automatic update is pending, the controller reports that pending demand without repeating the previous host's `preview.stale` instruction to prepare again. The host retains its original report, and the controller preserves other diagnostics. Cancelling the pending demand restores its explicit cancellation feedback; a stale preview without an automatic replacement still explains the need to prepare again.

An ordinarily hidden picker has a suspended presentation until its visible attachment re-admits. The preview waits for that admission without treating suspension as source or READ loss. Returning alone does not prepare work; a new resolved inspection may activate the opted-in automatic audition. Actual source staleness, READ denial, or changed resources still invalidate the old output and require explicit preparation after recovery.

The API distinguishes a running or draining reference inspection from an unresolved selection. `PreviewController.Phase.WAITING_INSPECTION` reports that dependency without inventing a preview request. `State.pending()` continues to identify automatic debounce demand; it does not identify the picker's lookup work. Prepare is unavailable with `preview.reference_pending` until the current inspection finishes. A direct command that cannot prepare returns a refusal rather than a successful no-op. Actual host work and its resource/cancellation state remain separate, and real unresolved, unavailable, or denied inputs retain their refusal paths. This is implemented behavior.

A graphics host owns preparation and resource accounting; the screen or component mount owns presentation and input.

## Capture the actual draft

Call `ClientEditor.capturePreview(entryPoint, expectedDraftRevision)` on the client thread. It uses the same retained form and `DocumentActions` as editing and saving. Unaccepted native input, pending native edits, unavailable sources, and an old revision refuse capture. The underlying actor performs complete validation and checks actual READ authority before and after preparation. Capture neither saves nor applies values, and it does not require WRITE authority or approval of a save review.

`ClientPreviewCapture.sourceOperation()` exposes the actual backend inspection receipt. Its `completion()` yields `DraftPreviewInput` only after client-thread input and cached reference identity checks. A completed backend inspection does not guarantee successful native delivery. Keep these observations distinct. Closing the editor abandons delivery; cancellation requests do not prove that entered backend work stopped.

`DraftPreviewInput` contains the complete snapshot-policy-frozen candidate, provenance, observed reference stamps, and a `PreviewInputStamp`. The latter identifies both the accepted draft revision and native input epoch. Reflow or caret movement alone does not edit that epoch. A captured reference stamp is an observation, not permission to read its source. Domain providers must capture and recheck their actual resource generation separately; a resource name or human revision string cannot establish freshness.

### Read-only reference audition capture

The graphics host captures both drafts and auditions through bounded copied-input leases. `DocumentActions.captureGraphicDraft` and `ClientEditor.captureGraphicDraft` expose a `DraftGraphicCapture`: its operation receipt contains only revision, content digest/size, and charged-byte metadata. The complete validated candidate is available through an owner-admitted counted borrow. Closing the capture prevents new borrows; entered backend work and provider uses keep their charge until actual drain. This shares the audition service's eight live capture slots, input aggregate, owner, and executors. The older `capturePreview` inspection API still returns its full preflight result and is not the graphics host's retained-input path.

Admission occurs after bounded draft rendering and before complete candidate decoding or owner preparation. An audition first admits its base, then atomically grows that same allocation before copying the transformed candidate and metadata. Charges count known serialized input and declared metadata, not total JVM allocation. Invalid bounded rendering refuses before admission. Invalid decoded or backend-validated candidates release their charge only when the actual operation terminates. No entered work is abandoned on cancellation.

The neutral core also exposes `CapturedGraphicInput<T>` with distinct `DraftPreviewInput<T>` and `AuditionPreviewInput<T>` data. An audition keeps its actual base `PreviewInputStamp`, exact field/type, inspected source stamp/key, role, versioned transformation, and resulting content digest. `GraphicRequest.Stamp` carries that basis; its six-argument constructor still means DRAFT. `GraphicRequest.input()` retains the original draft-only type, while `CapturedGraphicRequest` carries the input sum. Its `asDraft()` bridge refuses an audition instead of substituting its base; mismatching input and basis is refused. Loaded resources retain their separate kind. These data objects describe input, not authority.

`ReferenceSelection.auditionFromBrowser` borrows an actual inspected, resolved browser and declared reference field. `DocumentActions.captureAudition` lazily admits an optional bounded READ operation scope on the existing owner/worker executors. Baseline document construction does not create that scope or require another definition slot. Its metadata appears in the same document operation lookup/history, and active capture participates in pending-work observations. It first preflights the complete base, applies the selected key through the field's declared codec to an ephemeral draft, validates the complete transformed definition, and calls the actual owner's read-authorized preparation. It rechecks the base revision, READ, source generation, and inspection epoch before delivery. No edit, write, file initialization, reload, submission, or proposal escapes this path. Resolved-empty choices remain valid; an invalid base cannot be repaired implicitly by an overlay.

Use a dedicated aggregate `GraphicLedger.inputs(limits)`. Its copied-input charge covers the serialized base and transformed UTF-8 payloads, plus encoded basis metadata and a bounded accounting envelope, before allocating the transformed candidate. This is known payload accounting, not a total heap measurement. Ordinary base preflight remains subject to the actual document/backend limits. Capture history retains only an `AuditionCapture.Receipt`; the copied candidate belongs to its explicit lease. Await `completion()`, then acquire `borrow()` on the owner thread before entering a provider. Close each counted use only after its actual consumer drains. Closing the capture, editor, or context prevents new borrows but cannot refund an outstanding operation or entered use. Eight pending/ready/retiring captures per document and sixteen simultaneous borrows per capture are admitted; excess requests are explicitly refused.

A shared `ReferencePicker.audition(role)` borrows its admitted inspection for one declared role without accepting the field, searching, or resolving another value. Its scope and actual browser still control lifetime/currentness. `view.request(subject, audition)` performs the native input preflight, backend capture, client-thread input/reference recheck, and counted borrow before entering an opt-in provider. All later preparation/publication checks retain the full typed basis and current source. Hidden/replaced/closed requests still use the host's existing single entered lane and latest pending replacement. A cancelled predecessor must drain before replacement enters. `host.retainedInput()` exposes its workflow aggregate copied payload, separate from scene and native ledgers.

Existing `ClientGraphicProvider` implementations remain DRAFT_ONLY, with their original `prepare(GraphicRequest, work)` and draft input accessor. The host's `prepareCaptured` bridge sends genuine drafts to that method and refuses auditions with `preview.audition_unsupported` before capture/provider entry. A `ClientCapturedGraphicProvider` explicitly opts into DRAFT_AND_AUDITION and implements the typed preparation method. It receives the complete alternate candidate plus its attributable base; no wrapper relabels one as the other. `ClientEditor.captureAudition` exposes the guarded source operation for selective callers; backend completion alone is not native delivery, so those callers must revalidate native input before borrowing/publishing. The shared host supplies that orchestration.

Camera changes belong to the view, independently of a captured candidate. Explicit orbit/zoom/reset persists through later preparation; reset uses the latest prepared default. Source READ loss immediately withholds current facts/basis and retires output. The actual structured source refusal remains in public status, preparation, and viewport narration; a generic stale message is used only when currentness supplies no more specific report. Permission restoration alone does not reprepare. Automatic subject demand uses its declared controller policy; source recovery alone does not activate preparation.

## Camera navigation

`GraphicCamera` supplies immutable orbit, screen-space pan, bounded fit-relative zoom, cursor-centered `zoomAt`, and `framed` operations. `ClientGraphicHost.View` remains the sole camera owner and exposes those changes without another document, subject capture, history writer, or renderer. Frame centers the normalized subject and restores fit zoom while keeping its viewing angle; Reset restores the latest prepared camera. Cursor coordinates must describe the actual clipped raster, including image-budget fitting, rather than the larger logical widget.

The native host supplies scoped native capture and explicit caller-owned forwarding with `ClientInputCaptures.dragCaptured`, `releaseCaptured`, `cancelCaptured`, and synchronous `reflow`. `NativeFormScreen` supplies those routes automatically. Composed previews display the shared navigation instructions; selective caller layouts can place `ClientGraphicHost.navigationHelp()` beside their viewport. [Verification](verification.md) records the separate native navigation and source/focus-withdrawal scopes. Animation needs its own admitted evaluator and lifecycle; camera movement is view navigation.

## Frozen graphics data

See [frozen graphics data](preview-rendering.md#frozen-graphics-data).

## Private mesh adapter

See [private mesh adapter](preview-rendering.md#private-mesh-adapter).

## Typed native contributions

See [typed native contributions](preview-rendering.md#typed-native-contributions).

### Static block states

See [static block states](preview-rendering.md#static-block-states).

## Hosted preparation

Obtain the host with `workflow.graphics(limits, maximumViews)`. The workflow fixes this explicit aggregate budget and view bound once, across both source kinds. Opening a view alone does not prepare it.

### Loaded resources

`host.openLoaded(provider)` opens a read-only loaded-resource view without admitting a settings document. `ClientLoadedGraphicProvider<S>` receives a `LoadedGraphicRequest<S>` under the workflow's actual READ operation and context. It receives no edited settings, fabricated draft revision, or write capability. `ClientGraphicProvider<T, S>` retains its separate complete-draft capture and native-input guards. Both kinds use the same bounded lane, worker/native stages, ledgers, visibility, cancellation, and actual-use retirement.

`GraphicSourceStamp` distinguishes `DRAFT`, `AUDITION`, and `LOADED`. The host admits AUDITION only for explicitly opted-in captured-input providers, as described above. The existing `GraphicRequest.Stamp` retains its exact `PreviewInputStamp`; `LoadedGraphicRequest.Stamp` carries the actual loaded resource identity instead. `GraphicSceneData`, `PreparedGraphic`, and host results expose that common source stamp. A caller inspecting draft-only data must check DRAFT and the actual `DraftPreviewInput` variant; the shared input-stamp class also describes auditions. A loaded image is never evidence that edited settings compiled or applied.

`ClientLoadedGraphics.textures(limits, metadataLimits)` prepares one exact local PNG resource from the loaded client packs. It reads bounded image bytes and metadata from the same contributing pack, closes its streams, and uses the shared still decoder and native allocation ledger. The first declared frame is fitted at its own aspect ratio, with nearest filtering, alpha, and unlit reference presentation. Missing assets are Unavailable; malformed data and budget exhaustion remain explicit failures or refusals. It neither browses a filesystem nor accepts remote URLs.

The client-only reload adapter observes the actual Minecraft resource manager, before replacement and after its real completion. Start, completion, and closure change the snapshot identity even when the human revision text is unchanged. Late completion cannot make a newer reload ready. Separate server-data or mod-owned managers do not change this source. Reload retires old images; returning to a view does not prepare another image automatically. A failed or unfinished reload keeps resources unavailable.

`ClientLoadedGraphics.sprites(limits)` captures a loaded GUI or block-atlas sprite through a `ClientSpriteSubject`. Its explicit `sourceFrame` is a zero-based physical frame in the retained source strip, not the atlas animation's current or first declared frame. A source-frame choice never advances or changes the game's animation. The client stage borrows the actual atlas image only long enough to copy its complete bounded RGBA strip to owned heap pixels; it neither closes nor mutates that image. Worker preparation crops the selected frame and preserves its colors and aspect through the same private mesh adapter. No game-owned sprite or image enters the prepared result. Missing atlas entries are Unavailable rather than an implicit missing-texture preview. Invalid frame choices and capture/output allowances refuse explicitly. The input-byte allowance covers the complete copied strip; the frame has the usual separate output/pixel admission. Capturing native atlas pixels is an explicit client-stage cost; rendering and search never repeat it.

`ClientViewContent.LoadedGraphic<S>` adds a shared loaded-image slot to an authored custom body. Supply a readable title/help, the typed provider and frozen subject, and the workflow's explicit aggregate limits/view bound. It admits no editor and performs no preparation during projection. **Prepare loaded image** is explicit; camera controls change only the view. **Show loaded image** focuses and reveals the current native viewport after dispatch. Unchanged slots survive ordinary custom-state refresh/reflow; replaced, removed, hidden, and closed slots retire their actual interests. Cancel is enabled only for queued or entered preparation; camera changes require a ready image. Image details retain preparation status, current versus earlier image provenance, resource/context/request identity, actual failure cause, and source facts. Inspecting those cached observations does not prepare, retry, read files, or save. Custom bodies without an active document do not show a misleading prompt to edit settings. A draft catalogue task continues to use `ClientTaskGraphic`, with its actual document input.

For example, create a provider once in an admitted custom-view factory, then return a cached declaration from its projection:

See the [complete maintained example](../../examples/platform/src/main/java/example/reform/platform/PlatformLoadedGraphicChecks.java) for construction, imports, and the actual host/service bindings.

The declaration is a loaded-resource view. To preview edited profile output, use the actual document provider instead.

### Draft providers

Open a draft view with `host.open(workflow.editor(definition), provider)`, using the exact retained owner definition. This does not load another editor, prepare a subject, or grant READ permission.

`ClientGraphicProvider<T, S>` supplies a stable provider ID, a `ValueType<S>` for bounded selection parameters, explicit limits, a cheap actual `ReferenceStamp` for its resources, and a preparation function. Its legacy request contains the complete separately captured `DraftPreviewInput<T>`; do not serialize the full document or texture payload into `S`. Selection parameters use the existing operation input admission. The provider composes `ClientGraphicWork.onWorker` and `onClient` stages rather than waiting for a worker result on the client thread. Native stages prepare detached model data; private GPU allocation stays with the host. Each stage must close its own transient resources before returning detached data.

`GraphicScenePreparation` is the provider's CPU/native-data outcome. Ready contains frozen `GraphicSceneData`: exact request stamps, mesh/texture bindings, default camera, and bounded descriptive facts. It has no GPU lease. The host checks the complete identity and provider allowance again before native preparation. Known UTF-8 fact payload counts with geometry and pixels against output admission.

`view.request(subject)` explicitly requests preparation. One expensive request enters at a time per workflow; each viewport retains only its latest pending request. A replaced pending attempt has no invented operation handle. Once entered, its `Attempt.operation()` is the actual `OperationScope` handle. Cancellation does not release the lane until entered work is terminal. Provider child ledgers narrow their limits while sharing atomic reservations with the workflow parent, including native work still retiring. Retained scene output has a separate aggregate payload counter.

The operation receipt and `Attempt.completion()` retain only bounded result metadata. They do not retain decoded scene payload or a GPU lease. `view.preparation()` separately exposes the current native `GraphicPreparation`; only Ready contains a `PreparedGraphic` lease. Its `close()` revokes new drawing, while `releaseCompletion()` reports actual release success or failure later. Cleanup does not depend on an open editor executor. Inspect the returned state rather than treating future completion alone as proof of successful release.

A native draw can still refuse after CPU and GPU preparation, for example when the measured framebuffer exceeds its native allowance. The hosted viewport retains that `PolicyRefusal` report and exposes Refused, including the specific budget cause, then retires its native lease through the same tracked cleanup path. Other draw exceptions remain Failed with their actual cause. Neither outcome implicitly retries preparation; admitted preparation metadata is not proof that a later draw succeeded.

The host observes each actual release completion even after the view closes or loses its current graphic interest. A failed release retains the uncertain output charge, exposes `preview.release_failed` in the view snapshot, and records its actual cause through `releaseFailure()` and `releaseFailureCount()`. Synchronous and deferred failure paths count the same lease once. A cleanup issue remains available separately from the current preparation outcome: an older lease cannot replace a newer request's result or reopen a closed view. Inspection does not retry native destruction or require restoring editor authority.

Draft, native-input, permission, or resource-identity changes prevent old native submission and cancel obsolete preparation. Hiding or closing a view does the same. Showing it again does not silently prepare, save, or reload anything. The prior result's bounded facts and provenance can remain available as historical information while its status is Stale. No result with another view/request/source stamp can mount.

Use authored loaded-resource slots or registered draft tasks to retain the same host, preparation lane, and accounting. A viewport widget does not replace that orchestration.

## Isolated native chest references

See [isolated native chest references](preview-rendering.md#isolated-native-chest-references).

## Curated native animal references

See [curated native animal references](preview-rendering.md#curated-native-animal-references).

## Native ownership

`RenderLifetime` separates a view's interest from outstanding native uses. Closing it prevents new uses; resources release only after every acquired use retires. Release entry, successful completion, and failure are separate observations. A failed partial release is retained rather than retried as if nothing happened.

Only an adapter's actual native consumption or GPU completion can retire a use. A timer, a screen close, or a similarly named game frame callback is insufficient. The 26.3 renderer's extraction and deferred submission differ from 1.21.1 drawing. Each binding must also drain or reconcile its uses before its actual renderer or device shuts down. Core lifetime tests do not establish that native binding.
