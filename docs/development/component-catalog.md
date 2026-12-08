# Component and layout catalog

Use this catalog to choose existing native components and their owner bindings. It describes Java declaration APIs, not a visual designer, saved layout format, code generator, or arbitrary widget toolkit. [Components](components.md) owns mounting and interaction contracts; [composition](composition.md) owns shared geometry/theme rules; [verification](verification.md) owns actual target evidence and limits.

All components on this page belong to the re:form API. A factory's availability is distinct from qualification of a particular target, layout, input route, or application effect; see [verification](verification.md).

See the [native gallery](component-gallery.md) for attributable captures of managed screens, subject controls, and migration recovery.

## Hosts and original owners

| Need                                               | Entry point                                                                                         | Ownership                                                                                                                                   |
| -------------------------------------------------- | --------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| Ordinary configuration fields and document actions | Existing `ClientForm`/`ClientEditingWorkflow`, canonical generated fields and section contributions | Retain the actual definition, codec, editor draft/history, source, validation, and save/application services.                               |
| A custom body inside the settings workspace        | `ClientCustomView.component` or the explicit document-associated variant                            | Borrow the existing workflow lifetime and declared state; a body creates no second settings owner.                                          |
| A standalone screen with no settings document      | `ClientReform.screens().create` with a `UiBody` or typed `UiComponent`                              | Managed native lifecycle, declared child return, retained state, and final disposal; see [first screen](first-screen.md).                   |
| Components in a mod-owned Minecraft screen         | `ClientUiMount.builder` with `ClientViewContext.borrow`                                             | The caller supplies the native screen, thread, lifetime, input forwarding, update, reflow, and close. No settings document is required.     |
| Reusable component assembly                        | `UiComponent<P>` and `Views.component`                                                              | Build one immutable declaration per admitted identity. Put changing data in explicit cached reads/local state or original service bindings. |

The caller-owned screen can serve gameplay UI. Block/item registration, inventory synchronization, networking, and game effects still belong to the mod. HUD overlays and world-space hosts have no general supported mounting contract here. Reusing a component does not create those integrations.

`FormSpec` authors canonical fields for one exact `Schema`. `SubjectForms` supplies the same four value-control families over one complete local subject, with builder-only groups, rows, conditions, information, and actions. A custom slot or `compose` root borrows that same subject. [Subject controls](subject-controls.md) covers accepted versus projected values and the numeric gesture contract.

[Dialogs and popovers](popup-hosts.md) add modal child presentations to an existing managed or cooperating borrowed host. Use catalogue components with the same bindings; canonical scalar fields borrow their retained editor through its auxiliary entry. Structural/adapted native editors retain their full-page route.

## Content and controls

| Purpose                                  | Declaration                                                            | Binding and behavior                                                                                                                                          |
| ---------------------------------------- | ---------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Headings and readable content            | `Views.section`, `text`                                                | Authored order and translated `UiText`; text does not become an action or field.                                                                              |
| Persistent outcome or failure            | `Views.status`, `alert`                                                | Textual state remains available; neither declaration starts work or automatically announces it.                                                               |
| Polite status changes                    | `Views.liveStatus`                                                     | Explicit cached status stamp and native-host opt-in; requesting narration is not proof of audible output.                                                     |
| One explicit command                     | `Views.action`                                                         | Its original `UiCommand` supplies current availability and invocation. Purpose, refusal reason, and outcome remain distinct.                                  |
| Related actions                          | `Views.actions`                                                        | Ordered wrapping action/disclosure parts, each retaining its own command and focus identity. This does not combine their effects.                             |
| Expandable content                       | `Views.disclosure`                                                     | Explicit state binding and lazy/retained content policy; no implicit owner operation.                                                                         |
| A small horizontal choice                | `Views.segmentedChoice` and `SegmentedChoiceParts`                     | Two to eight distinct values over the original binding. Left/Right/Home/End request values; accepted readback owns selection.                                 |
| A bounded choice window                  | `Views.choiceList` and `ChoiceListParts`                               | Controlled active key, accepted keys, source window, and acceptance command are separate. Scrolling/browsing does not accept a value.                         |
| Local search/query entry                 | `Views.queryInput` and `QueryInputParts`                               | Local text/caret/selection and change/submit commands. This is not a replacement for canonical settings-field input.                                          |
| Exact controlled text                    | `Views.textInput` and `TextInputParts`                                 | Stamped raw buffer, editing availability, change/submit, optional discard, and interruption. The control does not parse, save, or invent a domain owner.      |
| A controlled boolean                     | `Views.toggle` and `ToggleParts`                                       | Borrow the actual binding; do not keep an additional accepted setting value in the widget.                                                                    |
| A numeric gesture                        | `Views.scalarSlider` and `ScalarSliderParts`                           | Exact declared domain and finite tuning. Existing field/local bindings remain; the `owner` factory adds a stamped original-owner command.                     |
| Canonical settings input                 | `ClientFieldParts`/`ClientSectionParts` and the original field surface | Compose the original label, control, and feedback once. Inline adapters and exact-type auxiliary editors retain their separate contracts.                     |
| Custom JSON                              | Explicit `ClientControlAdapter.customJson` on an actual custom shape   | Exact invalid JSON remains in the original draft; the original codec, complete validation, history, and Save stay authoritative.                              |
| Original key selection and point editing | `Views.timeLane`, `editableTimeLane`, `TimeLaneParts`, `TimeLaneViews` | Borrow original key IDs, cached source/selection, complete point type, and guarded commands. Window navigation changes the original view, not accepted keys.  |
| Interactive transport                    | `Views.timeTransport` and `TimeTransportParts`                         | Original requested/processed observations, exact units/steps, mapping, and request command. The ruler creates no clock, seek engine, history, or export path. |
| A prepared graphic/subject preview       | `Views.preview` or `PreviewController.content`                         | Existing capture, preparation, resource budgets, native-use and retirement services. Layout/paint does not prepare a new scene.                               |

