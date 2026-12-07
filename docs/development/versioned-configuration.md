# Versioned configuration and recovery

Declare schema history when your mod changes stored meaning or representation. A re:form API update alone does not migrate a file, bump a consumer schema, or grant permission to write it. Ordinary exact-version sources remain strict and expose no migration service.

## Declare historical and current values

The complete packaged [VersionedPreferences example](../../examples/headless/src/main/java/example/VersionedPreferences.java) declares a historical record containing Distance and a current record adding Label. It retains the document ID, uses separate positive schema versions and exact types, and supplies historical defaults independently of current defaults. Its explicit history step copies Distance and introduces Label. The example runs only against a newly created temporary directory.

Use `SchemaHistory.current(currentSchema, historyId, declarationRevision)` and typed `step(from, to, stepId, revision, transform)` declarations. Each route must be finite, unambiguous, and forward to the current schema. Construction captures the actual schemas, codecs, snapshots, IDs, and declaration digest. Equal names or record classes do not make foreign schemas interchangeable. Transform callbacks are pure and bounded; declaration cannot sandbox arbitrary author code.

`stepValues` is a convenience for complete values whose encoding has no presence-sensitive distinction to preserve. For defaulted overrides, optional/omitted values, inactive payloads, or repairable raw data, use the draft-aware `step` and retain the appropriate authored membership. Missing input must be interpreted by its historical schema, not decoded with current defaults. Every intermediate result and the final complete candidate are validated and snapshotted.

For semantic changes, the complete [advanced evolution example](../../examples/headless/src/main/java/example/VersionedEvolution.java) explicitly renames a stored unit key, converts nominal ticks to seconds, maps enum identifiers, retains an unresolved reference ID and exact unrelated numeric spelling, and carries an inactive incomplete branch through a draft-aware step. A key rename, unit conversion, and enum mapping are separate author decisions; the library infers none of them.

## Bind the actual source

