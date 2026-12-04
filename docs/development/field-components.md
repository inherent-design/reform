# Compose generated field controls

Use these bindings to rearrange or extend a generated field while retaining its editor, native input, validation, and history. For a menu from scratch, start with the [quickstart](getting-started.md). For general screen content, use [mounted components](components.md).

## Cached reads and actual commands

### Actual field bindings

`FieldBinding.bind(scope, actions, path, exactType)` borrows the existing `DocumentActions`, exact definition/type, owner context, and stable field path. It creates no document, editor, source read, or save action. Its `state()` is a bounded cached observation of the real draft revision/target, immutable raw draft node, optional typed field value, parse/validation facts, dirty/active state, and edit/submission feedback. Field-codec observation is separate from complete owner validation; a valid sibling remains readable/editable beside an invalid field. Missing rows, inactive values, absent typed values, and unavailable read authority are distinct.

`ClientFieldBindings.field` adapts the same binding to an existing `ClientEditor`. Its frontend observes the actual mounted input's raw text, logical input epoch, caret, selection, acknowledgement, and pending-work state. It reuses existing `canStage`/`canSubmit` restrictions without treating them as owner authority. It does not mount or attach a widget, replace the input buffer, or erase rejected text. [Canonical field parts](#composed-form-fields) and [text input commands](#actual-text-input-commands) supply the native surface.

