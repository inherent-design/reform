# Build a standalone screen

Use components and local state without a settings document, source file, or editor. This path is equally supported alongside the [settings menu](getting-started.md). It uses the same measured controls and native interaction services.

## Open the example

Generate the [author starter](../../examples/starter/README.md) with `--path screen` after [installation](install.md), and build the appropriate target project. Run `runClient`, join a disposable world, and enter `/examplescreen`. The command closes chat, checks the captured source on the next client tick, and opens the managed screen once. It does not create a preferences document to obtain a host.

[ScreenExample.java](../../examples/starter/src/main/java/example/reform/ScreenExample.java) is the complete screen source. [ScreenClient.java](../../examples/starter/src/main/java/example/reform/ScreenClient.java) supplies the independent entry point, and [ExampleCommands.java](../../examples/starter/src/main/java/example/reform/ExampleCommands.java) supplies guarded next-tick command opening. This generated path omits the settings schema and registration sources entirely. Its native configuration entry returns the managed screen; it does not also call `open()`.

## Declare a body

A `UiBody` receives its owned `UiScope` and returns an immutable `ViewSpec`. A typed `UiComponent<P>` additionally receives explicitly supplied props. `Views.column` composes controls, text, and effect-named actions. The root author runs once for the admitted host identity; value changes and resize update the retained presentation rather than rerunning the author.

The example uses one Boolean `SubjectForms` value and its controlled toggle. `UiText.from(form.value(), projection)` declares the cached input for changing text. A `UiLocal` is another option for state belonging to the view, while `UiBinding` combines a cached read with the actual change command. Neither grants document persistence or application authority.

Use literal stable keys. `scope.local("key", type, initial)` reuses that exact key/type cell in the same scope; a later initial value does not reset it. A different exact type or conflicting identity refuses. Scope, state, dependency, node, and byte limits remain finite. [Scoped state](scoped-state.md) explains reads, projections, commands, and gestures.

## Manage the native lifetime

Create a host through `client.screens().create(parent, title, body)`. Creation supplies a native `screen()` but does not open or author it. `open()` admits the first actual initialization. A menu factory returns `screen()` for its caller to open; it must not also call `open()`.

The managed host supplies its own **Back** action; the body does not add a second one. The example's **Open details** action calls `openChild` with a real native child. That declared handoff suspends the parent presentation. **Back** returns to the same parent, with its toggle and permitted focus state retained. Resizing and resource reload also retain the root. Foreign navigation finally retires the abandoned host; returning through an old child cannot revive it.

`back()` closes this host and navigates only while its own screen is still current. `close()` disposes without navigating over a foreign screen. `state()` distinguishes CREATED, ACTIVE, SUSPENDED, and CLOSED; `lifecycleReport()` retains transition and cleanup failures independently. Closing a suspended parent leaves its borrowed child current. A cleanup request is not proof that entered work or graphics consumption has drained.

`ManagedScreenOptions.standard()` supplies immutable limits and theme. `withLimits` and `withTheme` return new options. Create and open on the admitted client thread after startup; do not allocate a new host during rendering. [Components](components.md) owns the detailed lifecycle and borrowed-host contract.

## Use an existing screen

If your mod already owns its screen, use `ClientUiMount.builder(ClientViewContext.borrow(actualLifetime))`. Supply a body or typed component/props, measured bounds, limits, and theme, then `build()`. Construction validates configuration before authoring. Add the stable viewport as the native child, update outside paint, reflow its bounds, and forward the target's real events. Hide on temporary removal and finally close the mount and your own lifetime at their actual end.

The [caller-owned mount reference](components.md#caller-owned-native-screen) and independently compiled [platform examples](../../examples/platform/README.md) contain target-specific input/render wiring. A builder does not supply the outer screen's ownership, executor, or final-disposal policy.

## Add a dialog or popover

[Pages, dialogs, and popovers](popup-hosts.md) presents the same original subject in a compact modal layer. Use a stable measured anchor for controls attached to an entry. The parent remains visible and retains its owner; opening and dismissal perform no implicit save or application.

## Add richer controls

[Subject controls](subject-controls.md) offers toggle, choice, text, and number controls over one complete subject, including conditional groups and custom slots. Use the catalogue for ordinary controls and `SubjectForms.compose` when you need a custom `ViewSpec`. A slider proposal is separate from accepted state: preview can consume the projected subject, release accepts once, and cancellation restores accepted display. It is not another settings draft.

The [walkthroughs](walkthroughs.md) cover layout, local versus document state, and failures. The [component catalog](component-catalog.md) keeps selectors, previews, graphics, time lanes, and advanced services discoverable.
