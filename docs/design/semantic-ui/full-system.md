# System boundaries and extension reference

re:form combines native configuration and interaction services through explicit declarations, cached data, guarded commands, and owned lifetimes. This reference describes architectural boundaries. [Current APIs](../../development/README.md) and [coverage](../../development/coverage.md) determine availability.

## Existing foundation

The neutral core owns definitions/codecs, raw drafts, validation, bounded history, explicit storage, contexts, operations, and pure interaction/time models. Native bindings supply actual platform services and physical-side admission. The component runtime supplies composition, measured layout, state, cached reads, input routing, focus, and retirement.

Framework workspaces orchestrate related views over retained document owners. Selective mounts borrow an application's screen and lifetime. Both use the same original bindings and resource contracts.

## Complete value and editor families

A type retains its complete codec, domain, defaults, equality, and snapshot behavior. Structural metadata supports declared editors; it does not infer arbitrary serializer internals. Invalid raw input and inactive branches stay distinct from accepted complete values.

Exact-type adapters, canonical field parts, controlled raw text, and owner-bound gestures extend the original edit path. They add no second draft/history or persistence owner. Numeric intervals do not replace discrete holes, units, sentinels, or validation.

## Work, previews, and publication

Read-only input capture, bounded preparation, native submission/use, cancellation, and retirement are separate stages. Preview state names its actual source; a loaded resource is not a substitute for a prepared draft result. Local camera/navigation changes do not alter authored values.

Explicit operations retain actual progress, known writes, partial application, and uncertain outcomes. Required application work belongs to its original service; a presentation scheduler cannot silently discard it as obsolete input.

## Public extension contracts

An extension names its supported native host, thread, lifecycle, captured data, commands, resource limits, and failure/cleanup behavior. Keep optional platform facilities behind actual capability admission. Missing facilities remain unavailable rather than emulated by another owner or hidden global service.

A new application binding preserves source formats, paths, defaults, permission, history, and effect timing. The library's public example and a particular binding establish separate evidence scopes.

## Scope limits

The 0.5.0 library supplies native configuration, component hosts, bounded local interactions, and neutral parameter/time utilities. It does not supply derivation/expression engines, remote administration, sharing, transformed/world-space hosts, visual authoring tools, or application clocks/rendering/export services.

## Compatibility and maintenance

Track source/API/ABI, stored schema, wire format, and runtime context separately. A version range is not proof of every native binding. Preserve immutable artifacts and qualify the specific changed boundary before widening claims.

Platform security findings keep their actual dependency ownership and input assumptions. The library does not replace game-wide dependencies or certify unrelated application paths. [Security reporting](../../../SECURITY.md) and [publishing](../../publishing.md) own those gates.
