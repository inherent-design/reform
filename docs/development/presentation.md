# Measured presentation

`SettingsScreen<T>` renders a generated form over an existing editor. Shared geometry and catalogue models determine wrapping, scrolling, and navigation. Workflows, native keybindings, and registered settings reuse those presentation services without replacing their owners.

This guide owns measurement and navigation. Use [form fields](form-fields.md) to choose controls and extensions, [form inspection](form-inspection.md) to show values and results, or [composition](composition.md) to declare groups and themes. [Presentation design](../design/presentation.md) explains the architecture; [verification](verification.md) records measured target scope. [NOTICE](../../NOTICE) retains attribution.

## Keep one measurement model

Navigation rows measure the actual rendered button message after assigning its final width, including the same indentation and wrapping used for drawing. The structural row caption may be empty and must not determine the text height. The panel owns that measurement; callers do not precompute a competing height. Wrapping retains a positive content width even in a narrow viewport.

`FormGeometry.controls` preserves authored control order, clamps an oversized control to the admitted row width and wraps controls into subsequent lines. Empty control rows have no phantom height. Paired columns require an explicit shared relationship and enough measured width for both minimum sizes; equal values or neighboring fields do not imply a relationship.

`SectionNavigation` binds logical section identities to measured positions. Explicit clamped jumps retain their selected destination until manual movement. Bookmarks preserve section-relative offset and explicit end-of-document position through a reflow. Removed section bookmarks fall back to the start; duplicate and unknown section operations are explicit errors.

`NavigationHistory<K>` retains bounded requested identities independently of current visibility. `FormCatalog.Navigation` resolves those identities against its current snapshot; native workspace trees share the same history primitive. Back/Forward controls keep the native root and retained actor. Page bookmarks remember the last available field even after keyboard focus moves into navigation. Missing identities never become a different collection member by index.

The internal native panel measures labels, summaries, widgets and group boundaries using the actual native font and widget dimensions. Rendering, clipping, hit testing, focus scrolling and section anchors use those positions. Native widgets retain their input and narration behavior. Control resizing triggers native text reflow without replacing its raw value/caret/selection. The panel has no document ownership, parser, settings writer or context authority.

## Generated form

