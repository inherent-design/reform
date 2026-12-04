# Runtime dependency admission

Keep reproducible build inputs while allowing compatible installed updates without a release solely to change a version number. This page owns re:form's dependency maintenance policy. [Targets](platform-targets.md) owns selected game/loader inputs and names; [verification](verification.md) owns actual qualification.

Policy adoption does not establish that a published binary implements new version guards, preflight, fallback, recovery, or presentation. Inspect the selected artifact's descriptors and code. Additional UI proposals are not prerequisites for this policy and must not appear as available APIs before implementation and qualification.

## Keep three contracts separate

| Contract                    | Required facts                                                                                              | Update rule                                                                                                           |
| --------------------------- | ----------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------- |
| Build and qualification     | Exact coordinates, artifact hashes, source, game/loader, and actual tested versions                         | Keep pinned, reproducible inputs. A runtime range must not make builds resolve the latest release.                    |
| Installed runtime admission | Oldest required contract, bounded forward family, qualifier rules, exclusions, and structural prerequisites | Prefer compatible stable patch attempts; broaden across minor versions only where the provider contract justifies it. |
| Pack or installation        | Exact selected artifacts, dependency closure, and physical sides                                            | Keep independently pinned and owner-controlled. Admission does not install, update, restart, or change a pack.        |

A development baseline and runtime minimum can differ. Do not raise the minimum just because a build pin advances, or advertise a floor that no longer supplies the APIs the product uses. An exact artifact identifies a test result; it does not by itself justify an exact-only runtime predicate.

## Select bounded versions

- Record why the API, native hook, format, or lifecycle supports the window. Prefer a stable patch family; a documented stable API can justify a broader family. A private hook may require a narrower family or reviewed exact versions until a coherent check is available.
- For a conventional `1.7.2` provider, `[1.7.2,1.8)` illustrates a patch-family window. `[1.7.2,2)` needs a justified major-family contract. These examples approve no particular dependency. Before `1.0`, do not presume compatibility across minor releases: a checked stable re:form `0.5` floor with a `0.6` ceiling is the relevant family example.
- Read raw installed metadata, not a filename or distribution ID. Parse game/build suffixes according to the provider's scheme. Never strip every suffix or admit a beta, RC, snapshot, development build, or unknown scheme as a stable patch.
- A numeric range alone is not a stable-version filter. Keep explicit qualifier handling and known-bad exclusions; check the next family's prereleases as well as its final release. An unpublished development trial is an exact, hash-bound exception, not permission for every development build.
- Report **tested** and **admitted for an attempt** separately. A future matching version or successful structural check is not verified behavior. Keep Minecraft target, loader ABI, provider API, and saved-data identity distinct; never widen a game target incidentally.

Test each actual loader parser as well as the early guard. Qualifier ordering can differ from a simple semantic-version comparison: a numeric interval may already contain a selected development build. Appending an exact point interval can then produce an overlapping, invalid range. Keep the loader declaration valid and enforce the exact private exception and unselected-qualifier refusal in the early guard; do not assume a union is needed or that one encoding works across loaders.

Required libraries remain required. Loader metadata, early checks, packaging, and documented windows must agree. Optional dependency metadata can still reject an installed version before an adapter runs; keep adapter-specific constraints out of unconditional requirements when the implementation can safely select the whole adapter before loading it.

## Decide activation before effects

Inventory each mandatory component or independently switchable adapter as a contract unit. Determine whether the entire unit has a safe fallback before selecting hooks, registrations, listeners, serializers, data, or dependent readers. Calling a unit optional does not establish that disabling it preserves authority, persistence, security, or essential behavior.

| Condition                                                                   | Required behavior                                                                                                                                                                                                                |
| --------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Explicit Off where supported, wrong physical side, or inactive prerequisite | Select none of the unit's hooks, foreign class loads, registrations, or integration data. Preserve the requested value and report the reason. An inactive optional unit must not impose its adapter-specific version constraint. |
| Missing optional provider                                                   | Leave the unit inactive and preserve its configured choice. Absence is an availability state, not an invented runtime failure.                                                                                                   |
| Admitted forward version and coherent readiness                             | Attempt the selected unit and identify support as attempted or tested. A different version number alone must not defeat the declared window.                                                                                     |
| Unsupported family or failed preflight with a proven complete fallback      | Leave the whole affected unit inactive, preserve requested On, and explain the mismatch, fallback consequence, and safe recovery. Do not report requested On as deliberate Off.                                                  |
| Incompatible mandatory dependency or unsafe fallback                        | Refuse before unsafe use or publication. Name the dependency, actual contract mismatch, and compatible recovery.                                                                                                                 |
| Failure after class loading or an effect began                              | Preserve the cause and actual outcome. Use only proven boundary-specific recovery; otherwise refuse the operation or launch and explain the next safe action. Do not claim that disabling a setting unloaded existing hooks.     |

Validate the complete plan, including coupled prerequisites and shared hooks, before selecting any part that relies on it. If a hook cannot be separated safely, identify the affected group. Disabling one failed injection while leaving dependent registrations active is not a fallback.

Read metadata and bounded class resources without initializing foreign game classes. Inspect only the classes, descriptors, anchors, schemas, or ownership needed by the seam; a simple documented public API does not require an arbitrary JAR scan. If foreign transformations make a check conclusive only later, retain conservative admission or an actionable restart refusal until safe early exclusion is possible.

