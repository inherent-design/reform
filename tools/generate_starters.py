"""Generate independent author starters from the maintained sources and target matrix."""
from pathlib import Path
import argparse
import json
import re
import shutil
import tomllib

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'examples/starter'


def generate(destination, version):
    if not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9.]+)?', version):
        raise ValueError('Select an exact library coordinate')
    matrix = json.loads((ROOT / 'gradle/minecraft-targets.json').read_text())
    pins = tomllib.loads((ROOT / 'gradle/libs.versions.toml').read_text())['versions']
    if destination.exists():
        raise ValueError('Output must be a new directory; existing starters are never overwritten')
    destination.mkdir(parents=True)
    for target in matrix['targets']:
        out = destination / target['project']
        game, loader = pins[target['minecraftVersionRef']], target['loader']
        loader_version = pins[target['loaderVersionRef']]
        moddev, loom = pins['moddev'], pins['loom']
        out.mkdir()
        for part in ['main', loader]:
            shutil.copytree(SOURCE / 'src' / part, out / 'src/main', dirs_exist_ok=True)
        for name in ['gradlew', 'gradlew.bat', 'LICENSE-GRADLE.txt']:
            shutil.copy2(ROOT / name, out / name)
        shutil.copytree(ROOT / 'gradle/wrapper', out / 'gradle/wrapper')
        shutil.copy2(ROOT / 'LICENSE', out / 'LICENSE')
        (out / '.gitignore').write_text('.gradle/\nbuild/\nrun/\nruns/\n.idea/\n*.iml\n')
        (out / 'settings.gradle').write_text('''pluginManagement {
    repositories {
        gradlePluginPortal()
        maven { url = 'https://maven.neoforged.net/releases/' }
        maven { url = 'https://maven.fabricmc.net/' }
    }
}
rootProject.name = 'reform-example'
''')
        (out / 'gradle.properties').write_text(f'''org.gradle.jvmargs=-Xmx2G
org.gradle.workers.max=2
reform_version={version}
''')
        build = f'''plugins {{
    id 'java'
'''
        if loader == 'neoforge':
            build += f"    id 'net.neoforged.moddev' version '{moddev}'\n"
        else:
            plugin = 'net.fabricmc.fabric-loom-remap' if target['remapMinecraft'] else 'net.fabricmc.fabric-loom'
            build += f"    id '{plugin}' version '{loom}'\n"
        build += f'''}}
group = 'example.reform'
version = '1.0.0'
def reformVersion = providers.gradleProperty('reform_version').get()
java {{ toolchain.languageVersion = JavaLanguageVersion.of({target['java']}) }}
tasks.withType(JavaCompile).configureEach {{
    options.release = {target['java']}
    options.encoding = 'UTF-8'
    options.compilerArgs.addAll(['-Xlint:all', '-Werror'])
'''
        if game == '26.3':
            build += "    options.compilerArgs.add('-Xlint:-classfile') // Host JOML annotation metadata.\n"
        build += f'''}}
repositories {{
    mavenCentral()
    exclusiveContent {{
        forRepository {{
            // An explicit local repository is only for an unpublished development candidate.
            // Ordinary release resolution has no local fallback.
            if (providers.gradleProperty('reform_repository').isPresent()) {{
                maven {{ url = uri(providers.gradleProperty('reform_repository').get()) }}
            }} else {{
                ivy {{
                    url = uri('https://github.com/inherent-design/reform/releases/download')
                    patternLayout {{ artifact 'v[revision]/reform-[revision]-mc{game}-{loader}.[ext]' }}
                    metadataSources {{ artifact() }}
                }}
            }}
        }}
        filter {{ includeModule 'design.inherent', 'reform-{loader}-{game}' }}
    }}
}}
'''
        if loader == 'neoforge':
            build += f'''dependencies {{
    implementation("design.inherent:reform-{loader}-{game}:${{reformVersion}}") {{ transitive = false }}
}}
neoForge {{
    version = '{loader_version}'
    runs {{
        client {{ client(); gameDirectory = file('run') }}
        server {{ server(); gameDirectory = file('run-server'); programArgument '--nogui' }}
    }}
    mods {{ reform_example {{ sourceSet sourceSets.main }} }}
}}
'''
            side = 'getDist()' if game == '26.3' else 'dist'
            (out / 'src/main/java/example/reform/ExampleSide.java').write_text(f'''package example.reform;
final class ExampleSide {{
  static boolean isClient() {{ return net.neoforged.fml.loading.FMLEnvironment.{side}.isClient(); }}
  private ExampleSide() {{}}
}}
''')
            meta = out / 'src/main/resources/META-INF/neoforge.mods.toml'
            meta.parent.mkdir(parents=True, exist_ok=True)
            meta.write_text(f'''modLoader="javafml"
loaderVersion="{target['fmlVersionRange']}"
license="Apache-2.0"
[[mods]]
modId="reform_example"
version="1.0.0"
displayName="re:form author examples"
description="Settings and standalone screen examples."
[[dependencies.reform_example]]
modId="neoforge"
type="required"
versionRange="[{loader_version},{target['loaderUpperBound']})"
side="BOTH"
[[dependencies.reform_example]]
modId="minecraft"
type="required"
versionRange="[{game}]"
side="BOTH"
[[dependencies.reform_example]]
modId="reform"
type="required"
versionRange="[${{reformVersion}}]"
side="CLIENT"
''')
        else:
            dep = 'modImplementation' if target['remapMinecraft'] else 'implementation'
            mm = 'modRuntimeOnly' if target['remapMinecraft'] else 'runtimeOnly'
            build += f'''dependencies {{
'''
            if target['remapMinecraft']:
                build += f"    minecraft 'com.mojang:minecraft:{game}'\n    mappings loom.officialMojangMappings()\n"
            else:
                build += f"    minecraft 'com.mojang:minecraft:{game}'\n"
            build += f'''    {dep} 'net.fabricmc:fabric-loader:{loader_version}'
    {dep} 'net.fabricmc.fabric-api:fabric-api:{pins[target['fabricApiVersionRef']]}'
    {dep}("design.inherent:reform-{loader}-{game}:${{reformVersion}}") {{ transitive = false }}
    if (providers.gradleProperty('with_mod_menu').getOrElse('false').toBoolean())
        {mm} 'maven.modrinth:modmenu:{pins[target['modMenuVersionRef']]}'
}}
repositories {{ maven {{ url = 'https://api.modrinth.com/maven'; content {{ includeModule 'maven.modrinth', 'modmenu' }} }} }}
loom {{ runs {{ client {{ client(); runDir 'run' }} }} }}
'''
            meta = out / 'src/main/resources/fabric.mod.json'
            meta.write_text(json.dumps({
                'schemaVersion': 1, 'id': 'reform_example', 'version': '1.0.0',
                'name': 're:form author examples', 'description': 'Settings and standalone screen examples.',
                'license': 'Apache-2.0', 'environment': 'client',
                'entrypoints': {'main': ['example.reform.ExampleMod'], 'client': ['example.reform.FabricExampleClient']},
                'depends': {'minecraft': game, 'java': f">={target['java']}", 'fabricloader': f'>={loader_version}',
                            'fabric-api': '*', 'reform': '${reformVersion}'}}, indent=2)+'\n')
        build += '''tasks.named('processResources') {
    inputs.property('reformVersion', reformVersion)
    filesMatching(['fabric.mod.json', 'META-INF/neoforge.mods.toml']) { expand(reformVersion: reformVersion) }
}
'''
        (out / 'build.gradle').write_text(build)
        (out / 'README.md').write_text(f'''# re:form author starter

This independent {loader} {game} mod contains two examples: a local settings menu and a screen with no settings document. Its runtime requires Java {target['java']}. Use JDK 25 to launch the wrapper and an available Java {target['java']} toolchain for this target. The wrapper downloads its checksum-pinned Gradle distribution. No re:form source checkout is required.

## Run

Select a published matching artifact in `gradle.properties`, then run `./gradlew build runClient` (Windows: `gradlew.bat build runClient`). The checked-in exact library pin is `{version}`; if that development coordinate has not been published, obtain its reviewed Maven candidate and explicitly pass `-Preform_repository=/absolute/path/to/repository`. There is no silent local fallback.

Join a disposable local world to use the client commands. `/examplesettings` opens the actual settings GUI after chat closes; edit Enabled, Distance, and Label, and Save. `/examplechoices` offers Near/Far choices through the same owner and keeps the original numeric domain. Label is conditional on Enabled. `/exampleprefs` is the independent typed CLI, not a GUI command. The file is `run/config/reform_example/preferences.json` with a `schemaVersion`/`values` envelope. A distance outside 1–512 blocks Save; repair it without losing the other draft values. Reopen to see saved values. This example changes no gameplay or server policy.

`/examplevalue` captures the actual active preferences at this feature-opening boundary and shows the distance, or visible unavailable feedback. `/examplesubject` opens the four-family subject catalogue with its optional custom projected-value slot. `/examplescreen` opens the standalone screen after chat closes. Toggle Enable preview, open details, and use Back to return to the same toggle. Resize the window and close it. A new invocation creates a fresh screen state and writes no file. The screen command uses the actual next client tick and rechecks its captured command source.

{('The native Mods configuration entry opens the preferences menu.' if loader == 'neoforge' else 'Mod Menu is optional: add `-Pwith_mod_menu=true` to display the mod configuration entry. Both commands work without it.')}

## Change the examples

`ExampleSchema` is neutral data/validation. `SettingsExample` registers one owner and its layout. `ScreenExample` is independent of both; it uses one complete local subject, real commands, and managed child/back lifetime. `ExampleClient` wires actual entry points. Labels are in `assets/reform_example/lang/en_us.json`.

The exact build pin and packaged dependency requirement agree. Widen installed admission only after reviewing the API floor, upper family, qualifier guards, and tested inputs. Selecting a development artifact is not publication or proof of arbitrary compatible versions.
''')
    return [destination / t['project'] for t in matrix['targets']]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--version', required=True)
    args = parser.parse_args()
    for path in generate(args.output.resolve(), args.version):
        print(path)


if __name__ == '__main__':
    main()
