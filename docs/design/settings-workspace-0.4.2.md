# Settings workspace maintenance for 0.4.2

The 0.4.2 workspace keeps the 0.4 public entry/options record shapes while adding persistent Home, contextual entry metadata, independent child contexts, and aligned header geometry. [Workflows](../development/client-workflows.md), [presentation](../development/presentation.md), and [verification](../development/verification.md) own implementation and measured scope.

## Shared Home and entries

Home and settings use the same measured workspace navigation, including the existing compact drawer. Adjacent title text and navigation share their first text line; wrapped titles grow the header and narrow layouts retain authored stacking. Authors open the actual workspace directly with `ClientEditingWorkflow.open`; a context chooser is not required. Local defaults and current-world policies retain their original owners, route identities, permissions, and draft lifetimes. Navigation does not grant authority or create a second writer.

Generated fields already measure explanation and control tracks through `FormPanel` and `FormGeometry.fieldTracks`. Keep those tracks and their narrow stacked fallback. Place wrapping metadata below the entry purpose; retain measured text rather than shrinking it to fit. Validation stays beside the input. Reflow preserves the native control, raw draft, focus, caret, and scroll.

## Metadata contract

An entry may declare bounded immutable presentation facts for applicability, editing context, and application requirements. These facts are owner-supplied, localized snapshots, not executable permissions or application receipts. Keep original typed application declarations, dependency availability, and actual actor/save observations authoritative. Do not reconstruct facts by parsing English text, filenames, or icons; do not infer effective state from a saved value. Coarse `OWNER_MANAGED` application timing cannot recover an owner's mixed or unverified details.

The footer uses readable text and a distinct informational theme role. Optional artwork does not replace essential text or narration. Authors can omit metadata; existing entry constructors and defaults remain supported. No game-specific authority is added to neutral core, and no source lookup, service call, save, or application runs during metadata drawing.

Applications declare catalog meaning, purpose, context/authority, and direct entry composition. re:form supplies shared Home/navigation, field/footer geometry, themes, and narration. Independent document owners retain their source and Save paths.

## Qualification

Check constructor compatibility, bounded immutable facts, authored order, translated labels, and requirement grouping. Retain wide/narrow control offers and clipping. Qualify Home, a long entry, an unavailable context, keyboard/narration, focus/draft preservation, and the original save path through a bounded disposable native journey using an isolated fixture. Headless checks alone do not establish native usability. Release follows the repository's normal required checks, scope-matched public-binding checks, clean reproduction, security, hosted, and public-download gates.
