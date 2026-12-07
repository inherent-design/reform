# Updating an integration

Use the matching source tag and artifact when updating. Keep the exact build pin separate from the installed runtime window, and qualify the APIs and behaviors your integration uses. [Runtime admission](development/runtime-admission.md) owns floors, stable families, qualifier guards, and private exceptions; [publishing](publishing.md#consumer-resolution) owns dependency resolution.

## Canonical schema and host APIs

The 0.7 API family is source-incompatible with the previous complete-definition and positional-mount APIs. `Schema<T>` replaces `DocumentDefinition<T>` as the actual complete definition; use `Schema.record` or `Schema.of`, and use `schema()` accessors. `FieldRef` binds a path/type to that exact schema. Existing stored IDs, codecs, defaults, paths, envelope versions, and omission/null meanings do not change merely because the Java API changes.

Use `ClientReform` and its role-specific handles for ordinary client registration. `FormSpec` authors canonical fields over the same schema. `ManagedScreens` owns a new standalone screen; `ClientUiMount.builder` borrows an existing host. `SubjectForms` supports the four control families and custom composition over one subject. Do not keep an old and a new owner writing the same source.

An integration using these APIs needs an API floor in the 0.7 family; public 0.6 artifacts do not supply them. Keep exact development pins and reviewed qualifier exceptions separate from stable runtime admission. This branch's unpublished candidate is not a claim of public availability. [Install](development/install.md) and the compiled [starters](../examples/starter/README.md) own current construction.

Stored-data changes require an explicit [schema history and recovery policy](development/versioned-configuration.md). Reading/opening does not upgrade files. Preserve actual authority, history, application timing, and serializer ownership during source migration.

## Setting facts and recovery

Structured `ClientEntryFacts` and `FormEntryFacts` require an API floor of **0.6.0**. Public 0.5 artifacts do not supply these methods. Existing metadata records, their constructors and record patterns, and text-only declarations retain their shapes. Do not raise an application's floor solely to match its build pin when it uses no newer contract.

Declare applicability and application requirements from the actual owner. Cached status observations keep requested, saved, startup, and running values distinct. [Setting facts](development/setting-facts.md) describes quiet and labeled presentation, Information, preferences, and failure behavior. The native quiet default changes presentation, not the application's saved values or format.

The reviewed [icon catalog](development/icons.md) contains 8×8 fact glyphs and separate 12×12 action/source assets. Symbols supplement meaningful text, tooltips, and narration; they confer no application behavior or authority.

Workflows now reveal unavailable whole-document diagnostics and the original admitted Retry without creating a parallel editor. Repeated failure retains the source; an explicit successful retry opens the same owner's editor. Recovery eligibility refreshes independently of the caption. Custom availability callbacks must remain bounded and truthful; see [workflow recovery](development/workspace-navigation.md#typed-destination-links).

## Preserve original ownership

No new settings-file migration is required by these presentation APIs. Keep definitions, codecs, saved paths, defaults, validation, history, permissions, and application timing with their original owners. Check invalid raw drafts, unavailable sources, recovery, retained focus, narrow layouts, saving, and fresh reopening where affected. A compile or an admitted version does not establish runtime effects.

Earlier component grammar and custom-JSON adoption guidance remains in the [0.5 transition](migration-0.5.0.md). Published entries, artifacts, versions, and licenses retain their historical meanings.
