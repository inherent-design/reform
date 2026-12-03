# Documentation

This documentation targets re:form **0.5.0**. It separates the data model, editing, owner effects, and native presentation so authors can adopt the parts they need. Use the matching source tag and artifact; [migration](migration-0.5.0.md) contains version-transition notes.

## Author a feature

1. Define complete values with the original codec, domains, defaults, and validation. Start with the [core API](development/api.md).
2. Choose the [source binding](development/storage.md) and [owner](development/owners.md). State who may read, edit, save, and apply.
3. Choose a [settings workflow](development/client-workflows.md) or [caller-owned component mount](development/components.md#caller-owned-native-screen).
4. Compose the [existing controls and layouts](development/component-catalog.md). Reuse canonical field bindings and commands.
5. Provide current feedback, keyboard operation, and meaningful outcomes. Follow [interface writing](development/interface-writing.md).
6. Check the relevant [qualification boundary](development/verification.md) before making a runtime or release claim.

## Find the contract

| Topic                                             | Reference                                                                                                                                                                    |
| ------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Definitions, raw drafts, validation, and history  | [API](development/api.md), [editing](development/editing.md)                                                                                                                 |
| Files, native settings, publication, and outcomes | [Storage](development/storage.md), [native settings](development/native-settings.md), [publication](development/publication.md), [owners](development/owners.md)             |
| Forms, navigation, and task views                 | [Client files](development/client-files.md), [workflows](development/client-workflows.md), [presentation](development/presentation.md)                                       |
| Components, layout, state, and commands           | [Catalog](development/component-catalog.md), [components](development/components.md), [composition](development/composition.md), [scoped state](development/scoped-state.md) |
| Selectors, previews, and resources                | [References](development/references.md), [previews](development/previews.md)                                                                                                 |
| Supported versions and measured scope             | [Coverage](development/coverage.md), [verification](development/verification.md)                                                                                             |
| Repository structure and delivery                 | [Development](development/README.md), [architecture](development/architecture.md), [publishing](publishing.md)                                                               |

The [headless](../examples/headless/README.md), [native addon](../examples/native/README.md), and [platform](../examples/platform/README.md) examples exercise packaged public APIs. Match their source tag and artifact version.

The design guides explain the implemented architecture and its ownership decisions. API guides describe current construction and behavior; verification records measured evidence. [Migration](migration-0.5.0.md) contains version-transition notes.
