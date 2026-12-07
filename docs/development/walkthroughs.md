# Author walkthroughs

Use the [generated starter](../../examples/starter/README.md) with `--path both` for these five tasks; the independent screen and settings paths deliberately omit each other's classes and commands. These five tasks connect the main learning paths to their deeper contracts. The library's [verification record](verification.md) states what was executed; following a procedure is not itself evidence that every target or application effect passed.

## Hello World

Run the starter and enter `/examplescreen` in a disposable world. Toggle **Enable preview** and observe the changing text. Open details, return with Back, resize, and close. The same parent retains its toggle through the declared child and reflow. A fresh invocation starts fresh state. No schema or file is required. [First screen](first-screen.md) explains the body, command entry, and host.

## Config

Open `/examplesettings`, edit the three fields, and Save. Reopen in the same process and then a fresh process. Inspect `config/reform_example/preferences.json`: a successful save changes that source, while the owner's receipt separately reports application. A malformed existing file remains unchanged. [First menu](getting-started.md) explains schema, canonical fields, registration, and source ownership.

## Layout

Arrange fields with `FormSpec` sections/groups/rows, or use `Views.column`, measured rows, frames, and grids for standalone content. Choose relationships and available space rather than computing each widget's absolute position. Shrink the window and increase GUI scale: content should wrap, stack, or scroll while labels, controls, help, and feedback remain together. Font shrinking is not a layout strategy. [Composition](composition.md) and [component layout](component-layout.md) own the APIs and sizing rules.

## State

Choose the state owner before choosing a widget. A view's expansion or selection can be a keyed `UiLocal`; a local preview subject uses `SubjectForms`. A document field uses its actual editor and `FieldRef`, preserving raw invalid input, history, and permissions. Cached reads do not refresh disk, and a local command cannot save a document. Open `/examplesubject` in the combined or screen starter. During a slider drag, inspect accepted versus projected values; Escape discards the proposal, while release submits one guarded edit. [Subject controls](subject-controls.md), [editing](editing.md), and [scoped state](scoped-state.md) explain these distinctions.

## Failure

Enter an invalid distance and attempt Save. The invalid text, other draft values, and local error remain available; repairing the input allows the same editor to continue. Do not replace invalid input with a default.

To test failed initialization, stop the disposable client, retain its original settings bytes, and deliberately give only that fixture malformed JSON. Start it and open its entry: the diagnostic and permitted Retry remain reachable. Repeating Retry must not replace the file. Restore a complete valid document externally, then Retry; exactly one original editor should become ready without stale failure narration. This procedure is for disposable test data, not advice to corrupt a real user's file.

For a valid historical source, use [versioned configuration](versioned-configuration.md): inspect and preview first, explicitly Upgrade when admitted, and inspect uncertain results before another effect. A saved source with failed application remains saved; an unknown write requires reconciliation. A notification disappearing does not resolve the failure or retire entered work.
