# Development

re:form provides a neutral configuration and interaction core, native Minecraft bindings, and reusable component hosts. Read [architecture](architecture.md) for module boundaries and [coverage](coverage.md) for the supported API surface.

## Start and learn

[Install](install.md), then choose the [first settings menu](getting-started.md) or [first standalone screen](first-screen.md). [Author starters](../../examples/starter/README.md) generate four independent projects. Use the [walkthroughs](walkthroughs.md), [subject controls](subject-controls.md), [versioned configuration](versioned-configuration.md), and [glossary](glossary.md) as the next steps.

## Definitions and effects

- [Settings-menu quickstart](getting-started.md): the minimal definition, client registration, menu, and recovery path.
- [Author API catalogue](api-catalog.md): construction, ownership, thread, lifetime, effects, and qualification links.
- [Core API](api.md): value types, codecs, domains, defaults, definitions, and decoding.
- [Editing](editing.md): exact raw drafts, validation, stable rows, history, and submission.
- [Storage](storage.md): explicit bindings, bounded files, JSON formats, and conflict detection.
- [Owners](owners.md) and [publication](publication.md): authorization, contexts, saved/effective revisions, and partial or unknown outcomes.
- [Operations](operations.md), [batches](batches.md), [imports](imports.md), and [conflicts](conflicts.md): explicit work and recovery over those same owners.
- [Native settings](native-settings.md), [native keys](native-keys.md), [server settings](server-settings.md), and [world recipes](world-recipes.md): admitted platform facilities.

## Native presentation and authoring

- [Component and layout catalog](component-catalog.md): choose controls, primitives, hosts, and bindings.
- [Pages, dialogs, and popovers](popup-hosts.md): compact modal hosts, stable anchors, original bindings, and borrowed native wiring.
- [Components](components.md): declarations, hosts, feedback, failure handling, and retirement.
- [Component layout](component-layout.md), [field components](field-components.md), and [component pickers](component-pickers.md): measured placement, original field inputs, and source-backed selection.
- [Scoped state](scoped-state.md): lifetimes, local state, cached reads, disclosure, gestures, and controlled JSON input.
- [Time and curves](time-and-curves.md) and [time lanes](time-lanes.md): typed parameters, explicit coordinates, controlled selection, point editing, and transport observations.
- [Presentation inspection](presentation-inspection.md): explicit guarded metadata capture and the opt-in native panel.
- [Composition](composition.md): field parts, groups, responsive geometry, themes, and control offers.
- [Client files](client-files.md), [workflows](client-workflows.md), [workspace navigation](workspace-navigation.md), and [task views](workspace-tasks.md): setup, retained editors, destinations, and recovery.
- [Custom views](custom-views.md): additional bodies within an existing workflow.
- [Setting facts](setting-facts.md): owner-declared applicability, application requirements, persistent status, and presentation preferences.
- [Pixel icons](icons.md): exact glyphs, native sizes, tintable assets, and accessible reuse.
- [Presentation](presentation.md), [form fields](form-fields.md), and [form inspection](form-inspection.md): generated controls, navigation, value inspection, and retained results.
- [Interface writing](interface-writing.md) and [numeric presentation](numbers.md): accessible labels, feedback, units, and exact numeric meaning.
- [References](references.md), [dependencies](dependencies.md), [recipe links](recipe-links.md), and [search reporting](search-reporting.md): cached selection and source-backed lookup.
- [Preview preparation](previews.md), [rendering adapters](preview-rendering.md), and [mounted preview controls](component-previews.md): captured inputs, graphics work, resources, and interface wiring.

The settings workspace owns its native shell and retained editing lifecycle. A caller-owned `ClientUiMount` instead borrows an explicitly supplied screen, thread, context, and lifetime. Neither path creates a second source, accepted-value cell, or application writer.

## Build and verify

Use [contributor setup](../../CONTRIBUTING.md#set-up-a-checkout) for prerequisites and the pinned tools. From the repository root, launch the checksum-pinned wrapper with JDK 25; keep JDK 21 installed for selected toolchains:

```sh
./gradlew --no-daemon check build
```

[Native targets](platform-targets.md) owns project/output names and game/loader selection. `gradle/minecraft-targets.json` selects targets; `gradle/libs.versions.toml` owns pins; `gradle.properties` owns the library version.

[Runtime admission](runtime-admission.md) separates exact build/test and installation pins from compatible installed attempt windows, qualifier guards, coherent activation, and failure/recovery policy. It concerns installed libraries and adapters; [local dependent settings](dependencies.md) concerns presentation availability within one document.

`check` includes Java formatting, documentation links, unit/property tests, metadata checks, and independently packaged examples. `verifyPublicConsumer` runs the headless example through staged Maven and release-shaped artifact-only resolution. `verifyNativeConsumer` and `verifyNativePlatformConsumers` compile native examples against packaged artifacts. Their existing task names are build interfaces; compilation launches no game.

Use pinned dprint and actionlint for Markdown and workflows. `mise run check` combines repository checks; [contributing](../../CONTRIBUTING.md) and [publishing](../publishing.md) give the change/release procedures. [Verification](verification.md) distinguishes model tests, native-classpath tests, actual native execution, clean reproduction, and public downloads.

## Native runs

Use isolated task-owned fixtures and an exact immutable artifact. Select a target such as `neoforge-1_21_1`; native client work requires coordinated desktop access. Never point a fixture at a personal world or installed instance. Accept the Minecraft EULA only for the intended disposable server.

Run root verification and a native launch sequentially when both compile the same example. Rebuilding classes during a source-container launch can invalidate that fixture. Preserve original reports, failed assertions, actual runtime identities, and closure evidence before disposing only the owned fixture.

## Design references

[Semantic architecture](../design/semantic-ui/README.md) explains declaration, state, layout, and interaction rationale. [Authoring contracts](../design/interaction-services.md) describe parameters, local proposals, and time controls. [Presentation](../design/presentation.md), [construction](../design/presentation-api.md), and [integration](../design/integration.md) explain native workspace composition. These guides describe current contracts. Use the [migration guide](../migration.md) for version-transition concerns.

## Release operations

- [Publishing](../publishing.md): checked artifacts, GitHub drafts, and release gates.
- [Provider promotion](provider-promotion.md): plan, upload, reconcile, and verify unchanged release assets.

## Composed previews

[Compare sources and submit changing poses](changing-previews.md) covers source branches, grouped frame admission, and focused descriptions. The [design contract](../design/preview-composition.md) owns invariants and acceptance; [verification](verification.md#graphics-composition) distinguishes implementation checks from native qualification.
