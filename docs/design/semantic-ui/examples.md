# Authoring patterns

These re:form 0.5.0 patterns use the implemented library boundaries. Runnable code lives in the independently packaged [headless](../../../examples/headless/README.md), [native addon](../../../examples/native/README.md), and [platform](../../../examples/platform/README.md) examples. Match the example source and exact artifact; this page introduces no placeholder facade APIs.

## Generated configuration

Define the original value type, codec, defaults, complete validation, and source. Create the admitted client form, then pass it to `ClientEditingWorkflow.open`. Use `FormPresentation` for labels, help, related rows, groups, themes, and entry metadata.

The workspace retains one editor per owner. Home, aliases, review, document actions, and auxiliary views borrow that same draft/history and Save path. Opening a page does not initialize a missing source or apply a runtime value. See [client files](../../development/client-files.md) and [workflows](../../development/client-workflows.md).

## Components in an owned screen

Declare a `UiComponent<P>` that returns `ViewSpec` through `Views`. Put changing local data in bounded `scope.local` cells and service observations in explicit `scope.observe` reads. Construct one `ClientUiMount` with the actual screen/thread/context and finite bounds.

Add the mount to the native screen's children, call `update()` on the host turn, `reflow` on resize, forward captured interactions, and close with the host. Do not recreate the mount during paint. [Caller-owned mounting](../../development/components.md#caller-owned-native-screen) gives the complete lifecycle.

## Canonical fields and selectors

Borrow `ClientFieldBindings` and `ClientFieldParts` for the original field. Custom placement keeps its raw input, validation, history, and authority. An exact-type editor is registered through `ClientFormOptions.withFieldEditor` over the actual declared type.

A `ReferencePickerView` borrows the original reference actions. Querying, inspecting, accepting, manual repair, and refreshing stay separate. An unknown requested ID remains repairable; an unavailable source does not prove it invalid. Mount the existing controller and parts rather than another catalogue or accepted-value cell.

## Explicit previews

`PreviewController` borrows a supported original input/provider and the workflow's bounded graphics host. Declare its content once. Preparing a draft preview captures the complete admitted candidate; loaded-source inspection retains its own provenance.

Camera movement remains local display state. Source/resource withdrawal prevents stale publication, while entered preparation and submitted native uses retain their accounting until terminal/retired. Use [previews](../../development/previews.md) for concrete binding and retirement.

## Original-owner gestures

The headless `OwnerGesture` example binds `UiGestures.owner` to an independent stamped history owner. Many local samples enter no command; one commit supplies the complete proposal and original stamp. Undo belongs to that owner. A changed equal-valued source revision refuses a stale proposal.

Native `ScalarSliderParts.owner` mounts the same contract without a settings document. Controlled text uses `TextInputParts` over `UiTextBuffer`; it keeps raw text and submission distinct from parsing or persistence.

## Parameter, lane, and transport services

`TimeCurves` and `TimeLanes` exercise finite explicit-sample arithmetic and geometry. Native lane/point examples borrow stable original IDs, cached selection, complete point types, and admitted commands. Exact entry reparses the current raw pair before committing one point.

Transport parts borrow requested/processed/tracked observations and an original request command. Equal positions do not prove completion, and local Escape does not cancel native work. These components create no application clock, editing model, seek engine, or export service.

## Work and error presentation

Use `UiOperations.observe` for cached operation state, `Views.loading` for declared loading/previous-result policy, and `Views.errored` for a scoped failure boundary with explicit recovery. Retain actual operation IDs and partial/unknown outcomes. Back, hiding, and closure do not repeat or reverse an effect.

Use persistent local error text and the [interface-writing guide](../../development/interface-writing.md). Check currentness, invalid input, reflow, focus, cancellation, and actual closure at each original owner boundary.
