# Documentation

This reference describes the current library API. It separates the data model, editing, owner effects, and native presentation so authors can adopt the parts they need. Use the matching source tag and artifact; [migration](migration.md) contains version-transition notes.

## Start with an authoring path

[Install the matching artifact](development/install.md), then choose either path:

- [Build a settings menu](development/getting-started.md): declare a schema and use one source owner, editor, validation, history, and explicit Save.
- [Build a standalone screen](development/first-screen.md): compose controls and local state without a settings document or file.

Both use the same components, measured layout, and guarded commands. The [generated starters](../examples/starter/README.md) supply four independent target projects with complete entry points. [Five walkthroughs](development/walkthroughs.md) connect Hello World, Config, Layout, State, and Failure to the deeper references. The [glossary](development/glossary.md) distinguishes drafts, saved/active values, subjects, proposals, and effects.

[Subject controls](development/subject-controls.md) covers the four-family catalogue and custom slots; [versioned configuration](development/versioned-configuration.md) covers explicit schema evolution, preview, upgrade, reconciliation, resume, and restore. Advanced integrations remain available through the same original owners.

## Find the contract

| Topic                                             | Reference                                                                                                                                                                    |
| ------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Definitions, raw drafts, validation, and history  | [API](development/api.md), [editing](development/editing.md)                                                                                                                 |
| Files, native settings, publication, and outcomes | [Storage](development/storage.md), [native settings](development/native-settings.md), [publication](development/publication.md), [owners](development/owners.md)             |
| Forms, navigation, and task views                 | [Client files](development/client-files.md), [workflows](development/client-workflows.md), [presentation](development/presentation.md)                                       |
| Components, layout, state, and commands           | [Catalog](development/component-catalog.md), [components](development/components.md), [composition](development/composition.md), [scoped state](development/scoped-state.md) |
| Schema versions and file recovery                 | [Versioned configuration](development/versioned-configuration.md), [migration](migration.md)                                                                                 |
| Pages, dialogs, and popovers                      | [Popup hosts](development/popup-hosts.md)                                                                                                                                    |
| Independent preview branches and changing poses   | [Changing previews](development/changing-previews.md)                                                                                                                        |
| Selectors, previews, and resources                | [References](development/references.md), [previews](development/previews.md)                                                                                                 |
| Supported versions and measured scope             | [Coverage](development/coverage.md), [verification](development/verification.md)                                                                                             |
| Repository structure and delivery                 | [Development](development/README.md), [architecture](development/architecture.md), [publishing](publishing.md)                                                               |

The [headless](../examples/headless/README.md), [native addon](../examples/native/README.md), and [platform](../examples/platform/README.md) examples exercise packaged public APIs. Match their source tag and artifact version.

## Document roles

The development guides own construction and API behavior. The [design index](design/semantic-ui/README.md) explains architectural choices and invariants; it is not another setup manual. [Verification](development/verification.md) owns measured evidence and limits, [migration](migration.md) owns version transitions, and [publishing](publishing.md) owns delivery procedures.
