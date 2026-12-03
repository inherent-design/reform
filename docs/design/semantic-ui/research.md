# Design rationale and research attribution

The re:form 0.5.0 design uses explicit ownership, stable identities, finite state, measured composition, and original commands. This page explains those decisions. The [source register](sources.json) preserves dated external observations and source digests; it is attribution, not an assertion about the latest upstream release or an available re:form API.

## Deliberate decisions

| Decision                                         | Reason                                                                                       |
| ------------------------------------------------ | -------------------------------------------------------------------------------------------- |
| One original value/effect owner                  | A layout or auxiliary view must not create a second draft, history, or writer                |
| Immutable declarations and explicit cached reads | Painting needs prepared data, not hidden polling, validation, or source discovery            |
| Stable keys and bounded child scopes             | Reflow and keyed rows must retain the intended input and retire obsolete callbacks           |
| Complete typed commands                          | Local proposals cannot bypass domain validation, source revisions, or actual authority       |
| Explicit async outcomes                          | Pending, partial, unknown, cancelled, drained, saved, and applied describe different facts   |
| Inspected versus accepted references             | Browsing or keyboard focus must not stage a value implicitly                                 |
| Typed preview basis and counted uses             | Draft, audition, and loaded resources need truthful provenance and actual retirement         |
| Authored order and measured layout               | Navigation, content, focus, wrapping, and hit geometry should agree                          |
| Scoped roles and ordered wrappers                | Local styling must preserve semantics, native behavior, and parent placement                 |
| Native keyboard/narration integration            | A declared semantic role does not establish a different operating-system or input capability |

## External references

SwiftUI's identity/lifetime and source-of-truth distinctions informed stable state and borrowed bindings. Its layout/modifier concepts informed measured composition. re:form uses explicit Java scopes and owner commands rather than adopting Apple's compiler or runtime. [Identity and lifetime](https://developer.apple.com/videos/play/wwdc2021/10022/), [State](https://developer.apple.com/documentation/swiftui/state), [Binding](https://developer.apple.com/documentation/swiftui/binding), [Layout](https://developer.apple.com/documentation/swiftui/layout).

The recorded Solid source informed keyed flow, scoped observations, pure derivation, and explicit loading/failure boundaries. re:form retains actual owner operation and persistence receipts; reactive replacement cannot imply rollback or successful application. [Pinned source](https://github.com/solidjs/solid/tree/68406c2077eff22c67f71db4a16bf7026ddceee1), [flow implementation](https://github.com/solidjs/solid/blob/68406c2077eff22c67f71db4a16bf7026ddceee1/packages/solid/src/client/flow.ts).

Base UI's parts and controlled-state distinctions informed explicit control relationships and the separation of autocomplete from accepted selection. Native re:form parts retain one command/value authority rather than merging effect callbacks. [Composition](https://base-ui.com/react/handbook/composition), [Combobox](https://base-ui.com/react/components/combobox), [Autocomplete](https://base-ui.com/react/components/autocomplete).

The recorded Playground contracts informed parent-owned placement, keyed identity, and semantic/action separation. Its renderer, runtime, and accessibility adapters are not re:form dependencies. [Pinned composition contracts](https://github.com/mannie-exe/playground/blob/d7a1c9989b2596f062d5f0314474f011470fe902/docs/ui/CONTRACTS.md).

Contextual-help research distinguishes noninteractive hover/focus information from an explicitly opened actionable surface. It does not select a new tooltip delay or certify Minecraft accessibility. Native tooltip eligibility, scheduling, observed display, and narration remain separate observations. [Window-footer reference](https://www.bitwig.com/userguide/latest/the_window_footer/), [tooltip interaction reference](https://www.w3.org/WAI/ARIA/apg/patterns/tooltip/).

## Current contract authority

[Kernel](kernel.md), [layout and interaction](layout-interaction.md), and [reference/preview design](references-previews.md) describe the implemented architecture. Development guides and packaged examples own actual API construction. [Verification](../../development/verification.md) records measured evidence and limitations.

Research supplies rationale and attribution. It does not add a dependency, grant redistribution rights, promise an unimplemented service, or replace the current source contract.
