# Updating an integration

Use the matching source tag and artifact when updating. Keep the exact build pin separate from the installed runtime window, and qualify the APIs and behaviors your integration uses. [Runtime admission](development/runtime-admission.md) owns floors, stable families, qualifier guards, and private exceptions; [publishing](publishing.md#consumer-resolution) owns dependency resolution.

## Preview presentation API

The 0.8 preview presentation API is a source break from 0.7. Replace no-argument and positional-height preview helpers with one immutable `PreviewPresentation`, selected before mounting:

- `controller.content(presentation)` and `composition.content(presentation)` assemble their original controls.
- `Views.preview(key, controllerOrComposition, presentation)` mounts the original viewport or pane group.
- `PreviewPresentation.standard().withViewportHeight(heightOffer)` replaces `content(heightOffer)`; `withLayout(PaneLayout.STACKED)` selects vertical panes.
- A custom mounted host uses `controller.attach(presentation)` and the original Slot lifecycle. Managed leaves supply that declaration automatically.
- `view.widget(title, presentation)` and `graphic.widget(title, camera, presentation)` return `PreviewWidget`. Direct hosts must forward hide/reveal through `setVisible`, rather than writing the raw native field.

This changes no stored schema, settings file, source owner, camera, frame port, or runtime application. Original 0.7 controllers and frame capabilities keep their admission and retirement semantics. Routine loading becomes quiet until the shared 800 ms threshold; meaningful diagnostics remain. [The guide](development/changing-previews.md) owns geometry, host motion, and lifecycle details. [Verification](development/verification.md) records exact artifact coverage and public availability; source availability alone does not establish a release.

The direct `PreviewPresentation` constructor takes a fourth component, `Set<Section>`; use `standard()` and `withSections(...)` for ordinary authoring. Standard selects all five optional sections. `subjectControls()`, `cameraControls()`, and `navigationHelp()` expose original-owner content on controllers and compositions. Custom pane layouts can omit optional headings or preparation actions while retaining required status and viewport accessibility. This does not change stored settings or automatic-preparation rules.

## Canonical schema and host APIs

The 0.7 API family is source-incompatible with the previous complete-definition and positional-mount APIs. `Schema<T>` replaces `DocumentDefinition<T>` as the actual complete definition; use `Schema.record` or `Schema.of`, and use `schema()` accessors. `FieldRef` binds a path/type to that exact schema. Existing stored IDs, codecs, defaults, paths, envelope versions, and omission/null meanings do not change merely because the Java API changes.

Use `ClientReform` and its role-specific handles for ordinary client registration. `FormSpec` authors canonical fields over the same schema. `ManagedScreens` owns a new standalone screen; `ClientUiMount.builder` borrows an existing host. `SubjectForms` supports the four control families and custom composition over one subject. Do not keep an old and a new owner writing the same source.

An integration using these APIs needs an API floor in the 0.7 family; public 0.6 artifacts do not supply them. Keep exact development pins and reviewed qualifier exceptions separate from stable runtime admission. The [verification summary](development/verification.md#current-published-coverage) records actual public availability. [Install](development/install.md) and the compiled [starters](../examples/starter/README.md) own current construction.

Stored-data changes require an explicit [schema history and recovery policy](development/versioned-configuration.md). Reading/opening does not upgrade files. Preserve actual authority, history, application timing, and serializer ownership during source migration.

## Modal presentations

Existing full-page creation and managed child/return entry points remain. Use `ClientPopupHost` for compact dialogs and anchored popovers in the same managed or cooperating borrowed native screen. Catalogue bodies retain their original subjects and commands; settings scalar controls use the retained editor's declared auxiliary entry. Structural/adapted native editors retain their full-page route. [The host guide](development/popup-hosts.md) owns the complete construction and native wiring.

The host-extension API floor is 0.7.0. Public 0.6 does not supply this contract. Keep the selected build pin separate from bounded stable runtime admission; unpublished trials also require their exact reviewed qualifier exception. [Verification](development/verification.md#modal-host-extension) retains the original private-candidate qualification.

Standard subject text now offers Discard only while its raw proposal is edited. A clean buffer leaves Escape to its host; custom controlled inputs retain their own declared key policy. Dismissal itself neither accepts a proposal nor saves, applies, or reverts a document. Check affected input, retained draft/history, anchor lifetime, and return behavior when adopting the new host.

## Setting facts and recovery

Structured `ClientEntryFacts` and `FormEntryFacts` require an API floor of **0.6.0**. Public 0.5 artifacts do not supply these methods. Existing metadata records, their constructors and record patterns, and text-only declarations retain their shapes. Do not raise an application's floor solely to match its build pin when it uses no newer contract.

Declare applicability and application requirements from the actual owner. Cached status observations keep requested, saved, startup, and running values distinct. [Setting facts](development/setting-facts.md) describes quiet and labeled presentation, Information, preferences, and failure behavior. The native quiet default changes presentation, not the application's saved values or format.

The reviewed [icon catalog](development/icons.md) contains 8×8 fact glyphs and separate 12×12 action/source assets. Symbols supplement meaningful text, tooltips, and narration; they confer no application behavior or authority.

Workflows reveal unavailable whole-document diagnostics and the original admitted Retry without creating a parallel editor. Repeated failure retains the source; an explicit successful retry opens the same owner's editor. Recovery eligibility refreshes independently of the caption. Custom availability callbacks must remain bounded and truthful; see [workflow recovery](development/workspace-navigation.md#typed-destination-links).

## Preserve original ownership

No new settings-file migration is required by these presentation APIs. Keep schemas, codecs, saved paths, defaults, validation, history, permissions, and application timing with their original owners. Check invalid raw drafts, unavailable sources, recovery, retained focus, narrow layouts, saving, and fresh reopening where affected. A compile or an admitted version does not establish runtime effects.

Earlier component grammar and custom-JSON adoption guidance remains in the [0.5 transition](migration-0.5.0.md). Published entries, artifacts, versions, and licenses retain their historical meanings.

## Graphics composition

Use `PreviewSource.loaded` for actual loaded/applied input and `PreviewSource.draft` for the original editor's validated candidate. `PreviewController.composition` shares subject, camera, and aggregate admission without a dummy editor. Existing single-editor and static entries remain supported. Applications returning changing data declare immutable resources and geometry capacity, then offer stamped frames through actual-ready ports or grouped phases; no settings-file migration follows.

Source/frame composition requires the 0.7 API family. Select an immutable artifact containing those methods; a wider numeric loader interval does not add them to public 0.6 or earlier private builds. Private trials require exact reviewed coordinates and qualifier exceptions. [The guide](development/changing-previews.md) owns authoring and [verification](development/verification.md#graphics-composition) owns tested limits.
