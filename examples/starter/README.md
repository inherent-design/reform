# Author starters

These maintained sources teach two independent paths: create a settings menu, or open a screen without a settings document. Both use the same native controls and lifecycle services. The generator combines this source with the authoritative target matrix and toolchain pins to produce four complete, independent Gradle projects.

## Choose a path

Pass `--path screen` for document-free registration, `--path settings` for preferences, or `--path both` for the combined demonstration. Each selection generates the same four target variants and omits the unused path's Java sources. The screen path has no configuration schema or settings owner; its native configuration entry returns the managed screen. Both mode deliberately initializes preferences and uses that menu entry.

## Generate and build

Use Python 3.11 or newer for generation and JDK 25 to launch Gradle. The generated project selects the target's Java 21 or 25 toolchain; install it or permit provisioning. From the repository root, select the exact available library coordinate and a new output directory:

```sh
python3 tools/generate_starters.py --version <exact-version> --path screen --output build/author-starters
cd build/author-starters/neoforge-1_21_1
./gradlew build runClient
```

Use `gradlew.bat` on Windows. The generated README supplies target-specific instructions, wrapper, entry points, metadata, dependency, labels, run task, and commands. No source-set dependency on re:form or verification probe is included. Unpublished candidates require an explicitly selected Maven repository; a normal build resolves only published release assets. Existing output directories refuse rather than overwrite edits.

| Source                                                                  | Purpose                                                                |
| ----------------------------------------------------------------------- | ---------------------------------------------------------------------- |
| [ExampleSchema](src/main/java/example/reform/ExampleSchema.java)        | Neutral values, domains, defaults, and schema                          |
| [SettingsExample](src/main/java/example/reform/SettingsExample.java)    | One preferences owner, canonical fields, and menu/command registration |
| [ScreenExample](src/main/java/example/reform/ScreenExample.java)        | Document-free toggle, changing text, child screen, and Back            |
| [ExampleClient](src/main/java/example/reform/ExampleClient.java)        | Combined demonstration registration                                    |
| [ScreenClient](src/main/java/example/reform/ScreenClient.java)          | Independent screen/menu and subject entry                              |
| [SettingsClient](src/main/java/example/reform/SettingsClient.java)      | Independent settings GUI and active-value entry                        |
| [ExampleCommands](src/main/java/example/reform/ExampleCommands.java)    | Actual command-source checks and next-tick opening                     |
| [NeoForge entry](src/neoforge/java/example/reform/ExampleMod.java)      | Real injected mod bus/container and physical-client admission          |
| [Fabric entry](src/fabric/java/example/reform/FabricExampleClient.java) | Client initializer and actual owning container                         |

Join a disposable world. `/examplesettings` opens the preferences entry; `/examplescreen` opens the standalone screen after chat closes. `/examplesubject` opens the richer catalogue, while `/examplevalue` explicitly observes the actual active preferences. NeoForge also has a native configuration entry; Fabric optionally uses Mod Menu. Screen state survives its declared child and resize, ends on final close, and writes no file. Settings use `config/reform_example/preferences.json`, explicit Save, and the original source owner.

[Install](../../docs/development/install.md), [first menu](../../docs/development/getting-started.md), and [first screen](../../docs/development/first-screen.md) explain the authoring path. [Platform examples](../platform/README.md) exercise specialized native behaviors; a compiled starter alone does not prove native input, publication, or file recovery.
