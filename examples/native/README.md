# Native addon example

This separate NeoForge mod consumes `design.inherent:reform-neoforge-1.21.1` from the staged Maven repository. It compiles against packaged public APIs without library source sets. Its ordinary addon JAR excludes the opt-in verification probe.

Start with the [settings-menu quickstart](../../docs/development/getting-started.md) to author an integration. Use this page to find an example or select a bounded verification journey. [Verification](../../docs/development/verification.md) records actual runs; an available scene or successful compilation is not native acceptance.

## Find an example

All paths below are relative to `src/main/java/example/reform/`.

| Task                                                              | Source                                                                                                                                                                                                               | Contract                                                                                                                                                 |
| ----------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Define values and register a client menu/command                  | [NativeExample](src/main/java/example/reform/NativeExample.java), [ClientExample](src/main/java/example/reform/ClientExample.java)                                                                                   | [Definitions](../../docs/development/api.md), [client files](../../docs/development/client-files.md)                                                     |
| Edit bare JSON, properties, or a custom format                    | [FileFormatsExample](src/main/java/example/reform/FileFormatsExample.java)                                                                                                                                           | [Storage](../../docs/development/storage.md)                                                                                                             |
| Keep loaded startup choices separate from saved next-start values | [StartupExample](src/main/java/example/reform/StartupExample.java)                                                                                                                                                   | [Startup selection](../../docs/development/client-files.md#immutable-startup-selection)                                                                  |
| Retain several document editors                                   | [WorkflowExample](src/main/java/example/reform/WorkflowExample.java)                                                                                                                                                 | [Workflows](../../docs/development/client-workflows.md)                                                                                                  |
| Bind registered CLIENT/COMMON settings                            | [RegisteredExample](src/main/java/example/reform/RegisteredExample.java)                                                                                                                                             | [Native settings](../../docs/development/native-settings.md)                                                                                             |
| Edit running-server policy                                        | [ServerPolicyExample](src/main/java/example/reform/ServerPolicyExample.java)                                                                                                                                         | [Server settings](../../docs/development/server-settings.md)                                                                                             |
| Bind native Controls                                              | [KeyExample](src/main/java/example/reform/KeyExample.java)                                                                                                                                                           | [Keybindings](../../docs/development/native-keys.md)                                                                                                     |
| Edit recursive, optional, tagged, or collection values            | [StructuredExample](src/main/java/example/reform/StructuredExample.java), [CollectionExample](src/main/java/example/reform/CollectionExample.java)                                                                   | [Editing](../../docs/development/editing.md), [form fields](../../docs/development/form-fields.md)                                                       |
| Declare references, numeric units, or dependent settings          | [ReferenceExample](src/main/java/example/reform/ReferenceExample.java), [NumericExample](src/main/java/example/reform/NumericExample.java), [DependencyExample](src/main/java/example/reform/DependencyExample.java) | [References](../../docs/development/references.md), [numbers](../../docs/development/numbers.md), [dependencies](../../docs/development/dependencies.md) |
| Name rows and group a generated form                              | [CatalogExample](src/main/java/example/reform/CatalogExample.java)                                                                                                                                                   | [Composition](../../docs/development/composition.md)                                                                                                     |
| Review imports and source conflicts                               | [ImportExample](src/main/java/example/reform/ImportExample.java), [ConflictExample](src/main/java/example/reform/ConflictExample.java)                                                                               | [Imports](../../docs/development/imports.md), [conflicts](../../docs/development/conflicts.md)                                                           |
| Edit creation-context recipes and future defaults                 | [CreationExample](src/main/java/example/reform/CreationExample.java), [WorldDefaultsExample](src/main/java/example/reform/WorldDefaultsExample.java)                                                                 | [World recipes](../../docs/development/world-recipes.md)                                                                                                 |

Each example keeps its actual definition, file/native serializer, validation, permissions, and application timing. Labels and auxiliary views do not create another draft or writer.

## Build without launching Minecraft

From the repository root, with the [contributor toolchains](../../CONTRIBUTING.md#set-up-a-checkout):

```sh
./gradlew --no-daemon check build
```

The root check compiles this addon and its probe against the selected packaged library, and runs the independent headless checks. It does not start a game. Use a release tag's examples with its matching library, or the exact source/artifact pair from a development handoff.

## Run an isolated client journey

First stage the selected library. For a native claim, use an immutable coordinate and retain its actual JAR identity. Replace the path and version placeholders before running:

```sh
python3 tools/native_form_probe.py --java-home /path/to/jdk25 --library-version <frozen-version>
```

This command launches Minecraft. Obtain coordinated desktop access immediately before an automated GUI run. The helper refuses an existing `examples/native/runs/client`, creates a marked task-owned fixture, and uses bounded 2 GiB clients. Do not run root verification while the same example's source-container client is live. Never use a personal instance or world.

Reports and screenshots are retained under ignored `build/reports/native-form/`; the matching fixture and runtime files are removed after the run. Preserve terminal status, semantic assertions, actual loaded artifact identities, failed controls, and process retirement before interpreting success. A normal process exit alone does not establish passing assertions or physical input.

## Select a focused journey

Use `python3 tools/native_form_probe.py --help` for the complete, current, mutually exclusive selectors. Append one selector to the command above.

| Boundary                                                            | Selectors                                                                                               |
| ------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------- |
| Files, startup state, and registered native owners                  | `--files-only`, `--startup-only`, `--registered-only`                                                   |
| Recursive values, references, quantities, dependencies, collections | `--structured-only`, `--references-only`, `--numeric-only`, `--dependencies-only`, `--collections-only` |
| Imports and conflicts                                               | `--imports-only`, `--command-imports-only`, `--conflicts-only`, `--command-conflicts-only`              |
| Controls owner, input, and ordinary registration                    | `--keys-owner-only`, `--keys-controls-only`, `--keys-factory-only`                                      |
| Catalogues, review, submission, and close decisions                 | `--catalog-only`, `--review-only`, `--catalog-review-only`, `--submission-only`, `--close-only`         |
| Multi-document saves and running-world policy                       | `--workflow-only`, `--batch-only`, `--integrated-only`                                                  |
| Creation and future defaults                                        | `--recipe-only`, `--defaults-only`                                                                      |
| Held initialization and shutdown                                    | `--lifecycle-only`                                                                                      |
| Native OS dialogs                                                   | `--chooser-only`, with a separately selected desktop driver                                             |

### Focused workspace maintenance checks

`--workflow-maintenance-only` selects Home, metadata/reflow, and child-context handoff controls. It checks failed and self-child factories, a hidden parent, and return to the existing invalid draft. The child retains its own close decision and history; it is not a shared save scope.

## Interpret the results

Some journeys explicitly save and reopen in a fresh JVM; others leave the source unchanged or seed a new control on each boot. Read the selected scene's report before claiming persistence. Command feedback captured at the main menu does not qualify a player chat packet or physical clipboard. Narration metadata does not prove spoken output, and widget input does not establish an OS chooser or physical IME journey.

Actual target results and carried evidence belong in [verification](../../docs/development/verification.md), not in the existence of an example or its selector. Failed source reads retain their bytes; repair must satisfy the complete declared schema. A later Retry does not authorize defaults, a second editor, or a repeated uncertain write.
