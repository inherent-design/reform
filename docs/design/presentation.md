# Native presentation design

re:form uses one composition model for generated settings, custom workspace bodies, and components mounted in a caller-owned Minecraft screen. The presentation borrows original values and commands; it does not create another draft, history, or persistence service.

## Choose the host

| Host                      | Author supplies                                                            | re:form supplies                                                                |
| ------------------------- | -------------------------------------------------------------------------- | ------------------------------------------------------------------------------- |
| Settings workspace        | Forms, declared layout, identity, and owner services                       | Home, hierarchy, retained editors, task views, history, and close decisions     |
| Custom workspace body     | A `ClientCustomView` and bounded data state                                | Existing shell, navigation, theme, native controls, and lifetime                |
| Managed standalone screen | Body/component, props, title, parent, and optional limits/theme            | Actual native screen, declared child/return, retained mount, and final disposal |
| Caller-owned screen       | Screen/thread/context, mount bounds, update, input forwarding, and closure | `ClientUiMount`, scoped components, measured layout, focus, and retirement      |

Use [workflows](../development/client-workflows.md), [custom views](../development/custom-views.md), or [component mounting](../development/components.md#caller-owned-native-screen) for construction. A component host needs no dummy settings document.

## Identity, navigation, and state

Identity and location remain readable while a page or task changes. Home is a destination; hierarchy and Back/Forward serve different purposes. Navigation and body content follow the same authored order, independently of codec field order. Aliases share their original editor and Save path.

Use stable destination, field, row, and control IDs. Retain raw input, caret/selection, disclosures, scroll anchors, and valid focus through reflow and return. A missing row cannot be replaced by another row at the same index. Opening a child context preserves the parent and gives the child its own admission and close decision.

## Measured composition

Parents own placement; controls supply intrinsic offers. Semantic spacing, text, color, and control roles resolve before measurement. Rows stack in authored order when their measured minima do not fit. Related columns require an explicit relationship. Width and usable body height both matter.

Clipping, hit testing, focus scrolling, and narration consume the same admitted geometry. Overflowing header/status/actions join scrolling content when required. A captured scrollbar thumb receives drag priority over a previously focused child. Layout changes occur after input dispatch, preserving a still-current native target.

Use [composition](../development/composition.md) for settings declarations and [components](../development/components.md) for `Views` layouts, wrappers, and finite viewports.

## Responsive task presentation

`TaskPresentation` provides separate chooser, inspection, and operation preferences. Standard presentation uses adjacent regions when measured content fits and a complete focused or stacked flow otherwise. Reflow changes placement, not the source, selected value, command, or save scope.

Search, inspect, select, validate, save, apply, prepare, and export remain separate actions. Task return restores the original owner and retained input; it does not repeat the effect or refresh a capture implicitly.

## Graphics and previews

Preview input identifies the actual captured draft or loaded source. A provider declares supported subjects, finite preparation limits, thread requirements, and native-use retirement. Preparation runs outside painting. Local camera/navigation state does not edit authored configuration.

Cancellation requests do not release an entered worker or submitted native use. Source/resource withdrawal prevents stale publication; cleanup follows actual terminal and native-consumption boundaries. [Previews](../development/previews.md) owns the implementation contract.

## Authoring and verification

Use the [component catalog](../development/component-catalog.md) before adding a custom control. Keep status and actionable failures near the affected control, provide keyboard alternatives, and follow [interface writing](../development/interface-writing.md).

[Construction and lifecycle](presentation-api.md) maps the implemented entry points. [Verification](../development/verification.md) records measured target/input/resource scopes. General HUD/world-space hosting, a visual designer, and application rendering engines are outside the supplied hosts.
