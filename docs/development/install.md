# Add re:form to a mod

Use one combined artifact for your exact Minecraft and loader target. A mod author needs the target's runtime Java and build tooling; [contributor setup](../../CONTRIBUTING.md#set-up-a-checkout) is only for working on re:form itself.

The canonical schema, host, and catalogue APIs begin in the **0.7 family**; explicit preview presentation and section selection require **0.8**. Use the source tag matching the artifact, and select a release containing the APIs you use; [verification](verification.md#current-published-coverage) records public availability. Unpublished trials require an exact reviewed candidate and an explicitly selected repository, as described below.

Generate the source projects with Python 3.11 or newer. Launch their Gradle wrapper with JDK 25; the generated build selects Java 21 or 25 for its target. Install the selected toolchain or allow Gradle to provision it before building. These launcher and generator requirements are separate from the installed game's runtime Java.

## Choose a starter

The [author starters](../../examples/starter/README.md) generate complete projects from the same target matrix as the library. Each includes its own wrapper, Gradle/settings/properties files, metadata, common/client entry points, translations, and real commands. Select a separate screen or settings project, or generate the combined demonstration:

- [Settings menu](getting-started.md): a schema, one source owner, editable drafts, validation, history, and Save.
- [Standalone screen](first-screen.md): local state and components, with no settings document or file.

| Target directory  | Maven module                             | Runtime Java | Library dependency configuration           |
| ----------------- | ---------------------------------------- | ------------ | ------------------------------------------ |
| `neoforge-1_21_1` | `design.inherent:reform-neoforge-1.21.1` | 21           | `implementation`                           |
| `fabric-1_21_1`   | `design.inherent:reform-fabric-1.21.1`   | 21           | `modImplementation` with official mappings |
| `neoforge-26_3`   | `design.inherent:reform-neoforge-26.3`   | 25           | `implementation`                           |
| `fabric-26_3`     | `design.inherent:reform-fabric-26.3`     | 25           | `implementation` without legacy remapping  |

[Native targets](platform-targets.md) owns exact game, loader, and plugin inputs. Do not copy another game's mapping/dependency configuration unchanged. The generator owns these differences; it is preferable to maintaining separate handwritten setup recipes.

## Resolve an artifact

Set the exact available version in the starter's `gradle.properties`. The generated build uses the [release asset repository](../publishing.md#consumer-resolution) exclusively for the selected module, with no local fallback. Minecraft supplies DFU and Gson. The combined installed mod is named `reform-<version>-mc<game>-<loader>.jar`; do not also install a core JAR or another target variant.

An unpublished, immutable development candidate can use an explicitly supplied `-Preform_repository=/absolute/path/to/repository`. This is a normal Maven repository selection, not proof of public availability. Retain its reviewed runtime/source identities. Remove that selection for a public-only build.

The starter declares the exact selected runtime coordinate. For a broader installed window, review the actual API floor, upper incompatible family, qualifier guard, and exclusions under [runtime admission](runtime-admission.md). A numeric loader interval may also admit development qualifiers; a stable-family policy needs its own reviewed qualifier guard. An admitted update is an attempt, not another tested version.

## Register on the correct side

The NeoForge constructor receives the real `IEventBus` and `ModContainer`; the generated side helper uses the selected game's API before entering client code. Fabric uses a `ClientModInitializer` and its actual container. The neutral schema imports neither Minecraft nor a loader. Register client owners, menu factories, and commands before the loader's client setup callback; do not block setup or rendering on a future.

NeoForge supplies the configuration entry. Fabric's Mod Menu is optional; `-Pwith_mod_menu=true` adds it to the starter's run. Commands remain usable without it. The library's JEI/EMI and other adapters are separate optional capabilities, not prerequisites for either tutorial.

## Resolve a setup failure

| Symptom                        | Check                                                                                                                                                |
| ------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------------------------- |
| Artifact not found             | Exact version, target module, release asset availability, and whether an unpublished candidate repository was explicitly selected                    |
| Missing method or class        | Actual resolved JAR, API minimum, and game/loader lane; changing a build pin does not change an already installed JAR                                |
| Loader refuses the mod         | Packaged dependency predicate, Java, and exact installed target; preserve the loader's diagnostic                                                    |
| No Fabric configuration button | Optional Mod Menu presence; use the registered command as the alternate entry                                                                        |
| Screen immediately disappears  | Open after chat closure and recheck the actual command source; use the complete starter entry rather than an immediate `setScreen` callback          |
| Malformed settings             | Retain the file and diagnostic; repair its declared format, then use the available Retry. Do not delete it or replace it with defaults automatically |

[Verification](verification.md) distinguishes public releases, development builds, native checks, and untested combinations.
