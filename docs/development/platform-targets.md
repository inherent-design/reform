# Minecraft and loader targets

Use explicit Minecraft versions for target-specific names. A target's identity remains the same when another game version is added. Relative names such as modern, legacy or current cannot identify a dependency, project, source family, configuration or task.

The library identity remains re:form, with mod ID `reform` and package root `design.inherent.reform`. Game and loader identities select its native products; they do not enter persisted document IDs, user settings keys or translated field identities.

## Names and ownership

| Concern                       | Convention                                       | Example                              |
| ----------------------------- | ------------------------------------------------ | ------------------------------------ |
| Product project and directory | `<loader>-<minecraft with underscores>`          | `neoforge-1_21_1`                    |
| Game API source directory     | `minecraft-<minecraft with underscores>`         | `minecraft-26_3`                     |
| Loader source directory       | `platform/<loader>`                              | `platform/fabric`                    |
| Loader and game API seam      | `platform/<loader>/minecraft-<version>`          | `platform/fabric/minecraft-26_3`     |
| Version-catalog pin           | `<dependency>-<minecraft with underscores>`      | `dfu-26_3`                           |
| Additional qualification pin  | Explicit version plus its role                   | `neoforge-1_21_1-tested`             |
| Codec runtime configuration   | Explicit game version                            | `minecraft26_3Runtime`               |
| Codec check                   | Explicit game version and scope                  | `testMinecraft26_3Codecs`            |
| Maven artifact ID             | `reform-<loader>-<minecraft>`                    | `reform-fabric-1.21.1`               |
| Installable filename          | `reform-<library version>-mc<game>-<loader>.jar` | `reform-<version>-mc26.3-fabric.jar` |

The target matrix in `gradle/minecraft-targets.json` owns target selection, project/output directories, native task selection, remapping and mapping namespaces. `gradle/libs.versions.toml` owns the referenced pins. Shared tool or loader pins can remain shared when that exact version supports every referring target. Give them version-specific pins when their supported inputs diverge.

The ordinary loader pin is the declared minimum. An additional tested pin selects another qualification input; its name is not evidence that a run passed. Verification records the actual tested versions and artifact identities. Keep game-owned DFU and Gson versions tied to the corresponding Minecraft manifest rather than upgrading them independently.

Optional viewer inputs distinguish the selected runtime (`jeiVersionRef`) from an explicitly lower API floor (`jeiMinimumVersionRef`) where declared. The build compiles against that floor and emits it in optional dependency metadata; ordinary native viewer runs retain the selected runtime, while an explicit API-floor run selects the lower original. Neither field alone proves native compatibility. Update the version-specific public API seam, artifact admission checks, and old/new runtime qualification together before widening admission. [Recipe links](recipe-links.md) owns the adapter behavior.

Remapping is an explicit target capability. The build does not infer it from Java versions or relative game age. Fabric 1.21.1 uses named development inputs and an intermediary installable artifact; Fabric 26.3 uses official unobfuscated names. Java requirements independently select compilation and runtime toolchains.

## Mod-menu artwork

Editable artwork and exported PNGs live in `assets/`. Every native product packages `assets/logo.png` as `assets/reform/logo.png`. Fabric declares it through `icon`; NeoForge 1.21.1 uses `logoFile` for the selected mod's information panel, while NeoForge 26.3 uses `iconFile` for the square list-entry icon.

NeoForge 26.3 also packages `assets/header-default.png` as `assets/reform/header-default.png` and declares it through `bannerFile` for the selected mod's information panel. The header retains its aspect ratio within the panel width and a maximum height of 50 GUI pixels. Fabric and NeoForge 1.21.1 continue to use the square logo without a separate banner declaration.

## Build pins and installed versions

Build and qualification inputs stay exact and reproducible. Installed runtime admission and pack selection are separate contracts under the [runtime dependency policy](runtime-admission.md). Prefer bounded stable patch attempts, and broader minor families only where the provider contract justifies them. Retain qualifier guards, known-bad exclusions, mandatory prerequisites, and exact development exceptions. Qualify the declared minimum and selected newer input independently; attempted support is not a tested result.

The target matrix declares FML ABI ranges `[4,5)` for NeoForge 1.21.1 and `[12,13)` for NeoForge 26.3. These metadata bounds are not evidence that every enclosed build or qualifier is supported. Changing the family needs native lifecycle qualification; FML 12's deferred client setup worker is a concrete example of behavior that compilation alone misses. The selected NeoForge distribution supplies the actual FML build; it is not independently replaced or bundled by re:form.

Keep Minecraft targets explicit: a permissive loader range does not establish another game version. Current NeoForge ranges end at the next game line; Fabric's minimum loader/API predicates coexist with the exact game predicate. Numeric ranges are not themselves stable-qualifier filters. Applications requiring re:form retain their actual mandatory API floor and bounded family; widening metadata cannot provide an API absent from the installed binary.

Private hooks, coherent activation, safe optional fallback, mandatory refusal, and failure/recovery reporting follow the [runtime policy](runtime-admission.md#decide-activation-before-effects). A policy change does not establish that the current descriptor or adapter implements it; record the affected implementation and qualification separately.

## Add or update a target

1. Inspect the exact game manifest, loader/API releases and native APIs. Select a coherent Gradle/plugin/JDK combination and record the relevant library and mapping changes. A newer build plugin can require a newer wrapper even when the product's Java baseline is unchanged.
2. Add explicit version pins and target entries. An existing version-specific key must continue to identify that game version. Add a new key when the game changes. Update the admitted combination checks when deliberately extending support; do not bypass a missing-target refusal to obtain a green build.
3. Supply the required version and loader bindings. Share code where contracts match, while compiling it in every actual target classpath. If a game API source family can serve another version, declare and qualify that reuse explicitly. Public source compatibility, saved schemas and native runtime behavior remain separate obligations.
4. Review metadata, side/lifecycle admission, commands/permissions, inputs, rendering, serializers and resource/creation contexts. Preserve real owner paths, callbacks and authority. An unavailable native facility needs an honest portable equivalent rather than a fabricated implementation.
5. Run the relevant minimum and additional qualification inputs, both serialization runtimes, packaged artifact/refusal checks and independent consumers. Qualify changed native behavior with actual clients/servers. Preserve the distinction between compilation, headless execution, native rendering and consumer adoption.
6. Update the supported-target and dependency procedures, examples, CI/security inventory and release expectations from the same matrix. Freeze unique candidate coordinates/hashes before handing them to consumers. Published artifacts remain immutable.

Retiring a target is a deliberate compatibility decision requiring the selected scope's authorization and documentation. Do not turn a failing target into an optional or skipped check during an implementation that requires it.

[Architecture](architecture.md) owns source boundaries. [Verification](verification.md) owns observed results. [Publishing](../publishing.md) owns delivery, immutable coordinates and release authorization.
