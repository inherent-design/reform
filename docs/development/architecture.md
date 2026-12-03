# Architecture

## Modules and products

re:form separates data and effect services from native presentation. Loader entry points register the library identity and lifecycle services. Loading the library alone creates no settings files, menus, controls, HUD, or gameplay behavior.

| Source owner                           | Responsibility                                                                                                   | Distribution                                           |
| -------------------------------------- | ---------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------ |
| `core`                                 | Definitions, codecs, drafts, validation, history, storage, ownership, operations, and neutral interaction models | Java 21 classes included once in each combined product |
| `minecraft-common`                     | Shared native forms, components, commands, and game-facing services                                              | Compiled against each selected native classpath        |
| `minecraft-1_21_1`, `minecraft-26_3`   | Actual game-version differences                                                                                  | Selected by the target matrix                          |
| `platform/neoforge`, `platform/fabric` | Loader identity, registration, and native access                                                                 | Selected by the loader                                 |
| Product projects                       | Combined JARs, matching sources, and publication metadata                                                        | One product per game/loader pair                       |

`gradle/minecraft-targets.json` selects products and references pins in `gradle/libs.versions.toml`. A shared source directory is not a universal native binary. [Native targets](platform-targets.md) owns naming, toolchains, mappings, and update procedures.

Products compile against core and include its classes once; no second installed core mod is required. Minecraft's serialization libraries remain explicit host dependencies. Fabric 1.21.1 remaps its game adapter before combining the unchanged neutral core. Test tools and optional UI integrations stay out of the core runtime.

## Data and effect flow

```mermaid
flowchart LR
    Definition[Definition and original codec] --> Draft[Raw draft and validation]
    Source[Admitted source] --> Owner[Owner and context]
    Owner --> Draft
    Draft --> Review[Captured review]
    Review --> Command[Guarded command]
    Command --> Save[Persistence outcome]
    Save --> Apply[Application outcome]
    Owner --> Published[Effective observation]
    Draft --> UI[Native fields and components]
    Published --> UI
```

Definitions describe complete values. Drafts preserve raw and invalid input, stable collection rows, and meaningful history independently from domain constructors. Owners authorize operations, access sources, persist values, and publish observations. GUI, commands, and shortcuts use those same services.

Document IDs, field paths, schema versions, editor sessions, contexts, saved revisions, effective revisions, and operation identities are distinct. A path or caption grants no authority. A saved result does not establish application, and an entered exception does not establish rollback.

## Presentation flow

Immutable `ViewSpec` declarations compose layout and controls. Scoped state and declared cached reads supply changing data. Update and input prepare admitted packets; painting draws those packets without IO, owner lookup, validation work, or commands. `UiCommand` retains its actual availability, source/currentness checks, and outcome.

A settings workflow owns the shell, navigation, retained editors, and save paths. A caller-owned mount borrows an explicit native screen, thread, and lifetime. Shared field parts retain the canonical input and original editor. Components and auxiliary views add no second draft, source writer, or accepted-value cell.

Preview preparation captures read-only inputs, performs explicit bounded work, and publishes prepared data. Submitted native uses retain resources until their actual retirement. Local camera or view changes do not edit authored configuration.

## Native and application boundaries

Client/native classes stay behind physical-side and platform admission. Dedicated servers must load the library without resolving widgets or missing optional integrations. Portable APIs live under `design.inherent.reform.minecraft`; loader-specific facilities retain their actual native types and capabilities.

Applications retain domain compilation, networking, game effects, source formats, defaults, and runtime generation rules. Runtime code reads immutable validated inputs rather than traversing drafts or widget metadata. Saving, export, publication, and world admission keep separate outcomes.

File helpers use explicit admitted roots and portable relative paths. No environment-variable provider or ambient JVM-property settings layer exists. Build flags and CI credentials remain operational inputs.

## Evolving the library

Keep API/ABI, stored schemas, wire versions, and context identities separate. A changed binding must preserve the original codec, invalid drafts, validation, authority, and effect timing. Compile independent packaged examples and qualify the native boundary affected by a change.

Update pins through the [target procedure](platform-targets.md). Recheck parser/codec semantics, physical sides, input, serializers, registries, command origins, packaging, and exact dependency metadata. [Verification](verification.md) owns evidence; [publishing](../publishing.md) owns delivery.
