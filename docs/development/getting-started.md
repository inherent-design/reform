# Build a settings menu

This path creates one local preferences document with generated controls, validation, Undo/Redo, review, and explicit saving. It changes no gameplay or server policy. For a screen without a document, use the equally supported [screen tutorial](first-screen.md).

## Start from a runnable mod

Follow [installation](install.md), generate the appropriate [author starter](../../examples/starter/README.md) with `--path settings`, and run its `runClient` task. The generated loader entry supplies the real client registration. Join a disposable world and run `/examplesettings`, or open the native mod configuration entry. Fabric's optional Mod Menu is not required for the command.

## Declare values and defaults

The complete neutral source is [ExampleSchema.java](../../examples/starter/src/main/java/example/reform/ExampleSchema.java):

<!-- snippet: examples/starter/src/main/java/example/reform/ExampleSchema.java -->

```java
package example.reform;

import design.inherent.reform.definition.Schema;
import design.inherent.reform.value.ValueTypes;

/** Neutral data and validation; this class imports no Minecraft or loader types. */
public final class ExampleSchema {
  public record Preferences(boolean enabled, int distance, String label) {}

  public static final Schema<Preferences> PREFERENCES =
      Schema.record("reform_example:preferences", Preferences.class)
          .schemaVersion(1)
          .defaults(new Preferences(true, 64, "Example"))
          .field("distance", ValueTypes.integer(1, 512))
          .field("label", ValueTypes.text(128))
          .build();

  private ExampleSchema() {}
}
```

`Schema` owns the complete type, stored field IDs, domains, defaults, and validation. `FieldRef` resolves a declared field against that exact schema; a matching name on another schema is not interchangeable. Use [the core reference](api.md) for custom/generic types, complete validation, defaults, omission, and null.

## Register one owner and its form

[SettingsExample.java](../../examples/starter/src/main/java/example/reform/SettingsExample.java) calls `ClientReform.using(registration).preferences(schema)` once, builds a `FormSpec` over that schema's Boolean, integer, and text fields, and registers that same form as the menu. It also registers the `exampleprefs` typed CLI; that command describes/edits values rather than opening a GUI. The starter separately registers `/examplesettings` as a guarded next-tick GUI entry. The complete imports and labels live beside the source, rather than in a second handwritten tutorial implementation.

A schema defines accepted data; the immutable form defines captions, help, sections, and control presentation. Building the form performs no source read or edit. `registerMenu(form)` retains the complete options packet, including canonical controls. It does not create another document or editor.

On client setup, a genuinely missing new JSON source initializes through its owner. Its path is `config/reform_example/preferences.json`, with `schemaVersion` and `values` members. Opening the menu is not permission to replace an existing invalid file. Existing formats need an [explicit source adapter](client-files.md#existing-and-custom-owned-formats).

## Edit, save, and reopen

Change Enabled, Distance, and Label. Enter a distance outside 1–512: the raw input and useful error remain visible, and Save is blocked. Repair it, inspect the draft, and Save. Undo/Redo operate on the original editor; a new independent command editor has its own draft.

Save reports source persistence and application separately. These preferences publish through their local owner; this does not certify an external renderer, cache, or server effect. The starter's `/examplevalue` command consumes `preferences.active()` at an explicit feature-opening boundary and displays either the captured distance or visible unavailable feedback. Do not read or snapshot a whole settings object in a terrain or render inner loop. [Role observations](client-files.md#choose-a-settings-role) explain active, saved, and startup meanings.

Close and reopen the menu, then stop and start a fresh client to check the saved values. A malformed source remains unchanged; the entry exposes its diagnostic and permitted Retry. Repair the actual schema before retrying. [Failure walkthroughs](walkthroughs.md#failure) and [versioned recovery](versioned-configuration.md) explain the distinct recovery paths.

## Extend the same editor

The starter's `/examplechoices` entry uses `SettingsExample.layout(true)` with offered Near/Far distances, the same schema and preferences owner, and a Label condition depending on Enabled. The ordinary menu retains numeric entry. Values outside the offered choices remain legal under the original 1–512 domain; they must not silently become the first option. Turning Enabled off hides Label without discarding its accepted value. Independent openings have independent drafts; neither presentation creates another source owner.

Use `FieldViews.choice` for offered choices, `FieldViews.number` for numeric input, and `FieldConditions` for visibility or enabled state. These are presentation declarations over the original fields; they do not narrow the stored domain, grant authority, or discard inactive values. [Form composition](composition.md#canonical-field-layouts) shows their construction.

For a custom field, obtain `editor.field(scope, ref)` and mount its canonical parts. Reuse its input, feedback, history, and commands. [Field components](field-components.md) covers advanced adapters, while [workflows](client-workflows.md) retains multiple editors in one window. No new source owner is needed to add these features.
