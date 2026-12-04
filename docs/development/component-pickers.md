# Build a component picker

Use a source-backed picker inside a mounted component or generated field. [Reference sources](references.md) owns lookup and source admission; this guide owns component assembly. The examples are fragments using previously declared field, source, and role bindings.

## List, query, and attached work

`Views.choiceList(key, ChoiceListParts)` mounts one native focus target, rather than a button for every entry. Its bounded `ChoiceListData` window carries stable keys, titles, supplemental detail, enabled state, and an optional source-supplied total. Duplicate keys, more than 4096 admitted metadata entries, and a total smaller than the window refuse. The finite window allowance does not narrow the source domain. A missing total is unknown, and a current window index is not a global position.

The controlled active key and the accepted key set are independent reads. Arrow, Home/End, and Page Up/Down navigation change only the active key and skip disabled entries. Enter/Space or click invokes the declared acceptance command; the list does not stage a document value itself. The native widget prepares at most its visible rows plus bounded overscan, retains a surviving first-visible key within the same data generation, and resets the viewport when the generation changes. Scrolling and scrollbar dragging do not accept an entry. Full active-row title and supplemental detail remain in narration; clipped list text is not a replacement for the inspection surface.

`Views.queryInput(key, QueryInputParts)` uses the native EditBox for UI-local query text, caret, and selection. Its controlled query read and change command are separate from the Enter submission command. During current access, submission dependencies do not decide whether the local input remains mounted. Query help and a completed refusal retain their own disclosure admission; private submission diagnostics can withdraw without withdrawing the authorized edit buffer. A refused Enter remains available beside the control as “Search was refused.” with the typed policy reason. That blocked-search feedback retires when submission becomes available again; unrelated failures from an otherwise ready command are not cleared merely by an update. The mount samples the actual buffer before source observation and before hiding; rendering performs no query or source work. Enter flushes the current native buffer through the same live input even when that observation requires reflow. List/source callbacks still reject stale data. An overlong controlled query refuses instead of silently truncating that read. This control is not a document ID input or a second document draft; canonical field input and completion must use the actual `ClientTextInput` path.

`Views.managed(key, lifecycle, content)` declares bounded attached work within that node's owned scope. `UiMountLifecycle.update()` runs on the owner update turn, after native query sampling and before cached source observation, only after actual attachment. Construction and paint never invoke it. `suspend()` runs when an entered subtree is hidden, withdrawn, or retired; retained Disclosure content keeps local state but suspends its work. The component must register final resource ownership with its scope and borrow, rather than close, unrelated document/source services. No timer, executor, actor, or global scheduler is created. Framework bodies drive this turn; a caller-owned host continues to call its mount's `update()`.

The shared inline/task assembly below retains a finite paging window over the bounded source service and can use a canonical field control surface. Source-stamped manual-ID completion, retained picker return state, and preview orchestration are implemented through the same controller and original field/editor services. Existing standalone entry points retain their own navigation and lifetime; using the component does not create another source, editor, or writer.

### Source-backed picker assembly

`ReferencePickerView.build(scope, picker, presentation, fixedRole)` assembles the same shared list, query, inspection, source details, and commands for an inline or task placement. Its `Presentation` supplies owner purpose, headings, search label, and exact authored role/action captions. A present fixed role accepts into that one field; an absent role pins inspection only and exposes separate explicit Use-for-role commands. The accepted markers come from actual role observations, not the active row or the pinned inspection. Resolved-empty profiles remain eligible; contribution facts are not gates.

Construct the controller within the actual mount's kernel and borrow a ready existing editor. For a framework task, `ClientCustomView.documentComponent(key, initial, limits, route, definition, component)` declares that association. The callback receives `(scope, editor, state)`, with the exact loaded editor retained for that route. Metadata validation checks the route and document identity without opening factories; admission checks exact definition identity and actual inspection readiness. The route may be a form alias and is not inferred from a document ID. Navigation reuses the existing editor and `ensureLoaded` lane before invoking the component. Discard retires its component scopes; a fresh editor gets fresh component state. Home and reflow preserve the admitted lifetime.

`ClientCustomView.component` stays independent of documents and remains appropriate for UI-only content. Selective library callers supply their own actual host/admission rather than creating a dummy document. `openEditor` alone does not load an actor: callers explicitly managing that boundary use the existing `DocumentActions.ensureLoaded` operation, not another actor or writer.

For a mounted native field, the overload taking `parts.binding()` and the exact `DocumentDefinition` borrows that same owner after checking definition identity. `parts.frontend()` supplies its lifetime-fenced actual input/ack and edit restrictions. A task can borrow equivalent restrictions from `ClientFieldBindings.field(...).frontend()` for each actual native field. An empty frontend map is only for use without those buffers.

```java
// Inside the actual field component, with owner-declared keys, source, roles, and labels:
var expanded = scope.local(choicesOpenKey, false);
return Views.column("field", List.of(
    parts.standard("canonical"),
    Views.disclosure("choices", UiBindings.local(expanded),
        DisclosureParts.retained(choiceLabel, noHelp, noSummary, content -> {
          var picker = ReferencePicker.open(content, parts.binding(), definition,
              sourceId, cachedSource, roles, Map.of(role.id(), parts.frontend()),
              ReferencePicker.Policy.STANDARD, System::nanoTime);
          return ReferencePickerView.build(content, picker, labels, Optional.of(role));
        }))));
```

This example deliberately leaves the original canonical field family attached. It does not implement the final collapsed manual-ID/control-surface policy. The lazy content creates no controller/source before expansion. The managed assembly owns its visible driver, not the borrowed source or document. Field aliasing, additional editors, fake enum shapes, or another native input are unnecessary.

List paging demand comes from actual navigation/scroll gestures, outside painting. A refresh may preserve a key event when the same generation and exact item remain present; keyboard activation additionally requires the same controlled active key. Removed, changed, disabled, or different-generation items refuse. This permits Enter during harmless page/status updates without allowing stale option callbacks.
