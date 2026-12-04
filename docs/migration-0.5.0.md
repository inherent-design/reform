# Moving an integration to re:form 0.5.0

This page preserves the transition from earlier integrations to the 0.5 API. Maintained guides describe the current library contracts; the [current migration guide](migration.md) covers later additions. Historical artifact examples below retain their original version.

## Select matching artifacts

Use one exact `design.inherent:reform-<loader>-<game>:0.5.0` build module and verify the selected combined runtime JAR. Reconcile the installed requirement with the APIs actually used; it need not be an exact-only copy of the build pin. Follow [runtime admission](development/runtime-admission.md) for a checked floor, bounded stable family, qualifier guards, and exclusions. Existing product predicates remain authoritative until changed and qualified. Do not mix target variants or install a separate core beside the combined product. [Publishing](publishing.md#consumer-resolution) owns the repository patterns.

Development coordinates are immutable snapshots, not aliases for 0.5.0. Recompile against the selected artifact and compare its actual checksum. A remapped runtime and its original Maven input keep separate identities.

## Preserve data and services

Keep original definitions, codecs, saved paths, defaults, validation, history, authority, and application timing. New component hosts and local gestures do not require a new file format or another writer. Unsupported custom values retain their existing data until an explicit adapter is declared.

Adopt `DraftEdit.SetCustomJson` only for an explicitly declared custom shape. Keep invalid raw input in the original draft and retain its complete codec and Save path. A native multiline buffer and opaque custom-JSON persistence have different contracts.

## Compile against the current component grammar

The component grammar includes controlled text, lane/point/window/transport controls, explicit focus regions, and ordered layout wrappers. Review exhaustive switches, record patterns, custom host dispatch, and retained-control handling when updating a prototype integration. Use the actual 0.5.0 declarations, not development-era method sketches.

Use one stable `ClientUiMount` or the framework workflow. Reuse the original field parts and current cached reads. Forward captured input through the supplied APIs and retire callbacks with the host. [Integration](design/integration.md) and [components](development/components.md) give current construction guidance.

## Check the changed boundary

Check raw invalid input, one meaningful history edit, unavailable/readiness withdrawal, stale callbacks, reflow/focus/capture, actual source preservation, and closure. Add Save/fresh-JVM checks when persistence changes. A successful compile does not establish runtime effects.

Published changelog entries and earlier artifacts retain their historical versions and licenses. Current source uses Apache-2.0; immutable 0.1.0 artifacts retain their original MIT terms. This guide does not rewrite those releases.

## Additive setting facts

The structured `ClientEntryFacts` and `FormEntryFacts` APIs require re:form 0.6.0. Existing metadata records and text-only declarations retain their source and binary shapes. The native quiet default changes presentation, not saved values. See [setting facts](development/setting-facts.md) for the optional labeled mode and same-owner Information binding. A private candidate build is an exact development exception, not evidence that public 0.5.0 supplies these methods or that every development qualifier is admitted.
