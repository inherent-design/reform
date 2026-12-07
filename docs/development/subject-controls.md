# Compose controls over one subject

Use `SubjectForms` for document-free values such as a preview subject. The catalogue covers toggle, choice, text, and number controls. It shares the same canonical native parts, semantic spacing, raw input, and guarded gesture path as field controls. A subject has no settings writer or configuration schema.

## Start with the catalogue

[SubjectControls.java](../../examples/starter/src/main/java/example/reform/SubjectControls.java) is a complete builder-only example with all four families, a group, a row, a conditional slider, information, and an actual guarded action. Its optional custom slot adds projected-value text inside that same form. It uses one complete `Subject` value and pure typed lenses; the action changes that subject rather than a duplicate local field.

`SubjectForms.of(scope, id, type, initial, builder -> ...)` creates the form once. `toggle`, `choice`, `text`, and `number` return staged control declarations with labels and help. Number presentation can select input or slider-with-input; a slider requires a declared numeric mapping and finite admitted bounds. Interaction steps do not narrow the accepted domain. The example's initial 0.371 is a legal non-preset value, not an index into a list of poses.

`group`, `row`, `when`, `information`, `action`, and `custom` compose ordinary content without hand-assembling a tree. Stable keys are unique across the declaration, including inactive branches. The standard allowance is sixteen value controls; groups, companions, reads, and derived nodes also consume their existing finite budgets. Builder handles seal after construction and refuse later mutation. Subject captions use `UiText` for declared cached inputs; wrap a fixed translated `Component` with `UiText.of`. Form-spec captions are captured immutable metadata. Choice values are captured and checked; missing selections remain visible as such rather than silently choosing the first option.

## Extend the same subject

`SubjectForms.compose(scope, id, type, initial, context -> view)` is the custom root factory. Its context provides the actual accepted `value()`, projected `displayValue()`, controlled bindings, numeric gesture adapters, and owned scope. `builder.custom(key, context -> view)` uses the same context in an otherwise ordinary catalogue form. Use these extension points for layouts or controls the catalogue does not express; do not create another accepted-value cell.

A binding's lens replaces only its declared part of the latest admitted complete subject. Preserve unrelated properties explicitly. The library validates and snapshots the complete result through its original type and budgets. Pure projection is not write authority; custom code must retain declared reads and actual commands.

## Separate a drag from acceptance

`form.value()` is accepted state. `form.displayValue()` can include one admitted slider proposal, while `form.presentation()` carries read-only provenance. Pointer moves do not create one accepted edit each. Release submits one guarded commit; Escape discards an unentered proposal and restores accepted display. An unrelated subject change, branch retirement, permission withdrawal, or final close invalidates old captures. Equal values after a new revision do not revive stale authority.

Conditions use accepted values by default, so unrelated sections do not flicker during a proposal. Removing a branch cancels its interaction while retaining inactive accepted data. Reflow preserves the form/root and permitted raw buffers; remount after retirement requires fresh interaction admission. READ/EDIT restrictions still apply even if a control is visible or enabled.

## Feed a preview

`PreviewController` borrows the real editor/provider/graphics owner. Use the exact same subject type and form. `Automatic.SUBJECT_PROPOSALS` permits quiet proposal updates after initial explicit activation; it coalesces through the existing request lane rather than preparing on every pointer event. A resource change or revoked admission requires explicit preparation again.

The complete independently compiled [proposal scene](../../examples/platform/src/main/java/example/reform/platform/PlatformSubjectProposalChecks.java) consumes actual non-preset subjects through a prepared graphic, distinguishes proposal versus accepted output, restores accepted consumption after cancellation, promotes a confirmed release without duplicate preparation, and rejects a held obsolete result. It borrows its existing preferences editor; a preview is not a reason to invent a settings document. [Preview controls](component-previews.md) and [preparation](previews.md) own effects, currentness, cancellation, and graphics lifetime.

[Verification](verification.md) separates actual consumed/drawn results, engine tests, native input, and remaining final qualification. A READY label or matching projected value alone does not prove which graphic was drawn.
