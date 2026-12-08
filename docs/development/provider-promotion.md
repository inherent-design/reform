# Promote a release to mod providers

Provider promotion copies inspected GitHub release files to the configured services. It does not build the project, replace an asset, install an update, or edit project pages. [Publishing](../publishing.md) owns the checks and GitHub draft that precede this operation.

## Configuration and access

The shared configuration explicitly binds the catalog role `CURSEFORGE_API_TOKEN` to the organization secret `CURSEFORGE_API_KEY`. Generated wrappers carry that binding from `providers.secretNames`; no duplicate secret, implicit alias, or author-token substitution is required. Local CLI invocations use the canonical environment role.

[release-providers.json](../../release-providers.json) owns destination project IDs, the environment policy, and explicit dependency identities. The release tag's target matrix and version catalog supply game, loader, Java, and filename selection. Current operational tools read those files as data from the tagged commit; they do not execute historical release code.

Fabric API is required for Fabric targets. Mod Menu, JEI, and selected EMI integrations are optional relationships. Provider relationships cannot express every loader version predicate; the packaged metadata remains authoritative. A missing or rejected relationship stops publication. The uploader never removes it or widens target tags to make a request succeed.

The selected environment is optional on both client and server, with installation on both preferred. Modrinth records that distinction directly. CurseForge records Client and Server tags; these do not express optionality or promise networking between the two sides.

| Credential                                         | Purpose                                                                                                                                                                               |
| -------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `GH_TOKEN` locally, or the workflow's GitHub token | Read release/source data and maintain the dedicated publication-state branch.                                                                                                         |
| `MODRINTH_TOKEN`                                   | Authenticated project/version reconciliation and creation.                                                                                                                            |
| `CURSEFORGE_TOKEN`                                 | Author upload API and game-version tag discovery.                                                                                                                                     |
| `CURSEFORGE_API_TOKEN`                             | Separate CurseForge catalog API read access for project, file, dependency, and changelog verification. `CURSEFORGE_API_KEY` is also accepted when that is the configured secret name. |

Keep credentials in local secret injection or scoped Actions secrets. The project IDs are public configuration, not environment variables. Planning needs no provider credentials. A CurseForge upload token does not substitute for a catalog key. Catalog results may omit pending/private files; absence alone never resolves an earlier uncertain submission. Actual read access and moderation visibility require live qualification.

## Plan and publish

From the repository root, select an existing published GitHub release. Replace the quoted tag below with its actual tag:

```sh
python3 tools/workflows.py providers 'v0.6.2' --mode plan
```

Planning checks the published release identity, original source version, complete target-derived asset set, and both checksum manifests. It downloads and verifies every binary, source JAR, POM, and source archive. It then writes `build/provider-promotion/<tag>/<attempt>/plan.json` and prints that plan as JSON. It changes no provider or publication-state branch. Retained files must still match their expected hashes; conflicting files are not overwritten.

Use `preflight` instead of `plan` to check authenticated read access and resolve declared target/dependency metadata without creating uploads or state-branch records. It requires the provider credentials.

Review the exact notes, channel, per-target relationships, and intended environment before selecting publication:

```sh
python3 tools/workflows.py providers "$TAG" --mode publish
```

`TAG` must contain the reviewed tag. The **Deliver providers** Actions workflow provides the same operation. Publishing a GitHub release starts it automatically; manual dispatch accepts an existing tag and defaults to planning. A GitHub release published using `GITHUB_TOKEN` may not generate another workflow run. The normal inspected draft-publication operation must use an authorized user/app token, or explicitly dispatch promotion. Verify the resulting run rather than inferring it from the release page.

The workflow checks out current caller configuration and the explicitly pinned shared tooling in separate directories. Its read-only plan job supplies no provider tokens; the selected delivery job recomputes and checks that exact plan digest before effects. Product selection comes from the release’s original source revision. Provider tokens are supplied only to the promotion step. Release notes and manual inputs enter commands as data, not shell source.

## Durable state and recovery

The dedicated `provider-publications` Git branch stores publication intent and receipts under `publications/<identity>.json`. The publisher creates that branch when first needed. It never force-updates it. Each file update uses GitHub's content SHA as a compare-and-swap condition and confirms read-back.

An identity names repository, provider, project, release tag, and target. Its intent digest also binds release/source identity, exact file hashes, notes, and meaningful metadata. A changed intent under an existing identity refuses instead of starting a fresh upload.

