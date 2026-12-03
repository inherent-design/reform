# Presentation construction and lifecycle

This is the re:form 0.5.0 presentation contract. The linked development guides describe the exact public types and packaged examples; this page connects their ownership and lifecycle boundaries.

## Construction and admission

Build immutable declarations before opening a workspace or mounting a component. `ClientWorkspacePresentation.standard(identity)` supplies a header, Home, standard theme, and task preferences. Its builders include `withHeader`, `withHome`, `withoutHome`, `withTheme`, `withTextStyle`, `withInitialDestination`, `withTaskPresentation`, `withReferenceTask`, and `withView`.

`validate(forms, layout)` checks declarations without invoking owner or custom-body factories. `ClientEditingWorkflow.open` admits the actual workspace and retains its editors. A registered reference task or custom view uses one existing declared category; registration performs no source IO.

Keep forms, categories, placements, custom bodies, state, and operations within their declared finite limits. Missing optional capabilities are runtime availability, not permission to substitute another owner. Invalid identities, duplicate bodies, bad geometry, and incompatible declarations refuse explicitly.

## Theme resolution and stable shell geometry

Resolve library roles, authored parent/subtree patches, component defaults, and explicit instance choices in their declared order. An explicit zero or transparent color is not an absent value. `ThemePatch` set, inherit, and library-default operations remain distinct; duplicate operations refuse.

Measure `FormTokens`, `FormGeometry`, `HeaderLayout`, and native font/control offers together. Title and location controls share their text origin. Long paths use the guarded Location view; header overflow joins the scrolling tree. A route change does not create another shell or settings owner.

[Composition](../development/composition.md) owns theme and field geometry; [presentation](../development/presentation.md) owns native shell behavior.

## Responsive task presentation

`withTaskPresentation(TaskPresentation)` binds chooser, inspection, and operation preferences. A preference cannot force clipped adjacent panes. Measure the complete required content and preserve control identities, input, disclosures, selected subjects, and region-relative scroll state when changing arrangement.

Reference tasks borrow `ReferenceActions`. Inspection, import, conflict, batch, and operation bodies borrow their original services. Layout and navigation perform no save, source refresh, validation, or operation submission. Effects stay explicit and recheck actual admission.

## Typed navigation and return state

`ClientNavigation.inspect(target)` observes cached availability. `open(target)` returns an identified attempt; await its result before using mounted widgets. `REVEALED` means the target mounted; `HANDED_OFF` acknowledges the actual handoff request. Missing, unavailable, refused, superseded, closed, and failed outcomes retain their distinct meanings.

Bookmarks hold admitted presentation data, not capabilities: destination/control IDs, viewport, query/filter/disclosure, and native retained input. A bookmark belongs to its original workflow. Restoring it cannot revive a removed owner or replace a newer draft. A late result cannot mount over a newer destination or steal its focus.

Use [workflows](../development/client-workflows.md) and [custom views](../development/custom-views.md) for concrete navigation and auxiliary-screen entry points.

## Read-only draft capture

`ClientEditor.capturePreview(entryPoint, expectedDraftRevision)` requests the original actor's read-only capture. Complete codec/domain validation and current READ admission remain authoritative. Delivery rechecks the native input epoch so rejected or newly changed native text cannot leave an older preview labelled current.

A `PreviewInputStamp` retains the original draft revision and native value-input epoch. Reflow and caret-only changes do not advance the value epoch. Captured data contains no prepared write capability, live renderer, or source handle. Loaded-resource input remains a separate capture with its actual provenance.

## Preparation inputs and results

A `ClientGraphicProvider` declares its subject, capability, finite `GraphicLimits`, and preparation contract. Requests retain subject/source/resource identities and admitted budgets. Ready output owns one prepared graphic; unavailable, refused, failed, and cancelled/drained outcomes do not masquerade as ready leases.

The host retains actual preparation and native-use charges. At most one expensive preparation runs per workflow, with a bounded superseding pending request. A cancellation request does not free a slot until entered work terminates. The [preview guide](../development/previews.md) owns concrete classes and accounting.

## Native use and retirement

Closing a prepared graphic ends its presentation interest and prevents new uses. It does not prove outstanding native work finished. Adapters retain submitted uses through their actual consumption boundary, release owned resources on the correct thread, and keep borrowed game resources borrowed.

Hiding, replacement, context/resource withdrawal, failed cleanup, and renderer shutdown preserve this distinction. A provider without a safe retirement contract is unavailable rather than relying on an assumed number of frames.

## Diagnostics and failure presentation

Keep structured issue codes, field/provider/operation identities, reports, and outcomes stable. Human copy is a projection of those facts. Show useful causes and safe recovery near the affected control. A refusal before entry has no invented running operation; an exception after entry retains an uncertain result until reconciled.

Use [interface writing](../development/interface-writing.md), [owner outcomes](../development/owners.md), and [verification](../development/verification.md) for feedback and evidence boundaries.