`client.sources().versionedJson(history)` creates a new owned JSON-envelope source under the mod's configuration directory. `client.preferences(source, MigrationOptions.reviewed())` retains one original file owner, lane, initialization, editor, and publication path. The schema and the source must use the history's exact current schema. Choose [the appropriate role](client-files.md#choose-a-settings-role) for startup, staged, or future-world data.

For advanced bindings, `VersionedSource.bind(store, history, format)` uses the original `TextStore` and an explicit `SchemaSourceFormat`. The format selects a positive version and values from the exact input text; it does not become a generic parser for every legacy file. Owned envelopes have a supported selector. Existing text formats require an explicitly implemented and tested selector/renderer; native TOML, Options, and other registered serializers keep their actual owners. Do not route them through a new JSON writer to obtain migration.

`MigrationOptions.reviewed()` requires explicit confirmation for an admitted upgrade. `automatic()` selects AUTO_DECLARED during the actual owner's initialization; it is an explicit policy choice for declared histories, not permission inferred from opening a screen. DISABLED allows classification without selecting mutation through that service. Every operation still checks original READ/WRITE authority, source, lifetime, and context.

## Inspect and preview first

`settings.migrations()` is present only for a versioned binding. `status()` returns cached facts with no IO. Explicit `inspect(entryPoint)` reads and classifies the admitted source as MISSING, CURRENT, UPGRADE_AVAILABLE, UNVERSIONED, UNSUPPORTED, TOO_NEW, INVALID, or UNAVAILABLE. An invalid or newer source is retained, not replaced with defaults.

`preview(entryPoint)` runs the declared route on the admitted worker and returns diagnostics, a bounded change summary, and an optional current candidate/plan. It creates no recovery point, source replacement, publication, or editor acknowledgement. A candidate is not WRITE authority. Keep the source and history observations visible; don't equate a valid preview with a successful upgrade.

For a current source there is no migration to commit. A missing source follows its owner's explicit initialization policy. A supported historical source remains unavailable to the current editor until the selected migration or a genuine valid external repair succeeds. Recovery controls remain reachable from the original generated or caller-composed entry while the ordinary editor is unavailable.

## Commit one selected plan

`commit(entryPoint, plan)` rechecks the exact source, current history/format, lifetime, and fresh permission. Dirty editors or stale plans refuse. The original writer conditionally replaces the observed bytes; no parallel path writer is introduced. The service retains the exact prepared target rather than rerunning a transform after entry to regenerate it.

Before replacement, a verified recovery point preserves original bytes and metadata. PREPARED and WRITE_ENTERED are recorded before their corresponding boundaries. Persistence and application remain separate: the original `CommitReceipt` can report a confirmed save with staged, partial, refused, or unavailable application. Do not hide confirmed effects because a later action failed. An exception after entry is not proof that the file stayed unchanged.

`MigrationReceipt` retains the operation UUID, kind, phase, actual persistence, verified recovery-point reference, original owner receipt when present, and report. `OperationHandle.completion()` returns the actual terminal observation. Requesting cancellation on the handle is distinct from cancelling a future copy, rollback, or completed retirement. Native callbacks must not block awaiting completion.

## Reconcile uncertainty and resume

After interruption or an unknown result, call `reconcile(entryPoint, operationId)` for that original operation. It is read-only. It validates retained metadata, sequence, hashes, declarations, and actual current bytes, then reports ORIGINAL, TARGET, OTHER, MISSING, or UNAVAILABLE. The last journal phase alone does not establish whether a native call entered or a write persisted.

A returned resume plan is service-minted observation, not serialized approval. `resume(entryPoint, plan)` requires a fresh admitted decision and the same original operation. With ORIGINAL it conditionally reuses retained target bytes; with TARGET it skips persistence and uses only the actual owner's safe publication policy. Changed source, declaration, format, permission, or lifetime invalidates the selection. OTHER/MISSING/UNAVAILABLE hold rather than overwrite. Unknown external application effects need their owner's reconciliation; they do not justify replaying a callback.

The [real child-process recovery tests](../../core/src/test/java/design/inherent/reform/owner/MigrationProcessRecoveryTest.java) interrupt actual product backup/journal/replacement/publication boundaries and observe recovery from a fresh JVM. They are deliberately separate from the ordinary runnable example: a modeled phase or a successful in-process call does not prove crash behavior. [Verification](verification.md) records the actual tested snapshot and limitations.

## Restore conditionally

In a ready native form, choose **Document actions… → Settings recovery…** to inspect recovery points without replacing the editor. The same recovery body remains available from an unavailable entry.

Choose a verified `RecoveryPointRef` from the actual status and obtain a fresh source inspection. `restore(entryPoint, point, expectedCurrent)` creates a linked RESTORE operation and first preserves the current bytes, then conditionally restores the selected original bytes through the same owner. It grants no arbitrary-path raw writer and does not reinterpret old bytes through the current serializer.

Restoring historical bytes retires current-schema editing. Back can retain the original host, but it cannot revive that editor. A durable source/digest restore hold prevents automatic initialization from immediately undoing the restoration, including in a fresh process. Only an explicit admitted Upgrade of that held digest clears the hold. A changed source does not inherit an older confirmation. An unreadable or uncapturable current source cannot be overwritten without its required recovery point. A point from a different history, format, or migration policy is refused; inspecting it does not approve those changed declarations.

The public example verifies preview without effects, explicit upgrade, read-only reconciliation, exact-byte conditional restore, a fresh automatic owner honoring the hold, explicit re-upgrade, and fresh current-source initialization without rewriting bytes. It does not claim an external renderer or native serializer was migrated.

## Recovery files, limits, and privacy

Recovery lives beside the owned source under `.reform-recovery/<source-key>/<operation-uuid>/`. The service owns the canonical source key and immutable records; callers should use returned references and diagnostics rather than assemble paths. Source bytes may be sensitive. Recovery preserves their confidentiality requirements, validates actual filesystem identity, and refuses unsupported permissions instead of making a more public copy. Do not put recovery bytes, secrets, or local paths in public reports.

Standard declaration limits are 32 versions, 31 steps, 128 changes, 64 diagnostics, 65,536 bytes per metadata record, and 32 state records. Standard retention admits at most eight settled points and 8 MiB per source. One unresolved operation and its reservation also participate in admission. Source parsing/draft/queue bounds remain independent. Full capacity or insufficient space refuses before effects; an unresolved or held point is not disposable merely because it is old. No silent truncation or uncontrolled pruning is offered.

The journal and source are separate files, not an atomic multi-file transaction. The implementation checks exact observed bytes and supported native operations; it provides no cross-process compare-and-swap, hostile-ancestor sandbox, or universal power-loss durability guarantee from `FileChannel.force`. Qualification is filesystem/OS-specific. Unsupported immutable publication or atomic replacement fails without an overwrite fallback.

## Representation-only changes

An equal typed value can have a legacy source spelling. `TextStore.preserveUnchangedSource(baseline, candidate)` defaults to true, preserving normal unchanged-save behavior. An adapter may return false for an explicitly recognized legacy representation so the original encoder, validation, output bounds, and conditional writer run on an explicit Save. Reading or initializing an existing file never calls a rewriting save merely to normalize it. A selected schema migration deliberately renders its target even when old and new typed values compare equal.

[Storage](storage.md) owns the writer; [owners](owners.md) owns authority/publication; [editing](editing.md) owns drafts and acknowledgement. Keep those contracts intact when adding a history or presentation.
