![re:form logo](https://raw.githubusercontent.com/inherent-design/reform/main/branding/header.png)

# re:form

Native configuration, components, and interaction services for Minecraft mods.

Build a settings menu with validation, Undo/Redo, review, and explicit saving, or mount selected components in your own Minecraft screen. re:form keeps the editable draft, saved data, and running values distinct, so a successful save does not imply that a runtime change has been applied.

The library also provides strict value definitions and codecs, file and native settings bindings, responsive layouts, selectors, previews, and parameter/time controls. [API coverage](https://github.com/inherent-design/reform/blob/main/docs/development/coverage.md) lists their contracts and limits.

## Choose an integration

| You want to build                                                     | Start here                                                                                                                                                                                                                                                                                                                             |
| --------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| A settings menu with validation, history, review, and explicit saving | [Settings-menu quickstart](https://github.com/inherent-design/reform/blob/main/docs/development/getting-started.md), then [workflows](https://github.com/inherent-design/reform/blob/main/docs/development/client-workflows.md)                                                                                                        |
| Components inside your own native screen                              | [Component catalog](https://github.com/inherent-design/reform/blob/main/docs/development/component-catalog.md) and [caller-owned mounts](https://github.com/inherent-design/reform/blob/main/docs/development/components.md#caller-owned-native-screen)                                                                                |
| Definitions, codecs, editing, or storage without a game UI            | [Core API](https://github.com/inherent-design/reform/blob/main/docs/development/api.md), [editing](https://github.com/inherent-design/reform/blob/main/docs/development/editing.md), and the [headless example](https://github.com/inherent-design/reform/blob/main/examples/headless/README.md)                                       |
| A custom field, selector, or preview                                  | [Field composition](https://github.com/inherent-design/reform/blob/main/docs/development/field-components.md#composed-form-fields), [references](https://github.com/inherent-design/reform/blob/main/docs/development/references.md), and [previews](https://github.com/inherent-design/reform/blob/main/docs/development/previews.md) |
| Bounded parameter, gesture, or time controls                          | [Scoped state](https://github.com/inherent-design/reform/blob/main/docs/development/scoped-state.md) and the [supported API surface](https://github.com/inherent-design/reform/blob/main/docs/development/coverage.md)                                                                                                                 |

## Install

Download one combined `reform-<version>-mc<game>-<loader>.jar` from [the published releases](https://github.com/inherent-design/reform/releases) for your exact game and loader. Install it on the sides required by your mod's binding. Do not install multiple target variants or a separate core JAR beside the combined mod.

| Minecraft | Loaders          | Runtime Java |
| --------- | ---------------- | ------------ |
| 1.21.1    | NeoForge, Fabric | 21           |
| 26.3      | NeoForge, Fabric | 25           |

The mod ID is `reform`. Maven modules are `design.inherent:reform-<loader>-<game>`. [Artifact resolution](https://github.com/inherent-design/reform/blob/main/docs/publishing.md#consumer-resolution) gives the exact repository and dependency patterns. Minecraft supplies DFU and Gson; re:form does not replace the host's copies.

Keep the selected build artifact pinned. Installed compatibility is a separate, bounded contract: [runtime admission](https://github.com/inherent-design/reform/blob/main/docs/development/runtime-admission.md) explains stable update attempts, mandatory requirements, optional adapters, and failure guidance. An admitted version is not automatically a tested version.

## Develop an integration

Declare values and validation, bind the source and its save/application rules, then choose a settings workflow or component host. Reuse that editor and command path across fields, shortcuts, review, and saving. Layout handles wrapping, stacking, and scrolling from declared relationships and measured space.

Use the [documentation guide](https://github.com/inherent-design/reform/blob/main/docs/README.md) for this workflow, the [component and layout catalog](https://github.com/inherent-design/reform/blob/main/docs/development/component-catalog.md) to choose primitives, and [interface writing](https://github.com/inherent-design/reform/blob/main/docs/development/interface-writing.md) for labels and feedback. The library supports native screens; general HUD, world-space, visual-designer, and code-generation hosts are not provided.

To build this repository, follow [contributor setup and checks](https://github.com/inherent-design/reform/blob/main/CONTRIBUTING.md). To depend on the library, use the [published artifact recipe](https://github.com/inherent-design/reform/blob/main/docs/publishing.md#consumer-resolution); you do not need a source checkout.

[Verification](https://github.com/inherent-design/reform/blob/main/docs/development/verification.md) records actual evidence and limits. [Contributing](https://github.com/inherent-design/reform/blob/main/CONTRIBUTING.md), [security](https://github.com/inherent-design/reform/blob/main/SECURITY.md), and [publishing](https://github.com/inherent-design/reform/blob/main/docs/publishing.md) own changes and delivery. Current source is [Apache-2.0](https://github.com/inherent-design/reform/blob/main/LICENSE); immutable 0.1.0 artifacts retain their original MIT license. [NOTICE](https://github.com/inherent-design/reform/blob/main/NOTICE) preserves copyright and tooling attribution.
