# Settings workspace maintenance for 0.4.2

This selected maintenance change keeps consumers on the compatible 0.4 API. Implementation and qualification are separate from this contract; the public 0.4.1 release and unfinished 0.5 authoring work remain unchanged.

## Shared Home and entries

Home and settings use the same measured workspace navigation, including the existing compact drawer. Adjacent title text and navigation share their first text line; wrapped titles grow the header and narrow layouts retain authored stacking. Consumers open the actual workspace directly with `ClientEditingWorkflow.open`; a context chooser is not required. Local defaults and current-world policies retain their original owners, route identities, permissions, and draft lifetimes. Navigation does not grant authority or create a second writer.

Generated fields already measure explanation and control tracks through `FormPanel` and `FormGeometry.fieldTracks`. Keep those tracks and their narrow stacked fallback. Add a wrapping metadata footer below the entry rather than placing restart advice before its purpose or shrinking text to fit. Validation stays beside the input. Reflow preserves the native control, raw draft, focus, caret, and scroll.

## Metadata contract

An entry may declare bounded immutable presentation facts for applicability, editing context, and application requirements. These facts are owner-supplied, localized snapshots, not executable permissions or application receipts. Keep original typed application declarations, dependency availability, and actual actor/save observations authoritative. Do not reconstruct facts by parsing English text, filenames, or icons; do not infer effective state from a saved value. Coarse `OWNER_MANAGED` application timing cannot recover an owner's mixed or unverified details.

The footer uses readable text and a distinct informational theme role. Optional artwork does not replace essential text or narration. All consumers can omit metadata; existing entry constructors and defaults remain supported. No game-specific authority is added to neutral core, and no source lookup, service call, save, or application runs during metadata drawing.

Compat owns catalog meanings, descriptions, context/authority declarations, and direct entry composition. re:form owns the shared Home, field/footer geometry, styling, and narration. The consumer's compatible dependency update follows an exact immutable provider handoff. No private sidebar, duplicate settings registry, remote-admin protocol, or forced 0.5 uptake is required.

## Qualification

Check constructor compatibility, bounded immutable facts, authored order, translated labels, and requirement grouping. Retain wide/narrow control offers and clipping. Qualify Home, a long entry, an unavailable context, keyboard/narration, focus/draft preservation, and the original save path through a bounded disposable native journey when desktop access is available. Headless checks alone do not establish native usability. Release follows the repository's normal required checks, consumer acceptance, clean reproduction, security, hosted, and public-download gates.