## Layout and palette

All dimensions use logical GUI units. Native font metrics, translations, and GUI scaling determine actual content measurement; physical-pixel identity across environments is not promised. Stable keys and authored reading order survive geometry changes.

| Relationship                          | Declaration                                                | Space policy                                                                                                                                                                                           |
| ------------------------------------- | ---------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Reading order                         | `Views.column`                                             | Ordered content in the existing scroll owner.                                                                                                                                                          |
| Adjacent content with narrow fallback | `Views.row` and `UiLayout.Row`                             | Measured min/preferred/max offers and bounded gaps; stack in authored order when necessary.                                                                                                            |
| Browser/preview arrangement           | `Views.browser` or `Browsers.withPreview`                  | Adjacency considers usable body height as well as width; the same retained children stack.                                                                                                             |
| Explicit tracks and spans             | `Views.grid`, `cell`, and `UiGrid`                         | Fixed/content/fractional columns, nonoverlapping cells and spans, content-derived heights, authored-order stacking when minima cannot fit. This is a bounded track solver, not a free-position canvas. |
| Content width/height and alignment    | `Views.frame` and `UiLayout.Frame`/`HeightFrame`           | Finite offers, padding, alignment, and truthful overflow. Required content is not clipped simply to satisfy a preferred size.                                                                          |
| Flexible list or preview height       | `Views.viewport`                                           | One supported choice-list/preview leaf; not an arbitrary field/container height override.                                                                                                              |
| Spacing, decoration, and clipping     | `Views.padding`, `background`, `clip`                      | Their order matters. Decoration creates no command, and clipping does not retire logical state.                                                                                                        |
| Shared visual roles                   | `Views.theme`, `themeDefaults`, `ThemePatch`, `FormTokens` | Explicit scoped roles and component defaults, including separate information/error/focus roles. No mutable global theme or replacement game font is installed.                                         |

Use measured relationships instead of unrelated coordinates for ordinary forms. A control owns its intrinsic offer; its parent owns placement. Reflow must retain the original draft, caret, selection, focus, and captured owner identity under the documented input rules. Actual constraint, authority, and input limits are not interchangeable with a designer's proposed snapping grid.

## State, flow, and wiring

`Views.show`, `switchOn`, and keyed `forEach` describe owned conditional content; `repeat` is bounded decoration. `Views.loading` observes an existing operation publication, and `errored` supplies explicit local construction/projection recovery. `managed` binds attached work to update/suspend/retirement. `hostEnvironment` lends cached native host facts; it does not discover services or authorize effects.

Wire each control in this order:

1. Identify the original data/service owner, complete type/domain, authority, lifetime, and native thread.
2. Expose bounded cached observations and actual `UiCommand` bindings, preserving stable target/source identities and declared dependencies.
3. Build and mount the keyed declaration. Refresh on the host update turn, reflow on geometry/resource changes, and retire at the actual host end.
4. Recheck the actual owner at command entry. Preserve its applied, pending, refused, or uncertain entered outcome. A repaint, resize, focus restoration, or availability query must not repeat an effect.

`Applied` acknowledges the bound command; it does not infer saving, runtime application, network delivery, or completion of another service. `Pending` retains the actual operation. If invocation throws after entry, check that original outcome before retrying. Layout and cached-read purity checks do not sandbox arbitrary trusted Java callbacks.

`Views.focusRegion` declares a direct real control as an explicit fallback, without activating it. The API admits all existing lane/ruler variants as well as the established action/input/control families. Decorations, missing keys, and arbitrary nested descendants remain invalid targets. See the [focus-composition evidence](verification.md#components-and-layout) for its exact native scope.

The [headless](../../examples/headless/README.md) and [native](../../examples/platform/README.md) examples exercise public packaged APIs. They are independent owners, not proof of application-specific gameplay, saved-data migration, physical input, or an application-specific service. The [starter generator](../../examples/starter/README.md) assembles maintained mod projects. A visual authoring tool or saved-scene compiler is not included.

## Graphics composition

[Independent preview branches and changing poses](changing-previews.md) extend the existing graphic capability. `composition.content(presentation)` includes its selected subject, pane, camera, and help controls; `Views.preview(key, composition, presentation)` supplies only the responsive pane group. Use `presentation.withSections(...)` to omit optional headings or actions; required diagnostics remain. The controller and composition also expose shared subject, camera, and help content for custom placement. Both paths use the same actual host and single-attachment leaves. Qualification remains separate from the component declaration.