Requested, edited, saved, startup-selected, and observed running values remain separate. Preserve explicit false, omitted/default values, invalid drafts, and original data. A draft change does not replace immutable startup selection. Physical side, logical authority, world configuration, and networking are separate contracts. Do not auto-disable persistent content or saved-world identities to make an installation boot.

## Explain failure and recovery

Derive logs, reports, availability, and Information details from the same owner facts. Reuse existing structured diagnostics; this policy adds no generic runtime-report service. Keep stable feature/provider identities, raw installed version, exact build/test baseline, attempted window, side/context, tested versus attempted support, effective state/reason, failed boundary, related units, fallback consequence, and concrete recovery options available.

Distinguish deliberate Off, missing optional content, unknown running state, incompatibility, failure, and restart-pending state. Keep actionable feedback near the control and full context in the existing Information surface. Preserve inspection and editing where permissions allow. Startup failure also needs useful loader/log/report guidance when no UI can open. Follow [interface writing](interface-writing.md).

Bound and deduplicate reporting; aggregate independent preflight failures when safe. Preserve the original exception, avoid per-frame repetition, and exclude secrets and source contents. Identify the exact switch and prerequisite closure in disable suggestions. A whole-mod action must explain which entries it affects. Quarantine or next-launch overrides require explicit implementation and qualification; never imply they already exist or persist them silently.

Mixin error handlers can enrich a failure report or change severity; they do not supply rollback or unload. Do not turn every required injection failure into a warning, swallow VM/resource failures, or continue with partial hooks. Runtime fallback needs a proven adapter boundary with preserved state and no partial native operation. Partial or uncertain effects require their actual recovery, not an automatic retry or speculative second invocation.

## Current re:form boundaries

| Boundary                                          | Current ownership and limit                                                                                                                                                                                                                                                               |
| ------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Minecraft, Java, loader, and required loader APIs | Mandatory prerequisites in the target's actual descriptor. NeoForge's game line and FML ABI are separate.                                                                                                                                                                                 |
| Game-provided DFU and Gson                        | Selected with the game manifest. re:form does not bundle replacements or override the host's copies to satisfy this policy.                                                                                                                                                               |
| Recipe-viewer navigation                          | Optional JEI/EMI seams have their own readiness, supported requests, side, and parent-screen contract. They are not mandatory configuration-library dependencies. See [recipe links](recipe-links.md).                                                                                    |
| Published viewer metadata                         | NeoForge's optional JEI range and Fabric's JEI `breaks` entries still constrain an installed viewer. An unused recipe link is not an implemented opt-out from those loader predicates. Moving a restriction into adapter admission requires a separately qualified implementation change. |
| Applications requiring re:form                    | Their installed requirement remains mandatory on the sides using its APIs. Each application owns its minimum, family/qualifier guards, native checks, and release. Broader admission does not supply a missing API.                                                                       |

This inventory is not a new switchboard or a claim that all rows have automatic preflight. Preserve existing safe absence and refusal paths; do not invent optional adapters or controls to fit the policy.

## Qualify and release changes

1. Inventory the actual dependency role and enforcement: public API, private hook, metadata-only use, wire/storage identity, mandatory component, or optional adapter. Reuse the version catalog, target matrix, and owning guides.
2. Record the exact baseline, checked minimum, ceiling, qualifier/exclusion rules, tested identities, prerequisites, opt-out, early selection/fallback boundary, and diagnostic. Explain exact-only exceptions; do not promise unlimited `version+` support.
3. Check applicable baseline/minimum, representative newer stable input, older/upper bounds, provider suffixes, prereleases, known-bad versions, absent providers, Off, wrong side, and coupled units. Synthetic versions or shapes test admission/refusal only. Use real artifacts for claims about newer behavior.
4. Exercise the affected real entry point with a positive and an isolating refusal/fallback case. Reuse warm fixtures and unchanged qualified components; a range-policy change is not a reason to repeat unrelated editor, world, or renderer matrices.
5. Run applicable repository checks and inspect packaged descriptors and qualifier guards on supported targets. Record exact source, commands, artifacts, outcomes, and omissions. Runtime compatibility and vulnerability applicability remain separate reviews under [security reporting](../../SECURITY.md).
6. Carry the change in the next appropriate patch-maintenance release or unreleased development successor. Do not disguise API, data-format, or authority breakage as a patch. Keep immutable coordinates, Conventional Commits/git-cliff, checked-artifact promotion, and public-provider-first delivery under [publishing](../publishing.md). Recording policy alone does not change a published artifact or authorize installation.

## Upstream contracts

- [NeoForge mod dependencies](https://docs.neoforged.net/docs/1.21.1/gettingstarted/modfiles/) and [versioning](https://docs.neoforged.net/docs/1.21.1/gettingstarted/versioning/) define loader ranges, optional validation, sides, and differing version schemes.
- [Mixin plugin contract](https://github.com/SpongePowered/Mixin/blob/0.8.7/src/main/java/org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin.java) and [error-handler contract](https://github.com/SpongePowered/Mixin/blob/0.8.7/src/main/java/org/spongepowered/asm/mixin/extensibility/IMixinErrorHandler.java) delimit early selection and error severity.
