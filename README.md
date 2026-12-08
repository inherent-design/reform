![re:form logo](assets/header-default.png)

# re:form

A configuration and UI component library for Minecraft mods.

Build a settings menu with validation, Undo/Redo, review, and explicit saving, or build a standalone screen with local state and reusable components. re:form keeps the editable draft, saved data, and running values distinct, so a successful save does not imply that a runtime change has been applied.

The library also provides strict value definitions and codecs, explicit schema migration and recovery, file and native settings bindings, responsive layouts, dialogs/popovers, selectors, changing previews, and parameter/time controls. [API coverage](docs/development/coverage.md) lists their contracts and limits.

## Choose an integration

| You want to build                                                     | Start here                                                                                                                                                                                         |
| --------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| A settings menu with validation, history, review, and explicit saving | [Settings-menu quickstart](docs/development/getting-started.md), then [workflows](docs/development/client-workflows.md)                                                                            |
| A standalone screen or components in an existing screen               | [First screen](docs/development/first-screen.md), [component catalog](docs/development/component-catalog.md), and [caller-owned mounts](docs/development/components.md#caller-owned-native-screen) |
| Definitions, codecs, editing, or storage without a game UI            | [Core API](docs/development/api.md), [editing](docs/development/editing.md), and the [headless example](examples/headless/README.md)                                                               |
| A custom field, selector, or preview                                  | [Field composition](docs/development/field-components.md#composed-form-fields), [references](docs/development/references.md), and [previews](docs/development/previews.md)                         |
| Bounded parameter, gesture, or time controls                          | [Scoped state](docs/development/scoped-state.md) and the [supported API surface](docs/development/coverage.md)                                                                                     |

## Install

Download one combined `reform-<version>-mc<game>-<loader>.jar` from [the published releases](https://github.com/inherent-design/reform/releases) for your exact game and loader. Install it on the sides required by your mod's binding. Do not install multiple target variants or a separate core JAR beside the combined mod.

| Minecraft | Loaders          | Runtime Java |
| --------- | ---------------- | ------------ |
| 1.21.1    | NeoForge, Fabric | 21           |
| 26.3      | NeoForge, Fabric | 25           |

The mod ID is `reform`. Maven modules are `design.inherent:reform-<loader>-<game>`. [Artifact resolution](docs/publishing.md#consumer-resolution) gives the exact repository and dependency patterns. Minecraft supplies DFU and Gson; re:form does not replace the host's copies.

Keep the selected build artifact pinned. Installed compatibility is a separate, bounded contract: [runtime admission](docs/development/runtime-admission.md) explains stable update attempts, mandatory requirements, optional adapters, and failure guidance. An admitted version is not automatically a tested version.

## Develop an integration

For settings, declare a schema and bind its source and save/application rules. For a standalone screen, start with a managed host and local subject. Reuse that editor and command path across fields, shortcuts, review, and saving. Layout handles wrapping, stacking, and scrolling from declared relationships and measured space.

Use the [documentation guide](docs/README.md) for this workflow, the [component and layout catalog](docs/development/component-catalog.md) to choose primitives, and [interface writing](docs/development/interface-writing.md) for labels and feedback. The library supports native screens; general HUD, world-space, visual-designer, and code-generation hosts are not provided.

To build this repository, follow [contributor setup and checks](CONTRIBUTING.md). To depend on the library, use the [published artifact recipe](docs/publishing.md#consumer-resolution); you do not need a source checkout.

[Verification](docs/development/verification.md) records actual evidence and limits. [Contributing](CONTRIBUTING.md), [security](SECURITY.md), and [publishing](docs/publishing.md) own changes and delivery. Current source is [Apache-2.0](LICENSE); immutable 0.1.0 artifacts retain their original MIT license. [NOTICE](NOTICE) preserves copyright and tooling attribution.
