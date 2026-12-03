# Reference selection and previews

re:form 0.5.0 separates requested values, browsing, inspection, acceptance, and graphic preparation. The same original field/source services support inline controls and workspace tasks.

## Selection contract

`ReferenceActions` and the shared picker retain the requested ID, current query, highlighted candidate, inspected result, and accepted field edit as different facts. Querying and inspecting never stage a value. An explicit acceptance rechecks the actual resolved choice, source READ admission, field identity, and complete owner state before editing.

Unknown requested IDs stay repairable. An unavailable catalogue does not prove a value invalid. Resolved-empty results remain valid selections when the original source admits them. Friendly captions do not replace serialized IDs, and list indices do not replace stable keys.

Use `ReferencePickerView`, canonical field parts, or `ClientReferenceTask` over the existing reference service. A task can declare more than one effect-named field-selection action, but each action retains its real field and original command.

## Query and completion

Search uses the declared bounded source and retained operation identities. A newer query can supersede unentered demand; entered work still drains. Pagination, visible-row offers, source limits, and reported total counts remain separate bounds.

ID completion uses the original native input buffer and exact draft/caret/selection stamp. Suggestions are inspected before explicit acceptance; stale or retired offers refuse. READ withdrawal suppresses their retained private text and controls. Completion does not make an unknown ID illegal or create another edit buffer.

[References](../../development/references.md) and [components](../../development/components.md) describe current construction, paging, and completion APIs.

## Preview input and basis

A preview identifies the complete input it actually prepared. `CapturedGraphicInput` distinguishes `DraftPreviewInput` and `AuditionPreviewInput`; `GraphicInputBasis` and the request stamp retain that provenance. Loaded-resource input uses its separate source kind.

A read-only audition captures an admitted base and an explicit reference-field transformation without staging that field. The actual source, inspected key, role, base revision/input epoch, transformed candidate, and content identity remain attributable. The complete transformed definition must validate. An invalid base is not silently repaired by an overlay.

`ClientGraphicProvider` accepts genuine draft input. `ClientCapturedGraphicProvider` explicitly opts into captured draft-and-audition input. A draft-only provider refuses an audition rather than relabelling the base candidate. [Previews](../../development/previews.md) owns counted capture/borrow and provider contracts.

## Scheduling and display

`PreviewController` borrows the original host and explicit provider. Mount its content once. Automatic preparation is opt-in and coalesces latest admitted demand; entry or returning from another view does not silently prepare everything.

Readiness distinguishes reference inspection, queued demand, entered preparation, cancellation/drain, available output, stale output, and failure. The host admits one expensive preparation with a bounded pending replacement. Cancel does not refund entered work or submitted native uses early.

Camera orbit/zoom/reset is local display state. Reflow refits framing while retaining admitted navigation; camera movement does not edit settings or compile another candidate. Source/resource withdrawal blocks stale publication. A retained earlier image keeps its actual basis and cannot be presented as current output.

## Effects, lifetime, and feedback

Acceptance edits the original field. Preparation reads and prepares the admitted input. Save and application remain separate explicit owner operations. No picker, preview, or theme creates another writer or replaces a global resource manager.

Hide, replacement, source loss, and closure retain the actual capture, worker, submitted-use, and retirement accounting. Use effect-named actions, readable current state, persistent invalid/refusal feedback, and guarded technical details. [Verification](../../development/verification.md) records measured native and resource scopes.
