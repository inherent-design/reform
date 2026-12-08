# Contributing to re:form

This repository documents and develops re:form: typed configuration, native components, scoped interaction services, and bounded parameter/time utilities. Start from `main` and use the [development guide](docs/development/README.md) and [supported API surface](docs/development/coverage.md) for the current contracts.

## Set up a checkout

Use Git, JDK 25 to launch Gradle, an available JDK 21 toolchain for the 1.21.1 targets, and Python 3.13 or newer for the shared workflow tooling. The Gradle wrapper verifies its distribution checksum. `mise.toml` pins dprint, actionlint, Trivy, and git-cliff; `gradle/libs.versions.toml` and `gradle/minecraft-targets.json` own platform inputs.

Fork the repository, create a focused branch from `main`, and install the pinned tools with `mise install`. The first build needs access to the declared dependency repositories. Use `--offline` only when those dependencies and toolchains are already available.

```sh
mise run check
```

This checks Markdown, workflow syntax, changelog generation, Java formatting, tests, packaging, and independent examples. It compiles the native examples; it does not launch Minecraft. [Development](docs/development/README.md#build-and-verify) explains individual tasks.

## Choose the implementation boundary

Keep `core/` independent of Minecraft, loaders, and client types. Shared native APIs belong in `minecraft-common/`; game-version seams belong in `minecraft-1_21_1/` and `minecraft-26_3/`; loader entry points and descriptors belong in `platform/`. [Architecture](docs/development/architecture.md) owns these boundaries.

Build an API over explicit value types, cached observations, and admitted commands. Preserve the original codec, raw invalid input, complete validation, source identity, history, authority, and persistence path. A component must not create another accepted-value store or enter an effect during measurement or painting. Follow [component composition](docs/development/components.md), [scoped state](docs/development/scoped-state.md), and [interface writing](docs/development/interface-writing.md).

Use `Schema` as the complete data definition, schema-owned `FieldRef` for fields, and `FormSpec` for authored presentation. Prefer the ordinary catalogue before custom `ViewSpec`; custom slots must retain the original subject/editor and lifetime. Managed and borrowed hosts use the same mount/renderer. A slider proposal is not accepted state or a second draft. See [subject controls](docs/development/subject-controls.md) and [versioned configuration](docs/development/versioned-configuration.md).

Maintain author starters through `examples/starter` and `tools/generate_starters.py`; the target matrix and version catalog own the four variants. Check copied snippets against their actual source and compile complete generated projects. Keep source-compatible documentation corrections separate from data migration; a Java API rename is not a schema upgrade.

Discuss changes to stored meaning, public contracts, supported targets, authority, or licensing before depending on them. A new public extension needs an independently compiled packaged example and tests for its actual failure and lifetime boundaries. Avoid unrelated refactors and speculative APIs.

For dependency work, follow [runtime admission](docs/development/runtime-admission.md). Preserve exact build/test inputs while reviewing the independently declared minimum, stable attempt window, qualifiers, exclusions, mandatory/optional role, and safe failure boundary. Keep loader predicates, early selection, packaged metadata, and diagnostics coherent. A docs policy, synthetic version, or proposed UI does not prove runtime support; qualify the affected real artifacts and entry points without repeating unrelated matrices.

## Verify a change

For Markdown-only work, use `mise run format:markdown`; Java uses `./gradlew spotlessApply`. `mise run format` runs both. Review the resulting diff and choose checks by the changed boundary:

| Change                                       | Checks                                                                          |
| -------------------------------------------- | ------------------------------------------------------------------------------- |
| Documentation                                | `mise run check:docs`; check examples, API names, and navigation against source |
| Java, build logic, metadata, or dependencies | `mise run check`; include applicable negative cases and packaged linkage        |
| Workflow configuration                       | `mise run check:ci`                                                             |
| Release notes or commit parsing              | `mise run check:changelog`                                                      |
| Dependencies or a release candidate          | `mise run check:security` and the owning [publishing gates](docs/publishing.md) |
| Native input, layout, or lifecycle           | Relevant isolated native journey in addition to compilation/model checks        |

Native runs must use the exact packaged artifact and a disposable, task-owned fixture. Never use a personal world or installed instance. Automated desktop work must coordinate access and stop on human pause. Do not rebuild an example while its source-container client is running. [Native examples](examples/platform/README.md) and [verification](docs/development/verification.md) distinguish compilation, callbacks, actual processes, and physical input claims.

Record the command, tested revision/artifact, outcome, and material limitations. Preserve a failed control and any uncertain or partial result. For a fix, reproduce the failure when practical and check the corrected behavior and relevant refusals. Do not weaken an assertion to obtain a pass.

## Submit a pull request

Keep the change focused and describe the concrete problem, resulting behavior, checks, and remaining limits. Update the guide that owns the affected contract. Include screenshots for a visual change when they clarify the result, with target, GUI scale, and layout context. Keep run trees, generated reports, dependency binaries, decompiled sources, credentials, and private data out of Git. The checksum-verified wrapper JAR is intentionally tracked.

Write maintained guides around current behavior and author workflows. Use explicit versions for meaningful compatibility boundaries, API floors, exact pins, migrations, and historical results; keep routine descriptions independent of the next release number. Link to the owner of a fact instead of repeating it across guides.

Put the ordinary setup or usage path before specialized controls and failure cases. Keep guides, API contracts, design rationale, and exact verification records distinct. Mark snippets as complete examples or fragments, check names and coordinates against source, and update links when moving material. Link checks alone do not prove that a sample compiles or that a release status is current. Preserve published history and useful failed controls.

Link repository documents and images with relative paths. For a separately hosted copy, qualify those destinations against the public repository without changing the repository original. Keep genuine external references and artifact URLs fully qualified.

Use `type(scope): summary`, for example `fix(editor): retain the draft after navigation`. Types are `feat`, `fix`, `perf`, `refactor`, `docs`, `build`, `ci`, `test`, `style`, `chore`, and `revert`. Use `!` or a `BREAKING CHANGE:` footer for an incompatible contract. CI validates new commits with the pinned git-cliff configuration.

Provider-promotion changes must exercise identity conflicts, lost acknowledgements, incomplete visibility, and partial-success recovery through the [focused checks and procedures](docs/development/provider-promotion.md). A simulated pass does not establish live provider permissions or public availability.

Maintainers generate release entries through [publishing](docs/publishing.md#ci-and-release-procedure), then review them for accurate user-facing scope. Preserve published changelog entries. Release preparation uses `chore(release): ...`; it is excluded from user-facing notes. A coordinate is immutable from its first local publication, so changed product bytes need a new coordinate.

Contributions use Apache-2.0. Preserve copyright and third-party notices; immutable 0.1.0 artifacts retain their original MIT terms. Report vulnerabilities through [private security reporting](SECURITY.md), not a public issue or pull request.