See [generated form](form-fields.md#generated-form).

## Persistent navigation

`FormPresentation.withCatalog` opts an existing generated form into `FormCatalog` navigation. Simple forms remain inline by default. Declare sections using actual type paths, translation keys, fallback captions and help. Structured descendants become entries under those sections; the library supplies no village/profile semantics. An optional pure `RowLabels` callback supplies consumer names. Otherwise map entries use their authored keys and list members have positional captions; stable row UUIDs remain their identity.

`FormCatalog.snapshot(FormModel)` builds a complete immutable projection without decoding, default construction, reference resolution or IO. Scalar fields stay in their nearest detail section. An absent declared optional/branch section remains visible with an unavailable detail state. Unknown source data remains in the form model without acquiring an invented editor. Complete admission bounds are 512 entries, 32,768 characters per label, 131,072 total label characters, 256 query characters and 64 history entries by default; callers can select explicit limits. Exhaustion refuses the complete index instead of publishing a partial search result. Localization produces another bounded projection.

`Snapshot` supplies entries, nearest ancestors, breadcrumbs and label search. `Navigation` retains requested structural identity through rename/reorder; removal falls back to the closest remaining ancestor, and Undo can restore that same row identity. Filtering never changes selection. Bind a navigation lifetime to the actual document/session epoch; its pure core API supplies no owner or editing capability. The [packaged headless consumer](../../examples/headless/README.md) demonstrates map-row captions, invalid drafts, rename, search and breadcrumbs through these public APIs.

Workspace search also indexes localized scalar and reference field labels, stable field names and optional help at the field translation key followed by `.help`. A field result reveals and focuses the existing control in its nearest section. It leaves unrelated input, section structure and draft history in place. Browsing with an empty query shows the normal section index. A separate complete field index uses the same entry and text bounds as the section index. If its admission fails, section search remains available and the field limit is shown.

The native workspace owns the searchable tree and requested-location history. `FormNavigationIndex` caches the complete admitted section and scalar-field metadata by model, session epoch and language. It creates no widgets and performs no owner reads. Its resolved section supplies captions and help while exact requested field identities remain with the workspace.

The native host keeps a searchable nested tree beside the retained editor. Selecting a section reveals its fields in the same workspace. A compact drawer retains the same navigation and draft. Font/control measurements determine when navigation and contextual information fit beside editing; related range controls share a row only when their declared relationship and measured minima allow it. Ordinary editable rows keep their labels and help beside the relevant controls rather than distributing values across the entire window.

Navigation titles contain their actual text. Tree depth, disclosure markers, and padding are layout data, with a separate marker gutter and one indented text area used for both measurement and drawing. Every wrapped line shares that area; spaces inside a label cannot establish its placement. Branches narrate Expanded or Collapsed, while the complete row remains the native focus and activation target.

`selectedSection()` exposes the nearest admitted section. `selectSection(path)` can visit an inactive declared section without requiring a focusable input; `focusField(path)` reveals an actual field in its section. The host separately retains exact requested field identities for Back/Forward. Language changes rebuild admitted captions outside rendering. Navigation retains raw text, caret/selection, unit choice and section-relative scroll without reopening an owner. A focused standalone profile mounts its own detail subtree. Controls hidden by another logical page remain outside the native focus tree, while the actual actor and unaccepted input stay retained. Returning creates fresh native controls over that retained state; detached callbacks cannot become active again. Only mounted inputs contribute cursor/selection bookmarks. A complete catalog refusal offers an explicit Show all fields fallback over the same bounded model and saved source. Current field-control accessors return no widget from an inactive native host.

The public `SettingsScreen` is a native host over the same internal retained form view used by [multi-owner workflows](client-workflows.md). A workflow page can compose selected subtrees from several actual owners into one scrolling surface. Owner-qualified row and relationship identities prevent equal field paths or range names from colliding. Aliases share controls and history. Widget rendering and native input dispatch belong to the root once, and explicit auxiliary handoffs retain every participating owner. Ordinary navigation does not manufacture another editor, source or persistence path.

On Minecraft/NeoForge updates, inspect native click dispatch after callbacks, screen rebuild/focus order, language replacement during resource reload and font-option reflow. The internal `FormEditBox` observes `setHighlightPos` to retain a selection anchor unavailable through the public native getter API; the pinned implementation routes every anchor write through that setter. Recheck that assumption against updated source. This helper owns no second text value and uses no reflection or mixin. Rerun the catalog and affected inline/auxiliary form controls, including refused construction and shutdown, against the same packaged artifact.

## Source and value inspection

See [source and value inspection](form-inspection.md#source-and-value-inspection).

## Contextual field information

See [contextual field information](form-inspection.md#contextual-field-information).

## Identified submission and operation feedback

See [identified submission and operation feedback](form-inspection.md#identified-submission-and-operation-feedback).

## Auxiliary field editors

See [auxiliary field editors](form-fields.md#auxiliary-field-editors).

## Qualification boundary

Pure comparison checks cover extracted geometry/navigation, bounded active form structure and catalog identity/admission. Compilation covers pinned API linkage. The opt-in native example fixture separately exercises recursive/reference/catalog controls, actual JSON save/reopen and selected native language/font reload. [Verification](verification.md) records exact artifacts, observations and limitations. Physical IME, host clipboard, spoken narration, native rendering on other operating systems and maximum document/heap cost retain explicit qualification limits. Shared composition, consumer migrations, dedicated/integrated owners and the installed pack have separate exact-artifact receipts in that record. Service measurements do not establish native frame timing or long-session retention.

## Optional field slots

See [optional field slots](form-fields.md#optional-field-slots).

## Reference titles and preview feedback

See [reference titles and preview feedback](form-fields.md#reference-titles-and-preview-feedback).

## Known-choice value captions

See [known-choice value captions](form-fields.md#known-choice-value-captions).

## Inline native control adapters

See [inline native control adapters](form-fields.md#inline-native-control-adapters).

## Header text alignment

The native workspace header supplies explicit first-text-line offsets to the measured header flow. The title and breadcrumb align beside the native history controls; a wrapped title expands the row instead of overlapping its subtitle. Whole rows still stack in their authored order when their minimum widths do not fit. The existing four-argument `HeaderLayout.measure` retains its original behavior; the overload with an offset map adds alignment without changing the public offer record. Drawing and control hit bounds consume the same placements. Native qualification belongs to the current candidate, separately from the neutral measurement checks.
