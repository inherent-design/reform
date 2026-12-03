# Integration and evolution

Use the shared declarations, state, commands, and native hosts while preserving the original data/effect owner. This design reference explains migration decisions; [implemented guides](../../development/README.md) own available APIs and [verification](../../development/verification.md) owns evidence.

## Keep and compose

| Existing responsibility                           | Integration rule                                                                      |
| ------------------------------------------------- | ------------------------------------------------------------------------------------- |
| Definition, codec, defaults, validation           | Keep the complete original type and serialized meaning                                |
| Source, context, authority, saved/effective state | Keep the original owner and revision checks                                           |
| Draft/history and raw input                       | Borrow the canonical field or typed command; create no second accepted value          |
| Native form/workspace                             | Adopt the shared shell, layout, navigation, and field parts                           |
| Custom native screen                              | Borrow an explicit mount/thread/lifetime and forward actual native input              |
| Selection/search                                  | Separate cached browsing, inspection, acceptance, and source refresh                  |
| Preview/resource preparation                      | Preserve explicit read-only input capture, work limits, source stamps, and retirement |
| Application effects                               | Enter existing named services, retaining partial/pending/unknown outcomes             |

## Authoring workflow

1. Identify the exact target, source, type, accepted domain, and effect boundary.
2. Choose framework orchestration or a caller-owned mount.
3. Declare content and layout in authored reading order.
4. Put changing data in bounded scoped state or declared cached reads.
5. Bind actions to the actual original commands and availability.
6. Provide labels, purpose, current refusal reasons, persistent feedback, and keyboard alternatives.
7. Check update/reflow/retirement with the same original owner.

A layout change should not rewrite a definition's codec order, create another settings file, or replace an application's writer. A component factory should not discover ambient sources or perform work during painting.

## Failure and recovery

Initial construction failure retires partial mounts and returns to the origin. Later refresh failure retains useful admitted content and current feedback. Removed/hidden/retired callbacks cannot target a replacement row or owner.

Preserve invalid input, confirmed writes, operation identities, and uncertain entered outcomes. A cancellation request is not drain; closing presentation is not service rollback. Reconcile actual state before retrying an uncertain write.

## Delivery packages

A capability is a usable contract: declarations, parts/bindings, currentness, native adaptation, error behavior, limits, documentation, and scope-matched checks. Optional adoption does not remove correctness or retirement requirements.

Deliver exact immutable artifacts and API migration guidance. Keep wire identity, stored schemas, runtime context, and public ABI separate. Qualify changed native behavior through actual entry points and packaged examples, with unchanged carry identified explicitly.

## Reference proposals

The broader reference architecture includes possible derivation, remote/sharing, and advanced extension systems. Those sketches are not available APIs or a committed delivery programme. Introduce a new capability only with a concrete use, original owner, bounded contract, and meaningful qualification plan.
