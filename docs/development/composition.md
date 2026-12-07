# Form composition

Compose settings from their existing definitions and owners. Layout describes relationships and available space; it cannot change a value, admit a source, create a second draft, or authorize an effect. [Client workflows](client-workflows.md) retain the actual document sessions, and [presentation](presentation.md) owns native measurement and navigation.

Use the [quickstart](getting-started.md) to create the initial form. Declare relationships and labels first, then add entry facts or scoped themes as needed. Geometry and host lifecycle remain shared services.

## Canonical field layouts

`FormSpec.forSchema(schema)` builds one immutable authored packet over the existing schema. Give it a title and stable sections, then use `FieldViews.toggle`, `text`, `number`, or `choice` with that schema's actual `FieldRef`. Fluent label/help/step calls return new declarations; building seals a copy. Uncustomized fields retain their generated presentation and order. Duplicate placement, foreign schemas, incompatible domains, and conflicting custom factories refuse.

`FieldViews.choice(field, choices)` offers typed values without changing the field's accepted domain. Each `ControlChoice` has a stable key, label, and captured value. `FieldViews.number(field).step(value)` configures interaction rather than validation. `SLIDER_WITH_INPUT` additionally requires a declared numeric mapping with admitted slider bounds; exact legal values must remain enterable.

`FieldConditions.equalTo(ref, value)` supplies a typed condition. `when` and `enabledWhen` intersect field admission; missing/invalid/unavailable input remains unavailable rather than silently becoming false. Group/row/condition/information/action/custom declarations lower to the original canonical parts and semantic layout. A disappearing branch retires its interactions while preserving inactive accepted data and permitted errors. It grants no READ or EDIT authority.

`editor.field(scope, ref)` is the custom-control bridge. Its parts borrow the same raw input, validation, feedback, history, and guarded command; use the actual scope rather than creating another field draft. [Subject controls](subject-controls.md) supplies the equivalent document-free catalogue and custom-composition route.

## Author relationships and groups

`FormPresentation.withLayout(FormLayout)` adds immutable local declarations. `FormLayout.Row` declares two or three distinct sibling leaf paths in their displayed order. `FormLayout.Group` declares a titled box, optional localized help, and one to 128 sibling fields or subtrees. Direct scalar and reference controls can share rows, including defaulted booleans. Other defaulted values use structural override editors and belong in groups rather than direct rows. Layout paths retain their real identities; labels do not rename them.

See the [complete maintained example](../../examples/native/src/main/java/example/reform/NumericExample.java) for construction, imports, and the actual host/service bindings.

An explicit numeric `FormPresentation.Range` already supplies its endpoint relationship and group. Do not also declare a `Row` for those endpoints. A surrounding layout group may contain the complete range. A related row or range cannot cross sibling group boundaries. Layout admission checks declared shapes without decoding values, constructing defaults, or reading sources. Owner validation still checks the actual complete candidate.

