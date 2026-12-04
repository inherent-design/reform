# Build a settings menu

Use this path for a mod-owned configuration document with generated controls, validation, Undo/Redo, and saving. It uses one file owner and one editor; it does not add gameplay effects or server authority.

## Select the dependency

Resolve the combined artifact for your game and loader using [artifact resolution](../publishing.md#consumer-resolution). Install that same target JAR, and declare `reform` as a required dependency on the sides that use its APIs. Keep the exact compile pin separate from your checked [runtime admission window](runtime-admission.md).

The following Java fragments use the public NeoForge client API. The complete, independently compiled sources are [NativeExample](../../examples/native/src/main/java/example/reform/NativeExample.java) and [ClientExample](../../examples/native/src/main/java/example/reform/ClientExample.java). Replace the example namespace with your owning mod ID, and supply translated labels in a real interface.

## Declare values and defaults

Declare a record and its definition in your owning class:

```java
public record Preferences(boolean enabled, int distance, String label) {}

public static final DocumentDefinition<Preferences> DEFINITION =
    new DocumentDefinition<>(
        DocumentId.parse("example:preferences"),
        1,
        RecordTypes.record(Preferences.class)
            .field("distance", FieldKey.of("distance", ValueTypes.integer(1, 512)))
            .field("label", FieldKey.of("label", ValueTypes.text(128)))
            .build(),
        () -> new Preferences(true, 64, "Example"));
```

These types live in `design.inherent.reform.definition`, except `ValueTypes`, which lives in `design.inherent.reform.value`. Field IDs are stored identities; retain them when changing Java names or captions. Add complete-value validation for relationships between fields. [Definitions and decoding](api.md) covers custom types, omission, and strict input admission.

## Register the client entry

From the physical-client registration path, before client setup, use the actual mod event bus and container:

```java
var registration = NeoForgeClientRegistration.of(bus, container);
var preferences = ClientFileSettings.clientJson(registration, DEFINITION);
preferences.registerMenu(Component.literal("Preferences"));
preferences.registerCommands("exampleprefs");
```

`NeoForgeClientRegistration` lives in `design.inherent.reform.neoforge.client`; `ClientFileSettings` lives in `design.inherent.reform.minecraft.client`. `Component` is Minecraft's text type. Fabric uses `FabricClientRegistration.of(container)` instead; see [native registration](native-bindings.md).

Registration declares the document and entry points. Client setup initializes the file through its owner. A new JSON document uses `config/<mod-id>/<document-key>.json` with a `{schemaVersion, values}` envelope. Existing files need an [explicit existing-format binding](client-files.md#existing-and-custom-owned-formats), rather than this new-document factory.

Open the mod's configuration entry or use the registered client command. Edits remain in the draft until Save. Save reports persistence and the owner's declared application result separately. A malformed file remains unchanged; the entry shows its diagnostic and offers Retry when the owner permits it. Repair the actual format before retrying; defaults do not replace invalid existing data.

## Extend the same owner

| Task                                                          | Next guide                                                           |
| ------------------------------------------------------------- | -------------------------------------------------------------------- |
| Group fields, choose labels, or add contextual help           | [Form composition](composition.md)                                   |
| Explain applicability, application timing, and pending state  | [Setting facts](setting-facts.md)                                    |
| Retain several document editors in one settings window        | [Client workflows](client-workflows.md)                              |
| Edit registered native settings or Controls                   | [Native settings](native-settings.md), [keybindings](native-keys.md) |
| Mount controls in your own screen without a settings document | [Mounted components](components.md#caller-owned-native-screen)       |
| Bind a runtime effect or a next-start source                  | [Owner outcomes](owners.md), [client files](client-files.md)         |

Use the [component catalog](component-catalog.md) for available controls and the [verification summary](verification.md) for actual target evidence. Compiling an integration does not establish its native input, file recovery, or application behavior.
