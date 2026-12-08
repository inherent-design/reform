# Publishing

## Identity and artifacts

Display name is **re:form**. Repository and mod ID are `reform`; Java packages use `design.inherent.reform`. `gradle.properties` owns the library version. [Native targets](development/platform-targets.md) owns version-specific names, dependency pins and update procedures.

Source builds check four selected game/loader products and stage twelve files under `build/distributions/`.

- `reform-<version>-mc<game>-<loader>.jar` contains the core and selected adapter once.
- `reform-<version>-mc<game>-<loader>-sources.jar` contains their matching sources.
- `reform-<version>-mc<game>-<loader>.pom` declares the target's public dependency metadata.

Maven modules use `design.inherent:reform-<loader>-<game>:<version>`.

The separate development core JAR is for headless development. Minecraft supplies its runtime serialization libraries. The Gradle wrapper is checksum-pinned and retains [Gradle's license](../LICENSE-GRADLE.txt). Archives normalize timestamps and entry order and omit empty directories.

## Consumer resolution

The release assets supply an artifact-only Ivy repository for Gradle. Resolve an exact qualified build version and verify the selected installed combined JAR. An application's installed admission window is a separate contract under [runtime admission](development/runtime-admission.md): a checked API floor, bounded stable family, qualifier guards, and exclusions can admit compatible updates without changing the build pin. NeoForge metadata must still declare `reform` as required on the sides using its APIs. For a target-specific release, the Maven module identifies the lane while the asset pattern uses its actual filename. Substituting `[artifact]` for the fixed `reform` filename prefix would request a nonexistent file.

```groovy
def reformVersion = providers.gradleProperty('reform_version').get()
repositories {
    exclusiveContent {
        forRepository {
            ivy {
                url = uri('https://github.com/inherent-design/reform/releases/download')
                patternLayout { artifact 'v[revision]/reform-[revision]-mc1.21.1-neoforge.[ext]' }
                metadataSources { artifact() }
            }
        }
        filter { includeModule 'design.inherent', 'reform-neoforge-1.21.1' }
    }
}
dependencies {
    implementation("design.inherent:reform-neoforge-1.21.1:${reformVersion}") { transitive = false }
}
```

Set `reform_version` to an available release selected for your project. This example selects NeoForge 1.21.1; use the chosen target's module and game/loader filename together for another target. Fabric 1.21.1's remapping build uses `modImplementation`; unobfuscated Fabric 26.3 uses its ordinary `implementation` dependency. These build choices are separate from the installed mod identity. [Verification](development/verification.md#current-published-coverage) records public availability and checked resolution.

Compare the resolved JAR against the release checksum. Native mods can use a nontransitive dependency because Minecraft supplies DFU and Gson. The artifact-only repository does not read the supplied POM. Headless consumers must also declare the selected game's exact DFU and Gson inputs from the [target pins](development/platform-targets.md), admitting `com.mojang` from `https://libraries.minecraft.net/` and other dependencies from Maven Central. `verifyPublicConsumer` exercises every target through both its staged Maven metadata and its release-shaped artifact-only repository. The latter has no staged-Maven fallback and declares those serialization dependencies explicitly. These local checks do not establish public upload availability.

For an unpublished trial, `./gradlew :<target>:publishMavenJavaPublicationToStagingRepository` creates the selected target's local Maven publication under `build/repository/`. A coordinate is immutable from its first local publication, including an internal or failed check build. Select a new development version before changing product bytes; retain original binaries, sources, and POMs, and verify the consumer's actual resolved hash. A named or remapped runtime can differ from its original Maven input: retain its actual archive identity and class-resource witnesses separately. Keep machine-local repositories out of release builds. Publish re:form before releasing a consumer that requires it.

## CI and release procedure

[mod-workflows.json](../mod-workflows.json) selects one released `mc-mod-workflows` commit. Generated build, release, security, and provider wrappers use that exact pin. The [shared adoption guide](https://github.com/inherent-design/mc-mod-workflows/blob/v0.2.0/docs/adoption.md) owns tooling upgrades; re:form retains its build, target, security, and native checks.

`python3 tools/workflows.py validate` resolves configuration without building. To upgrade, change the reviewed full SHA, run `python3 tools/workflows.py wrappers`, inspect the diff, and run `python3 tools/workflows.py wrappers --check` plus affected checks. The helper uses an explicitly supplied clean checkout or retrieves that exact public commit into its ignored cache. Keep local provider repositories out of release builds.

### Check the release source

Complete the affected API, native, and consumer qualification first. An unpublished candidate is a valid stopping point when that is the selected handoff; it does not authorize a stable tag or upload. Preserve its immutable bytes and remaining limits. For dependency changes, qualify actual packaged admission rules separately from the exact build pin and from versions merely admitted for an attempt.

Main push checks run on Linux, Windows, and Intel macOS with declared Java toolchains. They retain twelve distributions, a structured check result, configured test diagnostics, and Linux dependency inventories. These records do not establish native or gameplay behavior. Weekly/manual security prepares inventories without rebuilding all products. [Security reporting and policy](../SECURITY.md) owns thresholds and reviewed host findings.

### Prepare, inspect, and publish

1. Select the final version in `gradle.properties` before emitting changed product bytes. Review API/data migration, licensing, target metadata, documentation, and qualification limits. A coordinate is immutable from its first local publication, including a failed check build.
2. Generate only the new changelog section with the pinned tool, using the previous published tag as the lower bound: `git-cliff v<previous-version>..HEAD --config cliff.toml --offline --no-exec --tag v<version> --prepend CHANGELOG.md`. Replace both placeholders, inspect the entry, and preserve earlier published sections. Commit release preparation as `chore(release): prepare <version>`.
3. Run `mise run check` and `mise run check:security`, push the authorized Main source, and inspect its hosted checks. Create and push `v<version>` on that exact successful commit; the tag must match `gradle.properties`.
4. Inspect the release workflow's draft, notes, complete asset set, manifests, and downloaded hashes. The workflow promotes the checked files without rebuilding. git-cliff generates that release's notes; it does not copy the whole changelog. The standard workflow uses generated notes. Review commit categories and `cliff.toml` before tagging if that body needs correction. The CLI also supports a separately supplied, hashed reviewed-notes file; the generated workflow does not expose that option.
5. Publish the inspected draft under the release authorization. Draft creation and publication are distinct actions. Verify public assets and a fresh consumer resolution from the immutable release path. Provider delivery follows its separate configured workflow.
6. Record actual hosted, publication, resolution, and provider outcomes in [verification](development/verification.md). Documentation follow-ups do not replace the tag's files or rewrite published changelog entries. Consumer and modpack rollout remain separately owned.

For staging without creating a draft, run `python3 tools/workflows.py release v<version> --stage-only` from a clean checkout with the matching tag and eligible Main checks. It retains a fresh attempt, generated/selected notes, selection record, staged files, and checksums under `build/`. Local or manual check results cannot impersonate an eligible Main run. Expired or changed evidence requires new eligible checks, not an unrecorded rebuild during promotion.

For a byte-for-byte local comparison with the Linux-hosted source ZIP, run staging with `TZ=UTC` (for example, `TZ=UTC python3 tools/workflows.py release v<version> --stage-only`). Git's ZIP DOS timestamps depend on the process time zone; identical entry contents can otherwise produce different archive bytes. This applies to source-archive reproduction, not the already checked distribution JARs. Do not replace a published archive to match a locally generated copy.

### Recover a partial release

The shared command selects unexpired artifact IDs and digests, rechecks the run attempt after download, compares runner outputs byte for byte, and rescans retained inventories and source before release effects. Missing, ambiguous, changed, or conflicting inputs refuse.

GitHub release intent and per-asset results live on `provider-publications` in a separate namespace from provider uploads. Keep that branch. Exact existing drafts/assets are reused; conflicting bytes or metadata are not overwritten. An uncertain creation/upload requires reconciliation even if a listing is empty. If publication succeeds but provider-workflow dispatch is unconfirmed, the failure retains the published release ID and URL. Check Actions before dispatching again; repeating publication is not a dispatch repair.

## Provider projects

[release-providers.json](../release-providers.json) owns the public Modrinth and CurseForge project IDs. Scripts can import this JSON directly; these identifiers do not require an environment file or mise environment settings. Upload credentials belong in the organization-provided Actions secrets `MODRINTH_TOKEN` and `CURSEFORGE_TOKEN`.

The provider-only workflow promotes existing published release assets without rebuilding. It starts on GitHub release publication or manual tag selection and retains durable per-target receipts. [Provider promotion](development/provider-promotion.md) owns configuration, credentials, planning, safe resumption, and public verification. Upload acceptance, moderation approval, and verified public availability remain separate observations; current live qualification belongs in verification.

## Build and test reuse

Producer main compilation processes the complete source set when it runs: javac can otherwise change anonymous-constructor debug parameter names depending on whether a superclass comes from source or a previous binary. Unchanged compilation tasks can remain up to date; debug information is retained.

`org.gradle.caching=true` enables Gradle's native task-output cache. A cacheable `Test` task with matching declared inputs restores its results without launching the test JVM. This works across fresh checkouts, unlike workspace-only `UP-TO-DATE` checks. Test inputs explicitly include OS, architecture, and the selected Java runtime and vendor, in addition to Gradle's test classes, classpath, and task configuration. Different targets and codec runtimes retain separate tasks and classpaths. Native game journeys, external services, and undeclared custom task effects are not automatically reusable test results.

CI uses the pinned Gradle action's enhanced provider to retain Gradle User Home, including its local build cache, in GitHub Actions cache. This public repository reuses state across source-only changes without enabling a Develocity backend, Build Scan upload, or predictive test selection. Cache storage and eviction follow the repository's configured GitHub policy. Eviction can cause misses, and restoring dependencies still costs time. No second cache action should compete for the same Gradle User Home.

A fresh cache must execute tests once before later identical tasks can hit it. Use `--no-build-cache --rerun-tasks` when qualification explicitly requires fresh execution, and retain the actual command and task outcomes. Security scanning remains fresh even when compilation and tests are reused. Clean reproducibility checks disable task-output caching separately.

See [Gradle task caching](https://docs.gradle.org/current/userguide/build_cache.html), the [Gradle action](https://github.com/gradle/actions/blob/main/docs/setup-gradle.md), and [GitHub cache management](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manage-caches) for their maintained behavior and service policies. Those external policies are separate from the build configuration in this repository.

## Dependency and adapter maintenance

Renovate proposes version-catalog, Gradle wrapper, mise tool and GitHub Actions updates on a weekly schedule. Merges are manual. Its custom manager also tracks the explicit Trivy version in the workflow. The native version pin and consumer data formats remain deliberate release choices.

| Changed boundary                     | Required review and affected checks                                                                                                                                                                                                       |
| ------------------------------------ | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| DFU, Gson and typed JSON             | Exact coercion, partial results, compressed records, null/omitted defaults, nested diagnostics and public headless/native consumers. [API](development/api.md), [editing](development/editing.md).                                        |
| NeoForge/FML and registered owners   | Actual registration, backing path, native serializer and save/watcher callbacks, restart caches, unload and current side/context. [Native settings](development/native-settings.md), [server settings](development/server-settings.md).   |
| Native controls and client lifecycle | Focus, text selection, drag/release, input modifiers, narrow reflow, initialization retry and retired callbacks. [Presentation](development/presentation.md), [native keys](development/native-keys.md).                                  |
| Multi-document workflows             | Retained per-owner drafts, scoped dependencies, exact reviewed captures, conditional preflight and truthful ordered outcomes. [Workflows](development/client-workflows.md), [batches](development/batches.md).                            |
| Registry/tag/resource providers      | Real owner registry, complete-source bounds, codec semantics and reload identity, without IO in ordinary rendering. [References](development/references.md).                                                                              |
| Commands and search                  | Current permission/recipient, exact operation identity, stable pages and owned native ticket accounting across cancellation and disconnect. [Operations](development/operations.md), [search reporting](development/search-reporting.md). |
| Storage, defaults and recipes        | Invalid existing files, concurrent creation, no-op bytes, saved/effective distinction, original recipe identity and explicit preview/admission. [Storage](development/storage.md), [world recipes](development/world-recipes.md).         |

Renovate keeps CI Java major changes explicit and leaves the Minecraft-owned DFU version under manual platform review. Mojang does not publish a Maven version index for that dependency. The formatter version in the catalog has an explicit Maven extraction rule; review its updates together with Spotless. Other proposed updates still require manual merge and the affected checks above.

`tools/security.init.gradle` resolves separate inventories for the neutral core and every checked native target under `build/security/<project>/gradle.lockfile`. Runtime and test classpaths are included, together with the explicit 26.3 native runtime where supplied by the build adapter. These inventories include game/loader-provided libraries; their presence does not mean those libraries are bundled into re:form. `--write-locks` also emits an empty settings-catalog lock, which is ignored as a scan artifact. The regular build keeps its declared dependency resolution. CI generates the inventories in the checked Linux build and passes those exact artifacts to the security workflow, avoiding another cold dependency download. Scheduled and manual security runs resolve their own inventories. Trivy scans them for vulnerabilities and scans the source tree for secrets, skipping generated runs and caches. [Security reporting](../SECURITY.md) owns applicability boundaries and the exact provided-runtime classification policy. Reviewed provided-runtime findings remain visible as advisories under `security-policy.json`. Unclassified or library-owned HIGH/CRITICAL findings, source secrets, scanner errors and incomplete inventories still fail release qualification. The security job retains raw scanner JSON and the ownership summary. Publishing a mod does not authorize replacing the host's libraries.

Keep credentials in the host or CI credential mechanism. In-game settings continue to use their declared files and native owners.
