# Component API map

This map describes implemented re:form APIs. Use the [component catalog](../../development/component-catalog.md) to choose parts and the [component guide](../../development/components.md) for exact construction and limits.

## Lifetimes and cached data

`UiScope` borrows an explicit owner context and finite `UiLimits`. It provides child scopes, bounded `UiLocal` state, observed and derived `UiRead` values, pure declared-input projections, update boundaries, retirement hooks, and usage observations. `ViewStateKey` and `UiReadKey` declare actual codecs, snapshots, equality, and budgets.

`UiRead.snapshot()` reads cached data. Actual source refresh and projection happen outside painting. Declared dependency sets bound which cached reads a projection or command availability check can consume. Unexpected evaluation failure is distinct from an ordinary unavailable source.

`UiDisclosure` captures current READ/lifetime admission for retained text, controls, and diagnostics. Denial latches; later equal data does not revive an old packet. A disclosure is not a way to revoke arbitrary copies already returned to Java code.

## Commands and outcomes

`UiCommand` enters an original service with current readiness and declared dependencies. It carries typed input and returns the actual applied/refused/pending outcome. A cached enabled control grants no unconditional effect authority.

The owner rechecks actual target, source revision, context, authority, and complete validation at entry. Scope closure retires callbacks; it does not roll back entered effects. See [scoped state](../../development/scoped-state.md) and [operations](../../development/operations.md).

## Declarations and layout

`Views` supplies text/status/alerts, actions, columns, rows, grids, frames, browsers, sections, disclosures, conditional/keyed branches, bounded repetition, and nested components. Padding, background, rectangular clip, scoped theme, and explicit viewport declarations retain their ordered geometry and admission.

Native parts include choices, queries, toggles, scalar sliders, controlled text, previews, lane/point controls, and transport rulers. A `ViewSpec` is an immutable declaration, not a mounted widget or another document. `ClientUiMount` owns the actual native subtree and lifecycle.

## Canonical fields and extensions

`ClientFieldParts` borrows the original generated field input, labels, help, diagnostics, availability, history, and command. `ClientFormOptions.withFieldEditor` registers a `ClientFieldEditor` for the exact declared type. It cannot replace the original codec or persistence path.

Use explicit `ClientControlAdapter` declarations for admitted custom JSON, multiline text, and numeric/color controls. Raw invalid text remains repairable. Complete value validation stays with the original definition and owner.

## Scoped continuous field edits

`UiGestures.owner` binds a stamped original value to one original command. Updates stay local; commit supplies the complete proposal once. Stale source, READ/edit withdrawal, or retired capture refuse instead of retargeting. Pending and unknown entered results retain their real identities.

`UiTextBuffer` stores bounded raw text, caret/anchor, readiness, and stamp. `TextInputParts` exposes change/submit/discard/interruption semantics without parsing or persisting on behalf of the owner. [Scoped state](../../development/scoped-state.md) owns these contracts.

## Parameters, time, and lanes

`Parameter`, `ExactTime`, `TimeCurve`, and `TimeLane` provide finite typed declarations and explicit-sample arithmetic/geometry. They create no clock or application evaluator.

`UiTimeLane`, `UiTimeLanePoint`, and `UiTimeLanePointEntry` borrow original identity, selection, complete point values, and guarded commands. `TimeLaneParts` and `TimeLaneViews` mount those contracts with exact entry, overlap pages, and window navigation. `UiTimeTransport` and `TimeTransportParts` keep requested, processed, and tracked outcomes distinct.

## Loading, failure, and inspection

`UiOperations.observe` adapts cached operation snapshots to `UiAsyncState`. `Views.loading` declares result copying and previous-result policy. `Views.errored` supplies an explicit local failure boundary and guarded recovery. Private causes retain their captured admission rather than becoming public notification text.

`UiInspectionSnapshot` and `ClientUiInspector` provide explicit bounded metadata capture. Opening or painting the inspector does not poll the source or run a command. [Inspection](../../development/presentation-inspection.md#read-only-developer-inspection) describes redaction, recursive-target refusal, retention, and closure.

## Host and author responsibilities

Use one stable native mount, update outside paint, reflow measured bounds, forward captured input through the supplied host APIs, and close with the actual host lifetime. Framework workspaces supply that orchestration for their retained editors.

[Acceptance](acceptance.md) defines change checks. [Verification](../../development/verification.md) records the measured scope; an API declaration is not a native process, physical input, or application-effect receipt.
