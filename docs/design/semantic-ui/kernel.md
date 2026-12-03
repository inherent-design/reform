# Scoped presentation kernel

re:form 0.5.0 separates application values and effects from the bounded state needed to present them. The neutral kernel lives in `design.inherent.reform.presentation.ui`; native mounting lives in the Minecraft modules.

## Ownership and identity

Borrow an actual owner context through `UiScope.borrow` or `ClientViewContext.openScope`. A scope creates no document, accepted-value store, file writer, history service, or authorization. Child keys identify local presentation lifetimes; target/source stamps retain the original application's identity and revision.

`UiLimits.STANDARD` admits 1,024 scopes, depth 32, 1,024 states, 2,048 projections, 8,192 dependencies, 4,096 close hooks, and 1 MiB of retained state per root. Limits constrain presentation independently of a definition's legal domain or source limits. Exhaustion refuses the affected operation rather than truncating an apparently complete value.

## Local state and cached observations

`scope.local` retains bounded typed local data. `scope.observe` borrows an explicit cached source, and `scope.derive` computes from declared inputs. Keys declare codecs, snapshots, equality, and payload bounds. Retained values must be data rather than encoded live capabilities.

`UiRead.snapshot()` reads the current cached observation; it does not poll a source or recompute a projection. Refresh observations and publish local updates on the owner update turn. Painting consumes prepared data and enters no IO, source discovery, validation, or effect.

## Pure projection and commands

`scope.project(inputs, callback)` and `attemptProjection` restrict access to declared cached reads and refuse kernel mutations during the callback. An expected unavailable source remains distinct from unexpected projection failure. These phase checks are not a sandbox for arbitrary Java or JDK IO.

A `UiCommand` uses declared dependencies and current availability, then enters its actual owner service. The owner rechecks target, source revision, context, authority, and complete validation. An applied UI command is not automatically a Save or application receipt. Pending operations keep their identity; entered exceptions remain uncertain until reconciled.

## Cached data and current disclosure

`UiDisclosure` retains the READ/lifetime admission of a committed publication. Native text, controls, diagnostics, and queued announcements check the captured admission before current exposure or activation. Checking admission is distinct from refreshing the source.

Denial latches. Restoring a permission predicate or publishing equal values cannot revive an old packet. A normal update withdraws cached data and retires affected UI work; genuine readmission produces a new publication. A wrong-thread check refuses before invoking the admission callback. Copies already returned to trusted Java code cannot be recalled.

A failure fallback retains the failed input's admission, including copied literals. Aggregated cleanup causes require the complete current diagnostic admission. Private causes do not become unguarded public notification text.

## Environment and ordered wrappers

The native host supplies copied theme roles, language/direction/font revision, body offer, and capabilities. `Views.hostEnvironment` exposes admitted host facts; it does not discover application services or read ambient configuration.

Theme, padding, background, frame, and rectangular clip are explicit ordered declarations. They retain the original child and its scope. Padding changes measured space; frames constrain and align; backgrounds decorate the measured child; clips affect visible/hit geometry; themes resolve scoped roles. No wrapper changes a source, accepted value, or save scope.

## Lifetime and retirement

Closing a scope invalidates its callbacks and attempts owned cleanup without closing the borrowed application context. Hiding a host and retiring a logical subtree have different retention rules. A cleanup failure remains observable and cannot certify successful release.

Closing presentation does not roll back an entered operation. Native graphics uses, workers, cancellation requests, and actual resource retirement retain their own accounting. [Scoped state](../../development/scoped-state.md), [components](../../development/components.md), and [previews](../../development/previews.md) own the concrete contracts.

## Inspection and verification

`UiInspectionSnapshot` captures bounded committed metadata explicitly, outside paint/projection. Inspection does not poll values, run commands, create graph state, or acquire another data owner. Redaction, omissions, captured admission, recursive-target refusal, and retained-byte limits remain visible.

[Verification](../../development/verification.md) distinguishes model checks, native mounting, actual process exits, and physical-input limits. [Acceptance](acceptance.md) describes checks for a changed boundary.
