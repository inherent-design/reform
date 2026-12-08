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

A release-ready handoff may stop at an immutable unpublished development candidate when that is the selected delivery state. Complete local builds, staged artifact resolution, relevant native and consumer checks, source-archive reproduction, documentation, and security review first. Record the exact candidate and remaining limits. Do not create a stable coordinate, tag, draft release, or public upload merely to complete local readiness. Hosted CI and fresh public dependency resolution remain explicitly deferred until delivery is authorized; neither is claimed by local staging.

For a dependency-maintenance candidate, record actual packaged predicates, qualifier/exclusion rules, mandatory/optional roles, coherent selection and recovery, exact tested inputs, and versions admitted only for an attempt. Changed build pins do not automatically change runtime floors. Carry justified implementation changes in the next appropriate patch or unreleased successor, preserving API/data/authority compatibility; policy documentation alone does not widen current binaries or authorize a version bump. Keep unavailable future UI/API work separate from that maintenance packet.

[Shared workflow configuration](../mod-workflows.json) pins `inherent-design/mc-mod-workflows` to one inspected commit. Thin build, release, and provider wrappers use that same pin. `python3 tools/workflows.py validate` resolves the existing target/version owners without building. To upgrade tooling, review a released commit, change the configuration pin, run `python3 tools/workflows.py wrappers`, inspect the generated wrappers, and qualify the affected pipeline. The helper uses the supplied clean tooling checkout or downloads that exact public commit into the ignored cache.

Checks run on Linux, Windows, and Intel macOS with the declared Java toolchains. They retain a `check-result.json`, twelve unchanged distributions, bounded failed-test diagnostics, and the Linux dependency inventories. Documentation, workflow, changelog, and security gates remain required. The local target/remapping and product checks still own installability and native qualification. Only main writes Gradle caches. Weekly and explicit security checks remain available separately.

A tag does not rerun the platform build. The release workflow selects successful origin-main push checks for the exact tagged commit, pins unexpired artifact IDs and archive digests, and rechecks the run attempt after download. Missing or changed evidence refuses; finish or rerun main checks before retrying preparation. It compares all runner distributions byte for byte, generates a `release-manifest.json`, source ZIP, checksums, and git-cliff notes, and rescans the retained dependency inventory and source before creating a draft. No dependency-resolution or product rebuild is hidden in release preparation.

GitHub release intent and per-asset effects are retained on the `provider-publications` branch in a separate release namespace. An exact existing draft and uploaded files are reused. Conflicting bytes or metadata refuse. An uncertain creation/upload remains held until reconciliation establishes the matching object; a missing listing does not authorize another upload. Provider receipts retain their original identities.

1. Finish relevant implementation and qualification, including native and consumer checks for affected boundaries.
2. Update `mod_version`, [verification](development/verification.md), and supported-dependency guidance. Generate the new [changelog](../CHANGELOG.md) entry with the pinned tool: `git-cliff v<previous-version>..HEAD --config cliff.toml --offline --no-exec --tag v<version> --prepend CHANGELOG.md`. Review the generated entry, licensing, and packaged contents. Use the previous published tag as the lower bound, and verify that only the new section was prepended. Preserve published entries; do not regenerate the historical file wholesale. Commit release preparation as `chore(release): prepare <version>`.
3. Commit the reviewed changes. Run `mise run check` and `mise run check:security`, then push the authorized source and inspect its hosted checks.
4. Create and push `v<version>` on the qualified commit. The tag must match `gradle.properties` and identify the exact successful main commit. git-cliff generates only that tag's notes from its Conventional Commits; the full historical changelog is not the release body. Inspect the tag workflow and draft assets, verify their hashes and compare the downloaded JAR with the qualified candidate.
5. Publish the inspected draft under the release authorization. Verify the public assets and a consumer resolution from the immutable release path.
6. Record the completed hosted, publication, and public-resolution results in the verification summary. Keep preparation stages explicitly historical and retain unresolved limits. A documentation follow-up must not replace the tag's artifacts or rewrite published changelog entries.

`python3 tools/workflows.py release v<version> --stage-only` downloads the exact selected check artifacts and stages them without GitHub release effects. It requires a matching source tag, eligible checks, and a clean checkout. Staging, generated/selected notes, and the selection record remain in a fresh ignored attempt directory. The configured release mode is draft; staging alone does not grant publication authority. Keep this evidence until verification is recorded. Repository publication and consumer/modpack rollout have separate scopes.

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
