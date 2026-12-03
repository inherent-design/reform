# Development

- [Architecture](architecture.md) owns modules and implementation boundaries.
- [Native targets](platform-targets.md) owns version-specific names, pins, remapping capabilities and target update procedures.
- [Native client bindings](native-bindings.md) owns loader registration, optional menus, command origins and the portable source migration.
- [Recipe links](recipe-links.md) owns optional view-only viewer selection, request identities, and native parent return.
- [Core API](api.md) owns implemented definition/decoding/snapshot contracts.
- [Editing](editing.md) owns raw drafts, history, submissions and conflict review.
- [Owned storage](storage.md) owns bounded file and typed JSON backend behavior.
- [Native settings](native-settings.md) owns registered serializer/callback execution and CLIENT/local-COMMON factory wiring.
- [Native keys](native-keys.md) owns admitted Controls bindings and actual Options persistence.
- [Publication](publication.md) owns effective handles and context/revision checks.
- [Owners](owners.md) owns asynchronous actor sessions, shared admission and outcome receipts.
- [Operations](operations.md) owns shared local GUI/command services, progress and cancellation.
- [Preview preparation](previews.md) owns read-only captured input, frozen graphics data, explicit budgets, and native retirement responsibilities.
- [Native search reporting](search-reporting.md) owns retained pages, result notices, recipient continuity and native reservation accounting.
- [Local import](imports.md) owns admitted sources/formats, bounded preview and reviewed draft replacement.
- [Manual conflicts](conflicts.md) owns qualified observations, explicit choices and shared GUI/command resolution.
- [Reference sources](references.md) owns admitted registry/tag/resource data, bounded lookup and reload freshness.
- [Numeric presentation](numbers.md) owns exact display/storage units and their validation boundary.
- [Dependent settings](dependencies.md) owns bounded local availability, retained values and cached input evidence.
- [Client files](client-files.md) owns physical-client registration, startup selection, initialization, entry and recovery defaults.
- [Document batches](batches.md) owns complete-vector preflight, cross-document validation and ordered owner submission.
- [Client workflows](client-workflows.md) owns composed native views and retained per-document editors.
- [Server settings](server-settings.md) owns actual-server lifecycle, policy/native binding and local native-source access.
- [World recipes](world-recipes.md) owns unsaved creation-context admission and domain compilation.
- [Presentation](presentation.md) owns measured panel/geometry/navigation boundaries.
- [Form composition](composition.md) owns automatic rows, authored relationships, content groups, and document actions.
- [Interface writing](interface-writing.md) owns built-in labels, help, outcomes and narration.
- [Coverage](coverage.md) indexes implementation and remaining qualification.
- [Verification](verification.md) owns current evidence and material gaps.
- [Publishing](../publishing.md) owns artifact/version/update procedures.

See [custom workspace views](custom-views.md) for development body declarations, bounded state, and public return bookmarks.

## Implemented APIs and current scope

The [component and layout catalog](component-catalog.md) maps the existing palette to public declarations, original owner bindings, layout behavior, and the public 0.4.2 versus development 0.5 boundary.

[Scoped presentation state](scoped-state.md) owns borrowed lifetimes, retained local cells, declared cached projections, input proposals, budgets, and cleanup. [Mounted native components](components.md) owns the shared declaration/runtime for framework bodies and caller-owned screens, including update/reflow/retirement and cached-read/command contracts. Both are usable without creating a settings document; exact support and qualification remain versioned in coverage and verification.

[Settings workspace maintenance for 0.4.2](../design/settings-workspace-0.4.2.md) records the released compatible Home/navigation and entry metadata design. [Current 0.5 scope and ownership](coverage.md#05-scope-and-ownership) selects finishing existing WIP library additions and a consistency review. Flashback/ImGui/Compat own their application UX, history, and runtime services independently.

## Retained design references

[The authoring study](../design/authoring-phase1.md) preserves original-owner command and proposal rationale. Its earlier mandatory Replay-editor delivery role is superseded; it does not select a replacement application, another renderer, or a visual UI authoring tool.

[Semantic interaction architecture](../design/semantic-ui/README.md) retains the revised 0.4 design and its connected full-system reference. It specifies shared component/state/lifetime contracts inspired by SwiftUI, Solid2, BaseUI and Playground, with proposed APIs, seven examples, migration and acceptance. It is design-only; the existing implementation and version-attributed qualification remain separate.

[Configuration workflows for 0.4](../design/configuration-workflows-0.4.md) defines the owner-selected shared-menu contract: adjacent A preferred with responsive focused/vertical B, retained task/input state, and truthful meta-workflow effects. Implemented task boundaries are documented in the workflow and composition references; verification owns the final combined qualification.

[Presentation and navigation for 0.4](../design/presentation-0.4.md) defines the selected theme, workspace, Home, navigation, and graphics contracts. [Construction and lifecycle](../design/presentation-0.4-api.md) specifies admission, API inputs/results, read-only preview capture, and native resource retirement. The [migration and acceptance plan](../design/presentation-0.4-migration.md) separates existing services from remaining APIs and consumer work. Implemented development boundaries are documented in the workflow, composition, and preview references; the full specifications are not a claim of completion or released availability. Verification records exact tested artifacts and omissions.

Build with `./gradlew --no-daemon check build`. Gradle checks Java formatting, documentation links and distribution metadata as well as applicable tests. Pinned dprint and actionlint check Markdown and CI syntax; `mise run check` and CI combine these checks.

`core` uses Java 21 without game classes and tests both games' pinned DFU/Gson runtimes. The [target matrix](platform-targets.md) selects native game/loader projects, Java toolchains, mappings and artifacts. The version catalog owns dependency pins; `gradle.properties` owns the library version. Launch the checksum-pinned Gradle wrapper with JDK 25.

`verifyPublicConsumer` runs the separate [headless examples](../../examples/headless/README.md) against the staged Maven publication. It must retain no source-set/project or native-game dependency. The compound example combines nested roles, maps/lists, tagged references, a missing optional source, diagnostics, provenance and validate/compare/explain/export with actual bare-profile persistence. The combined JAR's core API is consumed directly; no second core runtime JAR is installed.

`verifyNativeConsumer` compiles the separate [native addon and opt-in client probe](../../examples/native/README.md) against the exact same packaged Maven artifact. It launches no game as part of ordinary `check`. The explicit disposable client runner separately exercises that library JAR in Minecraft; source-container loading of the example/probe remains distinct from the packaged dependency.

No additional annotation processor is required. ModDevGradle supplies the native development pipeline. Add a processor only for a concrete contract and keep generated output reproducible and free of optional/client loading on the wrong side.

## Native runs

Development tasks create task-owned fixtures under each target's `runs/` directory. `:<target>:runClient` needs desktop focus; `:<target>:runServer` is headless. Select an explicit project such as `neoforge-1_21_1`. Accept the Minecraft EULA only for the intended disposable server. Never point these tasks at a personal world or installed instance.

Headless checks and core tests do not qualify widgets, narration, native callbacks, reconnect behavior or consumer integration. Record those checks separately against the actual packaged artifact.
