# Verification for re:form 0.5.0

## Qualification scope

This page records the measured support for the 0.5.0 library. [Coverage](coverage.md) defines its API surface, and [the component catalog](component-catalog.md) maps controls to their bindings. A configured target, compiled example, native callback, actual process exit, screenshot, and application-effect receipt establish different facts.

## Exact-source local qualification

Release source `022c3394207e4bb65e196e43b150be13dd78d0bb` passes the offline, two-worker `check build` in 59.200 seconds:

- 3,442 JUnit cases, no failures/errors, and thirty existing version-specific skips.
- 253 tooling tests, four packaged native-example compilations, and eight packaged public-API runs.
- All 92 first publication/distribution files frozen and 1,768 predecessor files unchanged.
- All 6,084 class members and 1,958 Java source members equal the qualified preceding snapshot; changed product members contain version metadata only.

A fresh Git-archive assembly with task-output caching disabled reproduces all sixteen target runtime/source/POM/module files byte for byte in 31.919 seconds, including 8,338 ordered ZIP entries. Dependencies and toolchains use their existing offline cache; this is clean-source assembly, not a cold dependency download or another native run.

The configured security gate passes with complete inventories for the core and four native targets, no blocking findings, and no source secrets. Thirty reviewed provided-runtime advisories remain visible and unresolved under `security-policy.json`. This is the library's configured policy, not a whole-game security certification.

Documentation, workflow syntax, git-cliff generation, and its six integration checks pass. [Publishing](../publishing.md) owns the delivery procedure.

## Hosted and public delivery

