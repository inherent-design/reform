"""Negative controls against copies of the actual built distribution."""

import importlib.util
from pathlib import Path
import shutil
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zipfile

TOOLS = Path(__file__).resolve().parents[1]
ROOT = TOOLS.parent
SPEC = importlib.util.spec_from_file_location("tools.verify_distribution", TOOLS / "verify_distribution.py")
VERIFY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFY)


class DistributionRefusals(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix="reform-artifact-test-")
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        # verifyDistribution already checks this POM against the selected Gradle version.
        # Negative controls must copy that build, including explicit -Pmod_version builds.
        pom = ROOT / "neoforge-1_21_1/build/publications/mavenJava/pom-default.xml"
        self.version = ET.parse(pom).findtext("{http://maven.apache.org/POM/4.0.0}version")
        if not self.version:
            self.fail("Built publication has no version")
        self.targets = VERIFY.load_targets(ROOT)
        # The verifier admits one exact built cohort. Copying every historical build/libs
        # artifact makes each negative control allocate gigabytes unrelated to that case.
        paths = [f"core/build/libs/reform-core-{self.version}.jar"]
        for target in self.targets:
            names = VERIFY.artifact_names(target, self.version)
            paths.extend(f"{target['directory']}/build/libs/{names[role]}"
                         for role in ("binary", "sources"))
            paths.append(f"{target['directory']}/build/publications/mavenJava/pom-default.xml")
        for name in paths:
            destination = self.root / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(ROOT / name, destination)
        shutil.copytree(ROOT / "gradle", self.root / "gradle")
        (self.root / "assets").mkdir()
        shutil.copy2(ROOT / "assets/logo.png", self.root / "assets/logo.png")
        shutil.copy2(ROOT / "assets/header-default.png", self.root / "assets/header-default.png")
        self.binary = self.root / f"neoforge-1_21_1/build/libs/reform-{self.version}-mc1.21.1-neoforge.jar"

    def test_missing_managed_transition_hook_refuses(self):
        import json
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                if entry.filename == "reform.client.mixins.json":
                    value = json.loads(data)
                    value["client"].remove("ManagedScreenTransitionMixin")
                    data = json.dumps(value).encode()
                archive.writestr(entry, data)
        with self.assertRaisesRegex(ValueError, "Invocation hook"):
            VERIFY.verify(self.root, self.version)

    def test_real_distribution_accepted(self):
        self.assertEqual(VERIFY.verify(self.root, self.version)["version"], self.version)

    def test_menu_logo_cannot_point_to_missing_or_different_artwork(self):
        for target in self.targets:
            path = self.root / target["directory"] / "build/libs" / VERIFY.artifact_names(target, self.version)["binary"]
            with zipfile.ZipFile(path) as archive:
                entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
            with zipfile.ZipFile(path, "w") as archive:
                for entry, data in entries:
                    archive.writestr(entry, b"not the reviewed PNG" if entry.filename == "assets/reform/logo.png" else data)
            with self.assertRaisesRegex(ValueError, "menu logo differs"):
                VERIFY.verify(self.root, self.version)
            with zipfile.ZipFile(path, "w") as archive:
                for entry, data in entries:
                    archive.writestr(entry, data)

    def test_menu_banner_requires_declared_and_exact_packaged_header(self):
        for target in self.targets:
            if target["loader"] != "neoforge" or target["minecraftVersion"] == "1.21.1":
                continue
            path = self.root / target["directory"] / "build/libs" / VERIFY.artifact_names(target, self.version)["binary"]
            with zipfile.ZipFile(path) as archive:
                entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
            for failure in ("declaration", "missing", "artwork"):
                with self.subTest(target=target["directory"], failure=failure):
                    with zipfile.ZipFile(path, "w") as archive:
                        for entry, data in entries:
                            if failure == "declaration" and entry.filename == "META-INF/neoforge.mods.toml":
                                data = data.replace(b'bannerFile="assets/reform/header-default.png"', b'bannerFile="missing.png"')
                            if entry.filename == "assets/reform/header-default.png":
                                if failure == "missing":
                                    continue
                                if failure == "artwork":
                                    data = b"not the reviewed header"
                            archive.writestr(entry, data)
                    with self.assertRaisesRegex(ValueError, "menu banner"):
                        VERIFY.verify(self.root, self.version)
            with zipfile.ZipFile(path, "w") as archive:
                for entry, data in entries:
                    archive.writestr(entry, data)

    def test_optional_recipe_viewer_cannot_become_required_or_server_admitted(self):
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
        for before, after in [(b'type="optional"', b'type="required"'),
                              (b'side="CLIENT"', b'side="BOTH"')]:
            with self.subTest(after=after):
                with zipfile.ZipFile(self.binary, "w") as archive:
                    for entry, data in entries:
                        if entry.filename == "META-INF/neoforge.mods.toml":
                            self.assertIn(before, data)
                            data = data.replace(before, after)
                        archive.writestr(entry, data)
                with self.assertRaisesRegex(ValueError, "Optional JEI dependency authority/side/version"):
                    VERIFY.verify(self.root, self.version)

    def test_emi_admission_cannot_become_required_or_common(self):
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
        for replacement in [b'modId="emi"\ntype="required"', b'modId="emi"\ntype="optional"\nversionRange="[1.1.24,2)"\nside="BOTH"']:
            with self.subTest(replacement=replacement):
                with zipfile.ZipFile(self.binary, "w") as archive:
                    for entry, data in entries:
                        if entry.filename == "META-INF/neoforge.mods.toml":
                            start = data.index(b'modId="emi"')
                            if b'type="required"' in replacement:
                                data = data[:start] + data[start:].replace(b'type="optional"', b'type="required"', 1)
                            else:
                                data = data[:start] + data[start:].replace(b'side="CLIENT"', b'side="BOTH"', 1)
                        archive.writestr(entry, data)
                with self.assertRaisesRegex(ValueError, "Optional EMI dependency authority/side/version"):
                    VERIFY.verify(self.root, self.version)

    def test_old_license_text_refused(self):
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                archive.writestr(entry, b"MIT License\n" if entry.filename == "LICENSE" else data)
        with self.assertRaisesRegex(ValueError, "Apache-2.0 license text differs"):
            VERIFY.verify(self.root, self.version)

    def test_inconsistent_publication_license_refused(self):
        path = self.root / "neoforge-1_21_1/build/publications/mavenJava/pom-default.xml"
        tree = ET.parse(path)
        tree.getroot().find("{*}licenses/{*}license/{*}name").text = "MIT License"
        tree.write(path)
        with self.assertRaisesRegex(ValueError, "Publication Apache-2.0 license differs"):
            VERIFY.verify(self.root, self.version)

    def test_missing_portable_native_view_refused(self):
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()
                       if entry.filename != "design/inherent/reform/minecraft/client/SettingsScreen.class"]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                archive.writestr(entry, data)
        with self.assertRaisesRegex(ValueError, "Missing shared native client API"):
            VERIFY.verify(self.root, self.version)

    def test_missing_owned_control_hook_refused(self):
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()
                       if entry.filename != "design/inherent/reform/minecraft/mixin/ControlStyleMixin.class"]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                archive.writestr(entry, data)
        with self.assertRaisesRegex(ValueError, "Missing admitted native adapter: ControlStyleMixin"):
            VERIFY.verify(self.root, self.version)

    def test_chat_hook_cannot_become_a_common_side_mixin(self):
        import json
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                if entry.filename == "reform.client.mixins.json":
                    value = json.loads(data)
                    value["mixins"] = value.pop("client")
                    data = json.dumps(value).encode("utf-8")
                archive.writestr(entry, data)
        with self.assertRaisesRegex(ValueError, "client-only admission"):
            VERIFY.verify(self.root, self.version)

    def assert_client_hook_cannot_be_common(self, hook):
        import json
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                if entry.filename == "reform.client.mixins.json":
                    value = json.loads(data)
                    value["client"].remove(hook)
                    value["mixins"] = [hook]
                    data = json.dumps(value).encode("utf-8")
                archive.writestr(entry, data)
        with self.assertRaisesRegex(ValueError, "client-only admission"):
            VERIFY.verify(self.root, self.version)

    def test_loaded_resource_hook_cannot_run_on_dedicated_server(self):
        self.assert_client_hook_cannot_be_common("LoadedGraphicResourcesMixin")

    def test_native_recipe_book_identity_hook_cannot_run_on_dedicated_server(self):
        self.assert_client_hook_cannot_be_common("RecipeBookButtonSpritesAccessor")

    def test_multiline_buffer_hook_cannot_run_on_dedicated_server(self):
        self.assert_client_hook_cannot_be_common("MultilineBufferAccessor")

    def test_multiline_input_hook_cannot_run_on_dedicated_server(self):
        self.assert_client_hook_cannot_be_common("MultilineWidgetMixin")

    def assert_multiline_hook_required(self, hook):
        path = f"design/inherent/reform/minecraft/mixin/{hook}.class"
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()
                       if entry.filename != path]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                archive.writestr(entry, data)
        with self.assertRaisesRegex(ValueError, f"Missing admitted native adapter: {hook}"):
            VERIFY.verify(self.root, self.version)

    def test_multiline_buffer_hook_is_required(self):
        self.assert_multiline_hook_required("MultilineBufferAccessor")

    def test_multiline_input_hook_is_required(self):
        self.assert_multiline_hook_required("MultilineWidgetMixin")

    def test_sprite_contents_hook_cannot_run_on_dedicated_server(self):
        self.assert_client_hook_cannot_be_common("GraphicSpriteContentsAccessor")

    def test_native_shader_state_hook_cannot_run_on_dedicated_server(self):
        self.assert_client_hook_cannot_be_common("GraphicShaderStateAccessor")

    def test_missing_portable_server_owner_refused(self):
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()
                       if entry.filename != "design/inherent/reform/minecraft/configuration/ServerSettings.class"]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                archive.writestr(entry, data)
        with self.assertRaisesRegex(ValueError, "Missing shared server API"):
            VERIFY.verify(self.root, self.version)

    def test_foreign_class_refused(self):
        with zipfile.ZipFile(self.binary, "a") as archive:
            archive.writestr("foreign/Injected.class", b"not admitted")
        with self.assertRaisesRegex(ValueError, "Foreign class"):
            VERIFY.verify(self.root, self.version)

    def test_unbounded_fml_family_refused(self):
        with zipfile.ZipFile(self.binary) as archive:
            entries = [(entry, archive.read(entry)) for entry in archive.infolist()]
        with zipfile.ZipFile(self.binary, "w") as archive:
            for entry, data in entries:
                if entry.filename == "META-INF/neoforge.mods.toml":
                    data = data.replace(b'loaderVersion="[4,5)"', b'loaderVersion="[4,)"')
                archive.writestr(entry, data)
        with self.assertRaisesRegex(ValueError, "FML ABI family differs"):
            VERIFY.verify(self.root, self.version)

    def test_second_owned_runtime_artifact_refused(self):
        path = self.root / "neoforge-1_21_1/build/publications/mavenJava/pom-default.xml"
        tree = ET.parse(path)
        namespace = "{http://maven.apache.org/POM/4.0.0}"
        dependencies = tree.getroot().find(namespace + "dependencies")
        dependency = ET.SubElement(dependencies, namespace + "dependency")
        ET.SubElement(dependency, namespace + "groupId").text = "design.inherent"
        ET.SubElement(dependency, namespace + "artifactId").text = "reform-core"
        tree.write(path)
        with self.assertRaisesRegex(ValueError, "Owned-core"):
            VERIFY.verify(self.root, self.version)

    def test_missing_secondary_target_refused(self):
        target = self.targets[-1]
        path = self.root / target["directory"] / "build/libs" / VERIFY.artifact_names(target, self.version)["binary"]
        path.unlink()
        with self.assertRaises(FileNotFoundError):
            VERIFY.verify(self.root, self.version)

    def test_swapped_loader_artifact_refused(self):
        fabric = next(t for t in self.targets if t["project"] == "fabric-1_21_1")
        path = self.root / fabric["directory"] / "build/libs" / VERIFY.artifact_names(fabric, self.version)["binary"]
        path.write_bytes(self.binary.read_bytes())
        with self.assertRaisesRegex(ValueError, "Foreign loader metadata"):
            VERIFY.verify(self.root, self.version)

    def test_swapped_minecraft26_3_artifact_refused(self):
        target_26_3 = next(t for t in self.targets if t["project"] == "neoforge-26_3")
        path = self.root / target_26_3["directory"] / "build/libs" / VERIFY.artifact_names(target_26_3, self.version)["binary"]
        path.write_bytes(self.binary.read_bytes())
        with self.assertRaisesRegex(ValueError, "native Java baseline"):
            VERIFY.verify(self.root, self.version)


if __name__ == "__main__":
    unittest.main()
