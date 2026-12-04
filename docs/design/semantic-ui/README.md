# Semantic interaction design

re:form's UI model keeps authored structure, values, commands, visual state, input, and native lifetime consistent. Authors declare content and relationships, provide admitted cached data and original commands, and choose a framework workspace or a caller-owned native host.

This directory explains the implemented re:form architecture and authoring decisions. [Implemented APIs](../../development/README.md), [the component catalog](../../development/component-catalog.md), [coverage](../../development/coverage.md), and [verification](../../development/verification.md) determine current availability and measured support. API names and construction guidance refer to the current implementation.

For the wider presentation model, see [native host choices](../presentation.md), [construction and lifecycle](../presentation-api.md), [configuration tasks](../configuration-workflows.md), [workspace semantics](../settings-workspace.md), [integration boundaries](../integration.md), and [parameter/time contracts](../interaction-services.md). These design summaries explain relationships; follow the development guides for setup and exact API use.

## Core contracts

- **Identity:** authored keys and original target/source stamps preserve the intended value and callback across updates.
- **State:** scoped local state and cached observations remain distinct from accepted application values.
- **Commands:** availability, currentness, authority, validation, and entered outcomes stay with the original effect boundary.
- **Composition:** semantic content and measured layout share authored order, geometry, focus, and narration.
- **Lifetime:** hiding, replacement, disposal, pending work, native uses, and resource retirement retain separate meanings.

A settings workspace orchestrates its retained editors, navigation, tasks, and close decisions. A selective mount borrows an explicit screen, thread, context, and lifetime. Both reuse the same component and command contracts without creating another draft, source, or writer.

## Authoring UX

Choose existing parts and explicit bindings before adding a custom control. Keep canonical field input, validation, history, and Save paths. Express rows, groups, grids, disclosure, and width/height offers through declarations; let measured constraints handle wrapping, stacking, clipping, and scrolling.

Put changing data in declared reads or bounded local state. Prepare work and packets during update or input; painting reads admitted cached data only. Make expensive preparation explicit, cancellable, source-stamped, and resource-accounted.

Give actions effect-named labels, readable purpose, current refusal reasons, persistent outcomes, and keyboard alternatives. Retain raw invalid input and valid focus through supported reflow. A visual replacement must preserve the original value/effect semantics.

## Reference map

| Document                                          | Responsibility                                                              |
| ------------------------------------------------- | --------------------------------------------------------------------------- |
| [Kernel](kernel.md)                               | Identities, state, dependencies, flow, commands, environments, and lifetime |
| [Layout and interaction](layout-interaction.md)   | Geometry, focus, input, overlays, component behavior, and accessibility     |
| [References and previews](references-previews.md) | Search, inspection, acceptance, captured preparation, and retirement        |
| [System boundaries](full-system.md)               | Implemented layers, public extension boundaries, and scope limits           |
| [Reference APIs](api.md)                          | Current declaration, state, command, and host API map                       |
| [Authoring examples](examples.md)                 | Explicit data/effect flow and composition patterns                          |
| [Integration and evolution](integration.md)       | Preserving original owners, schemas, input, and effects during integration  |
| [Acceptance](acceptance.md)                       | Observable author, state, native, and delivery requirements                 |
| [Research and decisions](research.md)             | Attributed rationale, deliberate adaptations, and rejected alternatives     |

[Document ownership metadata](lineage.json) and [recorded research sources](sources.json) support this reference. They do not replace source/API documentation or runtime qualification. Design references authorize no redistribution of third-party code or assets.

## Scope

The supported library packet keeps native configuration, reusable components, scoped primitives, and bounded neutral models. Expression/derivation engines, remote administration, sharing, transformed hosts, and visual-authoring tools are outside the current API.
