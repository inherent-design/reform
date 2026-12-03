# Parameter and time authoring contracts

This reference explains the library's parameter, local-proposal, time, and lane contracts. Implemented APIs live in [scoped state](../development/scoped-state.md); [coverage](../development/coverage.md) identifies availability and [verification](../development/verification.md) records exercised scope. The library supplies controls and bounded models rather than an application editor or runtime engine.

## Original values and commands

An authoring frontend borrows one original owner. A cached observation names the logical target, an opaque source/incarnation/revision stamp, typed accepted data, and current availability. A caption, list index, matching value, or presentation revision cannot replace that identity.

A command rechecks the actual target, source revision, context, authority, and complete validation immediately before entering its effect. Original history, dirty state, persistence, and reconciliation stay with that owner. The frontend creates no second accepted-value cell or writer.

## Local proposals and meaningful history

Beginning and updating a gesture retain a bounded local proposal and enter no edit. Commit supplies the original stamp and complete proposed value to one guarded command. Returning to the original complete value creates no history entry. Cancel discards local work; it does not roll back an entered effect.

Source replacement, READ withdrawal, readiness loss, hidden attachment, or retirement invalidate old packets. Equal data after restoration does not revive a prior capture. A real pending operation retains its identity; unexpected entered exceptions remain unconfirmed and cannot be retried automatically.

## Typed parameter declarations

`Parameter<T>` retains an explicit logical ID, original `ValueType<T>`, frozen default, and admitted interpolation modes. Construction requires a complete codec roundtrip and semantic equivalence. Each default read returns an owned snapshot.

Share the declaration object across related views. Equal ID strings confer no type compatibility, read access, source lookup, edit authority, or persistence service. Authored values, local proposals, evaluated values, and effective observations keep separate meanings.

## Explicit time and curves

`ExactTime` uses a declared unit and axis with bounded rational arithmetic. Whole-unit and frame-index admission are exact; there is no nearest-frame rounding or implicit clock/epoch conversion.

`TimeCurve` compiles finite ordered numeric keys outside painting. Step, Linear, cubic Smooth, and admitted positive-endpoint Log interpolation keep explicit meanings. Empty/before-first evaluation is unavailable, exact keys remain exact, and the last key holds. Compilation rejects conflicts rather than sorting, merging, or dropping authored data. Evaluation reads an explicit sample and advances no state.

The application's original type decides integer admission, valid values, unit conversions, angle policy, and interpolation capabilities. Numeric metadata alone cannot replace codec holes or complete validation.

## Finite lane snapshots and selection

`TimeLane` prepares stable original key IDs and measured finite geometry. Projection, drawing, inverse coordinates, hit testing, traversal, and reveal use the same declared axes. Offscreen keys remain offscreen; hit counts retain their full meaning with bounded candidate pages. No overlap winner is chosen implicitly.

A native lane borrows a cached stamped source and original selection command. Read-only inspection, current selection, point editing, and window navigation remain distinct actions. Missing or replaced keys require explicit current selection rather than retargeting an old proposal.

## Complete point editing

The point binding carries the complete original point type and projection. Pointer and keyboard proposals preserve non-axis data. Integer conversion, snapping, destination collisions, and coupled validation belong to the original command.

Exact text entry retains current raw time/value buffers. Local typing and caret changes do not confirm an authored edit. Submit reparses the current pair and requests one complete original point command; invalid current text cannot commit an earlier valid proposal. Discard restores local presentation without reversing an entered command.

## Interactive transport and observed playhead

`UiTimeTransport` and the native ruler borrow the original interactive request service. A cached source distinguishes actual processed position, latest request, and a separately tracked owned outcome. A matching position does not prove that a particular request settled.

A request carries an explicit caller identity, original source stamp, exact target domain, and current readiness. A source can report pending, held, settled, superseded, unavailable, or unknown outcomes without inventing completion. Historical settlement stays distinct from a later processed position.

The ruler may coalesce only unentered interactive input. Release retains its final target unless currentness/authority withdrawal retires it before entry. Escape ends local capture; it does not promise native cancellation. Required application work must use its own service rather than this interactive coalescer.

## Authoring UX

Keep the selected target and units visible. Provide ordinary/fine keyboard steps, exact text input where supplied, persistent invalid-input feedback, and explicit actions named for their effects. Keep focus and raw buffers through legitimate reflow; cancel stale proposals when their transform or source changes.

Update prepares cached geometry and admitted packets. Painting performs no source resolution, complete validation, owner edits, persistence, or transport work. Qualification distinguishes pure models, native-classpath callbacks, actual native input, and application services.
