# Proposed API shapes

These are design-level Java contracts, unavailable in dev.96. Snippets omit imports/boilerplate and are not compiled product APIs. The named inputs, results, ownership and algorithms are normative; an implementation may consolidate names while preserving the contracts and migration map. Existing names such as DocumentActions, DraftTarget, ReferenceActions and GraphicLimits retain their actual implementation meaning.

## Namespace and construction

Neutral geometry, key/relationship descriptors, limit records and pure reconciliation belong beside existing core presentation types. Native ViewSpec/Components/control factories and borrowed host services belong in `design.inherent.reform.minecraft.client` or its explicit ui subpackage. Game-version/loader details stay in current seams. No source-container-only public dependency is introduced.

```java
interface UiComponent<P> {
  ViewSpec build(UiScope scope, P props); // once per component identity
}

interface Read<T> {
  UiObservation<T> snapshot(); // cached, owner-thread read; no IO/effect
  <U> Read<U> map(ProjectionId id, Function<T, U> pure);
}

interface Local<T> extends Read<T> {
  UiActionResult set(T frozenValue, UiActionContext context);
}

interface Binding<T> {
  Read<T> value();
  UiCommand<T> changes(); // actual source determines admission, not a raw setter
}

interface UiScope {
  <T> Local<T> local(ViewStateKey<T> key, T initial);
  <T> Read<T> observe(AdmittedObservation<T> existingObservation);
  <T> Read<T> derive(ProjectionId id, List<Read<?>> inputs,
                     PureProjection<T> computation);
  CloseHook onRetire(Runnable cleanup);
  void requestFocus(FocusKey target); // resolves after actual mount/layout
}
```

`UiObservation<T>` is AVAILABLE(value, revision) or UNAVAILABLE(code, reason, dependency identities). AVAILABLE may contain an explicitly optional/null-shaped value; unavailable is never encoded as null. `AdmittedObservation` is a typed borrow from an existing service with current READ/lifetime policy, not a public arbitrary permission callback. PureProjection receives only frozen values of the declared inputs, not a scope/action context. Derived unavailable/error results retain their dependency path.

UiScope wraps an existing ClientViewContext for the component. It supplies no worker pool, disk/native writer, graphics device or global model. It registers one ordered cleanup owner with that context and manages child hooks internally; it does not change the existing OwnerContext's public registration-order behavior. Direct existing services keep their current cleanup order. No scope may escape into worker node access.

ComponentKey/descriptor declares kind/version and immutable plain-prop equality plus exact borrowed capability identity. Plain props initialize one lifetime. Dynamic fields must be Read/binding members; unequal plain props under the same key/kind refuse rather than produce a stale capture. RowFactory's rowRead/indexRead are the changing-input contract. A local state's initial value is used only on first admission of its StateKey/schema, not on reflow or another declaration with that same key. Local cells are qualified by their creating component scope; dispose ends branch-local state, while deliberate ancestor/view-root bindings survive child removal or route suspension under the bounded retention policy.

## Commands and field bindings

```java
interface UiCommand<I> {
  Read<ActionAvailability> availability();
  UiActionResult invoke(I input, UiActionContext context);
}

sealed interface UiActionResult {
  record Applied() implements UiActionResult {}        // local action only
  record Pending(OperationHandle<?> operation) implements UiActionResult {}
  record Refused(Report report) implements UiActionResult {}
  record Stale(String code) implements UiActionResult {}
  record Unsupported(String code) implements UiActionResult {}
}

interface FieldBinding<T, V> {
  FieldIdentity identity(); // exact definition + owner + path/stable row
  Read<FieldState<V>> state();
  UiCommand<ValueEdit<V>> edits(); // existing owner edit, local or through its admitted gateway
}
```

UiActionContext is issued at native dispatch and contains source/reason, root/attachment generation, target/current input stamp and entry point. It is not serializable or constructible as WRITE authority. Existing services recheck admission. Pending carries the actual operation, not a synthetic success token. ActionAvailability is AVAILABLE or blocked with stable useful reason, independently from eventual invocation result.

`FieldState<V>` retains current typed optional observation, exact raw text/input parse state, draft/source/input stamps, issues, dirty state, and read/write/submit availability. `ValueEdit<V>` represents SetTyped, SetRaw, declared Remove/Default/Inherited operations or an existing compound DraftEdit; it does not contain Save. Conversion to the actual DraftEdit rechecks exact ValueType/target. Local presentation state uses Local, document state uses FieldBinding; a setter cannot be cast between them.

`UiInputBinding` adapts the existing mounted raw-input buffer/caret/selection and input epoch. It never creates another accepted draft. A native refresh receives an acknowledgement/source reason so it can preserve active rejected text. `Bindings.field(editor, path)` captures a fresh qualified target at invocation, while retaining the actual field identity for display. `Bindings.local(localCell)` supplies controlled local state; construction chooses that mode permanently.

## Fluent declarations and modifiers

