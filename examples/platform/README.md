# Native platform examples

Use this independent fixture to compile public API examples and exercise a selected Minecraft/loader target. It resolves one combined `design.inherent:reform-<loader>-<game>` artifact from staged Maven, verifies the original hash, and includes no library source roots. The [target matrix](../../docs/development/platform-targets.md) supplies game, loader, API, and Java inputs.

For an authoring introduction, start with the [settings-menu quickstart](../../docs/development/getting-started.md) or [component catalog](../../docs/development/component-catalog.md). This page describes verification procedures, not evidence that every scene passed on every target.

## Build and select an input

Root `./gradlew --no-daemon check build` compiles the packaged platform consumers without launching a game. Use a matching source tag and artifact. For a development trial, freeze a unique version with `-Pmod_version=<version>` before selecting it with `--library-version`.

Coordinates are immutable from their first local publication, including a failed check build. Keep original Maven and actual game-remapped runtime identities separately. A task-owned SNAPSHOT cache keyed by input hash is a defensive build facility, not permission to overwrite frozen products or claim retained native qualification.

Run from the repository root with the [declared toolchains](../../CONTRIBUTING.md#set-up-a-checkout). Replace the placeholders first:

```sh
python3 tools/native_platform_probe.py --target fabric-1_21_1 --library-version <frozen-version> --java-home /path/to/jdk25
```

Without `--client`, this launches the dedicated-server fixture. `--tested-loader` selects an additional loader pin only where the target declares one. `--report-root` selects a fresh report tree and refuses an existing target/role/mode so earlier evidence is not overwritten.

The runner creates token-owned, loopback-only fixtures and retains reports before removing runtime/world files. Existing fixture directories refuse. Personal clients, servers, and worlds are not used. Run root verification and native launches sequentially when they compile this same consumer; distinct output directories do not isolate two builds of one target.

## Choose the native boundary

Use `python3 tools/native_platform_probe.py --help` for all accepted flags and scene names.

| Boundary                                                                                | Selection                                                                                                | Important distinction                                                                     |
| --------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------- |
| Dedicated registration, file/native owners, registry lookup, commands and search        | Default dedicated run                                                                                    | Console/Brigadier controls do not qualify a player connection or GUI                      |
| Native form, Controls, text input, saved reopen                                         | `--client`                                                                                               | Requires coordinated desktop access; independent editors close before the next opens      |
| Integrated policy, received command links, typed chat, permission changes and reconnect | `--client --world-client`                                                                                | Uses a disposable flat world; not gameplay-death or general TCP qualification             |
| Unsaved creation context                                                                | `--client --recipe-client`                                                                               | Recipe admission remains separate from saved settings                                     |
| Recursive editing, quantities, pickers, imports, conflicts, catalogues and reflow       | `--client --authoring-client`                                                                            | Actual assertions and saved reopen are scene-specific; not all layouts or input methods   |
| Retained mixed owners and workflow close/save decisions                                 | `--client --workspace-client` or `--client --workflow-client`                                            | Retains original actors, aliases, drafts, and per-document outcomes                       |
| Native client commands and suggestions                                                  | `--client --commands-client`                                                                             | Uses the current native source; a local source is not a server-issued recipient           |
| Failed initialization                                                                   | `--client --init-failure`                                                                                | Unexpected causes and policy refusals remain distinct; no effective defaults are invented |
| Native OS chooser                                                                       | `--client --chooser-client`                                                                              | Needs a separate opt-in desktop driver; a drop event or stub does not qualify the dialog  |
| NeoForge 26.3 world SYNCED source                                                       | `--synced-world-override` on that dedicated target                                                       | Keeps installation defaults and actual world override distinct                            |
| Optional menus, viewers, or coexistence                                                 | `--mod-menu`, `--recipe-links-client`, `--native-recipe-client`, `--connector` as admitted by the target | Provider presence, parent return, and whole-unit admission remain explicit                |

`--recipe-viewer` accepts `jei`, `emi`, or `both`; `--minimum-recipe-viewer` selects the separately declared JEI floor only for a matching viewer scene/target. Neither fabricates a player, inventory, or world. Recipe lookup and the actual native book are separate contexts.

To stop an owned client cooperatively, create `platform-cancel` in its fixture run directory. The next native tick stops its actions and exits with a failed result. Confirm the actual wrapper/JVM terminal and cleanup; a cancellation request alone does not prove retirement. Chooser helpers may need their own observed descendant/birth identities checked after a terminal run.

## Select an isolated component scene

Append `--client --isolated-scene <scene>` for one affected boundary rather than launching an unrelated matrix. Current selectors are declared by the helper's `--help`.

| Task                                                       | Example scenes                                                                                                                | Owning contract                                                                                                     |
| ---------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------- |
| Recover an unavailable document and inspect facts          | `workflow-recovery`, `setting-facts`, `review-feedback`                                                                       | [Workflows](../../docs/development/client-workflows.md), [setting facts](../../docs/development/setting-facts.md)   |
| Exercise controls, field compositions, text, or errors     | `controls`, `typed-editor`, `typed-section`, `field-text`, `errors`, `loading`                                                | [Field components](../../docs/development/field-components.md)                                                      |
| Compose rows, frames, grids, browsers, or scoped themes    | `browser`, `caller-browser`, `preview-layout`, `preview-grid`, `scoped-themes`, `padding`, `background`                       | [Component layout](../../docs/development/component-layout.md)                                                      |
| Check disclosure, retained diagnostics, or READ withdrawal | `field-disclosure`, `flow-disclosure`, `queued-status`, `withdrawals`                                                         | [Scoped state](../../docs/development/scoped-state.md#captured-disclosure-leases)                                   |
| Edit through an existing history owner                     | `owner-gestures`, `gestures-field`, `caller-gestures`                                                                         | [Owner-backed gestures](../../docs/development/scoped-state.md#owner-backed-editing-gestures)                       |
| Select lanes, edit points, or request transport            | `time-lane`, `time-lane-points`, `time-lane-point-entry`, `time-lane-point-reflow`, `time-lane-point-paint`, `time-transport` | [Time lanes](../../docs/development/time-lanes.md), [time and curves](../../docs/development/time-and-curves.md)    |
| Prepare, cancel, return to, or resize a preview            | `previews`, `preview-cancel`, `preview-return`, `preview-basis`, `preview-selections`, `caller-graphics`                      | [Preparation](../../docs/development/previews.md), [mounted controls](../../docs/development/component-previews.md) |

`--client --isolated-scene author-starter --author-starter /absolute/path/to/exact-starter.jar` adds one independently built author mod to the existing fixture. The runner hashes that bounded regular JAR, passes it as a runtime-only dependency, and retains the actual loaded class/archive witness separately where Loom remaps the input. The scene uses the real starter's commands and source owner, not copied source roots or a fake registration. It creates only its disposable integrated world and checks GUI entry, child/return, fresh local state, invalid drafts, conditions, saving, active reads, offered choices/Undo, and the subject catalogue. Native execution remains separately admitted and qualified.

A point fixture owns its original key/history service; the component supplies proposals and guarded commands. It creates no application clock, seek engine, export path, or persistence service. Separate boots may instantiate fresh owners rather than reopen saved owner data. Pixel assertions, input assertions, and application behavior are different checks.

## Opt-in developer inspection

`workflow-inspection` mounts the read-only inspector beside an existing workflow section; `inspection` uses a caller-owned host. Capture is explicit, guarded, and metadata-only. It does not create an editable scene graph. See [presentation inspection](../../docs/development/presentation-inspection.md) for the actual API and [verification](../../docs/development/verification.md) for executed scope.

## Clipped ID completion

`clip-completion` checks completion admission and native Enter on the original partial anchor while preserving the field's buffer, selection, source demand, and draft. Clipped input, overlay paint, and pointer acceptance retain separate scopes; see [text-input commands](../../docs/development/field-components.md#actual-text-input-commands).

## Clipped prepared graphics

`clip-previews` uses the framework editor/provider; `clip-previews-caller` borrows the caller's host. Empty clips and nonempty composite scissor/raster intersections are separate cases. Captured mesh pixels can establish the selected raster result; a completed extraction callback alone does not establish physical GPU completion. READ revocation, entered workers, and arbitrary rendering parity require their own observations.

## Recursive and mapped fields

`recursive-mapped` uses declared recursive nodes and `List<Map<UUID, Optional<Measure>>>`, with a mapped value rather than a Java number. Retirement checks original editor/workflow closure and stale-input refusal. It does not promise to zero a caller-retained ordinary `EditBox`; multiline adapters have their own disposal contract.

## Focused structured fields

`structured-fields` selects lists, maps, sets, optional/default/variant membership, nullable tagged records, mapped values, and exact native undo through one file owner. It keeps invalid inactive drafts repairable. Controls/quantities, source persistence, and every possible recursive combination remain separately qualified.

## Other runners and evidence

- [Bare-library runner](../../tools/native_bare_probe.py): boots without addon sources/resources and checks identity, readiness, loopback listener, absence of library settings/workers, stop, and reopen. Its POSIX `lsof`/`jcmd` tooling is not a product dependency.
- [Registered-owner runner](../../tools/native_addon_server_probe.py): `--registered --target neoforge-26_3` uses actual LOCAL settings; server-synced owners and full reference scenes are separate.
- [Chooser driver](../../tools/native_chooser_driver.py): on the selected macOS environment, bounds actions to identified fixture dialogs and distinguishes automated input from `--manual-input`. Check the helper's `--help` before use; neither path qualifies another OS or dialog language.

Inspect semantic reports, loaded JAR origins, source hashes, exit statuses, screenshots where relevant, and actual retirement. Narration metadata is not spoken audio. A normal exit, screenshot, compiled scene, zero UI-state accounting, or cleanup request cannot establish the others. Keep failed controls and partial results. [Verification](../../docs/development/verification.md) owns exact tested targets, release identities, carried evidence, and remaining limits.
