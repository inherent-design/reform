# Phase 1 authoring: the original owner and one coherent gesture

This is the phase-1 authoring contract, with the owner-command gesture and immutable time foundations implemented separately in the [development API](../development/scoped-state.md#owner-backed-editing-gestures). The native lane and consumer migration remain proposed. The selected work is the complete 0.5 phase-1 scope; this document resolves the first owner and gesture boundary within that scope. The 0.4 release source remains separate. Saving this design does not start phase 2 or resume consumer goals; implementation versions and qualification are recorded separately.

## Source boundary

The original source review uses re:form `ccedda94ca00b06a7301c7e85e470e158c250aa3` and the existing Compat shader/replay worktree at `363e2457e0d76154968ec9022cd2c0e8c5ce7b68`. The eight inspected consumer production files, including the registered keyframe-type identity, still match that owner commit; unrelated probe work is retained. Later library development is recorded in verification. This is source evidence, not fresh consumer native qualification. Consumer goals remain paused under their own user instructions.

`ShaderParameter` already names 22 native shader parameters. `NativeShaderTracks` registers their actual Flashback keyframe types. `ShaderControlsWindow` borrows `EditorStateManager`'s current editor and scene, invokes actual scene history entries and `setKeyframe`, marks the editor dirty, and requests an interactive frame separately. `ShaderKeyframe` routes accepted value and interpolation changes through Flashback's supplied history callback. The original scene and history owner therefore exists. A second cue document or a settings-backed copy would change the required ownership.

`ShaderKey` stores the actual parameter, value, and outgoing curve. Native authored key times are integer replay ticks; sampling accepts an explicit fractional tick. The owner accepts Step, Linear, Smooth, and, for declared positive-scale parameters, Log. Smooth currently means `t * t * (3 - 2 * t)`, rather than a tangent spline. Before the first key there is no sampled value; after the last key the last value holds. Style is discrete and Step-only. Those meanings and the existing key limit belong to the consumer.

`ReplaySample` already distinguishes editor incarnation, revision, and scene; requested and processed seek generations; acknowledged and settled seeks; freeze generations; replay, client, world, and celestial clocks; output samples; and render pass identity. A shared authoring control must preserve these distinctions. It cannot treat a playhead request as completed evaluation.

## Keep, evolve, and replace

| Boundary                           | Disposition                                                                                                                                               |
| ---------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Document, history, and persistence | Keep the actual Flashback editor, scene, history, codecs, dirty tracking, and save services.                                                              |
| Shader parameter and evaluation    | Keep the original parameter keys, domains, outgoing curves, driver selection, and explicit sample/effect services.                                        |
| Shared local proposals             | Evolve the existing `UiValueGesture` foundation to submit a captured owner target and revision through the owner's actual guarded command.                |
| Native input and geometry          | Reuse scoped mounting, measured parts, clipping, focus, capture, and native text controls. Add the finite lane semantics through those boundaries.        |
| Existing consumer UI               | Preserve it as the supported path. An owner-bound replacement is eligible only after the consumer owner qualifies it. No replacement is implemented here. |
| Legacy cue files and commands      | Keep their separate owner and meanings. Native scene adoption does not reinterpret them.                                                                  |

The existing `UiBinding` provides a cached read and a service-bound change command. The existing `UiValueGesture` distinguishes a local proposal, requested submission, confirmed local replacement, cancellation, and unknown entered outcome. Its current factories bind a retained settings field or a view-local cell. Neither factory alone supplies a transaction against a native scene key.

## Proposed owner-command boundary

The first extension needs one cached typed observation and one guarded commit service. It does not need another document service, event loop, or save callback. The names below describe required data relationships, rather than committed public class names.

An observation contains the original logical target, an opaque owner stamp, the typed accepted value, and current read/edit availability. The stamp identifies enough of the actual editor, scene, track, key, and revision to reject replacement. A track index, displayed caption, equal value, or presentation revision alone is insufficient. The owner supplies and validates this identity; the neutral library does not import Flashback classes or infer identity by reflection.

The commit request carries the exact stamp captured at Begin and the final typed proposal. The owner rechecks that stamp and authority at its actual command-entry boundary, under its own locking and thread rules. It then uses its existing history command once. A presentation-side check before invoking the command is useful feedback, but cannot replace this owner check.

The cached observation must be a bounded owned snapshot with explicit equality and retention accounting. An opaque stamp is data, not transferable authority. The library retains the original read disclosure with projected content and withdraws private values when that disclosure fails. Permission restoration alone does not revive a retired capture. Observations and proposal updates perform no source lookup, scene mutation, seek, or IO.

### Gesture transitions

| Event                                                                         | Required behavior                                                                                                                                                                                                     |
| ----------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Begin                                                                         | Capture the original target, stamp, accepted value, read disclosure, and attachment generation. Start a local proposal without entering a history command.                                                            |
| Update                                                                        | Freeze and validate the typed proposal within the declared budget. Retain invalid exact text in its native input rather than replacing it with a valid number. Do not append history or change saved/effective state. |
| Reflow or pointer outside bounds                                              | Keep the same admitted capture and logical target while recomputing measured coordinates. A new target under the pointer does not inherit the gesture.                                                                |
| Commit                                                                        | Recheck current admission, then submit the original stamp and final proposal to the actual owner once. The owner performs complete domain validation and its history transaction.                                     |
| Pending result                                                                | Report the actual operation or receipt. Keep newer demand distinct; do not publish the proposal as accepted merely because submission began.                                                                          |
| Cancellation before command entry                                             | Discard only the local proposal and restore the accepted observation. Create no history entry.                                                                                                                        |
| Cancellation or failure after entry                                           | Preserve the real result, including an unknown or partial result. Do not invoke Undo, retry, or claim rollback automatically.                                                                                         |
| Escape, focus/capture loss, suspension, authority loss, replacement, or close | Retire the local capture according to the native host event. Old callbacks refuse and cannot revive after reopening.                                                                                                  |

An explicit accepted exact edit uses the same owner command. Keyboard nudges use that command with the same target and validation; they do not acquire a private writer. Many samples in one admitted drag produce one meaningful history entry. Separate accepted gestures remain separate entries. A no-op proposal preserves the owner's no-op policy and unrelated keys.

### Native scalar adapter

The development native adapter adds `ScalarSliderParts.owner` over the same source, complete numeric type, original command, and existing bounded slider tuning. It reuses the original slider widget and its pointer, precision, keyboard, wheel, focus, capture, reflow, and cancellation behavior. It creates no settings field, local accepted-value cell, history service, or persistence callback. The original numeric display mapping and step remain part of the supplied type. Its [qualification record](../development/verification.md#native-owner-slider-adapter-05-development-4) covers the independent owner fixture on all four native targets; actual Replay adoption remains separate.

Command readiness may legitimately depend on the original accepted-value read. Compose that source once with the command's distinct declared dependencies; retain the kernel's distinct-live-read checks for invalid vectors. Capture the finite dependency declaration for the attachment, and use the same vector for the gesture and native presentation. Project readiness from those cached reads under the existing pure guard, including before Begin. Read-only values remain visible while edit readiness is false; READ withdrawal still removes private content. Presentation checks do not replace atomic admission at the original command entry.

Qualification must cover one owner history edit for many native proposals, cancellation without owner entry, unchanged publication, changed owner stamp/value, declared availability changes, undeclared reads and presentation writes, foreign-root inputs, stale callbacks, and retirement. Native input and actual Replay adoption remain separate checks after model and artifact qualification.

## Parameter and time relationships

AMOUNT is a concrete first-lane candidate: its native value is percent in the accepted interval 0–100, and the current effective snapshot converts its normalized amount to percent. This is a source-backed candidate, not a selected consumer migration. The owner must bind the same identity in the inspector, control, lane, command, and observation.

The shared declaration must retain the actual type, unit, domain, display mapping, precision, default, and admitted interpolation. Authored key values, a transient local proposal, evaluated automation, manual driver state, and observed effective output remain separately labelled. A displayed effective value never silently becomes a saved key or base value.

### Shared parameter declaration

The owner already has two distinct identity representations: `ShaderParameter.key()` yields a lowercase parameter key, while `ShaderKeyframeType.id()` yields the versioned serialized identity `SKYWEAVE_SHADER_V1_` followed by the enum name. Neither may be silently normalized, renamed, or substituted for the other. The shared declaration needs an explicit bounded owner-supplied logical identity that can preserve that original representation. It must not require a settings document or form-field owner to identify a native parameter.

Reuse the original `ValueType` for its complete codec, shape, snapshot policy, equality, numeric units, display mapping, and step. Capture and validate the owner's declared default outside painting. Retain the owner-declared interpolation/automation capability instead of inferring it from a caption or a positive-looking bound. In particular, the native STYLE value is stored as a double but accepts only integral 0, 1, 2, 4, or 5, defaults to 5, and admits Step alone. A generic 0–5 interval cannot replace that complete validation.

Development `Parameter<T>` supplies that declaration without a settings document or field. It retains the exact bounded logical ID and original `ValueType<T>`, freezes the declared default, and requires complete encode/decode roundtrip equivalence through that type before admitting it. Every default read returns an owned snapshot. The declaration freezes an explicit set of `TimeCurve.Interpolation` capabilities; an empty set admits no automation. It does not infer a numeric evaluator for arbitrary `T` or replace complete owner validation at command entry.

The inspector, control, lane, and observations share the declaration object. Its logical identity remains separate from the actual editor/scene/track/key stamp captured by the original command. Equal ID strings do not equate declarations of different types or owners. A declaration or matching ID grants no READ or edit authority, resolves no source, creates no accepted-value cell, and supplies no history or save service. Authored, automated, and effective observations remain distinct and retain their original context/disclosure. A new observer value cannot become an authored edit merely by being displayed. Actual production bindings and their observation/history qualification remain open; this library implementation does not select a consumer migration or resume a paused owner.

Integer native authored ticks remain integers. Fractional replay samples remain fractional samples. Seconds, output frame index and rate, UI monotonic time, seek generations, and world clocks are distinct domains. A rational frame representation can preserve exact boundaries in shared calculations, but its adapter must declare conversion to the existing native representation. It cannot change stored key times or round an output frame silently.

Keep the existing 0–360 angle domain when adapting that owner. The shared `TimeCurve` model already admits finite unwrapped values and tests a linear segment from −720 to 1080 without modulo normalization. That model scope does not change the consumer's accepted domain or establish native lane editing; an extension still requires an explicit compatible owner contract. Positive-scale interpolation likewise uses the owner's declared mapping, rather than applying logarithms to arbitrary numeric fields.

### First immutable curve model

`TimeCurve` compiles at most 4,096 ordered numeric keys into an immutable curve outside painting. Each key supplies a finite authored time, finite value, and outgoing Step, Linear, Smooth, or Log interpolation. The caller explicitly admits the permitted modes; a discrete parameter can admit Step alone. Smooth retains the current cubic ease `t * t * (3 - 2 * t)`. Log requires positive endpoints and an explicitly admitted logarithmic mode. Angles are ordinary unwrapped values here; no automatic modulo, shortest-path rotation, or new consumer domain is introduced.

Both the compiled curve and every sample carry the same bounded time-domain identity. Replay ticks, world ticks, seconds, and output frames therefore cannot be passed interchangeably. The curve performs no clock conversion or rounding. The original native integer-key adapter must preserve its actual integer times; the shared finite-number model does not alter the owner codec. Rational output-frame boundaries and acknowledged transport remain separate required work.

Compilation refuses excess keys, nonfinite data, unordered or duplicate times, unsupported modes, and invalid logarithmic endpoints. It neither sorts away conflicts nor merges or deletes keys. Before the first key, evaluation is unavailable; an exact key returns its exact value, and after the last key its value holds. A binary search bounds each explicit sample without a mutable playhead, history edit, owner callback, seek, or IO. Repeated, backward, fractional, and frozen samples use the same immutable input. This model alone does not qualify native evaluation, a parameter binding, preview/export arbitration, retiming, or the complete authoring lane.

### Exact coordinate foundation

`ExactTime` adds immutable rational coordinates without changing `TimeCurve` or native key codecs. A coordinate carries both a declared unit and an axis identity. Replay ticks, seconds, world ticks, output frames, and UI monotonic nanoseconds remain distinct; equal numbers on different axes cannot be compared or added. Seek, cut, editor, and source generations remain original owner identities, rather than time coordinates.

Rational components are bounded to 128 magnitude bits after normalization. Public arbitrary-integer inputs are checked before reduction; arithmetic has fixed intermediate bounds and refuses an oversized exact result instead of rounding, clamping, or wrapping. Whole-unit admission is exact. Explicit output-frame conversion uses a positive rational frame rate and a caller-declared seconds axis with zero origin. Every nonnegative signed-long frame index and positive signed-long rate component fits that representation. Conversion back to an output index refuses fractional, negative, or out-of-long results.

This is exact coordinate arithmetic, not a clock, transport, seek acknowledgement, clock-epoch conversion, or replacement curve evaluator. It supplies no implicit conversion to double samples or native integer keys. The original owner must choose and qualify any representation conversion and actual source/epoch binding. Rational arithmetic alone does not demonstrate preview/export agreement or consumer adoption.

## Custom and recursive field boundary

The development custom-JSON extension keeps the original declared `ValueType`, codec, snapshot policy, draft, owner, history, and validation. An explicitly registered control can edit exact opaque JSON through `DraftEdit.SetCustomJson`; invalid raw input remains in that same draft. It does not infer editable child paths from arbitrary codec internals or convert a typed replacement into a whole-value write. Native multiline registration is explicit, and default unsupported custom values remain unsupported until an adapter is declared. The implemented API and budgets belong in [scoped state](../development/scoped-state.md#custom-json-input).

Recursive and mapped draft combinations retain their original row identities, complete validation, invalid input, and Undo/Redo. A bounded four-target native scene now exercises direct recursive child text and a nested mapped optional domain value through the generated controls; its [verification record](../development/verification.md#direct-recursive-and-mapped-native-fields-05-development-7) retains the distinct observer sources and unresolved earlier Fabric Undo negative. Model checks and the custom command extension do not establish native editing of every recursive/mapped combination, registry codec support, real Replay adoption, or completion of S05-01. Native input, reflow, authority withdrawal, source preservation, and owner integration remain affected acceptance boundaries.

## Finite input and presentation

The first lane needs explicit selection, key reveal, direct value/time entry, point dragging, precision adjustment, snapping override, keyboard traversal and nudging, ruler scrubbing, pan, and cursor-anchored zoom. Each action has a semantic identity and current availability. Native text editing and key capture take precedence over lane shortcuts. Child-first consumption prevents one wheel event from moving both the lane and its parent.

Development `TimeLane` now supplies the finite immutable numeric snapshot underneath that proposed native lane: explicit owner-supplied key IDs, the existing curve semantics, one measured time projection, full overlap counts with bounded candidate retention, ordered traversal, and offscreen reveal. It provides no second document, selection owner, history writer, native mounting, or input routing. The [API contract](../development/scoped-state.md#finite-lane-snapshots) distinguishes model queries from the remaining native and actual-consumer acceptance. IDs remain lane-local data; original owner stamps and READ disclosure still qualify every live use.

The next shared native surface will use the original owner’s cached `UiRead`, guarded `UiCommand`, and existing scoped gesture service rather than retaining another accepted selection or key value. Its prepared geometry uses one `TimeLane.Plane` for visible key points and hit testing; both axes clip without moving offscreen keys onto the border. Counts include dense overlaps even when only a bounded candidate prefix is retained. A hit does not choose a winner silently. Selection, time/value edits, and seek requests remain distinct original-owner commands. Widget attachment, source disclosure, native focus/capture, and view-only navigation need their own live-currentness checks. A pure point query does not qualify that native surface, an original history transaction, a completed seek, or a rendered curve.

Selection and inspection remain distinct. Hover can show cached parameter, unit, and gesture help; it does not select another key or seize focus. A dense overlap reports its count and offers bounded traversal or a picker over the same actual keys. Offscreen selection has an explicit reveal action. Geometry, drawing, clipping, and hit testing use one measured transform, including during capture and resize.

The native key map permits one key per tick on one track. A move into an occupied tick must preserve the existing refusal unless an explicitly selected owner transaction declares another outcome. Duplicate-time or overlap support in the shared model must not invent duplicate native keys or delete an existing key implicitly.

The current `ShaderControlsWindow` keeps its scene, track, and selected tick privately. Retiming replaces entries in the original tick-indexed map through one scene-history transaction and updates that original selection. There is no declared persistent per-key ID for the library to borrow. A consumer adapter must therefore publish its own scoped key observations and guarded selection/edit commands from that original owner; re:form must not derive transferable identity from a tick, track index, matching value, or retained key object. The adapter decides how its lane-local IDs reconcile after retiming, Undo, replacement, and selection withdrawal without changing the saved key format. An atomic key edit must still validate the exact owner stamp and occupied destination at entry. The scene/history service already exists; this remaining observation and selection seam does not justify another document, reflection into private selection fields, or a second writer. The adapter remains unimplemented while its owner is paused.

Rendering reads prepared presentation and curve geometry. It performs no history edit, source resolution, compilation, seek, persistence, or evaluator advancement. Curve tessellation, hit testing, visible keys, cached samples, and retained proposals each have declared workload bounds. Measure accepted owner extremes and combinations before narrowing an existing valid domain.

## Interaction comparisons

[Bitwig's automation guide](https://www.bitwig.com/userguide/latest/automation/) distinguishes the displayed lane parameter, point editing, and temporary automation override. Its [keyboard editing guide](https://www.bitwig.com/userguide/latest/precise_editing_automation/) separates object selection, time selection, coarse movement, and fine movement. These references support explicit selection modes and shared exact commands; they do not establish Minecraft shortcuts, a recording mode, or native qualification.

Two bounded native comparisons are useful once the real owner binding is available:

- **Exact entry placement:** selected-key value/time entries beside the lane versus the same entries in an explicit inspector. Keep selection, commands, accepted domain, and source identical. Compare keyboard return, offscreen reveal, overlap handling, and persistent invalid drafts.
- **Precision and snapping:** current-step movement versus explicitly displayed fine movement and temporary snap override. Use review-local sensitivity in pixels per declared value unit and a fine-step ratio, with bounded inputs, units, defaults, Reset, and a report of the selected variant and values. Resolve actual platform modifier ownership before choosing shortcuts.

These are proposed comparisons, not new mandatory human approval or persisted shader preferences. Native eligibility, service completion, scheduled presentation, and actual displayed frames must be recorded separately. A browser mock or successful callback does not replace native owner/history/save/reopen/seek/export proof.

## Observable completion checks

The first command adapter must demonstrate many local samples with no owner edits, one admitted commit with one real history entry, one Undo restoring the original value, and unrelated-key preservation. Negatives include a changed scene/revision with an equal value, replaced or removed key, changed authority, stale attachment, invalid value, failed or uncertain entered commit, late completion, and close. Retained state and callbacks must not regain authority after reopening.

The native lane must then prove actual pointer capture outside bounds, reflow, focus and cancellation; keyboard alternatives; text and key-capture precedence; dense overlap and reveal; and bounded retained work. Its exact original and remapped artifacts must be identified. Compilation alone is insufficient.

Owner-bound save/reopen and immutable evaluation must agree with playback, fractional/backward/repeated/frozen samples, completed seeks, and required export frames. Interactive requests may supersede obsolete work; required output samples cannot disappear. Coherent camera/environment/provider arbitration, generation checks, cancellation/drain, and exception-safe native restoration remain prerequisites.

S05-01's remaining recursive/custom/mapped editors and every applicable I/P/T/C phase-1 duty remain open beyond this first boundary. This design neither completes them nor starts phase 2. The complete inherited scope and the 0.4 public release gates remain in the canonical two intents and the selected goal.