`edits()` is an actual `UiCommand<FieldEdit<V>>`. Raw/typed scalar edits and existing structural actions target only this binding's fresh exact draft target. Compound typed replacement is currently refused explicitly; use the owner's declared structural controls. No arbitrary JSON patch or alternate whole-document writer is introduced. Native input completion uses the [shared text-input commands](#actual-text-input-commands), rather than bypassing retained text with a direct actor edit.

Invocation rechecks current source identity, actual READ/WRITE authority, field presence/activity, and frontend restrictions. A pending result carries the actual existing owner operation; it is not a fabricated successful edit or save. Effects still use the owner's normal operation admission. Calling an edit inside a pure scope frame refuses before operation submission. Closing a binding releases its observation scope and leaves the owner/editor open.

Nonportable observations use `UiReadKey` with explicit owned snapshot, equality, depth/node, and measured payload contracts. `UiScope.observe`/`derive` admit those reads under the same aggregate budget. `ViewStateKey` retains its separate portable 16 KiB bookmark envelope; accepted field text is not clipped to make it a bookmark. `UiObservation.Available.data()` is therefore an owned `UiSnapshot`, whose `retainedBytes()` is declared payload accounting, not a JVM heap or transport measurement. A correctly qualified snapshot already captured by the exact admitted key can be shared without retaining a second copy. Arbitrary native producer policies remain trusted contracts, not a Java sandbox or permission grant.

`UiScope.observe(key, source)` creates a bounded read-only projection of an existing `UiRead`, not another accepted draft or setter. `refreshObservations()` is explicit, on the host thread, and never a render callback. Source replacement requires a fresh declared binding; a retained key cannot silently change its source/type. Failed/closed sources become unavailable and clear their cached data. Source callbacks are trusted cached-observation contracts, not IO hooks or caller-supplied authorization overrides. Actual owner-backed adapters must retain their own permission/context checks.

`UiCommand<I>` provides cached `UiAvailability`, declared read dependencies for that feedback, and actual invocation. `UiActionResult` distinguishes a local `Applied`, a `Pending` carrying the existing `OperationHandle`, and a durable `Refused` report/cause. None certifies saving or application. `UiBindings.local` adapts a local cell only; it cannot become a document field binding or persistence operation. Other commands must call the actual owner services, which retain their authority and currentness checks. Disabled feedback is not authorization.

All text/readiness projection happens through a declared pure scope frame. Writes through these bindings/scope APIs during projection refuse. Ordinary trusted Java remains outside a sandbox; native extension qualification is still necessary. Runtime admission accounts for mounted node scopes, state/cached observations, declared dependencies, and hooks under `UiLimits`; domain values/catalogues retain their own legal limits.

## Actual text input commands

`ClientTextInput.bind(scope, editor, path)` borrows the revealed field's existing native text buffer and acknowledgment pipeline. It creates no widget, alternate draft, writer, or save action. Its `state()` is a bounded, cached `UiRead` of actual raw text, caret/anchor, native character allowance, and edit feedback. Poll the parent scope outside paint. A hidden, replaced, unreadable, or closed input is unavailable; closing the binding retires only its observation and commands.

`replacements()` accepts a `Replacement` with an opaque stamp from that same binding, a `[start,end)` range, replacement text, and the resulting caret/anchor. Offsets use Java UTF-16 units. The command rechecks the actual owner, current input identity, complete draft revision, native input epoch, raw text, and selection before changing anything. Stale or cross-binding stamps, invalid ranges/selections, surrogate-pair splits, and over-limit results refuse before native mutation or operation submission. Character limits never silently truncate completion text. The stamp is neither portable bookmark data nor a permission grant.

An admitted text change goes through the same quantity mapping, retained input, version acknowledgment, and actual owner edit as native typing. `Pending` carries that actual operation handle; an admitted invalid value remains repairable in the original buffer and follows the original validation/submission guards. A selection-only change returns `Applied` without an actor edit. This is the input-command foundation for completion and intrinsic field parts, not an implementation of a completion catalogue, popup, inline picker, rejected-input/IME support, or the complete revised form API.

### ID suggestion port

The API provides `picker.suggestions(policy)` as a separate read-only query port on that same controller and admitted source. Construction opens no source. `request(prefix)` replaces only suggestion demand; host `update()` observes the declared debounce and enters existing source operations outside paint. A replacement waits for entered work to drain before the latest demand enters. Browse query/caret/inspection and actual draft values remain separate.

The port prefers the source's explicitly supported key-prefix query. Text-only sources use a bounded empty-query listing and exact key-prefix filtering. Page/choice limits produce honest incomplete suggestions, without truncating the field's raw input or claiming that an unmatched ID is invalid. `complete` describes exhaustion of that suggestion query/listing, never reference validity. No inspection lookup or domain compilation runs for partial text. A source change, observed permission loss, or payload refusal withdraws old choices; restored permission cannot revive an old option without a new explicit demand.

`requireField(binding)` checks the exact original actor and declared role before an input can use this port. `move` changes only the local active suggestion. `activeOption()` reads it authoritatively for consecutive native events; `requireChoice(option)` rechecks the exact source stamp, prefix generation, and current key. Neither method writes an input. Native acceptance must still capture and use the original `ClientTextInput.replacements()` command, with its own raw/selection/draft/epoch guards. The port alone does not establish native popup, focus, dismissal, or input acceptance; those are the separate host offer below.

### Native completion offer

The API accepts an optional `CompletionParts(picker.suggestions(policy), label, visibleRows)`. The offer belongs to the same field family and appears only with that surface's original revealed native input. An orphan, duplicate, or foreign offer refuses before native attachment. The declaration does not admit its source while the input is collapsed.

The native host prepares a bounded popup outside the scrolling body's clip, using the original input's measured position. `ClientTextInput.State.focused()` reports actual focus; the popup uses a local active descendant while the original EditBox retains native focus. Choosing a suggestion invokes that input's stamped replacement command. Source keys remain exact UTF-16 values, distinct from bounded native row identities. Popup snapshots, input captures, and row metadata share the admitted presentation budget. Rendering does not query or resolve the source. A partially cropped original-input anchor withdraws popup exposure without accepting a value or discarding its current suggestions. When geometry recovers, an already current popup may reappear; geometry alone does not start another search.

A withdrawn suggestion source closes its offer. Restoring READ alone cannot reopen it; an explicit current demand and the original input admission are required. Entered work retains its actual lifecycle and drain observations.

### Owned list position

`ChoiceListParts.withViewport(binding)` optionally declares a stable row anchor independently from active navigation and accepted values. Existing constructors retain their default local behavior. The native adapter restores that anchor within its current offer, and reports native wheel/drag or keyboard positioning through the declared command outside placement/paint. Placement can clamp within the available rows without selecting a value. The shared picker assembly binds the source-stamped controller anchor, and waits for a return window to finish reading before applying it. Suspending that assembly clears native row/callback payloads while the same controller retains only bounded return metadata. Native checks cover the shared picker’s actual workflow return/focus path on all four targets. Independent caller declarations still need their own mounting, authority, and native evidence. [Verification](verification.md) records the scoped results and remaining cases.

## Composed form fields

`ClientFormOptions.withComponent(path, component)` declares a scalar/reference field composition in the actual generated form. `SettingsScreen.withComponents` supplies the same boundary for a standalone form. The component runs once per admitted field/session lifetime and receives its scope and `ClientFieldParts`. `parts.binding()` is the actual owner/path/type binding; `parts.input()` lazily borrows the same text-input command path when the field uses text rather than a cycle. There is no second native input, actor, draft, or save action.

A field family provides `label`, `description`, `control`, and `feedback` descriptions. `parts.standard(key)` assembles a vertical standard variant. Exactly one label, control, and feedback part is required; description is optional. Missing, duplicated, or foreign parts refuse before native attachment. A composition can add ordinary shared component text/actions/flow around those parts. Native controls keep their original caption semantics, quantities, validation, source actions, and responders; component declarations cannot inject an arbitrary widget into the description.

`parts.controlSurface(key, replacement, nativeExpanded, nativeLabel)` replaces the default control presentation while retaining a field-owned native-control disclosure. It fills the required control role; label and feedback are still required. The opaque surface and original-input slot cannot authorize another field, and an orphan input or duplicate default/surface control refuses. The replacement is a shared `ViewSpec`, not another native widget or effect callback. Reference surfaces reveal the original raw input with its information/dependency actions, using the replacement picker instead of a second full-screen chooser. Other scalar controls retain their ordinary units and auxiliary controls. The original buffer, native responder, input acknowledgment, and owner edits stay authoritative.

The controlled `nativeExpanded` binding uses the ordinary retained disclosure policy. A collapsed native input is unavailable through `ClientTextInput`, even while the field's guarded picker may still stage an explicit choice. Reopening retains the original buffer and control lifetime. Qualification of raw text, caret, focus, pending receipts, and actual closure is separate from the structural surface contract; this is not autocomplete or arbitrary field hosting.

```java
var composedOptions = options.withComponent(FieldPath.ROOT.field("enabled"), (scope, parts) ->
    Views.column("enabled", List.of(
        parts.label("label"), parts.description("description"),
        parts.control("control"), parts.feedback("feedback"))));
```

Field components share one form-owned `UiLimits.STANDARD` aggregate root, rather than multiplying the payload allowance for every field. Their local state survives native reflow and temporary hiding while the same owner/session/path remains. Hidden attachments cannot dispatch; removed paths, replaced sessions, and form closure retire their scopes. Cleanup closes the presentation root and leaves domain ownership to the existing editor lifecycle. A separately declared native adapter or dedicated editor cannot also declare this component for the same field. The API provides the explicit single-contribution option below; it preserves the original field parts and native input lifetime.

### Composing an adapted native control

`ClientFieldComponent.withNativeControl(adapter, content)` declares one adapted field contribution, registered intact with the existing `withComponent`. The form mounts the adapter through its ordinary bounded native-control pipeline and supplies that root through `parts.control`. The content arranges the same field's required label, original control, and feedback, including measured frames or clips. Neither factory runs during declaration. It creates no second owner, draft, responder, or save action.

```java
var composedOptions = options.withComponent(distancePath,
    ClientFieldComponent.withNativeControl(nativeAdapter, (scope, parts) ->
        Views.column("distance", List.of(
            parts.label("label"), parts.control("control"), parts.feedback("feedback")))));
```

The adapter still owns native child input, narration, and consumed-event behavior; it cannot replace a borrowed input's responder. Existing native tree, geometry, currentness, synchronization, fallback, and disposal rules remain in force. `controlSurface` is a competing control strategy and refuses for an adapted contribution. Nested native contributions and delegating this registration marker from an unrelated component also refuse. Separate `withControl` plus field/section declarations remain conflicts in either order. Section-wide adapted composition is not added by this factory. [Verification](verification.md) records the actual qualified targets and limits.

Generated field surfaces retain their original form host and bindings. Use the supported canonical parts for custom composition; an arbitrary widget factory is not a replacement for the field's input, validation, authority, or lifetime contract.

### Typed inline field editors

The API provides `ClientFormOptions.withFieldEditor(path, exactType, factory)`. Its `ClientFieldEditor<V>` receives the existing `UiScope` and typed `ClientFieldParts<V>`. The path must identify an admitted scalar or reference field, and `exactType` must be that definition's actual `ValueType` instance. A matching codec or shape is insufficient. Type mismatch refuses before the factory runs. Registration runs no factory and retains the existing 256-contribution bound; duplicate paths and competing field components, native adapters, sections, or auxiliary editors refuse rather than select an implicit priority.

Arrange the original label, control, and feedback exactly once, using the ordinary semantic declarations. `field.standard(key)` supplies those parts together. `field.binding()` borrows the same restricted raw/typed edit path and owner validation; it exposes no save or application action. The original codec, defaults, history, complete validation, and source remain authoritative. The optional `field.input()` reports whether that actual field has a native text buffer; a factory must not assume every scalar provides one. Native-control adapters and dedicated auxiliary `FieldEditors` remain separate supported escape paths.

Register cleanup on the supplied scope before allocating resources. Failed field construction closes that partial scope and leaves the borrowed owner and draft alive. Closing the field retires its observations and commands without closing the document. Addon callbacks are trusted code; the host cannot recover an unregistered external allocation or sandbox arbitrary work.

The independent platform example `PlatformTypedEditorExample` registers two explicit numeric presets beside the original input. Each command sends a `FieldEdit.Typed` through the existing binding; neither rendering nor declaration opens another owner or writes a file. The example project compiles against the packaged Maven input. Qualification and remaining native cases belong in [verification](verification.md); the exact native scope is recorded separately from packaged compilation.

An explicit `FieldEdit.Typed` scalar choice uses `DraftEdit.SelectScalar` with the current exact draft target. Each accepted choice has its own Undo boundary; two preset choices undo to the previous choice, then the original value. Raw text and unit input retain their existing typing groups. Stale or foreign scalar selections refuse without changing the draft. The edit-request codec appends the bounded `scalar_selection` variant; callers must not send it to an older library, and exhaustive handling of the sealed `DraftEdit.Action` hierarchy must account for the new subtype. This changes no stored setting format and does not define continuous gesture commit/cancel behavior.

### Canonical generated sections

`ClientFormOptions.withSection(target, component)` composes the actual fields of a generated group or range under one retained component scope. `SettingsScreen.withSections` supplies the same declaration for a standalone form. The target is a `FormTarget.Section` from the form presentation, such as `group:profiles` for a declared `FormLayout.Group`, or `range:distance` for a declared range. A workflow navigation section ID is a different identity and cannot manufacture a group or field path.

The component receives `ClientSectionParts<T>`. Its `fields()` preserves the generated section's declared order; `field(path, exactType)` returns that field's actual `ClientFieldParts`, requiring its exact declared type. Every field must contribute its own label, control, and feedback exactly once. A section admits one to sixty-four scalar/reference fields from one owner. Overlapping section declarations, dedicated editors, and competing field components or adapters refuse before attachment.

```java
var sectionOptions = options.withSection(new FormTarget.Section("group:profiles"), (scope, parts) ->
    Views.column("profile-fields", List.of(
        parts.field(MODELS_PATH, PROFILE_ID_TYPE).standard("models"),
        parts.field(ARTWORK_PATH, PROFILE_ID_TYPE).standard("artwork"))));
```

This lets two field-owned picker surfaces and one complete-draft preview share their original form panel, scroll owner, aggregate UI budget, and editor. `parts.editor()` borrows the actual retained editor when the host has one; it never creates another wrapper. `parts.graphics(limits, maximumViews)` borrows that workflow's aggregate graphics service without preparing anything. A standalone form without that service refuses with `ui.preview_host_unavailable`; this API does not invent a standalone preview host.

The section factory runs once per admitted owner/session. Native reflow updates the original controls while retaining the component tree, local cells, draft, and input buffers. When the generated body is no longer mounted, its managed contributions suspend before another body borrows preview admission. Returning retains local state but does not replay a preparation. Owner/session retirement closes the scope. Factory failures retain the original failure for inspection and use the ordinary generated controls; a successful compile alone does not qualify authority, fallback, input, or native lifecycle behavior. [Verification](verification.md) owns the version-attributed observations and omissions.