Tag `v0.5.0` identifies `b74b38cd583a140586a422c7b2875ffe105fec2f`. Its [main checks](https://github.com/mannie-exe/reform/actions/runs/47087896369) pass on Linux, Windows, and Intel macOS, together with documentation and security checks. Later documentation and portable source-witness tooling changes preserve all 92 qualified product files. The tooling suite now has 255 passing cases, including missing Unix open flags, binary input, and file-replacement refusal; the Windows runner passes the same source-retention checks.

All twelve downloaded build files from each runner match the immutable local products byte for byte. The [tag workflow](https://github.com/mannie-exe/reform/actions/runs/47089959561) passes its fresh security scan and promotes those checked artifacts. The [published release](https://github.com/mannie-exe/reform/releases/tag/v0.5.0) supplies fifteen assets: twelve target files, the tagged repository source ZIP, and SHA-256/SHA-512 manifests. Anonymous downloads match both manifests and GitHub's asset digests; the repository source ZIP matches the tag with UTC archive timestamps.

A separate Gradle project with a fresh user home resolves all four target JARs from the public artifact-only repository and verifies their qualified sizes and hashes. It has no local Maven or staged-repository fallback. This establishes public dependency availability, without adding new compilation or native-runtime claims.

## Definitions, editing, and storage

Unit/property tests exercise complete decoding, invalid/raw retention, stable collection rows, meaningful history, defaults, source revisions, conditional submission, authority/context refusal, asynchronous owner outcomes, and conflict/reload behavior. Independently packaged headless examples use public artifacts and actual file-source observations.

Declared native field journeys cover lists/maps/sets, Optional/defaulted/tagged values, explicit recursive shapes, mapped scalar leaves, custom-JSON drafts, exact-type editors, multiline buffers, numeric gestures, and declared colors at finite inputs. Editing, explicit Save, and fresh-JVM reopening retain separate observations.

The nested-Optional/structured journey has 89 initial and four reopened checks per target, eight exported native exits of zero, distinct membership captions, and matching saved/reopened composition. Its ten direct references, four native readbacks, and 56 raw files were rechecked. Named unchanged form/editor/draft families retain their byte-level carry; finite examples do not establish every codec combination.

Opaque custom-JSON persistence has its own original owner and declared format. Exact draft whitespace remains separate from normalized persisted JSON. Adapted multiline-buffer disposal is separate from ordinary generated-widget retention.

## Workspaces and navigation

Native journeys check authored navigation order, Home, hierarchy versus Back/Forward, invalid drafts, caret/selection, scroll state, focus, responsive task views, and guarded child screens. A child retains its own editor/close decision while the parent retains its draft and history. Factory failure, successful handoff, return, and closure remain separate outcomes.

Header/metadata cases cover wide/narrow offers, high GUI scales, long labels, wrapped facts, and narration data while preserving original document/field identities. These checks qualify the measured layouts, not every translation, font, or display scale.

## Components and layout

Independent framework and caller-owned hosts exercise immutable declarations, cached reads, scoped state, keyed flow, operation-backed loading, local error boundaries, canonical fields, measured rows/grids, themes, clipping, focus, and retirement.

Specific regressions cover first-pointer action admission across unrelated sibling updates, grouped help, viewport restoration, scrollbar-thumb priority over a previously focused child, and explicit focus-region admission for lane/transport controls. Missing/decorative/nested focus targets refuse, and mounting enters no command.

The four-target focus/composition initial/fresh-JVM pairs complete 232 checks with eight exported native exits of zero, 176 loaded resource-hash observations, and zero final retained scope/state/byte counts. This is the independent host/control scope; it supplies no application transport engine.

## Gestures and controlled text

The retained current interaction review checks 36 JUnit reports containing 466 gesture, text, lane, point, and transport cases, with no failures/errors/skips. Named gesture, controlled-text, and lane families retain 248 class members unchanged across all four targets. Later routing/focus fixes keep their own checks rather than inheriting qualification from that comparison.

Original-owner model cases cover many local samples followed by one command and Undo, stale equal-valued publications, source/readiness/READ withdrawal, complete typed validation, cancelled capture, pending/unknown outcomes, and bounded cleanup. Closing a frontend cannot cancel or erase an entered operation.

Native journeys separately check outside-bounds capture, reflow rebasing, keyboard alternatives, precision, Escape, wheel routing, raw text, UTF-16 caret/anchor positions, focus, and closure. Exact entry submits one complete original point; invalid current text cannot submit an earlier valid proposal. Callback input does not establish physical clipboard/IME delivery or audible narration.

## Time and lane components

Neutral-model qualification covers 62 cases on each of two pinned serialization runtimes: parameter codec/default admission; exact units, axes, rational rates, bounds, and refusal; finite Step/Linear/Smooth/Log evaluation; stable key IDs; bounded dense-overlap pages; clipping; inverse geometry; and representable pan/zoom/reveal. Eight packaged public-API runs invoke the curve/lane examples through their actual artifacts. These models own no clock or effect service.

Native lane/point journeys qualify selection text, overlapping-key inspection/paging, complete point proposals, exact raw entry, owner refusal, and capture/reflow at their recorded target scopes. Four-target initial/fresh-JVM window journeys complete 728 checks, eight exported native exits of zero, 160 loaded resource observations, and zero final retained scope/state/byte counts; 26 direct references and 54 further raw files were rechecked.

Ruler journeys cover continuous/final targets, exact target mapping, requested/processed/tracked observations, held/foreign feedback, local Escape, readiness withdrawal, and explicit focus composition. Application clocks, native seek completion, persistence, and required export frames remain original application services.

## Preview resources and inspection

Preview checks distinguish copied read-only input, bounded preparation, ready scenes, submitted uses, cancellation requests, drain, retry, and native retirement. Source/context/READ withdrawal prevents stale publication. Retained camera/display navigation does not edit authored configuration.

Inspection captures bounded read-only metadata explicitly. Native panels qualify their actual input, redaction, reflow, source-withdrawal, non-revival, and closure scope. Retained snapshots and copied metadata do not confer continued authority or operating-system capabilities.

Optional recipe links retain installed/absent-provider, lookup-supersession, supported-kind, actual-parent-return, and source/inventory-preservation checks at their recorded game/viewer versions. Upstream warnings and unsupported viewer/context combinations remain visible; a loader range does not qualify every runtime in that range.

## Review feedback

The independent NeoForge 1.21.1 storage-only initial/fresh-JVM pair completes nineteen checks per boot with two exported native exits of zero. Forty-six loaded resource hashes match the packaged archive, and four original screenshots were inspected. They show “Value details unavailable” and “No effective value was reported for this capture.”

Original source bytes and drafts remain unchanged, no effective handle is invented, and both editors close through the original lifecycle. Owned processes retire and desktop access is released before semantic review. The earlier verifier's premature Inspect attempt remains retained; the corrected predicate waits for actual native action availability.

This pair does not enter the separate empty-diagnostic fallback branch or perform Save/Apply. That branch's “No further details are available” copy retains its existing key and typed outcome behavior through focused checks and archive comparison.

## Known limits

- Earlier intermittent world-unload fixture failures and a compound mapped-Undo counterexample retain their original evidence and unresolved attribution; unrelated positives do not prove a repair.
- Native callback input and selection setters do not establish physical HID, OS clipboard, IME, or spoken output.
- A captured framebuffer or submitted draw does not prove a GPU fence, every pixel/font/scale, animation, or an application's rendering/export pipeline.
- Declared field examples do not establish arbitrary recursive, registry-specific, custom-codec, or inherited-server-policy combinations.
- Original Maven inputs and game-remapped runtime archives retain separate identities.
- Local artifact resolution and clean assembly do not establish hosted/public availability. Verify those gates for the actual release tag and immutable downloads.

Retain exact source/artifact identities, failed controls, and actual runtime observations when carrying unchanged code into a new documented source revision. Historical artifacts and published changelog entries remain immutable; current guides describe the matching API contracts.
