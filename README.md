# re:form

Native configuration, components, and interaction services for Minecraft mods.

re:form brings typed settings, editable drafts, reusable UI components, and explicit commands into one library. Authors can build a complete settings workspace or mount selected components in their own Minecraft screen. Definitions, raw input, saved data, effective values, and application effects keep separate contracts.

re:form includes explicit custom-JSON drafts, original-owner gestures and controlled text, typed parameter/time/curve utilities, and optional native lane, point, and transport controls. Use the matching artifact and source tag; [coverage](docs/development/coverage.md) distinguishes available source from qualification and publication.

## Choose an integration

| You want to build                                                     | Start here                                                                                                                                                           |
| --------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| A settings menu with validation, history, review, and explicit saving | [Client files](docs/development/client-files.md) and [workflows](docs/development/client-workflows.md)                                                               |
| Components inside your own native screen                              | [Component catalog](docs/development/component-catalog.md) and [caller-owned mounts](docs/development/components.md#caller-owned-native-screen)                      |
| Definitions, codecs, editing, or storage without a game UI            | [Core API](docs/development/api.md), [editing](docs/development/editing.md), and the [headless example](examples/headless/README.md)                                 |
| A custom field, selector, or preview                                  | [Field composition](docs/development/components.md#composed-form-fields), [references](docs/development/references.md), and [previews](docs/development/previews.md) |
| Bounded parameter, gesture, or time controls                          | [Scoped state](docs/development/scoped-state.md) and the [supported API surface](docs/development/coverage.md)                                                       |

## Install

Download one combined `reform-<version>-mc<game>-<loader>.jar` from [the published releases](https://github.com/mannie-exe/reform/releases) for your exact game and loader. Install it on the sides required by your mod's binding. Do not install multiple target variants or a separate core JAR beside the combined mod.

| Minecraft | Loaders          | Runtime Java |
| --------- | ---------------- | ------------ |
| 1.21.1    | NeoForge, Fabric | 21           |
| 26.3      | NeoForge, Fabric | 25           |

The mod ID is `reform`. Maven modules are `design.inherent:reform-<loader>-<game>`. [Artifact resolution](docs/publishing.md#consumer-resolution) gives the exact repository and dependency patterns. Minecraft supplies DFU and Gson; re:form does not replace the host's copies.

Keep the selected build artifact pinned. Installed compatibility is a separate, bounded contract: [runtime admission](docs/development/runtime-admission.md) explains stable update attempts, mandatory requirements, optional adapters, and failure guidance. An admitted version is not automatically a tested version.

## Build and author

Declare the original value types and validation first, bind an admitted source and owner, then choose the UI host. Reuse the same draft and command path for fields, shortcuts, review, and saving. Layout describes authored relationships; measured constraints handle wrapping, stacking, and scrolling. Painting consumes prepared data and enters no owner command.

Use the [documentation guide](docs/README.md) for this workflow, the [component and layout catalog](docs/development/component-catalog.md) to choose primitives, and [interface writing](docs/development/interface-writing.md) for labels and feedback. The library supports native screens; general HUD, world-space, visual-designer, and code-generation hosts are not provided.

Build with JDK 25 and keep JDK 21 available for selected toolchains. Python 3.11 or newer runs repository tools. The checksum-pinned wrapper, [target matrix](docs/development/platform-targets.md), and version catalog own build inputs.

```sh
mise install
mise run check
```

Without mise, run `./gradlew --no-daemon check build`, dprint 0.51.1, actionlint 1.7.12, and the [documented release checks](docs/publishing.md). Format Java with `./gradlew spotlessApply` and Markdown with `dprint fmt`. Build outputs are disposable; native runs need explicit desktop access and an isolated fixture.

[Verification](docs/development/verification.md) records actual evidence and limits. [Contributing](CONTRIBUTING.md), [security](SECURITY.md), and [publishing](docs/publishing.md) own changes and delivery. Current source is [Apache-2.0](LICENSE); immutable 0.1.0 artifacts retain their original MIT license. [NOTICE](NOTICE) preserves copyright and tooling attribution.