Before a non-idempotent upload, the publisher durably records `submitting`. A timeout, server error, malformed acknowledgement, or interrupted runner leaves that original attempt uncertain. An accepted response retains its provider ID before further verification. The state branch survives runner loss and Actions artifact expiry; its commit history preserves earlier observations. Do not delete/reset it to retry an upload.

A matching provider entry is compared and reused. Conflicting contents or metadata stop that target. An unresolved `submitting`, `unknown`, or accepted-but-invisible attempt cannot create another entry merely because a listing is empty. Reconcile it:

```sh
python3 tools/workflows.py providers "$TAG" --mode reconcile --provider modrinth
python3 tools/workflows.py providers "$TAG" --mode verify --provider curseforge
```

Use `--target` with the exact project from the target matrix to narrow an operation. A later `publish` resumes missing targets and reuses confirmed matches; it retains successes when another provider fails. Rejected metadata is reported unchanged. There is no automatic rollback or deletion across services.

GitHub Actions serializes promotion runs for this repository and does not cancel an active upload. Compare-and-swap state also rejects overlapping submissions from cooperating terminal runs. Neither mechanism coordinates unrelated manual publishers or supplies a provider-side idempotency transaction. Avoid simultaneous manual uploads. Listing delays, credential changes, or unavailable moderation records can require operator/provider investigation; never erase the original receipt to bypass that uncertainty.

## Historical recovery

The original source-specific pre-entry recovery remains recorded with its exact source, failed-run proof, and preserved receipts in [verification](verification.md#provider-promotion-and-menu-logo-candidate). The shared tooling retains that narrow implementation and its negative controls; it does not expose a generic unknown-upload reset. Ordinary operators use reconciliation, preserving any uncertain marker or accepted ID.

The explicitly admitted legacy release profile preserves the original planner and eight provider identities for the qualified historical tag. New-format releases require their common manifest. Missing new metadata cannot silently select a legacy plan. Public project IDs remain in [release-providers.json](../../release-providers.json).

## Results and public verification

Each invocation retains its plan and a versioned `provider-result.json`; delivery also retains per-target `details.json`. Command stdout contains JSON, and progress stays on stderr. Diagnostics do not include credentials or raw provider error bodies. Actions retains the plan/results even after failure.

States distinguish held operations, accepted IDs, pending visibility, provider rejection or withdrawal, and verified public downloads. A rejected or withdrawn file retains its original ID and does not select another upload. CurseForge processing records can expose incomplete tags or hashes; retain their exact file/project identity and defer final comparison until approval or release. Provisional fields are not evidence of conflicting final metadata. Upload acceptance is not moderation approval. Verification compares metadata and downloads the actual provider file to check SHA-256 and SHA-512. Modrinth uses authenticated version metadata and verifies the returned file URL even when project privacy or moderation prevents anonymous API access. The result is `verified` with `anonymousVisible=false`; anonymous access produces `public` instead. Neither result implies search listing. CurseForge uses its official catalog for status/metadata and a checked download; catalog access itself uses the separate read key.

A held target returns a nonzero exit. Publication can return success with explicit pending states, meaning submissions are accounted for but public availability is unconfirmed. `verify` succeeds when every selected target is `verified` or `public`. Pending files that cannot yet be verified remain incomplete; rejected, withdrawn, conflicting, or uncertain results fail. Inspect `details.json`, `provider-result.json`, and the original state receipt before retrying an uncertain effect.

CurseForge accepts Java version tags but omits them from file read-back. Continue resolving and submitting the exact declared Java IDs; retain them in the durable request receipt. Exclude Java tags from CurseForge read-back comparison and routine mismatch output, following the confirmed author-UI behavior. Game, loader, environment, dependencies, channel, notes, and content identity remain checked. This exception does not apply to Modrinth or allow changing rejected upload metadata. [Verification](verification.md#provider-promotion-and-menu-logo-candidate) retains the historical observation and its scope.

## Qualification

Run `python3 -m unittest tools.tests.test_release -v` to exercise the configured shared pin’s contract and recovery suite, plus re:form’s target and wrapper bindings. Required repository checks also include these tests. They simulate faults and do not establish live provider permissions or moderation behavior. Record actual workflow runs, provider IDs, metadata, download hashes, and any remaining pending states with each release's verification evidence.