```java
interface ViewSpec {
  ViewSpec key(String stableLocalKey);
  ViewSpec padding(FormTokens.Space role);
  ViewSpec frame(SizeOffer offer);
  ViewSpec theme(ThemePatch patch);
  ViewSpec semantics(SemanticDescription authored);
  ViewSpec clip(ClipPolicy policy);
}

interface Views {
  static <P> ViewSpec component(ComponentKey key, UiComponent<P> factory, P props);
  static ViewSpec column(String key, List<ViewSpec> children);
  static ViewSpec row(String key, List<ViewSpec> children, RowPolicy policy);
  static ViewSpec section(String key, Component title, List<ViewSpec> children);
  static ViewSpec text(String key, Read<Component> text);
  static ViewSpec button(String key, Component label, UiCommand<Void> command);
  static ViewSpec show(String key, Read<Boolean> test,
                       Branch yes, Branch no);
  static <I, K> ViewSpec forEach(String key, Read<List<I>> items,
                                Function<I, K> stableKey, RowFactory<I, K> row);
  static ViewSpec loading(String key, Read<AsyncState<?>> state,
                          LoadingParts parts, PreviousPolicy previous);
  static ViewSpec errored(String key, Branch content, FailureParts fallback);
}
```

The post-release loading implementation makes the result copy contract explicit: `Views.loading` takes `UiRead<UiAsyncState<T>>`, the exact `UiReadKey<T>`, `LoadingParts<T>`, and `PreviousPolicy`. `UiOperations.observe` borrows cached operation snapshots with READ admission and an explicitly supplied previous result. It neither starts requests nor creates a private history. See [implemented components](../../development/components.md#operation-backed-loading) for the concrete signature and qualification.

This interface notation describes factory methods, not literal Java static interface bodies. `Branch` receives its owned UiScope and constructs detached content lazily. RowFactory receives a stable row key, a Read of the current row value, a Read of current logical index, and a row scope. It must not close over the initial row as current forever. `Repeat` supplies immutable positional indices only for decorative bounded slots; Switch takes keyed ordered cases. Native Components remain defensively copied.

`SizeOffer` declares minimum/preferred/maximum with finite validation and optional flex weights; it is not a domain restriction. `RowPolicy` declares min/max gap, alignment/baseline, grow/shrink and wrap/stack fallback. Padding/frame/clip have ordered wrapper semantics. `SemanticDescription` supplies authored name/relationships/exposure, while actual selected/disabled/value/actions remain control-derived and cannot be overridden by styling.

The first clipping policy is rectangular and uses the immediate measured child border, optionally inset by explicit physical GUI-unit edges without changing layout padding, so Clip(Frame(content)) and Frame(Clip(content)) remain observably different. It creates no scroll owner or lifetime boundary. Nested clips intersect, wholly clipped native controls leave input/current narration, and a clipped viewport draws only through its visible region while any retained leases remain charged. The concrete static-factory spelling may use `Views.clip(key, content)` for this single policy; the interface sketch above is not a claim that rounded/native shape clipping is implemented.

## Intrinsic components and parts

```java
Field<T,V> field(FieldBinding<T,V> binding, FieldParts parts);
ChoiceList<K> list(SelectionBinding<K> state, ItemSource<K> items,
                   ListParts<K> parts, ListOffer offer);
Disclosure disclosure(Binding<Boolean> expanded, DisclosureParts parts);
Completion completion(UiInputBinding raw, SuggestionSource suggestions,
                      CompletionPolicy policy, CompletionParts parts);
Dialog dialog(DialogBinding openAndReturn, DialogParts parts);
ViewSpec navigationHeader(ExistingNavigation navigation, HeaderParts parts);
```

These generic part contracts specify the actual component, not an inheritance hierarchy that every caller must implement. A standard variant fills appropriate parts. Part builders require one Root, label/actual control relationship and the required feedback/action slots; duplicate or foreign part ownership refuses. A visual `ControlSurface` replacement gets measured bounds/style/state and default native input/semantics wiring, not another effect callback. Registering decorative observers cannot suppress actual owner checks.

SelectionBinding holds separate active/inspected and accepted reads plus explicit inspect/accept commands. A single-value radio can deliberately use acceptance-on-arrow policy; a profile list uses explicit acceptance. Controlled state disappearance is unavailable. ItemSource declares complete finite local items or bounded paged observation with source stamps, stable keys, label, optional summary/disabled reason, and known/unknown total; it owns no data resolver.

The list's acceptance target is explicit: Profiles pins local inspection/audition on click/Enter and exposes separate Use-for-role commands; an embedded Appearance list binds click/Enter to that exact field's guarded edit. Current staged values for all roles remain separate observations. The shared list cannot infer that accepting an inspected row implies persistence or even a document edit.

### Typed semantic field editors

The selected 0.4 extension adds `ClientFieldEditor<V>` through `ClientFormOptions.withFieldEditor(path, exactType, factory)`. This is an inline semantic factory over `ClientFieldParts<V>` and the original `UiScope`, not another editor, writer, or arbitrary native widget slot. The declared path and exact `ValueType` identity must match before the factory runs. Equal codecs or shapes do not establish type identity. Existing field/section/adapter conflict checks and bounded registration remain authoritative; a dedicated auxiliary `FieldEditors` contribution keeps its existing separate contract.

The factory arranges the original label, control, and feedback parts exactly once. It can use the existing typed/raw field commands, input observations, complete owner validation, defaults, and history. It cannot replace their parser, codec, source, permissions, or save path. Input formatting remains the declared type's codec and original native input pipeline. Trusted addon callbacks are not sandboxed.

Register acquired resources with the provided scope before allocating further work. The existing field mount must retire partial construction on failure while keeping the actual owner and draft usable. Admission/type/conflict negatives, real invalid input and typed edits, history, reflow, source preservation, and cleanup are observable checks. The new factory is proposed here; implementation and version-attributed native qualification remain separate.

Explicit typed choices must create distinct Undo boundaries. They are not a text-input stream: choosing two presets and undoing once must retain the first preset. The selected correction routes a typed scalar choice through an exact-version `DraftEdit.SelectScalar`, using the existing owner edit operation and validation. Raw text and declared unit input retain their existing typing groups. A stale choice refuses rather than rebasing onto a newer draft. The bounded `scalar_selection` request variant is appended to the edit codec; existing action tags and stored document formats stay unchanged. Older libraries do not acquire support for that new request variant. This correction does not yet provide continuous gesture capture or commit/cancel grouping.

### Scoped continuous field edits

The next selected 0.4 slice is a bounded field gesture followed by a finite native numeric/color control. It is not implemented by the development 73 scalar-choice correction. The development 74 neutral protocol is `UiValueGesture<V>`, created through `FieldBinding.gesture(attachmentScope)` or `UiGestures.local(attachmentScope, local, proposalType)`. The same development slice now includes `Views.scalarSlider`/`ScalarSliderParts` and both native event adapters; generated-form native qualification is recorded separately from the remaining caller-owned and field-alternative paths. Reuse the actual `FieldBinding`, original value codec, `UiScope` limits, `DraftRevision`, exact `DraftTarget`, and owner operation. A gesture proposal is temporary presentation data, not another accepted document draft, writer, history, or save path. Do not extend bookmark/state envelopes merely to admit a large value to a small drag control.

Begin captures the exact owner/context/session/source/draft basis, stable field, admitted attachment, and native raw-input epoch. Unacknowledged native text refuses a competing gesture without replacing that text. A valid absolute proposal may be made beside an acknowledged invalid draft; cancellation leaves that original invalid draft untouched, and Undo of a later committed proposal must restore it. Each update freezes and admits the proposal through the original scalar contract and existing state budget. It edits no document, performs no source IO or domain preparation, and makes no complete-owner validation or application claim. Current staged values and a pending local proposal remain distinguishable.

An admitted `begin(initial)` returns `Start` with a new `Capture` identity. Updates, commit, and cancel require that exact captured identity. Deferred callbacks retain the identity from their own Begin; they cannot fetch the latest identity at delivery and treat it as the same interaction. Stale and foreign captures refuse without changing the current proposal, feedback, or state revision. This matters even when the owner revision is unchanged: a cancelled wheel gesture's delayed commit must not submit a later pointer gesture. The capture is an interaction identity, not a transferable owner grant. Repeating a commit preserves the already-requested operation identity and cannot turn an entered or locally committed outcome into cancellation.

Commit rechecks inspection/edit authority, activity, actual attachment, captured revision, and the raw-input epoch at invocation; the existing owner operation rechecks the exact target at mutation. It submits one explicit scalar choice, producing one ordinary Undo step regardless of sample count. A changed source, sibling edit, reload, new native text, or replacement attachment refuses instead of rebasing or retrying. The real operation handle supplies the outcome; “commit requested” must not be presented as success. Cancel before submission discards only the local proposal. Cancel after submission must expose the entered operation/outcome and cannot claim rollback or invoke Undo against potentially newer work. Retirement releases local state and prevents old commands from entering a replacement owner; it does not cancel or erase a service receipt.

`UiValueGesture.state()` follows the existing read/disclosure contract. A native host retains and checks the exact disclosure with each cached presentation packet; an already-owned `UiSnapshot` data copy is not revocable authority. A field gesture derives its public proposal through the original field read, so READ loss withholds new observations and revokes old presentation leases. An observed READ or WRITE denial latches that gesture's captured admission: restoring permission permits a fresh explicit gesture after cancellation, not revival of the old proposal. The private proposal frame is bounded transient controller data, not a portable bookmark. Local commit uses the actual local cell's complete admission even when its proposal type is broader. `SUBMITTED` carries a real owner-operation identity; `COMMITTED` confirms only a local-cell replacement. Unexpected commit exceptions retain an incomplete `gesture.commit_unknown` outcome and block automatic retry. Cancellation after either kind of commit refuses. A failed exact owner edit must also leave its existing typing group untouched; refusing a queued gesture cannot split unrelated admitted typing history.

The native control must define pointer capture outside its bounds, release, Escape, window focus loss, suspension, modal replacement, disablement, and close. Reparenting within the same admitted native transition must not be confused with a new attachment. Caret/selection metadata changes alone do not authorize replacing text or retargeting a gesture. Existing text selection, clipboard, IME, and system shortcuts retain precedence. Keyboard and wheel alternatives use the same guarded values and explicit history boundaries; actual child wheel consumption prevents parent scrolling. Precision changes pointer sensitivity while preserving the declared numeric domain, units, and quantization. It does not invent finer stored values than the mapping admits.

Qualify many updates/one commit/one Undo, cancellation before submission, stale target and input epochs, READ/write withdrawal, invalid siblings, native capture outside bounds, focus/suspension/reflow, late release after retirement, and source preservation. Use the same finite control in an actual owner-backed field and a caller-owned local tool without a dummy settings document. Painting only consumes bounded cached geometry/value/semantic facts. For interaction review, expose bounded adjustable sensitivity, fine-modifier gain, and drag threshold with a copyable settings report. Compare real native responses before selecting defaults; browser demonstrations and a chosen tuning value do not establish native correctness. Timeline transport, automation, and control-program evaluation remain deferred to 0.5.

The finite numeric declaration borrows either an exact original `FieldBinding` or a caller's actual `UiLocal` and numeric type. Development 75 preserves original numeric captions and declared display units in the bounded presentation; choosing a display unit remains a pure conversion over the same canonical value. It requires the existing explicit `NumericDisplay` slider policy. `NumericInput` retains domain, endpoint, representation, units, and nearest-declared-step mapping; a drag does not create a second numeric domain or round exact text. The generated form slider uses the same gesture model. Intermediate proposals remain outside the owner; release submits one strict scalar edit through its existing history and validation. Exact text and unit controls remain available.

The selected native policy uses relative pointer movement, release to commit, Escape/focus/attachment/window/authority loss to cancel, and a per-Begin capture for deferred events. Arrow repeats propose declared steps and commit on key release. Home/End propose declared endpoints. Wheel input requires the actual focused hovered control; one event proposes one declared step, and a quiet interval commits its batch. The development 76 generated-form initial/reopen pairs qualify pointer release, Escape, repeated arrows, and focused wheel quiet commit on all four targets. They use fixture-dispatched native callbacks and real frames; they do not establish physical modifier delivery, focus/authority-loss behavior, other compositions, or other applications. Rendering and narration consume cached native state, with no clocks, owner work, or proposal updates in paint. Development 76 routes Escape to an actual focused attached capture before the enclosing screen closes; it consumes only a local gesture and releases its native parent drag state. A plain caller-owned screen can offer Escape to `ClientUiMount.cancelCapturedInteraction()` before its normal close handling; `NativeFormScreen` does so itself. No service cancellation or rollback is inferred. The native 75 failure that closed the workflow is retained separately from its successful local-proposal/release/Undo observations.

`ScalarSliderParts.Tuning` bounds drag gain to 0.1–4, fine gain to 0.01–1, pointer threshold to 0–12 GUI units, and wheel quiet time to 100–750 ms. Defaults are 1, 0.1, 3, and 250 ms; they are review candidates, not measured optimums. Each Begin captures the tuning for that gesture, so a live review change affects the next gesture. The independently compiled `PlatformGestureExample` supplies a real field alternative and a document-free caller-local ruler, with named fine-gain, drag-gain, and wheel-time choices plus current reportable values. Its declaration/compilation does not establish native interaction, A/B approval, complete SDK readiness, or release readiness.

The development 83 caller geometry case observes a native resize cancelling an active proposal while the same slider remains attached and the window remains active. Native screen rebuilding clears its focus path before the caller remounts that same component. The correction treats this synchronous rebuild as a bounded input transition: retain only the actual focused, admitted caller mount, then restore its focus and drag routing only if the same mount and local capture survive. A different admitted focus target, hidden or closed mount, withdrawn capture, inactive window, failed rebuild, or replaced child cancels instead. A rejected focus request outside the current child tree cannot cancel the admitted gesture. Automatic initial focus must not steal an admitted captured gesture during this transition. This adds no owner edit, save, resumed old gesture, or global input hook. Development 85's scoped model and native evidence are recorded in [verification](../../development/verification.md#041-development-captured-numeric-edits); they do not establish every host, physical-input, or authority-loss combination.

### Native-adapted field composition

A native adapter is a control strategy below a field's parts, not another field binding. The explicit single-contribution declaration is `ClientFieldComponent.withNativeControl(adapter, content)`, registered through the existing `withComponent(path, component)`. The content arranges the same field's required label, original control, and feedback; the form supplies the adapted native root through that control part. There is one owner, raw-input path, draft, validation pipeline, and native control lifetime. Declaration invokes neither factory. The ordinary bounded native-tree, geometry, synchronization, and disposal contracts still apply.

Separately declaring `withControl` and a field/section component remains a conflict. Nesting adapters or combining an adapted field with a replacement `controlSurface` also refuses: those declarations would give the same field competing control strategies. The explicit contribution must be registered intact, rather than delegated as opaque metadata from an unrelated component. Reflow and clipping may change geometry and native exposure without running edits, recreating an owner, or adding save authority. Actual custom-control input/focus/currentness and cleanup must be qualified through this admitted composition; a constructor or model pass is not native qualification.

Generated boolean and cycling choices use a discrete scalar selection rather than a typing edit. Each accepted choice retains its own Undo step. Text editing keeps its typing grouping, numeric-unit edits keep their declared action, and none of these commands saves or applies a document. Development 88 follows an actual consumer pointer counterexample and passes an independent Fabric 26.3 initial/reopened history case; actual consumer and other-target qualification remain separate.

### Multiline field input

The implemented adapter supplies a finite native multiline control for an actual text scalar, registered through the existing native adapter contribution. It borrows the original raw-input, validation, accepted/pending epoch, owner, history, and save path. Its height is an explicit 2–16 visible-line offer; the original field owns character admission. Existing over-limit or invalid input remains representable rather than being truncated by presentation.

Declare it on the original text field through `ClientFormOptions.withControl`:

```java
var options = new ClientFormOptions<Preferences>(FormPresentation.EMPTY, Map.of())
    .withControl(NOTES, ClientControlAdapter.multiline(4));
```

`NOTES` is the actual field path in the existing definition; it must resolve to a text scalar. The declaration performs no native construction or IO. For a custom arrangement, use `ClientFieldComponent.withNativeControl` with the same adapter and the original label, control, and feedback parts. `ClientTextInput.bind` then observes and replaces the adapted input through its existing guarded stamp protocol. Custom native adapters can opt into that text capability through the sixth `ClientControlAdapter.Control` component, `Optional<TextInput>`; the existing three- and five-argument constructors remain available. `TextInput.present` is presentation-only and must not dispatch an edit.

The adapter reuses native text navigation, selection, scrolling, and supported input-method behavior. Its owned buffer credits a replaced selection when enforcing the native UTF-16 allowance and keeps cursor movement, deletion, and insertion prefixes on complete code-point boundaries. It does not replace the field codec or saved format. Enter inserts LF, Tab leaves the input, and neither Enter nor a modifier submits or saves the document. Existing raw line endings are retained; new lines and pasted line breaks follow the native LF insertion/filtering policy. Reflow retains raw text, directed UTF-16 caret/anchor offsets, and the native clamped vertical scroll offset. Programmatic replacements refuse stale input, over-limit text, and split surrogate pairs before editing. Adapter text access is an explicit capability; ordinary reference completion remains tied to its original single-line input.

The library owns the pinned native buffer/geometry seam and must qualify it on each target. Consumers use the supported adapter and input capability, without reflecting into game or library fields. Rebuilding native wrapping performs no owner edit. Disabled, hidden, or retired controls cannot accept input, and disposal removes retained edit callbacks. Development 86 introduces this contract, with later version-attributed native evidence in [verification](../../development/verification.md#041-development-native-multiline-fields). Target and combination coverage follows each listed candidate; this is not released availability.

### Generated field text

The selected generated-form seam is `FormPresentation.FieldText`, attached with `withFieldText(List<FieldText>)`. It names an actual static `FieldPath`, caption translation key and fallback, help translation key and fallback, and separately supplied supplemental facts. The help key may differ from the caption key; the ordinary constructor derives `<caption key>.help`. This metadata changes no schema, codec, default, field order, editor, authority, or effect.

Field text is independent of `FormCatalog.Section`. A flat form may declare one real root section and captions for all its actual fields without making a section per field. `RowLabels` remains reserved for dynamic rows. Field text does not manufacture structural entries or change catalog inclusion; existing catalog entries and native leaf search use the declared caption, and native search includes the corresponding help. Edit controls, review, conflict/import views, information, and navigation use that same declaration. Generated field keys remain the fallback when no declaration exists. Exact legacy section text retains its meaning; declaring two text owners at the same path is refused.

Admission checks the exact declared field paths, duplicate declarations, per-string bounds, and the catalog's finite entry and aggregate-text limits before mounting. Session row paths and synthetic paths are refused. Locale-dependent captions and help are indexed at the existing model/language update boundary, not polled from paint or filter callbacks. Exhaustion keeps the existing complete refusal behavior; it does not silently omit labels or raise the structural section cap. Qualification must include a 133-field defaulted-Boolean form, raw IDs containing dots, ordinary scalar fields, authored order, search by caption/help, unchanged draft/codec identity, translated text, and independent budget/path negatives. This is an evolving implementation contract, not a claim that an existing artifact already supplies the seam.

## Reference picker and embedded form declaration

```java
record PickerRole<T>(String id, FieldPath field,
                     Component title, Component acceptLabel) {}

record PickerPresentation(Component title, Component purpose,
                          int preferredVisibleRows, SearchPolicy search,
                          ListOffer list, ManualIdPolicy manual) {}

interface ReferencePicker<T,V> {
  Read<PickerState<V>> state();
  UiCommand<String> search();
  UiCommand<String> inspect();
  UiCommand<PickerRole<T>> acceptInspected();
  ViewSpec inline(PickerRole<T> role, PickerPresentation presentation);
  ViewSpec task(List<PickerRole<T>> roles, PickerPresentation presentation);
}
```

Construct the picker once per admitted task/view from the actual ClientEditor, exact source ReferenceActions and limits. Inline role and task roles must all match that source/type. PickerState fields and async protocols are defined in [references](references-previews.md). Source factory is still scoped and lazy. Neither inline nor task rendering opens another owner. `acceptInspected` delegates to the actual guarded current field edit.

Evolve `ClientReferenceTask` with a typed picker presentation and preview contribution over this controller; evolve ClientFormOptions with an explicit per-reference-field picker contribution using the same exact definition. Existing simple titled references keep a default shared picker. Ordinary reference-screen entry becomes a host of that same component when a standalone route is needed, not a second implementation. Existing constructors adapt to defaults, with deprecations documented in [migration](migration.md).

## Preview basis, subject and provider surface

```java
sealed interface CapturedGraphicInput<T> {
  Candidate<T> candidate();
  GraphicBasisStamp basis();
}

record CapturedDraft<T>(DraftPreviewInput<T> original)
    implements CapturedGraphicInput<T> { /* candidate + explicit DRAFT basis */ }

record CapturedAudition<T>(DraftPreviewInput<T> base,
    FieldPath target, String role, String referenceKey,
    ReferenceStamp referenceSource, TransformIdentity transform,
    Candidate<T> candidate, ContentDigest candidateDigest,
    GraphicBasisStamp basis) implements CapturedGraphicInput<T> {}

interface PreviewCapture<T> {
  OperationHandle<CapturedGraphicInput<T>> capture(
      PreviewBasis<T> requested, PreviewInputStamp expected);
}

record GraphicPreparationRequest<T,S>(CapturedGraphicInput<T> input,
    S subject, GraphicPreparationStamp stamp, GraphicLimits limits) {}

record PreviewSpec<T,S>(Component title, ClientGraphicProvider<T,S> provider,
    SubjectForm<S> subjects, PreviewCapture<T> capture,
    AutomaticPolicy automatic, GraphicLimits aggregateLimits,
    int maximumViews) {}
```

GraphicBasisStamp is a tagged DRAFT/AUDITION identity carrying base PreviewInputStamp/provenance; audition additionally binds target/source/key/role/transform version/digest. GraphicPreparationStamp binds provider/view/request/context/resources and that whole basis. Constructors refuse mismatched fields/stamps or an audition labelled DRAFT. A content digest is identity, not authority. Loaded requests remain their distinct existing sum member/service.

PreviewCapture is a read-only existing owner operation, with the full capture protocol and source rechecks specified in [references and previews](references-previews.md). It exposes no commit proposal, arbitrary patch callback, second actor or writer. Only a declared target/encoder transformation is allowed. The evolved provider receives GraphicPreparationRequest on the existing work stages/ledger. A compatibility adapter can call an old provider only for CapturedDraft; audition without provider capability yields typed UNSUPPORTED.

Provider registration explicitly declares DRAFT_ONLY or DRAFT_AND_AUDITION and supplies one compatible preparation function. The host checks that capability before capture/compilation. A temporary legacy registration adapter is DRAFT_ONLY and translates the original request without changing its stamp; it never dispatches an audition to a method whose input contract is an original DraftPreviewInput. Source/binary changes and eventual adapter retirement remain explicit migration work, not reflective overload guessing.

SubjectForm binds an exact ValueType<S>, frozen Local<S>, and explicit typed lenses/control declarations. A Lens supplies pure get/replace plus validation through that same type; it does not infer properties by name or access a document. Select/checkbox controls compose that same subject state. Camera has its own retained read/action binding and is absent from preparation keys. The initial camera/fit, framing policy and capability facts remain provider-defined under the shared retention rules.

AutomaticPolicy declares allowed triggers,200/120ms search/preparation policies where relevant, previous-image policy, view-visibility policy, explicit activation state and resource-reload behavior. Scheduling delegates to the existing host/lane; it does not instantiate another executor. Public request/cancel/reset commands expose real readiness. Prepared output retains the same GraphicLedger/native-use/releaseCompletion accounting.

## Errors and observation surface

All component admission/mount results are `Mounted(handle)` or `Refused(Report)`; runtime projection failure yields a scoped failure observation/fallback. Structural constructor errors can be raised locally and normalized at that boundary. Expected invalid user input never becomes an exception-only error channel. Existing stable owner/preview diagnostics remain unchanged where their meaning is unchanged.

The dev32 observation surface evolves `UiRowFailure` and `UiDisclosureFailure` with an explicit `UiDisclosure` member. Their private identities, reports, and causes require that captured admission on every accessor; `summary()` remains nonprivate. Existing shorter constructors are retained for authored nonprivate diagnostics, not service-derived private failures. Current enumeration excludes unavailable packets. `ClientEditingWorkflow.componentRowFailures` and `.componentDisclosureFailures` mirror the caller-owned mount's read-only diagnostics without opening or refreshing a component. This is a development-cohort API evolution, not a claim that these APIs shipped in public 0.4.0.

Dev.100 implements the first read-only metadata boundary: `UiScope.inspect(UiInspectionSnapshot.Limits)` captures a `UiInspectionSnapshot`, distinct from the retained-data `UiSnapshot<T>`. Caller-owned `ClientUiMount.inspect` and framework-owned `ClientEditingWorkflow.componentInspection` add committed semantic offers and observed local-panel geometry, focus, and pointer capture through `ClientUiInspectionSnapshot`. Neither entry opens or refreshes a component. The [inspection contract](../../development/scoped-state.md#read-only-developer-inspection) owns the finite limits, redaction, currentness guards, and omissions. Implementation and focused model checks do not establish packaged native qualification or completion of R04-07.

These observations expose no field values, private captions, callable closures, authorization tokens, or mutation/invoke hook. The earlier optional debug invocation proposal is withdrawn to agree with R04-07. Capture reads committed metadata under current disclosure guards without refreshing a source, creating a component, resolving a reference, or entering an operation. Local attachment does not prove participation in an enclosing screen; drawn, extracted, and presented remain explicitly unobserved. The [opt-in inspection presentation](../../development/scoped-state.md#opt-in-native-inspection-panel) owns explicit capture and bounded display. Its caller-owned qualification and the new framework-owned show/hide integration have separate evidence; neither implies additional operation/basis/resource observations.

The dev.101 native lifecycle correction additionally binds actual panel identity and attachment state, including the interval between a semantic event and native attachment. Dev.102 adds `SettingsForm.componentInspection(FormTarget, limits)` over existing canonical section/field trees, guarded by the original document READ admission even for static metadata. These source additions do not turn the earlier dev.101 NeoForge 1.21.1 result into qualification of later artifacts or other native targets.

### Cached operation and charge metadata, development 104

Dev.104 extends the existing explicit capture rather than enumerating services or adding an inspector runtime. The existing six-argument `UiInspectionSnapshot.Metadata` constructor remains available; its new optional observations are unknown when that constructor supplies none. The captured DTO gains an explicit format version, optional `includedStateBytes`, and bounded per-node operation observations. Existing node IDs qualify those observations within their original kernel. No operation name, target, context/handle UUID, progress text, result, report, cause, or callback is included.

An operation observation contains only the already published current state, observation revision, started/cancellation-requested flags, and any explicitly retained previous state's same metadata. Only the existing `UiOperations` adapter and its admitted scope wrappers supply this information. Capture reads their committed metadata; it must not call the service's snapshot supplier, decode a result, resolve an input, create a subscription, or update a revision. Cache the operation metadata alongside successful presentation publication so a rejected or unavailable value cannot leave a newer or older operation summary attached to the wrong publication. Empty observations mean no admitted supported adapter was observed, not that the process has no operations.

`includedStateBytes` sums the existing retained-byte charges of the included, admitted nodes. It neither traverses omitted nodes nor reveals their charges. It is a subset observation, including when traversal is truncated, not total kernel usage, remaining allowance, heap/RSS, native/GPU ownership, or release completion. Existing public graphics-ledger observations keep their own original host and admission; they are not silently merged into this scope or reported as zero when unobserved.

The existing snapshot lifetime/READ checks, denial latching, pure-phase mutation guard, bounds, and historical-record semantics remain in force. Required checks include actual operation progress/revision and cancellation observations, zero additional supplier/decoder calls during inspection, private-result/report redaction, omitted/denied-node charge filtering, bounded subsets, unchanged usage/revision, borrowed reads, and withdrawal/retirement. The neutral tests exercise these conditions through actual operation scopes and a separate borrowed presentation root; an attempted same-root observation is retained as a refused negative control. All four packaged examples and native model suites also pass. The [native loading qualification](../../development/verification.md#cached-operation-and-payload-inspection-development-104) now covers initial/reopen pairs on all four targets, including actual READ withdrawal/restoration and unchanged source/provider/factory counts during capture. Complete R04 qualification remains separate. An interactive view remains a separate presentation decision; this source addition changes neither its allocation nor the selected R04 scope.

### Opt-in inspection panel, development 105

Development 105 implements `ClientUiInspector.component(options)` as a reusable semantic component over these supported observations, not an automatically installed debug screen. It is not part of development 104. An addon explicitly mounts it beside the component being inspected, or declares it in an existing host. It creates no settings document, editor, service, executor, or save path. Keeping it beside the target avoids navigating away and immediately invalidating the attachment that the developer wanted to inspect. The focused neutral and NeoForge 1.21.1 mounted-model checks pass; complete build and graphical qualification remain separate.

Its supplied capture target delegates to an existing supported mount, canonical form, or workflow inspection entry. Only an explicit **Capture** action may call that target, outside paint. Opening, updating, measuring, drawing, narration, changing pages, and checking action readiness must not capture or refresh the target. An empty or refused target produces persistent nonprivate feedback; it does not construct an unopened target or expose the private cause. **Clear capture** releases the retained observation without changing the inspected application.

Retain at most one original guarded packet and its bounded immutable display data. Use the existing `UiRead`/`UiDisclosure` publication path so READ loss, target replacement, suspension, and retirement withdraw displayed details through the original packet's checks. A previously denied packet cannot reappear after authority returns; only a new explicit capture can restore details. Never detach an unguarded metadata record and present it as currently admitted. Reflow and page navigation retain the original capture and do not invoke application commands.

Refuse a target whose originating subtree contains the inspector itself: otherwise its disclosure checks can retain previous captures recursively. `UiInspectionSnapshot.originContains(scope)` checks actual guarded scope ancestry, including scopes omitted by traversal limits. Kernel-local numeric IDs from different roots never establish ancestry. Mount the inspector as a separate contribution when inspecting the surrounding component tree.

Display only the redacted logical graph, committed part kinds and refusal codes, measured local control bounds/clips/focus/capture, cached operation observations, and included-node payload charges. Identify the capture as historical, kernel-local identities as local, and drawn/extracted/presented or other absent observations as unobserved. The panel has no control that invokes an inspected command, saves, applies, retries a service, or exports private data. Existing application controls remain under their original owner.

Use the existing measured text, action, focus, and scrolling composition. Page the finite captured records rather than silently dropping them, and identify traversal truncation and redaction separately. Declare and account for retained metadata and display payload; an oversized capture must refuse with a useful smaller-limits recovery rather than claim a complete inspection. Keyboard access and narrow/high-scale reflow use the same native host paths as other components.

Qualification must distinguish this new presentation from the already qualified metadata API. Required controls include no target calls before Capture, exactly one call per explicit capture, zero service/source/factory work, bounded paging and payload refusal, actual native keyboard and pointer activation, READ withdrawal and non-revival, empty/unopened targets, target retirement while the inspector remains mounted, reflow, and final scope retirement. Native fixtures must use original owner-backed or caller-owned components and must not add synthetic production fields to a consumer.

## Example façade signatures

| Façade                                                              | Construction/result contract                                                                                                                                                                                   |
| ------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `Forms.generated(editor, options)` / `Fields.bound(binding, parts)` | Return ViewSpec over actual generated fields/restricted binding; options/parts are admitted before mount. No owner creation or value defaults.                                                                 |
| `Forms.row(labelRead, rowBindings, options)`                        | Return one keyed field composition; rowBindings resolve current stable draft-row targets at action time.                                                                                                       |
| `Pickers.open(scope, editor, source, referenceLimits, uiLimits)`    | Return ReferencePicker after exact definition/type/source admission, borrowing existing services. Scope owns observation, not the source's foreign lifetime.                                                   |
| `Previews.open(scope, editor, spec)`                                | Return PreviewController with `content`, `request`, `cancel`, camera and cached state; it uses the workflow's one actual aggregate graphics host.                                                              |
| `PreviewSpec.withSubjects` / `withBasis`                            | Return immutable specification with the same provider/limits and an explicit SubjectForm/requested PreviewBasis read. No preparation occurs during construction.                                               |
| `picker.auditionOrDraft(roleRead)`                                  | Return Read of requested PreviewBasis. No resolved inspection means DRAFT; a resolved inspected key plus role means declared AUDITION. Current base capture still occurs later in the existing read operation. |
| `SubjectForms.of(type, local, controls)`                            | Freeze/validate a local subject through the exact supplied ValueType. Select/checkbox lens declarations have stable keys, captions and choices; they can only edit that local subject.                         |
| `Browsers.profileTask(picker, roleLocal, roles, preview, purpose)`  | Return standard shared browser ViewSpec whose parts borrow these bindings. It creates no additional controller or native renderer.                                                                             |
| `Observers.operation(scope, handle, readPolicy)`                    | Return Read of a cached actual OperationSnapshot under an admitted observation capability; this argument is not an arbitrary caller-supplied permission override.                                              |
| `Operations.result(read, projection, actions)`                      | Return shared cached summary/details/actions view; projection runs on observation change, not paint, and actions retain their actual service guards.                                                           |

For F05, a remote FieldBinding retains the matching definition/type identity but observes only policy-filtered server actor state. Its edit/history commands invoke the actual authenticated server session and return that session's identified outcomes. It is not a local DocumentSession holding invented complete T values. Native text buffers may retain unsynchronized proposals, but accepted draft/history live in that actual server actor; server complete validation and READ filtering remain authoritative.

## Full-reference API additions

F01 registers ValueEditorFactory against an exact type/field plus parse/raw/semantic/cleanup contract. F02 registers NativeReference/Binding capabilities with actual owner/context adapters. F03 supplies DerivedField and MergeProposal over captured observations. F04 supplies ExpressionPolicy/ExpressionResult behind a private provider. F05 exposes RemoteDocumentView/TypedProposal/RemoteCapabilities through an authenticated gateway. F06 supplies ShareProjection/RecipientImport; F07 supplies the extension/inspector manifest. Their required fields, algorithms and failure rules are defined in [full system](full-system.md); none is an empty facade whose implementation can ignore those rules.

Compatibility axes are explicit: public source/binary API, stored definition/schema/codec, wire capabilities, and per-context/runtime epochs. UI keys and captions never become stored field IDs. A public extension is qualified against the packaged artifact, including missing capability, failed construction, stale callbacks, retained invalid input and cleanup. No final API availability is claimed until that implementation exists.

## RGB/RGBA implementation boundary

The next color work binds an exact owner `ValueType<V>` through a declared `ColorDisplay<V>`: packed integer layout, hex-string prefix/order/case, or explicitly named numeric record channels. It declares alpha presence, native channel domains, and sRGB or linear-sRGB interpretation. An arbitrary integer or field name never implies a color. Reading, reflow, and swatch drawing must preserve the original value and encoding. Eight-bit swatch/gamut approximation is presentation only; it cannot become a replacement value. Numeric and explicit hex edits still pass the actual codec and complete owner validation. Non-byte-exact values must not be silently converted to eight-bit storage or labelled as an exact hex round trip.

The local dev.95 implementation provides bounded explicit `FieldBinding.recordGesture(attachment, scalarFields)` for immediate scalar fields of a declared record. It reuses `SetRecordScalars` and the original exact-version edit operation. The ordinary `gesture(attachment)` remains scalar-only. Selected field keys must match the actual declaration and type identity; proposals cannot change unselected fields. Pending/rejected frontend input, invalid current record input, changed revision/source/context, lost authority/attachment, and close refuse or cancel rather than replace newer or incomplete input. Many preview samples yield one meaningful owner edit and Undo; no Save or Apply occurs. This is not generic recursive/mapped editing or permission to normalize omitted/defaulted members.

The first native adapter is an explicit auxiliary `ColorEditors.editor(display)` registered through the existing `FieldEditors` declarations. `Request.bind(scope, exactType)` borrows the original field and frontend policy. Numeric and hex buffers are clearly labelled unstaged proposal input while the parent form is suspended. Stage color submits one guarded edit; Cancel discards the proposal and returns to the same form. Neither action saves or applies. The original stored-value controls remain available through Show fields. An admitted operation is not a confirmed edit: the auxiliary adapter waits for its actual terminal outcome and preserves a useful failure or uncertain-outcome message instead of retrying automatically.

The dev.97 adapter also offers the existing native scalar slider when a declared channel type has explicit `NumericDisplay.withSlider()` metadata. Its finite domain and step come from that original channel declaration, independently of the swatch's black/white range. No slider policy is inferred for a plain number, packed integer, or hex string. The control borrows a bounded presentation-local channel cell: drag, key, and wheel samples preview locally, release changes the proposal, and Stage color remains the single document edit. Exact text is retained until a deliberate adjustment replaces that channel. Escape cancels an adjustment; capture blocks Stage and competing text input. Alpha help names transparency and opacity rather than black and white. Implementation and native qualification remain separate; this addition does not complete saved-color reopening, capture recovery, or the full color acceptance scope.

The local implementation and its passing core/compile checks are not complete native qualification or public availability. Color input remains part of the original field/gesture protocol; no second accepted draft, document, serializer, or writer is permitted. The independent native example must qualify precision and original source preservation, invalid retained text, channel/hex agreement, explicit alpha, display-only gamut limits, one-step history, input/capture loss, and fresh-JVM save/reopen before this scope is accepted.

Native review must distinguish transient proposal input from accepted document input. The first proposal screenshot shows the same range explanation four times; consolidate that explanation while retaining each channel's actual bounds and accessible help. Continuous channel interaction, precise control/domain presentation, and a usable recovery after capture loss remain part of the color work. A passing numeric/hex slice must not close those requirements or replace the complete R04 and authoring scope.