During composition, `FormComposition.resolve` produces one immutable flow of actual fields, related rows, and presentation boxes. Both the native body and field-navigation projection consume it. Group members and related fields retain their authored reading order; inactive or absent members are not manufactured. `FormCatalog.snapshot(model, presentation)` uses that same order without changing the record definition or compressed codec. Presentation box identities remain separate from document field paths. The complete destination graph and its group-navigation behavior remain part of the [presentation contract](../design/presentation-api.md#typed-navigation-and-return-state).

`FormTarget.Field` retains an actual data path, including stable collection-row IDs. `FormTarget.Section` retains a `group:` or `range:` layout identity within the admitted owner. `FormComposition.navigation` projects those targets from the same resolved sibling flow as the body, with a caller-supplied complete node budget. A missing admitted field keeps its identity with absent content; it never selects another row by index. The native form index localizes and caches this projection once per model/language generation. Workspace and standalone navigation consume the same projection, and `SettingsForm.focusTarget` reveals an existing field or measured group anchor without creating a setting path, another editor, or a source operation. A hidden or absent box is not a successful reveal.

Each form admits at most 128 rows and 128 groups, with unique layout IDs, one row/group membership per sibling field, and at most six nested authored groups. Structured children can have their own groups. The native panel reserves additional framing for a composed section and range. Keep hierarchy shallow and use a focused subtree or auxiliary editor for complex records; nesting does not make an oversized page easier to use.

Use existing catalog field help or the field's `.help` translation for an inline explanation. Keep it short enough to support the choice. Full purpose, source facts, effective values, and related settings remain available through the contextual information action. Validation and availability feedback remain beside the affected field even when detailed information is closed.

`FormCatalog.Section.withSupplementalHelp(String)` carries additional owner-resolved facts separately from the translated purpose. Use it for actual application timing, inactive-owner context, or other facts that a resource translation must not replace. Each supplemental text is bounded to 4,096 characters and is appended as supplied; the caller owns its localization and snapshot freshness. Ordinary help uses its translation key and fallback, including an empty fallback captured before language resources were loaded. An absent translation with an empty fallback remains empty. Shared native field help, navigation help/search, and guarded field information retain the supplement. The neutral catalog's search remains label-only. Uniform document facts may belong once in the placement context; mixed field effects stay near their controls. A supplement does not change authority, validation, or application timing.

## Field captions and help

The API supplies `FormPresentation.FieldText` for an actual static field path. Use `withFieldText(List<FieldText>)` to declare natural captions and help independently of structural catalog sections. One root section can therefore retain catalog/search for a flat feature form without declaring a section per field. `RowLabels` remains for dynamic row captions. Field text does not add catalog entries, reorder fields, alter codecs/defaults, create an editor, or grant authority.

See the [complete maintained example](../../examples/native/src/main/java/example/reform/NumericExample.java) for construction, imports, and the actual host/service bindings.

The four-argument constructor derives the help key by appending `.help` to the caption key; the five-argument constructor accepts a separate help key. The complete constructor also accepts supplemental help. Resource translations replace the declared caption or purpose fallback, while supplemental facts are appended unchanged. Callers own those facts' localization and snapshot freshness. Native control labels/help, navigation/search, guarded information, review, conflict, import, and batch field captions use this same presentation. Wrapper parts retain their owning field's text; a distinct nested field does not inherit its parent's caption. Existing generated keys remain the fallback.

Declarations require real static field paths, with no session row IDs, root path, or synthetic field groups. A field cannot have both an exact `Section` text declaration and `FieldText`; migrate that per-field text rather than keep competing owners. Paths are checked against the declared type without decoding values or constructing defaults. Each translation key is bounded to 256 characters, each caption to 1,024, and each purpose/supplement to 4,096. Declaration count, caption size, and aggregate text also respect the catalog's `Limits`; changing limits later rechecks the complete declaration. The structural section cap stays 128. Localized field/search text is admitted at the existing model/language projection boundary; exhaustion reports unavailability instead of publishing a truncated index. Runtime and native qualification are recorded separately in [verification](verification.md).

## Entry metadata

`form.withEntryMetadata(Map.of(path, metadata))` attaches bounded `ClientEntryMetadata` to an actual declared field without opening the form or changing its source. The direct screen equivalent is `screen.withEntryMetadata(map)`, declared before activation. Aliases retain the same declarations and actual owner. Duplicate declarations for a field are rejected. Collection, optional, variant, and record fields keep their actual shapes; metadata admission does not reuse the scalar/reference restriction for artwork. Both existing public entry/options record shapes remain unchanged, including Java record-pattern compatibility.

Each `ClientEntryMetadata.Fact` declares an applicability, editing context, or application requirement caption. Exact duplicate facts render once in their original order; different requirements remain distinct. Native fact labels flow in authored order and wrap across the offered row width. The quiet default omits repeated captions; the optional labeled mode adds them. Icons and explanations require explicit structured declarations, never caption parsing. See [setting facts](setting-facts.md) for live status, Information, keyboard focus, and the library presentation preference.

The footer follows the measured explanation/control row and wraps across its offered width, including the narrow stacked form. `ClientTheme.TextRole.INFORMATION` gives it an informational role separate from supporting help and errors. Visible text and focused-control narration use the same translated captions. Essential facts do not depend on an icon, color, or hover.

These are owner-declared presentation facts, not permissions, observed effective values, or proof of application. Derive them from the same source as existing `ApplicationEffects`; keep availability, validation, and save/application receipts authoritative. A mixed or unverified owner-managed requirement must keep its actual explanation. Declare snapshots before activation; no source resolver or effect is called to paint a footer. Invalid declarations retire the just-opened form before propagating their original failure. A custom component that deliberately replaces a generated entry retains responsibility for its declared content. The affected native and actual consumer checks are recorded in [verification](verification.md#workspaces-and-navigation).

## Automatic layout

A field uses an inline label and control group when their measured content fits. Its description and diagnostics belong below the label. Narrow fields stack the controls below that text, and compound controls flow in their authored order. The panel compares the two measured arrangements and uses the shorter one, preferring inline on a tie. A label-free action group consumes no empty text column. Choice controls use the width of their admitted captions rather than a universal text-input width.

Explicit control clusters keep related controls such as numeric decrease/increase on the same line when the complete cluster fits. `FormGeometry.controls` and `fieldTracks` accept joined-adjacency indices without changing widget order or focus identity. A cluster wider than the entire offer falls back to bounded member flow; impossible integer extents refuse rather than wrapping coordinates. The panel supplies native stepper clusters automatically.

Related columns require an explicit relationship. Two or three fields share a row only when all measured minima fit; otherwise they retain their order vertically. A pair of neighboring fields does not establish a relationship, and similarly named numbers do not establish a minimum/maximum invariant. An exact input remains available when a slider cannot represent its value.

The native panel preserves each widget's intrinsic offer separately from its assigned bounds. Shrinking and expanding the window must not progressively reduce a retained input's preferred size. Reflow keeps the draft, selection, caret, focus, and stable row identity. Content bounds drive measurement, wrapping, painting, hit testing, and focus scrolling together.

Related-row alignment keeps supplemental facts and status beneath the entire aligned row. Footer widgets move by the full added row height, while ordinary controls retain their centered or stacked alignment. Wrapping and repeated reflow preserve each footer widget's identity and relative spacing.

Parents own placement, controls own intrinsic measurement, and presentation derives from actual available space. Preview content remains inside a measured viewport; ordinary settings keep their two-dimensional layout.

## Semantic roles and screen regions

`FormTokens` supplies immutable native defaults for spacing, control offers, text measures, and color roles. `Space` distinguishes inline, text, field, content, related-field, section, and screen spacing; equal values do not make those meanings interchangeable. `Control` supplies intrinsic offers for action captions, numeric/text inputs, sliders, steppers, information, and units. `Measure` owns shared navigation/editor/information minima, independent title/status offers, and preferred reading columns. Small entry screens constrain their whole frame to that native-font-measured reading offer, keeping the heading, choices, and Back/Done together. `FormGeometry.centeredWidth` centers an intrinsic offer inside its parent and keeps the full available width on narrow parents. Reading columns guide layout; they never limit authored text. `Color` separates surfaces, lines, focus, primary/supporting text, active text, and errors. Native fonts and GUI scaling remain Minecraft-owned; the information glyph retains its local Unicode font. These are logical GUI pixels and roles, not physical display pixels or domain validation limits.

Keep reference values, semantic roles, component offers, and per-instance state distinct. Keep graph coordinates, domain previews, row identities, and per-view state local. Do not create a token for every literal or couple roles merely because their current values match. No mutable global theme service or environment provider is added.

`FormGeometry.screenFrame` assigns measured title, context, scrolling content, status, and action regions. Every returned region lies inside its host and ordinary regions do not overlap. Measure text with the actual font before requesting a frame. When chrome cannot coexist with usable content, explicit flags move the header, status, or actions into scrolling content; callers must mount that content rather than ignore it. Long-coordinate containment checks avoid overflow. The native adapter applies this contract to auxiliary forms and retained editors, with explicit parent offsets for mounted views. Compact status text remains a bounded summary; complete diagnostics retain their owning field, body, operation, or information view.

`ClientControls.action(font, label, callback)` supplies an intrinsic native `Button.Builder` with the shared caption padding and control height. Its parent assigns the final bounds. The owner still guards permissions, context, and lifetime; a shared button is not an authorized operation.

`ClientChoiceScreen` provides a measured entry/context chooser without consumer coordinates. Each `Choice` declares a stable ID, label, help, cached blocked-reason supplier, and action. Reasons remain visible near the disabled control and in native tooltip/narration. Selection checks current readiness again. The supplied Back/Done caption returns to the parent, and reflow retains the actual control focus. Choice callbacks still own admission into their destination. Use this for entry choices, not as a second settings actor or business-rule engine.

## Scoped themes

Presentation declarations resolve immutable values before measurement. `ThemeScope` records authored roles separately from component defaults: a parent that explicitly chose the library's numeric default still takes precedence over a variant. `child(ThemePatch)` applies a nested semantic patch; `componentDefaults(ThemePatch)` fills only unspecified roles. Set, inherit, and library-default operations remain distinct, and duplicate operations refuse. Color roles carry explicit ARGB rather than guessed RGB values.

`ClientWorkspacePresentation.withTheme` sets workflow roles, and `withTextStyle` supplies native `Style` fallbacks by text role. A direct `NativeFormScreen.withTheme(ClientTheme)` declares the same binding before mounting. Auxiliary screens inherit the explicitly handed-off scope; independent workspaces resolve their own declarations. Existing component formatting takes precedence, including the information glyph's Unicode font. No native font manager, GUI scale, mutable global theme, or settings file is replaced.

`FormPresentation.withTheme(FormTheme)` adds root, declared group/range, and field scopes without changing a definition or codec. Declare the layout before its themed sections. A section or field can select `ComponentVariant` defaults and then its explicit patch. Absent section/path identities, duplicate scopes, and incompatible reference variants refuse during metadata admission without reading defaults or sources. These declarations supply scoped roles; use explicit control and graphic bindings for actual input and prepared content.

`FormTheme.Limits` bounds static theme declarations independently of `FormCatalog.Limits`, which bounds a current draft's catalogue projection. The default admits 256 section scopes and 512 field scopes. An owner with a larger declared schema can supply explicit theme limits through the constructor or `withLimits`; all theme builders preserve that admission. This does not enlarge catalogue, draft, layout, or source limits. In particular, declarations for inactive tagged alternatives need not all appear in one current projection. Tightening limits below existing declarations refuses the complete declaration rather than dropping scopes.

`ClientControls.action(font, label, selected, theme)` measures the themed native caption and returns a scoped construction offer. `ClientControls.theme(widget, theme)` binds an existing native control without granting edit or persistence authority. The native adapter stores that immutable binding on the control; unbound game and foreign controls remain unchanged. Owned button/cycle captions and input glyphs retain native submission, caret, selection, and editing behavior. The 1.21.1 adapter handles its special alpha 0–3 normalization only for explicitly bound ARGB text. Native glyph clipping still applies: the supplied 1.21.1 shader discards glyph alpha below 0.1, so an explicit alpha of 3 can be invisible. The adapter prevents opaque RGB normalization; it does not replace that shader policy. Update the mapped native call-site checks when porting these hooks; compilation alone does not qualify rendering, IME, accessibility, or input behavior.

## Tooltip and contextual information

Brief control help uses the native `Tooltip` path. The pinned game implementations initialize its delay to zero and schedule it from native hover or keyboard focus; scheduling still waits for a native render/extraction opportunity. A caller configuring its own native control can use `setTooltipDelay(Duration)` for an explicit nonnegative delay. This does not add a library preference, background timer, or another settings owner. Help observations must distinguish eligibility, scheduling, extraction, and actual display rather than treating the delay as an end-to-end latency guarantee.

Keep this tooltip noninteractive. Put links, related-field actions, and longer explanations in the explicitly opened information or choice surface. The retained information target does not change merely because the pointer crosses another control. Closing contextual information returns to its original field when that owner remains inspectable. Currentness and READ withdrawal apply before rendering private content; a retired control must not retain a separate delayed publisher.

Keep important validation and recovery beside the field as text. Native keyboard-focused tooltip scheduling supplements that feedback and does not replace it. Repairing the actual cause removes its error tooltip; making a label look malformed does not establish a validation issue. The native help checks and their clock, input-route, and presentation limits are recorded in [verification](verification.md#components-and-layout).

## Stable location and history

The header places one Back/Forward pair beside the workflow breadcrumb in its existing location slot. Glyph-only native controls retain readable action names, disabled state, focus, and themed text. History still restores the actual workflow destination/bookmark. It is distinct from selecting an ancestor.

The breadcrumb draws ancestors as text links, muted `>` separators, and the highlighted, underlined current item. The current item is descriptive and cannot activate. Long paths expose an explicit Location menu and retain the complete path in narration and the tooltip. The menu remains the hierarchy frontdoor; a clipped title never changes the destination identity. No duplicate hidden ancestor controls are mounted. Each descriptive narration contains the complete path once.

`HeaderLayout.location` measures the history pair and the remaining path offer independently of current route text. Short offers flow in authored order, and the existing header-in-content policy moves required controls into the scrolling tree. Workflow navigation and Home no longer mount duplicate history buttons in their bodies. Selective standalone forms retain their existing navigation region, using the same native arrow controls and guarded history service; they do not acquire a workflow owner or workspace header.

## Compose actual owners

`ClientWorkflowLayout.Placement.inSection(Section)` frames selected paths with a stable content-box ID, native title, and help. `Section.withEyebrow(Component)` supplies a short context label above the box when useful. Navigation categories and content sections are separate declarations. Several placements may expose different fields from one retained document; a content box does not create a new save scope.

See the [complete maintained example](../../examples/native/src/main/java/example/reform/NumericExample.java) for construction, imports, and the actual host/service bindings.

Section placements must remain contiguous within an owner page. Reusing a section ID requires the same title and help. Aliases and ancestor/child selections still mount one actual control once, and retain the same actor, history, and source checks. Different owners retain different source identities even when their field paths match. Preserve meaningful source and application differences in labels and help instead of using a box to imply a transaction.

## Actions and information

Keep Done, Revert, Review changes, and the actual save/apply action outside the scrolling form. **Document actions…** opens an explicit auxiliary view over that same document. It groups history, source/default operations, results, and draft lifetime as flowing native buttons. It neither replaces the form body with an action mode nor repeats a button's title as another row label.

The action view names the actual document and context. Defaults, reload, import, and save affect that document, including fields outside the visible box. Owner-supplied defaults captions and help retain their declared baseline. Returning retains the settings page and draft; selecting an action returns to the actual owner before invoking its current guarded callback. An obsolete menu cannot repeat an operation.

Domain operations retain their explicit context, blocked reason, progress, and result. A visually compact button does not remove confirmation, permission, source-revision, or lifetime checks. Separate [saved and applied outcomes](owners.md), and preserve a pending or unknown result across navigation.

## Check the actual interface

Compare normal, narrow, high-GUI-scale, and long-label layouts through actual native screens. Check field and footer bounds, text/control separation, group containment, action order, keyboard traversal, subject narration, and grow-shrink-grow reflow. Exercise invalid and inactive drafts, aliases, source conflicts, saved reopen, and pending operations using their real owners. A passing geometry unit test or independent example does not qualify a consumer's declarations.

Record the exact product and observer artifacts with screenshots and native checks. Report text scaling and input costs in the scene actually measured; compilation and service timings cannot establish native rendering or full-pack performance.
