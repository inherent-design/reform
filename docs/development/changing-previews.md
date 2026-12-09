# Compare sources and submit changing poses

Use `PreviewController.composition` when a loaded or applied baseline must remain usable independently of an edited candidate. Both branches borrow the same subject form, camera, graphics host, and aggregate allowance. The candidate retains the actual editor's complete validation, native-input, reference, and READ checks. An invalid candidate does not authorize defaults or a dummy editor.

[ComposedPreviewExample](../../examples/platform/src/main/java/example/reform/platform/ComposedPreviewExample.java) contains complete component recipes for resource-only and real-settings paths, plus grouped frame submission. These are advanced component factories, not loader entry points: supply an existing scope, the original subject form, and real providers. Follow [screen construction](first-screen.md) and [preview preparation](previews.md) for their surrounding services. [Verification](verification.md#graphics-composition) owns tested inputs and limits.

The explicit `PreviewPresentation` construction methods require the 0.8 API. Use the matching source/artifact packet; public 0.7 uses the earlier helpers. [Migration](../migration.md#preview-presentation-api) lists the source changes. No stored-data migration follows from this presentation change.

## Declare sources and mount once

1. Admit the real host budget and interests. A workflow uses its existing `graphics(limits, 2)`; a document-free caller can use `ClientViewContext.openGraphics(limits, maximumViews, editors)` with an empty editor list. Do not open another host to evade its view or payload allowance.
2. Declare the baseline with `PreviewSource.loaded(actualLoadedProvider)`. The provider captures the actual applied/loaded generation, not the newest saved file. Declare a candidate with `PreviewSource.draft(originalEditor, actualProvider)`. Their subject type must be the exact type of the one `SubjectForms.Form`.
3. Assign stable branch keys, readable titles, and BASELINE/CANDIDATE roles. Choose EXPLICIT preparation or WHEN_READY_ONCE deliberately. The latter permits initial preparation once per visible admission, not a loop after an admitted failure. Transient native-input refusal before that initial admission retains the declared demand; source/READ recovery and retries after admitted failure remain explicit. The [entry contract](../design/preview-composition.md) defines those boundaries. A new loaded generation can schedule its declared baseline replacement.
4. Mount `composition.content(presentation)` once with an immutable `PreviewPresentation`. It includes subject controls, panes, one camera action set, and the shared navigation list. `Views.preview(key, composition, presentation)` mounts just the pane group for an authored surrounding layout; it does not add subject or camera controls.
5. Observe `composition.state()` for bounded branch phase, visibility, provenance, facts, and phase metadata. Prepare/cancel commands target the declared branch key. Failures and privacy still belong to their original source. Presentation unavailability is not permission to mutate the settings.

Static `Ready` contributions remain static. A composition does not turn a fixed graphic or native model adapter into an animation capability. Existing single-editor, loaded-view, and audition entries remain supported through the original machinery. For typed picker/audition setup, the three-argument draft factory configures that same typed controller once; it creates no alternate draft or preparation lane.

For an inline settings comparison, `FormBuilder.custom(section, key, factory)` supplies the original editor to a companion component while the actual form continues to update. An auxiliary caller host must preserve that form's native-input acknowledgment as well as its actor lifetime. A completed actor edit alone does not authorize a capture while retained native input remains unsynchronized; repair or settle that input through its original form.

Commands that inspect preview currentness must declare every cached read they use. In particular, checking a subject-backed request can read the original `subject.presentation()` as well as its value and the composition state. Include that presentation dependency in the original command; a ready port count does not grant currentness admission. This also lets a projected drag invalidate old requests without changing the accepted subject.

## Choose presentation before mounting

Start with `PreviewPresentation.standard()`. `withLayout(PaneLayout.STACKED)` keeps the original panes in authored vertical order. AUTOMATIC places them beside each other only when their measured content fits, then stacks the same retained leaves when space becomes limited. `withViewportHeight(heightOffer)` supplies a finite logical height for each viewport; it changes neither camera zoom nor subject scale. `withMotion(hostMotion)` accepts the host's existing `UiHostEnvironment.Motion` policy. REDUCED uses a stationary loading mark; the standard declaration uses NORMAL without querying the operating system.

Choose the declaration before mounting. Responsive geometry and authored outer containers borrow the same controller, interests, subjects, camera, and frame ports. Do not remount a second copy to switch layout or retain two declarations as live viewport hosts. Reflow alone starts no preparation. A finite height may still require scrolling; a synchronized draw claim requires both actual panes to have drawn, not merely both frame ports having installed a phase.

## Choose sections and place shared controls

`PreviewPresentation.standard()` selects every optional `Section`: SUBJECT_CONTROLS, CAMERA_ACTIONS, NAVIGATION_HELP, TITLE, and PREPARATION_ACTIONS. Use `withSections(Set.of(...))` to replace that selection before mounting. The declaration copies the set; changing the original collection cannot change the mounted content. An empty set omits all optional sections. Layout, viewport height, and motion remain independent.

Both the single controller and composition expose `subjectControls()`, `cameraControls()`, and `navigationHelp()` as separate content. These borrow the original subject and guarded camera commands. Place them once around the pane group when the full `content(presentation)` arrangement does not suit the screen. `ComposedPreviewExample.customContent` shows that arrangement. Do not mount full content alongside its pieces, duplicate a subject form, or reconstruct camera ownership through a raw setter. Pane-only helpers use only TITLE and PREPARATION_ACTIONS; the three shared selections affect full content. TITLE controls the full helper's heading and pane headings, while native viewport names and role narration remain intact.

Required status and failure details are not optional sections. Empty selection retains them beside the viewport, including invalid candidates, unavailable sources, and source/privacy withdrawal. The bounded standalone viewport's image-allowance notice also remains. Omitting navigation help changes visual placement, not keyboard interaction or viewport narration. Reflow retains the same mounted content.

Omitting preparation buttons starts no work and changes no preparation policy. If a branch needs manual preparation or cancellation, provide its original `prepare(branch)`/`cancel(branch)` commands in an accessible location. Independent controllers expose `prepare()`/`cancel()`. The separate camera content retains the same readiness, currentness, and retirement guards.

## Keep unresolved loading quiet

Each native viewport owns one monotonic visible loading episode across debounce, inspection, queued preparation, renderer waits, and shared-phase waits. Short waits draw no loading text or placeholder. After 800 ms of continuously observed unresolved loading, a 14×14 logical-pixel mark appears within the viewport, with the accessible name “Loading preview.” Its eight 2×2 dots are twice the original size; the highlighted position advances clockwise once every 750 ms, completing one revolution in six seconds. Request replacement and animation-phase revisions do not restart the episode. Actual resolution clears it immediately, with no minimum visible duration. Hiding or suspending resets it; later visibility starts fresh.

The timer controls feedback only. Source/READ loss, stale-input withdrawal, frame admission, and native-use retirement remain immediate. Unavailable, refused, failed, cancelled, and genuinely empty results retain their actual diagnostics; none becomes a loading result. No earlier image is retained to cover a wait. Reports and typed phases remain inspectable even while routine visual and narration transitions are quiet. Selected preparation controls appear beneath the viewport, so their changing availability cannot move its top edge.

Direct native hosts use `view.widget(title, presentation)` or `graphic.widget(title, camera, presentation)`, returning `PreviewWidget`. Use its `setVisible(boolean)` method rather than writing the inherited raw `visible` field, which has no hide callback. Hiding this borrowed widget resets feedback and cancels its navigation capture; it does not release its owner's graphic. The original view/graphic still owns actual closure, submitted-use retirement, and accounting. Managed preview leaves forward their existing suspension lifecycle.

## Hide only proven identical inputs

`composition.equivalence(policy)` is optional and must be declared before mounting. UNKNOWN is the default. The pure policy compares admitted cached branch observations and returns EQUAL, DIFFERENT, or UNKNOWN. Supply complete effective-input identities from the actual capture, including geometry/material/texture/adaptation content and resource generation. Display names or resource IDs alone cannot prove equality.

EQUAL hides and retires the redundant candidate interest while retaining its original draft, controls, and diagnostics. The hidden pane has no explanatory placeholder or equality announcement; the baseline retains its role and status. Typed equality remains available in `composition.state()` for author inspection. A changed subject, draft/native input, or resource generation invalidates that decision. Repair, Undo, Revert, and fallback may restore equality; saving alone never establishes applied-state equality. Source/READ withdrawal must not expose an old private comparison.

`ClientGraphicSource.resourceStamp()` returns cached identity and checks current inspection admission. It must perform no IO, compilation, preparation, or cleanup. A nonprivate `PolicyRefusal` withdraws access immediately, including retained metadata and focused descriptions. Restoring access does not revive an old publication; the original controller must admit a fresh one. Comparison details require both sources, while the baseline's own role and status retain their independent admission.

## Prepare reusable resources

Return `GraphicScenePreparation.ChangingReady` with immutable `GraphicMotionData`: exact request stamp, initial mesh, frozen material/texture tables, finite `GraphicGeometryCapacity`, camera, and bounded facts. Decode resources and prepare domain inputs in the existing admitted capture/work stages. The renderer uses the existing native mesh adapters and render-use retirement; it is not another rendering backend.

Capacity bounds vertex count, triangle count, canonical geometry bytes, and actual native vertex-buffer extent. Frozen textures retain their original pixel/resource charges. A frame can use a subset of the prepared materials; its IDs must all exist in that table. Fixed `GraphicScene` still requires exactly its mesh's material bindings. A new material, texture, greater geometry capacity, or resource generation requires new preparation.

Frames carry immutable meshes. The application owns time, units, playback, scrubbing, rig evaluation, and reduced-motion policy. Capture the intended phase before asynchronous sampling, so a late result cannot be relabeled as newer work. Capture each ready preparation's stamp before sampling and retain it in the complete `GraphicFrame`. Deliver those frames unchanged; looking up a replacement port and stamping an older mesh at delivery would mislabel its source. The grouped member set must also remain the one captured for that phase, so a removed or replaced branch refuses the old batch.

Sample admitted frozen inputs outside paint and narration; offer the result on the client thread. Never retain a completed `ClientGraphicWork` as a future executor. Subject changes retain their original proposal/cancellation and capture-currentness rules; a changing frame does not authorize a stale subject or settings capture.

A caller-owned detached CPU clip can retain `work.ledger()` and an explicit allocation from that original aggregate. Reserve before copying, keep the charge while the payload or any sampler still retains it, and close the allocation only after actual CPU retirement. The ledger is accounting, not source admission or permission to start work after the operation ends. Admit new asynchronous work separately; do not retain the completed work object, refund a still-live clip, or create another host allowance.

Mesh normalization still follows the declared geometry. If poses need a stable framing envelope, include the caller's admitted bounds in the prepared/sample geometry using the existing mesh contract. The library does not infer the largest possible pose. Texture-frame animation is a separate capability.

## Offer frames and shared phases

A ready changing preparation exposes its `GraphicFramePort`. Its exact stamp and capacity are metadata, not authority to mint another port. Standalone ports accept `offer(frame)`; composition-managed ports require `composition.offerFrames(batch)` so callers cannot split a synchronized phase.

A `GraphicFrame` carries the original preparation stamp, an increasing revision, and a mesh within the admitted capacity. Revision zero is the initial pose. Duplicate, older, foreign, stale, closed, unsupported, wrong-material, and oversize requests refuse without replacing the valid installed frame. ADMITTED and DEFERRED describe retained demand; neither means visibly rendered, consumed, saved, or applied.

A `PreviewFrameBatch` carries one increasing application phase and exact frames for every currently drawable changing branch. Reserve and validate the whole phase before staging any member. Installation waits for all prior native uses to retire. A newly ready candidate cannot display an initial pose as synchronized with an older baseline phase; The typed WAITING_PHASE observation records that state until a complete phase is admitted; its routine visual feedback follows the shared loading episode below. Preparation failure or branch removal invalidates obsolete grouped demand while preserving an independently admitted baseline.

The phase is a monotonic submission sequence, separate from looping playback time or a sample index. Scrubbing backward submits the older pose under a new sequence; pause retains the installed pose without submitting another frame. A composition reports phase `-1` until an explicit batch is admitted or installed, while each preparation's initial frame has revision zero.

Each port retains one installed pose and at most one pending replacement. Rapid offers coalesce; superseded poses are not rendered receipts. Replacement must fit the temporary peak before the previous pending payload is released. Geometry, textures, buffers, images, pending frames, and retiring uses share the original allowance. No pane or pose replenishes the budget.

Closing or source replacement revokes frame admission and drops never-submitted demand. Actual native use retirement or teardown permits installed payload release; a timer or UI close is insufficient. Failed release keeps its charge and failure. Closed ports drop their domain/native callback references and retain only bounded metadata. Inspect typed partial/unknown outcomes before retrying an effect; frame submission itself performs no settings write.

## Focused descriptions

Composed viewports supply applied-baseline/preview-only-candidate roles, their own meaningful source status, and a short comparison summary for invalid, stale, or unavailable candidates. Routine preparation and shared-phase transitions stay quiet. Long unresolved loading adds the stable “Loading preview” name. Proven equality quietly hides the redundant pane. `PreviewDescription(UiText)` lets the original controller add bounded localized text with declared cached dependencies before mounting. It is composed on the original native viewport, not attached through another Slot or an inflated heading.

Describe role, source status, equality, invalidity, or unavailability. Existing focused controls can describe values such as paused or lid position. Do not infer colors, shapes, artistic differences, or every potential visual state. READ loss withdraws private details. Frame/time/camera motion does not create a continuous narration announcement; audible output requires its own observation.
