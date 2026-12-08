"""Native process completion alone cannot qualify a packaged target."""

from types import SimpleNamespace
import hashlib
import json
from pathlib import Path, PureWindowsPath
import tempfile
import subprocess
import sys
import unittest
import zipfile
from unittest.mock import patch

from tools import native_platform_probe as platform
from tools.native_platform_probe import retain_captures, retain_native_report, successful_boot


class SubjectProposalEvidenceTests(unittest.TestCase):
    def packet(self):
        values = (0.2, 0.371, 0.2, 0.727, 0.8, 0.9, 0.9)
        consumed = [dict(request=str(i), subject=v, geometry=str(v)) for i, v in enumerate(values)]
        rows = [dict(phase=phase, preparations=count, request=str(count - 1), drawn=True,
                     accepted=accepted, display=values[count - 1], output=output)
                for phase, count, accepted, output in (
                    ("initial", 1, 0.2, "ACCEPTED"), ("proposal", 2, 0.2, "PROPOSAL"),
                    ("restored", 3, 0.2, "ACCEPTED"), ("released", 4, 0.727, "ACCEPTED"),
                    ("late-refused", 6, 0.727, "PROPOSAL"), ("resources", 7, 0.9, "ACCEPTED"))]
        return dict(status="PASS", stage=17, consumed=consumed, observations=rows,
                    drawn=["0", "1", "2", "3", "5", "6"], obsolete="4", captures=[{}, {}])

    def test_consumed_and_drawn_inputs_count_more_than_a_ready_label(self):
        self.assertTrue(platform.subject_proposals_match(self.packet()))
        for key in ("status", "stage", "consumed", "observations", "drawn", "obsolete", "captures"):
            value = self.packet(); value.pop(key)
            self.assertFalse(platform.subject_proposals_match(value), key)
        value = self.packet(); value["drawn"].append("4")
        self.assertFalse(platform.subject_proposals_match(value))
        value = self.packet(); value["observations"][3]["preparations"] += 1
        self.assertFalse(platform.subject_proposals_match(value))
        value = self.packet(); value["observations"][1]["accepted"] = 0.371
        self.assertFalse(platform.subject_proposals_match(value))
        value = self.packet(); value["consumed"][1]["geometry"] = value["consumed"][0]["geometry"]
        self.assertFalse(platform.subject_proposals_match(value))


class ManagedHostsEvidenceTests(unittest.TestCase):
    def packet(self):
        required = ["a closed parent cannot revive from its old child's return",
                    "native failure after possible entry inspects the actual current child",
                    "close and Back never navigate over another current screen",
                    "nested native navigation retires only the abandoned parent",
                    "native Back closes the component and returns to its original parent",
                    "independent cleanup hooks are all attempted and failure remains observable",
                    "repeated close never erases a prior cleanup failure"]
        return dict(status="PASS", closed=True, authors=1, stage=10, captures=[{}],
                    wrongThreadRefused=True, resourceReloaded=True, budgetRefused=True, customThemeRetained=True,
                    shutdownOwnedHostClosed=True, shutdownPresentationClosed=True,
                    shutdownAuthors=1, shutdownRetirements=1,
                    checks=required + ["observation " + str(i) for i in range(15)])

    def test_native_lifetime_requires_retirement_and_actual_entry_controls(self):
        self.assertTrue(platform.managed_hosts_match(self.packet()))
        for key in ("closed", "authors", "captures", "checks", "stage",
                    "shutdownOwnedHostClosed", "shutdownPresentationClosed",
                    "shutdownAuthors", "shutdownRetirements", "wrongThreadRefused", "resourceReloaded", "budgetRefused", "customThemeRetained"):
            value = self.packet(); value.pop(key)
            self.assertFalse(platform.managed_hosts_match(value), key)
        for invalid in ([{}], [None], "PASS"):
            value = self.packet(); value["checks"] = invalid
            self.assertFalse(platform.managed_hosts_match(value))


class VersionedSettingsEvidenceTests(unittest.TestCase):
    def packet(self):
        rows = []
        for index, path in enumerate(("generated", "workflow")):
            for phase in ("preview", "ready"):
                ready = phase == "ready"
                rows.append(dict(path=path, phase=phase, transforms=index + 1,
                                 lifecycle="READY" if ready else "UNAVAILABLE",
                                 file=json.dumps(dict(schemaVersion=2 if ready else 1,
                                                      values=dict(distance=8 if ready else 7,
                                                                  label="historical")))))
        recoveries = []
        import hashlib
        for index, path in enumerate(("generated", "workflow")):
            before = json.dumps(dict(schemaVersion=2, values=dict(distance=8, label="historical")))
            recoveries.append(dict(path=path, beforeText=before,
                restoredText=json.dumps(dict(schemaVersion=1, values=dict(distance=7, label="historical"))),
                backupHash=hashlib.sha256(before.encode()).hexdigest(), initialAutomaticHold=False,
                keyboard=True, sameHostBack=True, narrowWidth=320, effectiveScale=3,
                narration="Settings recovery. Saved source version 1",
                selectedPoint=f"00000000-0000-0000-0000-{index + 1:012d}",
                restoreOperation=f"00000000-0000-0000-0000-{index + 3:012d}"))
        return dict(status="PASS", transforms=2, observations=rows, recoveries=recoveries,
                    extendedRecovery=True, automaticReopen=False,
                    alreadyCurrentText=json.dumps(dict(schemaVersion=2, values=dict(distance=12, label="current"))),
                    checks=["observed " + str(i) for i in range(26)], captures=[{} for _ in range(8)])

    def test_both_native_owner_paths_require_exact_original_and_target_bytes(self):
        self.assertTrue(platform.versioned_settings_match(self.packet()))
        for field in ("transforms", "observations", "captures", "checks", "extendedRecovery", "automaticReopen", "recoveries", "alreadyCurrentText"):
            value = self.packet(); value.pop(field)
            self.assertFalse(platform.versioned_settings_match(value), field)
        value = self.packet(); value["observations"][2]["file"] = '{"schemaVersion":2}'
        self.assertFalse(platform.versioned_settings_match(value))
        value = self.packet(); value["observations"][3]["transforms"] = 3
        self.assertFalse(platform.versioned_settings_match(value))

    def test_restore_identity_exact_backup_and_actual_auto_hold_are_required(self):
        for key, invalid in (("selectedPoint", "not-an-operation"), ("backupHash", "0" * 64),
                             ("keyboard", False), ("sameHostBack", False),
                             ("restoredText", '{"schemaVersion":2}')):
            value = self.packet(); value["recoveries"][0][key] = invalid
            self.assertFalse(platform.versioned_settings_match(value), key)
        value = self.packet(); value["automaticReopen"] = True
        self.assertFalse(platform.versioned_settings_match(value))
        for row in value["recoveries"]: row["initialAutomaticHold"] = True
        self.assertTrue(platform.versioned_settings_match(value))


class SubjectCatalogueEvidenceTests(unittest.TestCase):
    def packet(self):
        accepted = {"enabled": True, "kind": 1, "caption": "reviewed", "amount": 0.371}
        return {"status": "PASS", "stage": 13, "presentationClosed": True, "authors": 1,
                "customAuthors": 1, "checks": ["check-" + str(i) for i in range(16)],
                "captures": ["invalid", "ready"], "facts": {
                    "stage-2": {"inputs": {"Amount": "1e-"}, "accepted": {"amount": 0.2}},
                    "stage-12": {"accepted": accepted, "display": accepted.copy(), "currentScreen": True},
                    "stage-16": {"inputs": {"Amount": "0.372"}, "accepted": {"amount": 0.371}},
                    "stage-14": {"accepted": {"amount": 0.2}}}}

    def test_native_scope_requires_observed_inputs_final_identity_and_closure(self):
        self.assertTrue(platform.subject_catalogue_match(self.packet()))
        for field in ["presentationClosed", "facts", "captures", "authors", "customAuthors", "checks"]:
            value = self.packet();value.pop(field)
            self.assertFalse(platform.subject_catalogue_match(value),field)
        value = self.packet();value["facts"]["stage-2"]["inputs"]["Amount"] = "0.2"
        self.assertFalse(platform.subject_catalogue_match(value))
        value = self.packet();value["facts"]["stage-12"]["display"]["amount"] = 0.2
        self.assertFalse(platform.subject_catalogue_match(value))
        value = self.packet();value["facts"]["stage-12"]["currentScreen"] = False
        self.assertFalse(platform.subject_catalogue_match(value))
        for malformed in [None, [], "PASS", {"stage-2": []}]:
            value = self.packet();value["facts"] = malformed
            self.assertFalse(platform.subject_catalogue_match(value))


class ReviewFeedbackAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        return dict(status="PASS", complete=True, stage=7, sourceSHA256="a" * 64,
                    sourceAbsenceText="No effective value was reported for this capture.",
                    valueAbsenceText="Value details unavailable", captures=[{}, {}],
                    checks=["native observation " + str(i) for i in range(15)] + [
                        "source bytes remain unchanged after inspection",
                        "no effective handle was created by opening review",
                        "closing form retires the actual editor"])

    def test_completed_source_preserving_review_is_required(self):
        self.assertTrue(platform.review_feedback_match(self.packet()))
        for field in self.packet():
            packet = self.packet()
            del packet[field]
            self.assertFalse(platform.review_feedback_match(packet), field)

    def test_partial_report_missing_source_and_unretired_editor_are_refused(self):
        for field, bad in (("complete", False), ("status", "INCOMPLETE"),
                           ("stage", True), ("stage", 6), ("sourceSHA256", "Z" * 64),
                           ("captures", [{}]), ("valueAbsenceText", "Invented effective value")):
            packet = self.packet()
            packet[field] = bad
            self.assertFalse(platform.review_feedback_match(packet), field)
        for check in self.packet()["checks"][-3:]:
            packet = self.packet()
            packet["checks"].remove(check)
            self.assertFalse(platform.review_feedback_match(packet), check)


class TimeTransportAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        def exact(n, d="1"):
            return dict(numerator=str(n), denominator=d, unit="REPLAY_TICKS")
        names = ("initial", "pending-zero", "held", "foreign-superseded", "pointer-eight", "withdrawn")
        rows = [dict(name=name, stamp="original-source", calls=calls, mappingCalls=calls,
                     processed=exact(processed), captured=False)
                for name, calls, processed in zip(names, (0, 1, 3, 3, 5, 6), (2, 2, 0, 4, 4, 4))]
        rows[1].update(requested=exact(0), phase="PENDING")
        rows[2].update(requested=exact(5, "4"), phase="HELD")
        rows[3].update(phase="SETTLED", tracked=dict(phase="SUPERSEDED"))
        rows[4].update(requested=exact(8))
        checks = ["actual control " + str(i) for i in range(24)] + [
            "withdrawn owner readiness prevents new native request",
            "Escape retires only local capture without undoing entered requests"]
        return dict(status="PASS", stage=16, observations=rows, checks=checks,
                    finalUsage=dict(scopes=0, states=0, stateBytes=0))

    def test_requires_original_native_request_processed_and_retirement_observations(self):
        self.assertTrue(platform.time_transport_match(self.packet()))
        for field in self.packet():
            packet = self.packet(); del packet[field]
            self.assertFalse(platform.time_transport_match(packet), field)

    def test_refuses_fabricated_settlement_wrong_domain_missing_source_and_leaked_capture(self):
        for index, field, value in (
                (0, "calls", 1), (0, "mappingCalls", 1), (1, "phase", "SETTLED"),
                (1, "processed", dict(numerator="0", denominator="1", unit="REPLAY_TICKS")),
                (2, "requested", dict(numerator="5", denominator="4", unit="SECONDS")),
                (3, "tracked", dict(phase="PENDING")), (4, "captured", True),
                (4, "calls", True), (5, "stamp", "replacement-source")):
            packet = self.packet(); packet["observations"][index][field] = value
            self.assertFalse(platform.time_transport_match(packet), (index, field))
        for field in ("scopes", "states", "stateBytes"):
            packet = self.packet(); packet["finalUsage"][field] = 1
            self.assertFalse(platform.time_transport_match(packet), field)


class StructuredCompositionAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet(close="recursive close releases editor and restores parent"):
        return dict(status="PASS", nestedComposition=True, checks=[
            "saved native recursive values match the authored profile",
            "saved nested pair retains typed value, nested optional and null sibling",
            "nested source preserved before Save", close])

    def test_original_save_and_close_witnesses_are_required_for_both_boots(self):
        for close in ["recursive close releases editor and restores parent",
                      "clean recursive close returns parent"]:
            packet = self.packet(close)
            self.assertTrue(platform.structured_fields_match(packet))
            for name in packet["checks"][:2] + [close]:
                changed = self.packet(close)
                changed["checks"].remove(name)
                self.assertFalse(platform.structured_fields_match(changed), name)

    def test_generic_pass_or_untyped_nested_flag_cannot_qualify_composition(self):
        for value in [None, {}, {"status": "PASS"}]:
            self.assertFalse(platform.structured_fields_match(value))
        for field, bad in [("nestedComposition", 1), ("nestedComposition", False),
                           ("status", "INCOMPLETE"), ("checks", [""] * 4),
                           ("checks", ["arbitrary"] * 257)]:
            packet = self.packet()
            packet[field] = bad
            self.assertFalse(platform.structured_fields_match(packet))


class StructuredSourceRetentionTests(unittest.TestCase):
    @staticmethod
    def fixture(directory):
        fixture, reports = Path(directory) / "fixture", Path(directory) / "reports"
        fixture.mkdir()
        reports.mkdir()
        (fixture / ".reform-form-fixture.json").write_text(json.dumps(
            dict(token="original", purpose="independent-native-form")))
        source = fixture / "config/reform_platform_example/structured.json"
        source.parent.mkdir(parents=True)
        return fixture, reports, source

    def test_both_boot_witnesses_preserve_exact_source_and_cannot_overwrite(self):
        with tempfile.TemporaryDirectory() as directory:
            fixture, reports, source = self.fixture(directory)
            payload = b'{"schemaVersion":1,"payload":{"nested":[null,[null]]}}\n'
            source.write_bytes(payload)
            for reopen in (False, True):
                held = platform.retain_structured_source(fixture, reports, reopen, "original")
                self.assertEqual(payload, (reports / held["file"]).read_bytes())
                self.assertEqual(hashlib.sha256(payload).hexdigest(), held["sha256"])
                self.assertEqual(source.stat().st_ino, held["sourceInode"])
                with self.assertRaises(FileExistsError):
                    platform.retain_structured_source(fixture, reports, reopen, "original")
            self.assertEqual(payload, source.read_bytes())

    def test_retention_without_unix_nofollow_preserves_binary_and_refuses_links(self):
        with patch.dict(platform.os.__dict__):
            platform.os.__dict__.pop("O_NOFOLLOW", None)
            with tempfile.TemporaryDirectory() as directory:
                fixture, reports, source = self.fixture(directory)
                payload = b'{"text":"exact"}\r\n\x1a'
                source.write_bytes(payload)
                held = platform.retain_structured_source(fixture, reports, False, "original")
                self.assertEqual(payload, (reports / held["file"]).read_bytes())
                source.unlink()
                target = Path(directory) / "foreign.json"
                target.write_bytes(b"foreign")
                source.symlink_to(target)
                with self.assertRaises((ValueError, OSError)):
                    platform.retain_structured_source(fixture, reports, True, "original")
                self.assertEqual([held["file"]], [p.name for p in reports.iterdir()])

    def test_same_file_can_have_different_path_and_handle_change_times(self):
        with tempfile.TemporaryDirectory() as directory:
            fixture, reports, source = self.fixture(directory)
            payload = b'{"text":"exact"}\r\n\x1a'
            source.write_bytes(payload)
            original = platform.os.fstat

            def handle_stat(fd):
                row = original(fd)
                values = {name: getattr(row, name) for name in dir(row) if name.startswith("st_")}
                values["st_ctime_ns"] += 1000
                return SimpleNamespace(**values)

            with patch.object(platform.os, "fstat", side_effect=handle_stat):
                held = platform.retain_structured_source(fixture, reports, False, "original")
            self.assertEqual(payload, (reports / held["file"]).read_bytes())
            self.assertEqual(source.stat().st_ino, held["sourceInode"])

    def test_each_api_still_refuses_a_change_during_retention(self):
        for api in ("handle", "path"):
            with self.subTest(api=api), tempfile.TemporaryDirectory() as directory:
                fixture, reports, source = self.fixture(directory)
                source.write_bytes(b"original")
                calls = 0

                def changed(row):
                    nonlocal calls
                    calls += 1
                    values = {name: getattr(row, name) for name in dir(row) if name.startswith("st_")}
                    values["st_ctime_ns"] += calls * 1000
                    return SimpleNamespace(**values)

                original_handle = platform.os.fstat
                original_path = Path.stat

                def handle_stat(fd):
                    return changed(original_handle(fd))

                def path_stat(path, *args, **kwargs):
                    row = original_path(path, *args, **kwargs)
                    return changed(row) if path == source and kwargs.get("follow_symlinks") is False else row

                owner, method, observer = ((platform.os, "fstat", handle_stat) if api == "handle"
                                           else (Path, "stat", path_stat))
                with patch.object(owner, method, side_effect=observer, autospec=True):
                    with self.assertRaises(ValueError):
                        platform.retain_structured_source(fixture, reports, False, "original")
                self.assertEqual(2, calls, "The same API must be checked before and after reading")
                self.assertEqual([], list(reports.iterdir()))

    def test_retention_without_unix_nofollow_refuses_replacement_before_read(self):
        with patch.dict(platform.os.__dict__):
            platform.os.__dict__.pop("O_NOFOLLOW", None)
            with tempfile.TemporaryDirectory() as directory:
                fixture, reports, source = self.fixture(directory)
                source.write_bytes(b"original")
                original_open = platform.os.open

                def replace_before_open(path, flags, *args, **kwargs):
                    if Path(path) == source:
                        source.rename(source.with_suffix(".original"))
                        source.write_bytes(b"original")
                    return original_open(path, flags, *args, **kwargs)

                with patch.object(platform.os, "open", side_effect=replace_before_open):
                    with self.assertRaises(ValueError):
                        platform.retain_structured_source(fixture, reports, False, "original")
                self.assertEqual([], list(reports.iterdir()))
                self.assertEqual(b"original", source.with_suffix(".original").read_bytes())

    def test_missing_source_stays_missing_and_wrong_ownership_refuses(self):
        with tempfile.TemporaryDirectory() as directory:
            fixture, reports, source = self.fixture(directory)
            self.assertIsNone(platform.retain_structured_source(fixture, reports, False, "original"))
            with self.assertRaises(ValueError):
                platform.retain_structured_source(fixture, reports, False, "other")
            self.assertEqual([], list(reports.iterdir()))
            self.assertFalse(source.exists())

    def test_source_and_parent_links_and_oversized_sources_refuse(self):
        for case in ("source-link", "parent-link", "oversized"):
            with self.subTest(case=case), tempfile.TemporaryDirectory() as directory:
                fixture, reports, source = self.fixture(directory)
                foreign = Path(directory) / "foreign"
                foreign.mkdir()
                target = foreign / "structured.json"
                target.write_bytes(b"original bytes")
                if case == "source-link":
                    source.symlink_to(target)
                elif case == "parent-link":
                    source.parent.rmdir()
                    source.parent.symlink_to(foreign, target_is_directory=True)
                else:
                    source.write_bytes(b"x" * (1024 * 1024 + 1))
                with self.assertRaises((ValueError, OSError)):
                    platform.retain_structured_source(fixture, reports, False, "original")
                self.assertEqual([], list(reports.iterdir()))
                self.assertEqual(b"original bytes", target.read_bytes())


class TimeLaneAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        return dict(status="PASS", stage=10, commandCalls=4, documentOwners=0, historyEdits=0,
                    facts={key: True for key in platform.TIME_LANE_FACTS}, checks=["native event"] * 20)

    def test_completion_without_original_owner_and_retirement_facts_is_refused(self):
        self.assertTrue(platform.time_lane_match(self.packet()))
        for key in self.packet():
            value = self.packet()
            del value[key]
            self.assertFalse(platform.time_lane_match(value), key)
        for key in platform.TIME_LANE_FACTS:
            for wrong in (False, 1, None):
                value = self.packet()
                value["facts"][key] = wrong
                self.assertFalse(platform.time_lane_match(value), (key, wrong))

    def test_extra_commands_document_owner_or_incomplete_checks_are_refused(self):
        for key, wrong in (("stage", 9), ("stage", True), ("commandCalls", 5),
                           ("commandCalls", True), ("documentOwners", 1),
                           ("documentOwners", False), ("historyEdits", 1),
                           ("checks", []), ("checks", [""] * 20)):
            value = self.packet()
            value[key] = wrong
            self.assertFalse(platform.time_lane_match(value), (key, wrong))


class TimeLanePointAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        return dict(status="PASS", stage=14, pointEditCalls=2, documentOwners=0,
                    facts={**{key: True for key in platform.TIME_LANE_POINT_FACTS},
                           "finalScopes": 0, "finalStates": 0, "finalStateBytes": 0},
                    checks=["native guarded point input"] * 25)

    def test_process_success_cannot_replace_original_history_and_retirement(self):
        self.assertTrue(platform.time_lane_points_match(self.packet()))
        for key in self.packet():
            packet = self.packet()
            del packet[key]
            self.assertFalse(platform.time_lane_points_match(packet), key)
        for key in platform.TIME_LANE_POINT_FACTS:
            for wrong in (False, 1, None):
                packet = self.packet()
                packet["facts"][key] = wrong
                self.assertFalse(platform.time_lane_points_match(packet), (key, wrong))

    def test_extra_commands_owner_or_live_state_are_refused(self):
        for key, wrong in (("pointEditCalls", 3), ("pointEditCalls", True), ("documentOwners", 1),
                           ("stage", 13), ("checks", [])):
            packet = self.packet()
            packet[key] = wrong
            self.assertFalse(platform.time_lane_points_match(packet), (key, wrong))
        for key in ("finalScopes", "finalStates", "finalStateBytes"):
            for wrong in (1, False, None):
                packet = self.packet()
                packet["facts"][key] = wrong
                self.assertFalse(platform.time_lane_points_match(packet), (key, wrong))


class TimeLaneOverlapAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        phases = ("initial", "opened", "last-page", "reflow", "after-selection", "retired")
        narration = ("Selected dense:0.", "Selected dense:0. Overlapping points 1–6 of 130.",
                     "Inspecting dense:129:", "Inspecting dense:129:", "Selected dense:129.", "Generic lane usage")
        rows = [dict(phase=p, calls=c, selected=s, narration=n, widgetIdentity=41, x=8, y=100,
                     width=800 if i < 3 else 560, height=160 if i < 3 else 96, frame=10+i)
                for i, (p, c, s, n) in enumerate(zip(phases, (0, 0, 0, 1, 2, 3),
                    ("dense:0", "dense:0", "dense:0", "dense:1", "dense:129", "dense:129"), narration))]
        return dict(status="PASS", stage=16, commandCalls=3, entries=130, documentOwners=0, historyEdits=0,
                    checks=["actual native case"]*30,
                    facts={**dict.fromkeys(platform.TIME_LANE_OVERLAP_FACTS, True),
                           "finalScopes":0, "finalStates":0, "finalStateBytes":0}, observations=rows)

    def test_actual_dense_choice_reflow_and_retirement_are_required(self):
        self.assertTrue(platform.time_lane_overlap_match(self.packet()))
        for field in self.packet():
            value=self.packet(); del value[field]
            self.assertFalse(platform.time_lane_overlap_match(value), field)
        for field in platform.TIME_LANE_OVERLAP_FACTS:
            for wrong in (False, 1, None):
                value=self.packet(); value["facts"][field]=wrong
                self.assertFalse(platform.time_lane_overlap_match(value), (field, wrong))
        for field, wrong in (("stage",True),("commandCalls",4),("entries",64),("historyEdits",1)):
            value=self.packet();value[field]=wrong
            self.assertFalse(platform.time_lane_overlap_match(value), (field,wrong))

    def test_native_identity_last_page_and_private_retirement_need_observation(self):
        for index, field, wrong in ((3,"widgetIdentity",42),(3,"width",800),(3,"height",160),
                (2,"narration","Only first64 points"),(3,"narration","No picker"),
                (4,"selected","dense:1"),(4,"calls",1),(5,"narration","dense:129")):
            value=self.packet();value["observations"][index][field]=wrong
            self.assertFalse(platform.time_lane_overlap_match(value), (index, field, wrong))


class TimeLaneWindowAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        value = TimeLaneOverlapAdmissionTests.packet()
        value["windowCalls"] = 11
        value["facts"].update(dict.fromkeys(platform.TIME_LANE_WINDOW_FACTS, True))
        phases = ("key-zoom", "key-pan-pair", "fractional-wheel", "reveal", "outside-pan", "escape-restore", "replacement", "focus-loss")
        calls = (1, 4, 5, 6, 7, 8, 9, 11)
        width = 600
        scale = .8 ** .375
        first = -12 * 10 / width + 3.75 - 10 * scale * .375
        ranges = ((2.5, 7.5), (0, 10), (first, first+10*scale), (-8, 2), (-5, 5), (0, 10), (-1, 9), (-.5, 9.5))
        value["windowObservations"] = [dict(phase=p, calls=c, selected="dense:0", revision=1 if i < 6 else 2,
                first=ends[0], last=ends[1], minimumValue=4 if i == 3 else 0,
                maximumValue=5 if i == 3 else 10, plotWidth=width, widgetIdentity=41, captured=i==4)
                for i, (p, c, ends) in enumerate(zip(phases, calls, ranges))]
        return value

    def test_exact_original_window_and_dense_picker_evidence_are_required(self):
        self.assertTrue(platform.time_lane_window_match(self.packet()))
        for fact in platform.TIME_LANE_WINDOW_FACTS:
            for bad in (False, None, 1):
                packet = self.packet(); packet["facts"][fact] = bad
                self.assertFalse(platform.time_lane_window_match(packet), (fact, bad))
        for field in ("windowCalls", "windowObservations"):
            packet = self.packet(); del packet[field]
            self.assertFalse(platform.time_lane_window_match(packet), field)

    def test_anchor_drift_stale_source_lost_capture_and_extra_requests_refuse(self):
        for i, field, bad in ((2,"first",0), (2,"last",10), (2,"plotWidth",300), (4,"captured",False),
                (5,"first",1), (6,"revision",1), (7,"calls",12), (0,"widgetIdentity",44),
                (3,"minimumValue",6), (1,"selected","dense:2"), (0,"first",float("nan"))):
            packet=self.packet(); packet["windowObservations"][i][field]=bad
            self.assertFalse(platform.time_lane_window_match(packet), (i, field, bad))
        packet=self.packet(); packet["commandCalls"]=4
        self.assertFalse(platform.time_lane_window_match(packet))


class TimeLanePointEntryAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        rows = []
        for index, (phase, text) in enumerate(zip(
                ("initial", "valid-preview", "invalid", "before-reflow", "reflow", "read-only"),
                ("2.0", "0003.25", "3e", "5e", "5e", "3.25"))):
            rows.append(dict(phase=phase, time=text, value="2.0" if index == 0 else "4.5",
                timeCaret=0 if index >= 3 else len(text), valueCaret=3,
                timeSelected=text if index >= 3 else "", valueSelected="",
                timeWidgetIdentity=41, timeX=8, timeY=200 if index < 4 else 160,
                timeWidth=240, timeHeight=20, active=True, focused=True,
                owner=dict(pointCalls=0 if index < 3 else 1)))
        return dict(status="PASS", stage=14, pointEditCalls=1, documentOwners=0,
            facts={**dict.fromkeys(platform.TIME_LANE_ENTRY_FACTS, True),
                "finalScopes": 0, "finalStates": 0, "finalStateBytes": 0,
                "parserNarration": "Enter a finite time and value in the original authored units.",
                "filteredInsertionNarration": "Nothing was inserted.",
                "inputLimitNarration": "The complete text exceeds its allowance.",
                "finalOwner": dict(time=3.25, value=4.5, curve=3, pointCalls=1, undo=1, redo=0, captured=False)},
            checks=["actual native entry observation"] * 30, textObservations=rows)

    def test_actual_raw_history_retirement_and_narration_are_required(self):
        self.assertTrue(platform.time_lane_point_entry_match(self.packet()))
        for key in platform.TIME_LANE_ENTRY_FACTS:
            for wrong in (False, 1, None):
                value = self.packet(); value["facts"][key] = wrong
                self.assertFalse(platform.time_lane_point_entry_match(value), (key, wrong))
        for key in ("finalScopes", "finalStates", "finalStateBytes"):
            for wrong in (1, False, None):
                value = self.packet(); value["facts"][key] = wrong
                self.assertFalse(platform.time_lane_point_entry_match(value), (key, wrong))
        for key in ("parserNarration", "filteredInsertionNarration", "inputLimitNarration"):
            value = self.packet(); value["facts"][key] = "No actual feedback"
            self.assertFalse(platform.time_lane_point_entry_match(value), key)
        value = self.packet(); value["facts"]["finalOwner"]["time"] = 3
        self.assertFalse(platform.time_lane_point_entry_match(value))

    def test_repeated_native_feedback_is_refused(self):
        for key in ("parserNarration", "filteredInsertionNarration", "inputLimitNarration"):
            value = self.packet()
            value["facts"][key] += " " + value["facts"][key]
            self.assertFalse(platform.time_lane_point_entry_match(value), key)

    def test_reflow_and_readonly_claims_need_actual_same_buffer_selection_and_geometry(self):
        for index, key, wrong in ((4, "time", "5"), (4, "timeCaret", 1), (4, "timeSelected", ""),
                (4, "timeWidgetIdentity", 42), (4, "timeWidth", False),
                (5, "active", False), (5, "focused", False), (5, "timeSelected", "")):
            value = self.packet(); value["textObservations"][index][key] = wrong
            self.assertFalse(platform.time_lane_point_entry_match(value), (index, key, wrong))
        value = self.packet(); value["textObservations"][4]["timeY"] = 200
        self.assertFalse(platform.time_lane_point_entry_match(value), "No actual geometry change")
        for key, wrong in (("stage", True), ("pointEditCalls", True), ("pointEditCalls", 2),
                ("documentOwners", 1), ("checks", []), ("textObservations", [])):
            value = self.packet(); value[key] = wrong
            self.assertFalse(platform.time_lane_point_entry_match(value), (key, wrong))


class TimeLanePointReflowAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        value = TimeLanePointAdmissionTests.packet()
        value["facts"].update({key: True for key in platform.TIME_LANE_REFLOW_FACTS})
        value["reflowObservations"] = [dict(phase=name + "-" + axis,
            width=300 if axis == "width" and name == "before" else 220,
            height=160 if axis == "width" or name == "before" else 120,
            draw=index * 4, projectionCalls=index, ownerCalls=2,
            sameWidget=True, focused=True, captured=True)
            for index, (axis, name) in enumerate((axis, name)
                for axis in ("width", "height") for name in ("before", "after", "continued"))]
        return value

    def test_capture_rebase_continuation_and_original_owner_are_required(self):
        self.assertTrue(platform.time_lane_point_reflow_match(self.packet()))
        for key in platform.TIME_LANE_REFLOW_FACTS:
            for wrong in (False, 1, None):
                value = self.packet()
                value["facts"][key] = wrong
                self.assertFalse(platform.time_lane_point_reflow_match(value), (key, wrong))
        for key, wrong in (("ownerCalls", 3), ("sameWidget", False), ("captured", False),
                           ("focused", False), ("draw", True), ("phase", "unobserved")):
            value = self.packet()
            value["reflowObservations"][1][key] = wrong
            self.assertFalse(platform.time_lane_point_reflow_match(value), (key, wrong))
        for index, key in ((1, "width"), (4, "height")):
            value = self.packet()
            value["reflowObservations"][index][key] = value["reflowObservations"][index - 1][key]
            self.assertFalse(platform.time_lane_point_reflow_match(value), key)

    def test_actual_process_exit_payload_has_a_supported_retained_role(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "process-exit.json"
            source.write_text('{"status":"EXPORTED","exitCode":0}', encoding="utf-8")
            for reopen, name in ((False, "first-native-process-exit.json"), (True, "reopen-native-process-exit.json")):
                saved = platform.retain_native_report(source, root, reopen, "native-process-exit")
                self.assertEqual(saved["file"], name)
                self.assertEqual((root / name).read_bytes(), source.read_bytes())

    def test_gradle_success_cannot_replace_actual_javaexec_exit(self):
        value = dict(status="EXPORTED", exitCode=0, task=":runClient", taskClass="ActualRunTask")
        self.assertTrue(platform.native_process_exit_match(value))
        for key, wrong in (("status", "NOT_EXPORTED"), ("exitCode", True), ("exitCode", 1),
                           ("exitCode", None), ("task", ":help"), ("taskClass", "")):
            changed = {**value, key: wrong}
            self.assertFalse(platform.native_process_exit_match(changed), (key, wrong))


class TimeLanePointPaintAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        value = TimeLanePointAdmissionTests.packet()
        value["paintObservations"] = [dict(phase=phase, rootPaintBefore=2, rootPaintAfter=8,
            palette=dict(TEXT=-1, FOCUS=-1, LINE_SELECTED=-7829368),
            points=[dict(key=key, matchedPixels=4, argb=color) for key,color in (("key:selected",-7829368), ("key:unrelated",-1))],
            **({"proposal":dict(key="proposal",matchedPixels=6,argb=-1)} if phase == "preview" else {}))
            for phase in ("initial", "preview")]
        return value

    def test_each_original_point_and_proposal_need_pixels_after_root_paint(self):
        self.assertTrue(platform.time_lane_point_paint_match(self.packet()))
        for phase in range(2):
            for marker in range(2):
                for wrong in (0, True, None, -1):
                    value = self.packet()
                    value["paintObservations"][phase]["points"][marker]["matchedPixels"] = wrong
                    self.assertFalse(platform.time_lane_point_paint_match(value), (phase, marker, wrong))
        value = self.packet()
        value["paintObservations"][0]["palette"]["TEXT"] = 0xffffff
        self.assertFalse(platform.time_lane_point_paint_match(value))
        value = self.packet()
        value["paintObservations"][0]["points"][1]["argb"] = 0xffffff
        self.assertFalse(platform.time_lane_point_paint_match(value))
        for key, wrong in (("matchedPixels",0), ("matchedPixels",True), ("key","key:selected")):
            value = self.packet()
            value["paintObservations"][1]["proposal"][key] = wrong
            self.assertFalse(platform.time_lane_point_paint_match(value), (key, wrong))
        for key, wrong in (("rootPaintAfter",2), ("rootPaintBefore",True), ("phase","old"),
                           ("points",[]), ("proposal",None)):
            value = self.packet()
            value["paintObservations"][1][key] = wrong
            self.assertFalse(platform.time_lane_point_paint_match(value), (key, wrong))


class ViewportNavigationAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        return dict(status="PASS", passed=True, stage=10, preparations=3, documentOwners=0,
                    draws=20, finalNativeBytes=0, finalNativeResources=0,
                    finalInputBytes=0, finalInputResources=0, finalOutputBytes=0,
                    finalOutputResources=0, checks=["native action"] * 40 + ["plain wheel stays unhandled for the parent", "plain wheel leaves the camera unchanged", "actual Shift is held for viewport wheel", "actual Shift-left drag pans horizontally", "released Shift restores parent wheel admission", "viewport does not install redundant navigation tooltip"],
                    inactiveWindowTicks=0, inputObservations=[dict(
                        viewState="READY", windowActive=True, sameScreen=True, sameChild=True,
                        widgetActive=True, widgetVisible=True, viewVisible=True,
                        currentPrepared=True, admitted=True) for _ in range(11)],
                    pixelSamples=[dict(label=label, coloredPixels=200, regionPixels=400)
                                  for label in ("initial", "navigated", "reflow")],
                    samples=[dict(label=label, draws=3, camera=dict(
                        yaw=135, pitch=30, zoom=.8, panX=0, panY=0))
                        for label in ("initial", "navigated", "reflow")])

    def test_process_success_cannot_replace_complete_navigation_and_retirement(self):
        self.assertTrue(platform.viewport_navigation_match(self.packet()))
        for key in self.packet():
            packet = self.packet()
            del packet[key]
            self.assertFalse(platform.viewport_navigation_match(packet), key)
        for key in ("finalNativeBytes", "finalNativeResources", "finalInputBytes",
                    "finalInputResources", "finalOutputBytes", "finalOutputResources"):
            for wrong in (1, False):
                packet = self.packet()
                packet[key] = wrong
                self.assertFalse(platform.viewport_navigation_match(packet), (key, wrong))

    def test_skipped_resize_invalid_camera_and_incomplete_preparation_are_refused(self):
        for key, wrong in (("stage", 9), ("preparations", 2), ("documentOwners", 1),
                           ("draws", 0), ("checks", []), ("samples", [])):
            packet = self.packet()
            packet[key] = wrong
            self.assertFalse(platform.viewport_navigation_match(packet), (key, wrong))
        packet = self.packet()
        packet["samples"][2]["label"] = "navigated"
        self.assertFalse(platform.viewport_navigation_match(packet))

        packet = self.packet()
        packet["samples"][1]["camera"]["panX"] = float("nan")
        self.assertFalse(platform.viewport_navigation_match(packet))

    def test_viewport_capture_names_retain_exact_png_roles_and_refuse_bare_labels(self):
        roles = {f"platform-viewport-{phase}.png" for phase in ("initial", "navigated", "reflow")}
        with tempfile.TemporaryDirectory() as directory:
            fixture = Path(directory) / "fixture"
            reports = Path(directory) / "reports"
            fixture.mkdir()
            reports.mkdir()
            for name in roles:
                (fixture / name).write_bytes(b"bounded capture receipt")
            result = retain_captures(fixture, reports, sorted(roles), roles, False)
            self.assertEqual(len(result), 3)
            self.assertTrue(all((reports / row["file"]).is_file() for row in result))
            with self.assertRaisesRegex(ValueError, "Unrecognized native capture"):
                retain_captures(fixture, reports, ["platform-viewport-initial"], roles, False)

    def test_inactive_window_or_missing_native_admission_is_never_a_pass(self):
        for key in ("windowActive", "sameScreen", "sameChild", "widgetActive", "widgetVisible",
                    "viewVisible", "currentPrepared", "admitted"):
            packet = self.packet()
            packet["inputObservations"][0][key] = False
            self.assertFalse(platform.viewport_navigation_match(packet), key)
        packet = self.packet()
        packet["inputObservations"] = []
        self.assertFalse(platform.viewport_navigation_match(packet))

    def test_render_submission_without_visible_subject_pixels_cannot_qualify_the_viewport(self):
        for wrong in (0, 127, False, 401):
            packet = self.packet()
            packet["pixelSamples"][0]["coloredPixels"] = wrong
            self.assertFalse(platform.viewport_navigation_match(packet), wrong)
        packet = self.packet()
        packet["pixelSamples"] = []
        self.assertFalse(platform.viewport_navigation_match(packet))


class OwnerGestureAdmissionTests(unittest.TestCase):
    @staticmethod
    def packet():
        facts = {key: True for key in (
            "windowActiveAtInput", "unfocusedPointerCapture", "pointerOneEdit", "undoRedoExact", "escapeNoEntry", "keyboardOneEdit",
            "wheelOneEdit", "reflowRetained", "outsideOneEdit", "staleOwnerRefused", "editWithdrawalNoEntry",
            "readWithdrawalNoEntry", "noRevival", "freshAfterGrant", "focusLossNoEntry", "closeNoEntry", "sourceUnchanged")}
        facts.update(ownerCalls=6, acceptedEdits=5, finalScopes=0, finalStates=0, finalStateBytes=0,
                     unrelatedValue=91, wheelObservedMillis=251.5)
        return dict(status="PASS", stage=28, facts=facts, checks=["native action"] * 40,
                    captures=["pending", "readonly", "restored"])

    def test_process_success_cannot_replace_missing_owner_or_withdrawal_facts(self):
        self.assertTrue(platform.owner_gestures_match(self.packet()))
        for key in list(self.packet()["facts"]):
            packet = self.packet()
            del packet["facts"][key]
            self.assertFalse(platform.owner_gestures_match(packet), key)
        self.assertFalse(platform.owner_gestures_match(dict(status="PASS", stage=28)))

    def test_repeated_owner_entry_unrelated_edits_and_early_wheel_are_not_accepted(self):
        for key, wrong in (("ownerCalls", 7), ("acceptedEdits", 4), ("acceptedEdits", True),
                           ("unrelatedValue", 92), ("wheelObservedMillis", 249.99)):
            packet = self.packet()
            packet["facts"][key] = wrong
            self.assertFalse(platform.owner_gestures_match(packet), (key, wrong))

    def test_nonzero_or_boolean_retirement_ledgers_are_not_final_zero(self):
        for key in ("finalScopes", "finalStates", "finalStateBytes"):
            for wrong in (1, False):
                packet = self.packet()
                packet["facts"][key] = wrong
                self.assertFalse(platform.owner_gestures_match(packet), (key, wrong))

    def test_partial_stage_checks_or_capture_set_are_not_a_complete_journey(self):
        for key, wrong in (("stage", 27), ("stage", 28.0), ("checks", []), ("captures", [])):
            packet = self.packet()
            packet[key] = wrong
            self.assertFalse(platform.owner_gestures_match(packet), key)


class HelpPolicyTests(unittest.TestCase):
    @staticmethod
    def packet():
        result = dict(complete=True, leaveQuiet=True, removedQuiet=True,
                      helpNavigationPreservedDraft=True, restoredOwner=True)
        for name in ("delayedHover", "rehover", "keyboardFocus"):
            keyboard = name == "keyboardFocus"
            result[name] = dict(clock="native Util.getMillis", refreshes=30, schedules=2,
                                first=dict(eligibleAtMillis=1000, scheduledAtMillis=1301,
                                           elapsedMillis=301, hovered=not keyboard,
                                           focused=keyboard, keyboard=keyboard))
        return result

    def test_requires_actual_clock_order_focus_and_withdrawal_observations(self):
        self.assertTrue(platform.help_policy_match(self.packet()))
        for value in (None, {}, {**self.packet(), "complete": False}):
            self.assertFalse(platform.help_policy_match(value))
        for phase in ("delayedHover", "rehover", "keyboardFocus"):
            for key, wrong in (("elapsedMillis", True), ("scheduledAtMillis", 999),
                               ("eligibleAtMillis", -1), ("keyboard", "true")):
                packet = self.packet()
                packet[phase]["first"][key] = wrong
                self.assertFalse(platform.help_policy_match(packet), (phase, key))
            packet = self.packet()
            packet[phase]["clock"] = "unrelated nanoTime"
            self.assertFalse(platform.help_policy_match(packet))

    def test_refuses_early_delay_and_mouse_only_focus(self):
        for phase in ("delayedHover", "rehover"):
            packet = self.packet()
            packet[phase]["first"].update(scheduledAtMillis=1299, elapsedMillis=299)
            self.assertFalse(platform.help_policy_match(packet))
        for key in ("focused", "keyboard"):
            packet = self.packet()
            packet["keyboardFocus"]["first"][key] = False
            self.assertFalse(platform.help_policy_match(packet))
        for key in ("leaveQuiet", "removedQuiet", "helpNavigationPreservedDraft", "restoredOwner"):
            packet = self.packet()
            del packet[key]
            self.assertFalse(platform.help_policy_match(packet))


class MultilineInsertionTests(unittest.TestCase):
    def packet(self):
        cases = []
        for name, raw, caret, anchor in (("selected_over_limit", "B" * 58 + "123456", 64, 64),
                                         ("astral_prefix_no_room", "Q" * 63, 63, 63),
                                         ("selected_astral_no_room", "R" * 63 + "S", 64, 63)):
            cases.append(dict(name=name, route="native_buffer_insertText", candidatePresent=True,
                              sourceUnchanged=True, widgetUnits=list(map(ord, raw)),
                              ownerUnits=list(map(ord, raw)), candidateUnits=list(map(ord, raw)),
                              caret=caret, anchor=anchor))
        return dict(status="PASS", stage=11, facts=dict(nativeInsertionBoundaries=cases))

    def test_requires_all_three_exact_native_owner_and_candidate_boundaries(self):
        self.assertTrue(platform.multiline_insertion_match(self.packet()))
        self.assertFalse(platform.multiline_insertion_match(dict(status="PASS", stage=11)))
        self.assertFalse(platform.multiline_insertion_match(None))
        self.assertFalse(platform.multiline_insertion_match(dict(status="PASS", stage=11, facts=None)))
        self.assertFalse(platform.multiline_insertion_match({**self.packet(), "stage": 11.0}))
        for index in range(3):
            for key, wrong in (("sourceUnchanged", False), ("candidatePresent", False),
                               ("widgetUnits", []), ("ownerUnits", [55357]),
                               ("candidateUnits", []), ("caret", True), ("anchor", -1),
                               ("route", "public_replacement"), ("name", "another_case")):
                packet = self.packet()
                packet["facts"]["nativeInsertionBoundaries"][index][key] = wrong
                with self.subTest(index=index, key=key):
                    self.assertFalse(platform.multiline_insertion_match(packet))


class InspectionPanelTests(unittest.TestCase):
    def packet(self):
        facts = {key: True for key in ("pointerCapture", "keyboardPage", "narrowRetention",
                 "readWithdrawn", "readRestoredFresh", "targetRetired", "staleCaptureInert")}
        counts = dict(captureCalls=3, pageAdvances=1, targetActions=0, factories=1, paintReads=0,
                      targetScopes=0, targetBytes=0, inspectorScopes=0, inspectorBytes=0)
        samples = [dict(capture=i, scopes=50, nodes=1, parts=50, controls=1, locallyAttached=True,
                        extraReads=0, extraProjections=0, extraFactories=0, extraActions=0)
                   for i in (1, 2)]
        return dict(status="PASS", sourceUnchanged=True, nativeTabs=2, facts=facts,
                    captureObservations=samples, checks=["actual check"] * 20,
                    captures=[f"image-{i}" for i in range(5)], **counts)

    def test_original_native_inspection_and_retirement_receipt_is_admitted(self):
        self.assertTrue(platform.inspection_panel_match(self.packet()))

    def test_missing_or_changed_capture_input_privacy_and_retirement_fact_refuses(self):
        original = self.packet()
        for key in original:
            value = json.loads(json.dumps(original))
            del value[key]
            with self.subTest(missing=key):
                self.assertFalse(platform.inspection_panel_match(value))
        for key in original["facts"]:
            value = json.loads(json.dumps(original))
            value["facts"][key] = False
            with self.subTest(fact=key):
                self.assertFalse(platform.inspection_panel_match(value))
        for sample in range(2):
            for key in original["captureObservations"][sample]:
                value = json.loads(json.dumps(original))
                del value["captureObservations"][sample][key]
                with self.subTest(sample=sample, missing=key):
                    self.assertFalse(platform.inspection_panel_match(value))
            for key in ("extraReads", "extraProjections", "extraFactories", "extraActions"):
                value = json.loads(json.dumps(original))
                value["captureObservations"][sample][key] = 1
                with self.subTest(sample=sample, work=key):
                    self.assertFalse(platform.inspection_panel_match(value))
        for key, wrong in (("captureCalls", 2), ("captureCalls", True), ("nativeTabs", 0),
                           ("nativeTabs", 65), ("targetActions", 1), ("inspectorBytes", 1),
                           ("sourceUnchanged", False), ("status", "INCOMPLETE"),
                           ("captureObservations", []), ("checks", []), ("captures", [])):
            with self.subTest(key=key, wrong=wrong):
                self.assertFalse(platform.inspection_panel_match({**original, key: wrong}))


class WorkflowInspectionTests(unittest.TestCase):
    def packet(self):
        facts = {key: True for key in (
            "noTargetOnShow", "sectionCaptured", "hideRetiredRoot", "absentTargetRefused",
            "showReplacedRoot", "customCaptured", "ownerCloseRevoked", "closedTargetRefused",
            "workflowCloseRetired", "sourceUnchanged")}
        facts.update(targetCalls=5, finalScopes=0, finalPayloadBytes=0)
        return dict(status="PASS", workflowInspector=facts,
                    inspection=dict(sectionMode=True, scopes=10, nodes=1, controls=3,
                                    parts=6, attachment=1),
                    checks=["native original owner check"] * 35,
                    captures=["section", "invalid", "custom"])

    def test_actual_sibling_inspector_lifecycle_receipt_is_admitted(self):
        self.assertTrue(platform.workflow_inspection_match(self.packet()))

    def test_status_only_missing_or_changed_owner_capture_and_retirement_facts_refuse(self):
        original = self.packet()
        for key in original:
            value = json.loads(json.dumps(original))
            del value[key]
            with self.subTest(missing=key):
                self.assertFalse(platform.workflow_inspection_match(value))
        for key in original["workflowInspector"]:
            value = json.loads(json.dumps(original))
            del value["workflowInspector"][key]
            with self.subTest(missing_fact=key):
                self.assertFalse(platform.workflow_inspection_match(value))
            value = json.loads(json.dumps(original))
            value["workflowInspector"][key] = False if isinstance(original["workflowInspector"][key], bool) else 1
            with self.subTest(changed_fact=key):
                self.assertFalse(platform.workflow_inspection_match(value))
        for key, wrong in (("status", "INCOMPLETE"), ("checks", []), ("captures", [])):
            with self.subTest(key=key):
                self.assertFalse(platform.workflow_inspection_match({**original, key: wrong}))
        value = self.packet()
        value["inspection"]["sectionMode"] = False
        self.assertFalse(platform.workflow_inspection_match(value))


class ColorCaptureReflowTests(unittest.TestCase):
    def packet(self):
        capture = dict(complete=True, outsideBounds=True)
        for phase, bounds in (("before", [100, 80, 160, 20]),
                              ("narrow", [180, 120, 160, 20]),
                              ("returned", [100, 80, 160, 20])):
            capture[phase] = dict(windowActive=True, sameAuxiliary=True, sameOriginalWidget=True,
                                  focused=True, stageActive=False, draftVersion=1,
                                  ownerRed=0.1, proposalMessage="4 channel", bounds=bounds)
        return dict(facts=dict(captureReflow=capture))

    def test_requires_real_geometry_change_same_capture_proposal_and_owner(self):
        self.assertTrue(platform.color_capture_reflow_match(self.packet()))
        self.assertFalse(platform.color_capture_reflow_match(dict(facts={})))
        for key in self.packet()["facts"]["captureReflow"]["narrow"]:
            broken = self.packet()
            del broken["facts"]["captureReflow"]["narrow"][key]
            self.assertFalse(platform.color_capture_reflow_match(broken), key)
        for key, wrong in (("windowActive", False), ("focused", False),
                           ("stageActive", True), ("sameOriginalWidget", False),
                           ("draftVersion", 2), ("ownerRed", 4),
                           ("proposalMessage", "0.1 channel"),
                           ("bounds", [100, 80, 160, 20])):
            broken = self.packet()
            broken["facts"]["captureReflow"]["narrow"][key] = wrong
            self.assertFalse(platform.color_capture_reflow_match(broken), key)


class ColorBoundaryTests(unittest.TestCase):
    def packet(self):
        boundary = {key: True for key in (
            "draftRevisionRevokedProposal", "freshProposalAfterExplicitReopen",
            "originalOwnerClosureRevoked", "closedOwnerCallbackInert",
            "closedOwnerReturnPreservedWorkflow")}
        boundary["acceptedExtremes"] = [dict(zip(("red", "green", "blue", "alpha"), values))
                                        for values in ((4, -2, -2, 1), (-2, 4, -2, 0))]
        boundary["callbackCosts"] = dict(
            scope="Synchronous fixture-dispatched native callbacks in this JVM; excludes async work, rendering and physical input",
            textEvents=10, textMeanMillis=0.1, textMaximumMillis=0.3,
            pointerEvents=4, pointerMeanMillis=0.2, pointerMaximumMillis=0.4)
        return dict(status="PASS", stage=29, facts=dict(boundaries=boundary))

    def test_requires_exact_owner_lifetime_extremes_and_bounded_cost_observations(self):
        value = self.packet()
        self.assertTrue(platform.color_boundaries_match(value))
        self.assertFalse(platform.color_boundaries_match(dict(status="PASS", stage=29)))
        for key in value["facts"]["boundaries"]:
            broken = self.packet()
            del broken["facts"]["boundaries"][key]
            self.assertFalse(platform.color_boundaries_match(broken), key)
        for key, wrong in (("red", -2), ("alpha", True), ("blue", float("nan"))):
            broken = self.packet()
            broken["facts"]["boundaries"]["acceptedExtremes"][0][key] = wrong
            self.assertFalse(platform.color_boundaries_match(broken))
        for key, wrong in (("textEvents", True), ("textMeanMillis", -1),
                           ("pointerMaximumMillis", float("inf")), ("scope", "physical latency")):
            broken = self.packet()
            broken["facts"]["boundaries"]["callbackCosts"][key] = wrong
            self.assertFalse(platform.color_boundaries_match(broken))


class ColorPersistenceTests(unittest.TestCase):
    def packet(self, reopened=False):
        original = (0.1, 0x123456, "0x8012ab34")
        authored = (0.15, 0xabcdef, "0x44112233")
        loaded, saved = (authored, original) if reopened else (original, authored)
        facts = dict(reopened=reopened, stagesBeforeSave=0 if reopened else 3,
                     persistence="SAVED", application="NOT_REQUIRED",
                     loadedSourceSha256="a" * 64, savedSourceSha256="b" * 64,
                     savedRevision="sha256:" + "b" * 64)
        facts.update({k: True for k in ("loadedClean", "savedClean", "sameEditor",
                     "unselectedDataPreserved", "sourceUntouchedUntilSave", "schemaPreserved", "closed")})
        facts.update(zip(("loadedRed", "loadedPacked", "loadedHex"), loaded))
        facts.update(zip(("savedRed", "savedPacked", "savedHex"), saved))
        return dict(status="PASS", stage=14, facts=facts)

    def test_actual_save_and_reopened_restore_have_distinct_expected_values(self):
        for reopened in (False, True):
            value = self.packet(reopened)
            self.assertTrue(platform.color_persistence_match(value))
            wrong = dict(value, facts={**value["facts"], "reopened": not reopened})
            self.assertFalse(platform.color_persistence_match(wrong))

    def test_missing_owner_source_and_save_evidence_cannot_qualify(self):
        value = self.packet()
        for key in value["facts"]:
            with self.subTest(missing=key):
                facts = dict(value["facts"])
                del facts[key]
                self.assertFalse(platform.color_persistence_match({**value, "facts": facts}))
        for key, wrong in (("savedRed", 0.1), ("savedPacked", 0x123456),
                           ("savedHex", "0x11223344"), ("sameEditor", False),
                           ("sourceUntouchedUntilSave", False), ("loadedClean", False),
                           ("persistence", "UNKNOWN"), ("stagesBeforeSave", True),
                           ("savedRevision", "sha256:" + "a" * 64),
                           ("savedSourceSha256", "a" * 64)):
            with self.subTest(key=key):
                self.assertFalse(platform.color_persistence_match(
                    {**value, "facts": {**value["facts"], key: wrong}}))
        self.assertFalse(platform.color_persistence_match({**value, "status": "INCOMPLETE"}))


class ReportIsolationTests(unittest.TestCase):
    def test_early_window_setting_requires_owned_fresh_config(self):
        with tempfile.TemporaryDirectory() as temporary:
            fixture = Path(temporary) / "fixture"
            platform.create_fixture(fixture, "owned")
            with self.assertRaises(ValueError):
                platform.configure_early_window_fixture(fixture, "foreign")
            self.assertFalse((fixture / "config").exists())
            result = platform.configure_early_window_fixture(fixture, "owned")
            path = fixture / "config/fml.toml"
            self.assertEqual(path.read_text(), "earlyWindowControl = false\n")
            self.assertEqual(result["sha256"], hashlib.sha256(path.read_bytes()).hexdigest())
            path.write_text("retained native setting")
            with self.assertRaises(FileExistsError):
                platform.configure_early_window_fixture(fixture, "owned")
            self.assertEqual(path.read_text(), "retained native setting")

    def test_early_window_rejects_non_neoforge_client_before_effects(self):
        for client, loader in ((False, "neoforge"), (True, "fabric")):
            with (self.subTest(client=client, loader=loader),
                  patch.object(platform, "load_targets", return_value=[{
                      "project": "fixture", "loader": loader}]),
                  patch.object(platform, "create_fixture") as create,
                  patch.object(platform, "select_library") as select):
                with self.assertRaises(ValueError):
                    platform.run("fixture", None, 1, client=client, early_window_off=True)
                create.assert_not_called()
                select.assert_not_called()

    def test_existing_explicit_report_tree_refuses_before_fixture_creation(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            reports = root / "retained"
            selected = reports / "neoforge-1_21_1/minimum/dedicated"
            selected.mkdir(parents=True)
            witness = selected / "result.json"
            witness.write_bytes(b"retained native failure")
            with (patch.object(platform, "ROOT", root),
                  patch.object(platform, "load_targets", return_value=[{
                      "project": "neoforge-1_21_1", "loaderVersion": "21.1.265"}]),
                  patch.object(platform, "select_library"),
                  patch.object(platform, "create_fixture") as create):
                with self.assertRaises(FileExistsError):
                    platform.run("neoforge-1_21_1", None, 1, report_root=reports)
                create.assert_not_called()
            self.assertEqual(witness.read_bytes(), b"retained native failure")


class EmptyQueryFeedbackTests(unittest.TestCase):
    def test_thumb_requires_current_capture_release_and_unchanged_owner_source(self):
        value = dict(downHandled=True, capturedAfterDown=True, capturedAfterFrames=True,
                     dragHandled=True, capturedAfterDrag=True, releasedOutside=True,
                     sameList=True, sameDraft=True, activeUnchanged=True, noSourceWork=True,
                     postReleaseDragHandled=False, anchor="fixture:profile_001")
        self.assertTrue(platform.query_thumb_match(value))
        for k in value:
            replacement = "fixture:profile_000" if k == "anchor" else not value[k]
            with self.subTest(key=k):
                self.assertFalse(platform.query_thumb_match({**value, k: replacement}))

    def test_wheel_requires_child_viewport_movement_without_parent_or_draft_source_changes(self):
        value = dict(handled=True, sameList=True, sameDraft=True, activeUnchanged=True,
                     noSourceWork=True, beforeY=50, afterY=50, anchor="fixture:profile_001")
        self.assertTrue(platform.query_wheel_match(value))
        for key, wrong in (("handled", False), ("sameList", False), ("sameDraft", False),
                           ("activeUnchanged", False), ("noSourceWork", False),
                           ("afterY", 30), ("beforeY", True), ("anchor", "fixture:profile_000")):
            with self.subTest(key=key):
                self.assertFalse(platform.query_wheel_match({**value, key: wrong}))

    def test_requires_completed_exhausted_disabled_native_list_and_current_guidance(self):
        value = dict(source="READY", searching="READY", choices=0, after=False,
                     available=False, nativeListActive=False, code="reference.no_choices",
                     reason="No matching choices. Change the search.",
                     reading="Available profiles. No matching choices. Change the search.")
        self.assertTrue(platform.empty_query_feedback_match(value))
        for key, wrong in (("searching", "RUNNING"), ("source", "UNAVAILABLE"),
                           ("choices", 1), ("after", True), ("available", True),
                           ("nativeListActive", True), ("code", "other"),
                           ("reason", "Wait for available choices or change the search."),
                           ("reading", value["reading"] + " Wait for available choices")):
            with self.subTest(key=key):
                self.assertFalse(platform.empty_query_feedback_match({**value, key: wrong}))


class ReviewVisibilityTests(unittest.TestCase):
    @staticmethod
    def packet():
        rows = []
        frames = {}
        names = [f"platform-field-disclosure-{i}-{phase}.png" for i in range(4)
                 for phase in ("expanded", "collapsed")]
        names.append("platform-field-disclosure-repaired.png")
        for i in range(4):
            name = f"platform-field-disclosure-review-{i}.png"
            names.append(name)
            bounds = dict(x=10, y=20, width=120, height=9)
            clip = dict(x=0, y=10, width=300, height=100)
            rows.append(dict(index=i, language="en_us" if i < 2 else "de_de",
                             actualScale=2 if i % 2 == 0 else 3,
                             guiWidth=320, guiHeight=180, requestedAfterFrame=100,
                             nativeTabs=3, nativeScrolls=0, focused=True, sameOwner=True,
                             sameDraft=True, sourceUnchanged=True, error="Invalid ID.",
                             controlNarration="Go to field", capture=name,
                             control=dict(x=10, y=40, width=80, height=20),
                             wrap=dict(x=10, y=20, width=120, lines=1, frame=102,
                                       bounds=bounds, clip=clip),
                             glyphLines=[dict(line=0, text="Invalid ID.", frame=102,
                                              bounds=dict(x=10, y=20, width=60, height=9), clip=clip)]))
            frames[name] = dict(requestedAfterFrame=102, capturedAfterFrame=106,
                                screen="design.inherent.reform.minecraft.client.ReviewScreen")
        return dict(status="PASS", reviewGeometryVersion=1, observations=dict(error="Invalid ID."),
                    reviewGeometry=rows, captureFrames=frames,
                    captures=[dict(file="first-" + n, sha256="a" * 64) for n in names])

    def test_requires_actual_review_lines_and_each_environment(self):
        import copy
        value = self.packet()
        self.assertTrue(platform.field_review_geometry_match(value))
        self.assertFalse(platform.field_review_geometry_match(dict(status="PASS", reviewCauseVisible=True)))
        for key, wrong in (("focused", False), ("sameOwner", False), ("sameDraft", False),
                           ("sourceUnchanged", False), ("actualScale", 3), ("nativeTabs", True),
                           ("language", "de_de"), ("error", "Different cause")):
            bad = copy.deepcopy(value)
            bad["reviewGeometry"][0][key] = wrong
            with self.subTest(key=key):
                self.assertFalse(platform.field_review_geometry_match(bad))
        self.assertFalse(platform.field_review_geometry_match({**value, "reviewGeometry": value["reviewGeometry"][:-1]}))

    def test_rejects_clipped_stale_missing_or_truncated_diagnostic_glyphs(self):
        import copy
        value = self.packet()
        for key, wrong in (("text", "Invalid"), ("frame", 100), ("line", 1),
                           ("bounds", dict(x=10, y=20, width=301, height=9))):
            bad = copy.deepcopy(value)
            bad["reviewGeometry"][0]["glyphLines"][0][key] = wrong
            with self.subTest(key=key):
                self.assertFalse(platform.field_review_geometry_match(bad))
        for key in ("wrap", "glyphLines", "control"):
            bad = copy.deepcopy(value)
            del bad["reviewGeometry"][0][key]
            self.assertFalse(platform.field_review_geometry_match(bad))

    def test_rejects_uncaptured_or_wrong_screen_or_unsettled_review(self):
        import copy
        value = self.packet()
        for key, wrong in (("screen", "SettingsScreen"), ("requestedAfterFrame", 101),
                           ("capturedAfterFrame", 103)):
            bad = copy.deepcopy(value)
            bad["captureFrames"]["platform-field-disclosure-review-0.png"][key] = wrong
            self.assertFalse(platform.field_review_geometry_match(bad))
        self.assertFalse(platform.field_review_geometry_match({**value, "captures": value["captures"][:-1]}))


class ReviewNavigationTests(unittest.TestCase):
    @staticmethod
    def packet():
        value = ReviewVisibilityTests.packet()
        value.update(reviewNavigationVersion=1, reviewNavigationTarget="block", reviewNavigation=[])
        for i in range(4):
            name = f"platform-field-disclosure-navigation-{i}.png"
            before = [dict(**{"class": "design.inherent.reform.minecraft.client.ReviewScreen"}, identity=1),
                      dict(**{"class": "net.minecraft.client.gui.components.Button"}, identity=2,
                           caption="Go to field")]
            after = [dict(**{"class": "design.inherent.reform.minecraft.client.SettingsScreen"}, identity=3),
                     dict(**{"class": "net.minecraft.client.gui.components.Button"}, identity=4,
                          caption="Show Model profile ID")]
            value["reviewNavigation"].append(dict(
                index=i, language="en_us" if i < 2 else "de_de", actualScale=2 if i % 2 == 0 else 3,
                targetField="block", nativeTabs=6, beforeFocusMatched=True, beforeContained=True,
                afterFocusMatched=True, afterContained=True, afterCaptureFocusMatched=True,
                sameOwner=True, sameDraft=True, sourceUnchanged=True, collapsed=True,
                returnRefused=False, raw="bad id", enterHandled=True, neutralCounter=True,
                expectedCounter="Page 1 of 1 · Diagnostics: 1",
                reviewReading="Page 1 of 1 · Diagnostics: 1", requestedAfterFrame=100, frame=104,
                beforePath=before, afterPath=after, afterCapturedPath=after,
                beforeTargetIdentity=2, afterTargetIdentity=4, afterCaptureTargetIdentity=4,
                goToCaption="Go to field", triggerCaption="Show Model profile ID",
                capture=name, afterCaptureFrame=108))
            value["captureFrames"][name] = dict(
                requestedAfterFrame=104, capturedAfterFrame=108,
                screen="design.inherent.reform.minecraft.client.SettingsScreen")
            value["captures"].append(dict(file="first-" + name, sha256="b" * 64))
        return value

    def test_requires_original_native_focus_paths_and_live_return(self):
        import copy
        value = self.packet()
        self.assertTrue(platform.field_review_geometry_match(value))
        self.assertTrue(platform.field_review_navigation_match(value))
        for key, wrong in (("beforeFocusMatched", False), ("afterFocusMatched", False),
                           ("afterCaptureFocusMatched", False), ("sameOwner", False),
                           ("sameDraft", False), ("sourceUnchanged", False), ("returnRefused", True),
                           ("collapsed", False), ("raw", "stone"), ("targetField", "resource")):
            bad = copy.deepcopy(value)
            bad["reviewNavigation"][0][key] = wrong
            self.assertFalse(platform.field_review_navigation_match(bad), key)
        bad = copy.deepcopy(value)
        bad["reviewNavigation"][0]["afterPath"][-1]["identity"] = 999
        self.assertFalse(platform.field_review_navigation_match(bad))

    def test_rejects_wrong_or_stale_return_capture(self):
        import copy
        value = self.packet()
        for key, wrong in (("screen", "design.inherent.reform.minecraft.client.ReviewScreen"),
                           ("capturedAfterFrame", 105), ("requestedAfterFrame", 103)):
            bad = copy.deepcopy(value)
            bad["captureFrames"]["platform-field-disclosure-navigation-0.png"][key] = wrong
            self.assertFalse(platform.field_review_navigation_match(bad), key)
        bad = copy.deepcopy(value)
        bad["reviewNavigation"][0]["afterCaptureFrame"] = 107
        self.assertFalse(platform.field_review_navigation_match(bad))

    def test_baseline_copy_exception_never_waives_navigation(self):
        import copy
        value = self.packet()
        for row in value["reviewNavigation"]:
            row.update(neutralCounter=False, reviewReading="Page 1 of 1 · 1 diagnostics")
        self.assertFalse(platform.field_review_navigation_match(value))
        self.assertTrue(platform.field_review_navigation_match(value, require_neutral_counter=False))
        bad = copy.deepcopy(value)
        bad["reviewNavigation"][0]["afterCaptureFocusMatched"] = False
        self.assertFalse(platform.field_review_navigation_match(bad, require_neutral_counter=False))
        self.assertFalse(platform.field_review_navigation_match(value, require_neutral_counter=None))


class PreviewKeyboardTests(unittest.TestCase):
    @staticmethod
    def packet():
        rows = []
        for phase, prepares in (("IDLE", 0), ("READY", 1), ("PREPARING", 2), ("CANCELLED", 2)):
            for size in ("regular", "compact"):
                for target in ("Subject preview", "Cancel preparation" if phase == "PREPARING" else "Prepare preview"):
                    rows.append(dict(phase=phase, size=size, target=target, prepares=prepares,
                                     focused=True, contained=True, tabs=7, frame=100,
                                     bounds=[20, 40, 100, 48], narration=target,
                                     windowWidth=960 if size == "regular" else 854,
                                     windowHeight=720 if size == "regular" else 480,
                                     guiWidth=480, guiHeight=360,
                                     configuredGuiScale=2, rasterGuiScale=2.0,
                                     draws=0 if phase == "IDLE" else 2,
                                     rootNarration="Original preview status"))
        names = [f"platform-preview-keyboard-{phase}-{size}.png"
                 for phase in ("idle", "ready", "preparing", "cancelled") for size in range(2)]
        return dict(status="PASS", passed=True, sourceUnchanged=True, scopesRetired=True,
                    prepares=2, inputBytes=0, nativeBytes=0, sceneBytes=0, samples=rows,
                    captures=[dict(file="first-" + n, sha256="a" * 64) for n in names],
                    captureFrames={n: dict(requestedAfterFrame=100, capturedAfterFrame=104) for n in names})

    def test_requires_both_sizes_each_phase_and_actual_focused_revealed_target(self):
        import copy
        value = self.packet()
        self.assertTrue(platform.preview_keyboard_match(value))
        for key, wrong in (("focused", False), ("contained", False), ("narration", "Other"),
                           ("prepares", 3), ("tabs", True), ("bounds", [0, 0, 100, 0]),
                           ("windowWidth", 854), ("configuredGuiScale", True), ("rasterGuiScale", 1)):
            bad = copy.deepcopy(value)
            bad["samples"][0][key] = wrong
            with self.subTest(key=key):
                self.assertFalse(platform.preview_keyboard_match(bad))
        for rows in (value["samples"][:-1], value["samples"] + [value["samples"][0]]):
            self.assertFalse(platform.preview_keyboard_match({**value, "samples": rows}))
        self.assertFalse(platform.preview_keyboard_match({**value, "nativeBytes": 1}))
        self.assertFalse(platform.preview_keyboard_match({**value, "captures": list(value["captureFrames"])}))
        self.assertFalse(platform.preview_keyboard_match({**value, "captures": value["captures"][:-1]}))
        bad = copy.deepcopy(value)
        next(iter(bad["captureFrames"].values()))["capturedAfterFrame"] = 101
        self.assertFalse(platform.preview_keyboard_match(bad))


class LatePreviewReadTests(unittest.TestCase):
    @staticmethod
    def sample():
        return dict(producedBeforeWithdrawal=True, cancelledBeforeDelivery=True,
                    returnedLateResult=True, sameAttempt=True, sameDraft=True,
                    restoreDidNotPrepare=True, inputBytesHeld=600, chargedBeforeDelivery=600,
                    drawsBefore=8, drawsAfter=8, nativeBeforeDelivery=0,
                    outputBeforeDelivery=0, inputAfterDrain=0, nativeAfterDrain=0,
                    outputAfterDrain=0, resultState="CANCELLED")

    def test_requires_actual_late_return_and_charge_until_delivery_without_publication(self):
        value = self.sample()
        self.assertTrue(platform.late_preview_read_match(value))
        for key, wrong in (("producedBeforeWithdrawal", False),
                           ("cancelledBeforeDelivery", False), ("returnedLateResult", False),
                           ("sameAttempt", False), ("sameDraft", False),
                           ("restoreDidNotPrepare", False), ("inputBytesHeld", 0),
                           ("chargedBeforeDelivery", 500), ("drawsAfter", 9),
                           ("drawsBefore", True), ("resultState", "READY")):
            with self.subTest(key=key):
                self.assertFalse(platform.late_preview_read_match({**value, key: wrong}))
        for key in ("nativeBeforeDelivery", "outputBeforeDelivery", "inputAfterDrain",
                    "nativeAfterDrain", "outputAfterDrain"):
            with self.subTest(key=key):
                self.assertFalse(platform.late_preview_read_match({**value, key: 1}))


class OptionalAdmissionTests(unittest.TestCase):
    def test_recipe_mod_version_uses_exact_verified_loader_metadata(self):
        for loader, name, payload, expected in [
                ("neoforge", "META-INF/neoforge.mods.toml",
                 '[[mods]]\nmodId="emi"\nversion="1.1.24+1.21.1+neoforge"\n', "1.1.24+1.21.1+neoforge"),
                ("fabric", "fabric.mod.json", json.dumps({"id": "emi", "version": "1.1.24+1.21.1"}),
                 "1.1.24+1.21.1")]:
            with self.subTest(loader=loader), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                archive = root / "viewer.jar"
                with zipfile.ZipFile(archive, "w") as output:
                    output.writestr(name, payload)
                original = {"path": "viewer.jar", "version": "1.1.24+1.21.1",
                            "sha256": hashlib.sha256(archive.read_bytes()).hexdigest()}
                with patch.object(platform, "ROOT", root):
                    self.assertEqual(platform.recipe_mod_version(original, "emi", loader), expected)
                    original["sha256"] = "0" * 64
                    with self.assertRaisesRegex(ValueError, "verified original"):
                        platform.recipe_mod_version(original, "emi", loader)

    def test_recipe_mod_version_refuses_wrong_ambiguous_or_symbolic_identity(self):
        for payload in ('[[mods]]\nmodId="other"\nversion="1"\n',
                        '[[mods]]\nmodId="emi"\nversion="${file.jarVersion}"\n',
                        '[[mods]]\nmodId="emi"\nversion="1"\n[[mods]]\nmodId="emi"\nversion="2"\n'):
            with self.subTest(payload=payload), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                archive = root / "viewer.jar"
                with zipfile.ZipFile(archive, "w") as output:
                    output.writestr("META-INF/neoforge.mods.toml", payload)
                original = {"path": "viewer.jar", "sha256": hashlib.sha256(archive.read_bytes()).hexdigest()}
                with patch.object(platform, "ROOT", root), self.assertRaisesRegex(ValueError, "one literal matching"):
                    platform.recipe_mod_version(original, "emi", "neoforge")

    def test_recipe_mod_version_refuses_missing_or_oversized_metadata(self):
        for name, payload in [("wrong.toml", "missing"), ("fabric.mod.json", " " * (256 * 1024 + 1))]:
            with self.subTest(name=name), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                archive = root / "viewer.jar"
                with zipfile.ZipFile(archive, "w") as output:
                    output.writestr(name, payload)
                original = {"path": "viewer.jar", "sha256": hashlib.sha256(archive.read_bytes()).hexdigest()}
                with patch.object(platform, "ROOT", root), self.assertRaisesRegex(ValueError, "exceeds its bound"):
                    platform.recipe_mod_version(original, "emi", "fabric")

    def test_recipe_original_refuses_dangling_link_before_network_or_write(self):
        with tempfile.TemporaryDirectory() as temporary, patch.object(platform.urllib.request, "urlopen") as network:
            root = Path(temporary)
            cached = root / ".cache/recipe-viewers/config-1.jar"
            cached.parent.mkdir(parents=True)
            outside = root / "must-not-write"
            cached.symlink_to(outside)
            with patch.object(platform, "ROOT", root), self.assertRaisesRegex(ValueError, "bounded original"):
                platform.recipe_original("config", "1", "https://example.invalid/config.jar")
            self.assertFalse(outside.exists())
            network.assert_not_called()

    def test_recipe_original_reuses_exact_nonempty_input_and_refuses_empty(self):
        with tempfile.TemporaryDirectory() as temporary, patch.object(platform.urllib.request, "urlopen") as network:
            root = Path(temporary)
            cached = root / ".cache/recipe-viewers/config-1.jar"
            cached.parent.mkdir(parents=True)
            cached.write_bytes(b"actual companion")
            with patch.object(platform, "ROOT", root):
                value = platform.recipe_original("config", "1", "https://example.invalid/config.jar")
                self.assertEqual(value["sha256"], hashlib.sha256(b"actual companion").hexdigest())
                cached.write_bytes(b"")
                with self.assertRaisesRegex(ValueError, "bounded original"):
                    platform.recipe_original("config", "1", "https://example.invalid/config.jar")
            network.assert_not_called()

    def test_recipe_viewer_floor_is_a_separate_exact_input(self):
        target = {"jeiVersion": "19.76.1.481", "jeiMinimumVersion": "19.71.0.470", "emiVersion": "1.1.24"}
        self.assertEqual(platform.recipe_viewer_version(target, "jei"), "19.76.1.481")
        self.assertEqual(platform.recipe_viewer_version(target, "jei", True), "19.71.0.470")
        self.assertEqual(platform.recipe_viewer_version(target, "emi", True), "1.1.24")
        with self.assertRaisesRegex(ValueError, "No declared recipe viewer input"):
            platform.recipe_viewer_version({"jeiVersion": "31.23.0.130"}, "jei", True)

    def test_undeclared_or_unrelated_viewer_floor_refuses_before_resolution(self):
        for target, options in [
                ("neoforge-1_21_1", {}),
                ("neoforge-1_21_1", {"client": True, "native_recipe_client": True, "recipe_viewer": "emi"}),
                ("fabric-26_3", {"client": True, "recipe_links_client": True, "recipe_viewer": "jei"})]:
            with self.subTest(target=target, options=options), patch.object(platform, "select_library") as resolve:
                with self.assertRaises(ValueError):
                    platform.run(target, None, 1, minimum_recipe_viewer=True, **options)
                resolve.assert_not_called()

    def test_cli_accepts_recovery_facts_and_gesture_modes_and_refuses_unknown(self):
        for scene, expected in [("workflow-recovery", 0), ("setting-facts", 0),
                                ("gestures-field", 0), ("caller-gestures", 0), ("not-a-scene", 2)]:
            with self.subTest(scene=scene):
                result = subprocess.run(
                    [sys.executable, str(Path(platform.__file__).resolve()),
                     "--isolated-scene", scene, "--target", "neoforge-1_21_1", "--help"],
                    capture_output=True, text=True, timeout=5)
                self.assertEqual(result.returncode, expected, result.stderr)

    def test_isolated_scene_refuses_unknown_or_mixed_scope_before_resolution(self):
        for scene, options in [("caller-gestures", {}),
                               ("caller-gestures", {"client": True, "workspace_client": True}),
                               ("unknown", {"client": True}), ("gestures", {}), ("gestures-field", {}),
                               ("gestures-field", {"client": True, "workspace_client": True}),
                               ("gestures", {"client": True, "workspace_client": True}), ("operations", {}),
                               ("operations", {"client": True, "workspace_client": True}),
                               ("operations", {"client": True, "recipe_viewer": "jei"}),
                               ("captions", {}), ("captions", {"client": True, "workspace_client": True}),
                               ("references", {}), ("references", {"client": True, "workspace_client": True}),
                               ("entries", {}), ("entries", {"client": True, "workspace_client": True}),
                               ("batches", {}), ("batches", {"client": True, "workspace_client": True}),
                               ("components", {}), ("components", {"client": True, "workspace_client": True})]:
            with self.subTest(scene=scene, options=options), patch.object(platform, "select_library") as resolve:
                with self.assertRaisesRegex(ValueError, "separate admitted isolated"):
                    platform.run("neoforge-1_21_1", None, 1, isolated_scene=scene, **options)
                resolve.assert_not_called()

    def test_native_recipe_context_requires_separate_declared_target(self):
        for target, options in [("fabric-26_3", {"client": True, "native_recipe_client": True, "recipe_viewer": "emi"}),
                                ("neoforge-1_21_1", {"native_recipe_client": True}),
                                ("neoforge-1_21_1", {"client": True, "native_recipe_client": True, "world_client": True})]:
            with self.subTest(target=target, options=options), patch.object(platform, "select_library") as resolve:
                with self.assertRaises(ValueError):
                    platform.run(target, None, 1, **options)
                resolve.assert_not_called()

    def test_recipe_links_require_separate_client_before_resolving_inputs(self):
        for options in [{}, {"client": True, "world_client": True},
                        {"client": True, "authoring_client": True}]:
            with self.subTest(options=options), patch.object(platform, "select_library") as resolve:
                with self.assertRaisesRegex(ValueError, "Recipe links require their own"):
                    platform.run("neoforge-1_21_1", None, 1, recipe_links_client=True, **options)
                resolve.assert_not_called()

    def test_viewer_cannot_be_added_to_unrelated_client_scenario(self):
        with patch.object(platform, "select_library") as resolve:
            with self.assertRaisesRegex(ValueError, "requires its own declared recipe client target"):
                platform.run("neoforge-1_21_1", None, 1, client=True, workspace_client=True, recipe_viewer="jei")
            resolve.assert_not_called()

    def test_dual_viewers_require_declared_native_container_target(self):
        for target, options in [("fabric-26_3", {"client": True, "native_recipe_client": True}),
                                ("neoforge-1_21_1", {"client": True, "recipe_links_client": True}),
                                ("neoforge-1_21_1", {})]:
            with self.subTest(target=target, options=options), patch.object(platform, "select_library") as resolve:
                with self.assertRaises(ValueError):
                    platform.run(target, None, 1, recipe_viewer="both", **options)
                resolve.assert_not_called()

    def test_workspace_requires_its_own_client_scenario(self):
        for options in [{}, {"client": True, "world_client": True},
                        {"client": True, "recipe_client": True},
                        {"client": True, "authoring_client": True},
                        {"client": True, "chooser_client": True},
                        {"client": True, "command_client": True}]:
            with self.subTest(options=options), patch.object(platform, "select_library") as resolve:
                with self.assertRaisesRegex(ValueError, "separate native client scenario"):
                    platform.run("fabric-26_3", None, 1, workspace_client=True, **options)
                resolve.assert_not_called()

    def test_workflow_requires_its_own_client_scenario(self):
        for options in [{}, {"client": True, "world_client": True},
                        {"client": True, "recipe_client": True},
                        {"client": True, "authoring_client": True},
                        {"client": True, "chooser_client": True},
                        {"client": True, "command_client": True},
                        {"client": True, "workspace_client": True}]:
            with self.subTest(options=options), patch.object(platform, "select_library") as resolve:
                with self.assertRaisesRegex(ValueError, "separate native client scenario"):
                    platform.run("fabric-26_3", None, 1, workflow_client=True, **options)
                resolve.assert_not_called()

    def test_connector_refuses_undeclared_targets_or_client_before_resolution(self):
        for target, client in [("fabric-1_21_1", False), ("fabric-26_3", False),
                               ("neoforge-26_3", False), ("neoforge-1_21_1", True)]:
            with self.subTest(target=target, client=client), patch.object(platform, "select_library") as resolve:
                with self.assertRaisesRegex(ValueError, "declared dedicated NeoForge target"):
                    platform.run(target, None, 1, client=client, connector=True)
                resolve.assert_not_called()

    def test_client_commands_require_their_own_native_client_scenario(self):
        for options in [{}, {"client": True, "world_client": True},
                        {"client": True, "recipe_client": True},
                        {"client": True, "authoring_client": True},
                        {"client": True, "chooser_client": True}]:
            with self.subTest(options=options), patch.object(platform, "select_library") as resolve:
                with self.assertRaisesRegex(ValueError, "separate native client scenario"):
                    platform.run("fabric-26_3", None, 1, command_client=True, **options)
                resolve.assert_not_called()


class CaptureRetentionTests(unittest.TestCase):
    def test_complete_declared_workspace_roles_survive_retention(self):
        names = sorted(platform.WORKSPACE_CAPTURES)
        self.assertIn("platform-operation-close-pending.png", names)
        self.assertIn("platform-operation-close-terminal.png", names)
        with tempfile.TemporaryDirectory() as directory:
            fixture, reports = Path(directory) / "fixture", Path(directory) / "reports"
            fixture.mkdir()
            reports.mkdir()
            for name in names:
                (fixture / name).write_bytes(name.encode())
            kept = retain_captures(fixture, reports, names, platform.WORKSPACE_CAPTURES, False)
            self.assertEqual(["first-" + name for name in names], [item["file"] for item in kept])
            for item, name in zip(kept, names):
                self.assertEqual((fixture / name).read_bytes(), (reports / item["file"]).read_bytes())
            with self.assertRaises(ValueError):
                retain_captures(fixture, reports, [names[0], names[0]],
                                platform.WORKSPACE_CAPTURES, True)

    def test_scoped_theme_capture_roles_are_complete_and_owned(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            for name in platform.SCOPED_THEME_CAPTURES:
                (fixture / name).write_bytes(b"capture identity stand-in")
            for reopen in (False, True):
                kept = retain_captures(fixture, reports, sorted(platform.SCOPED_THEME_CAPTURES), platform.SCOPED_THEME_CAPTURES, reopen)
                self.assertEqual(6, len(kept))
            (fixture / "foreign.png").write_bytes(b"not this scene")
            with self.assertRaises(ValueError):
                retain_captures(fixture, reports, ["foreign.png"], platform.SCOPED_THEME_CAPTURES, False)

    def test_picker_return_capture_is_retained_but_unknown_roles_refuse(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            name = "platform-pickers-task-returned.png"
            (fixture / name).write_bytes(b"owned native return pixels")
            for reopen in [False, True]:
                kept = retain_captures(fixture, reports, [name], platform.PICKER_CAPTURES, reopen)
                self.assertEqual(1, len(kept))
                self.assertEqual((fixture / name).read_bytes(), (reports / kept[0]["file"]).read_bytes())
            with self.assertRaisesRegex(ValueError, "Unrecognized native capture"):
                retain_captures(fixture, reports, ["platform-pickers-foreign.png"], platform.PICKER_CAPTURES, False)

    def test_authoring_retains_its_embedded_workflow_graphics_only(self):
        names = ["platform-form-graphic-texture.png", "platform-form-graphic-layers.png",
                 "platform-form-graphic-orbit.png"]
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            for name in names:
                (fixture / name).write_bytes(name.encode())
            kept = retain_captures(fixture, reports, names, platform.AUTHORING_CAPTURES, False)
            self.assertEqual(["first-" + name for name in names], [item["file"] for item in kept])
            with self.assertRaisesRegex(ValueError, "Unrecognized native capture"):
                retain_captures(fixture, reports, ["platform-form-graphic-foreign.png"],
                                platform.AUTHORING_CAPTURES, False)

    def test_workspace_sprite_capture_roles_are_bounded_and_retained(self):
        import tools.native_platform_probe as platform
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            names = ["platform-loaded-sprite-gui.png", "platform-loaded-sprite-block.png", "platform-loaded-sprite-before-prepare.png", "platform-loaded-sprite-before-draw.png"]
            for name in names:
                (fixture / name).write_bytes(b"fixture native pixels")
            for reopen in [False, True]:
                kept = retain_captures(fixture, reports, names, platform.WORKSPACE_CAPTURES, reopen)
                self.assertEqual(len(kept), 4)
                self.assertTrue(all((reports / entry["file"]).is_file() for entry in kept))
            with self.assertRaisesRegex(ValueError, "Unrecognized native capture"):
                retain_captures(fixture, reports, ["platform-loaded-sprite-foreign.png"], platform.WORKSPACE_CAPTURES, False)

    def test_workspace_item_capture_roles_are_bounded_and_retained(self):
        import tools.native_platform_probe as platform
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            names = ["platform-loaded-item-stone.png", "platform-loaded-item-stone-orbit.png",
                     "platform-loaded-item-1.png", "platform-loaded-item-2.png",
                     "platform-loaded-item-small.png", "platform-loaded-item-returned.png"]
            for name in names:
                (fixture / name).write_bytes(b"actual item capture stand-in")
            for reopen in [False, True]:
                kept = retain_captures(fixture, reports, names, platform.WORKSPACE_CAPTURES, reopen)
                self.assertEqual(len(kept), len(names))
                for source, saved in zip(names, kept):
                    self.assertEqual((fixture / source).read_bytes(), (reports / saved["file"]).read_bytes())
            with self.assertRaisesRegex(ValueError, "Unrecognized native capture"):
                retain_captures(fixture, reports, ["platform-loaded-item-foreign.png"],
                                platform.WORKSPACE_CAPTURES, False)

    def test_checked_capture_is_retained_and_hashed_for_each_boot(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            name, content = "preview.png", b"native screenshot"
            (fixture / name).write_bytes(content)
            for reopen, prefix in [(False, "first-"), (True, "reopen-")]:
                kept = retain_captures(fixture, reports, [name], {name}, reopen)
                self.assertEqual([{"file": prefix + name,
                                   "sha256": hashlib.sha256(content).hexdigest()}], kept)
                self.assertEqual(content, (reports / (prefix + name)).read_bytes())

    def test_pending_inspection_capture_retains_exact_owned_name_only(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            name = "platform-preview-waiting-inspection.png"
            (fixture / name).write_bytes(b"actual owned waiting capture")
            for reopened, prefix in ((False, "first-"), (True, "reopen-")):
                kept = retain_captures(fixture, reports, [name], platform.PREVIEW_CAPTURES, reopened)
                self.assertEqual(kept[0]["file"], prefix + name)
                self.assertEqual((reports / (prefix + name)).read_bytes(), (fixture / name).read_bytes())
            for refused in ("platform-preview-waiting-foreign.png", "../" + name):
                with self.subTest(refused=refused), self.assertRaisesRegex(ValueError, "Unrecognized native capture"):
                    retain_captures(fixture, reports, [refused], platform.PREVIEW_CAPTURES, False)
            with self.assertRaisesRegex(ValueError, "Duplicate native capture"):
                retain_captures(fixture, reports, [name, name], platform.PREVIEW_CAPTURES, False)

    def test_actual_report_survives_later_capture_refusal(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            raw = fixture / "platform-report.json"
            raw.write_bytes(b'{"status":"PASS","workspace":{"captures":["unknown.png"]}}')
            saved = retain_native_report(raw, reports, False)
            with self.assertRaisesRegex(ValueError, "Unrecognized native capture"):
                retain_captures(fixture, reports, ["unknown.png"], {"expected.png"}, False)
            self.assertEqual(raw.read_bytes(), (reports / saved["file"]).read_bytes())
            self.assertEqual(hashlib.sha256(raw.read_bytes()).hexdigest(), saved["sha256"])

    def test_raw_retention_preserves_malformed_payload_without_qualifying_it(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            raw = root / "raw.json"
            raw.write_bytes(b'{malformed')
            saved = retain_native_report(raw, root, True)
            self.assertEqual("reopen-native.json", saved["file"])
            self.assertEqual(raw.read_bytes(), (root / saved["file"]).read_bytes())
            self.assertIsNone(retain_native_report(root / "absent.json", root, False))

    def test_scene_failure_payload_survives_capture_admission_error(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            raw = root / "platform-scene-failure.json"
            content = b'{"status":"FAIL","failure":"exact native failure","captures":["foreign.png"]}'
            raw.write_bytes(content)
            saved = retain_native_report(raw, root, False, "scene-failure")
            self.assertEqual("first-scene-failure.json", saved["file"])
            with self.assertRaisesRegex(ValueError, "Unrecognized native capture"):
                retain_captures(root, root, ["foreign.png"], set(), False)
            self.assertEqual(content, (root / saved["file"]).read_bytes())
            self.assertEqual(hashlib.sha256(content).hexdigest(), saved["sha256"])
            with self.assertRaisesRegex(ValueError, "Unrecognized native report role"):
                retain_native_report(raw, root, False, "../outside")

    def test_foreign_or_unbounded_capture_list_is_refused(self):
        for names in [None, "preview.png", ["preview.png"] * 65,
                      ["../foreign.png"], ["unrequested.png"], [None]]:
            with self.subTest(names=names), self.assertRaises(ValueError):
                retain_captures(Path("absent"), Path("absent"), names, {"preview.png"}, False)

    def test_missing_symlink_and_oversized_capture_are_refused(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            fixture, reports = root / "fixture", root / "reports"
            fixture.mkdir()
            reports.mkdir()
            (root / "foreign.png").write_bytes(b"foreign")
            (fixture / "symlink.png").symlink_to(root / "foreign.png")
            with (fixture / "large.png").open("wb") as output:
                output.truncate(8 * 1024 * 1024 + 1)
            for name in ["missing.png", "symlink.png", "large.png"]:
                with self.subTest(name=name), self.assertRaises(ValueError):
                    retain_captures(fixture, reports, [name], {name}, False)
            self.assertEqual([], list(reports.iterdir()))


class NativeUnloadRetentionTests(unittest.TestCase):
    def test_bounded_unload_observations_are_retained_for_each_boot(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            raw = root / "unload.json"
            raw.write_text('{"samples": [{"generationRefCount": 1}]}')
            reports = root / "reports"
            reports.mkdir()
            for reopen, prefix in [(False, "first"), (True, "reopen")]:
                retained = retain_native_report(raw, reports, reopen, "native-unload")
                self.assertEqual(retained["file"], prefix + "-native-unload.json")
                copied = reports / retained["file"]
                self.assertEqual(raw.read_bytes(), copied.read_bytes())
                self.assertEqual(retained["sha256"], hashlib.sha256(copied.read_bytes()).hexdigest())


class RuntimeArtifactRetentionTests(unittest.TestCase):
    def fixture(self, root):
        source = root / "actual.jar"
        source.write_bytes(b"measured-runtime-archive")
        digest = hashlib.sha256(source.read_bytes()).hexdigest()
        return source, {"runtimeArtifacts": {"reform": {
            "path": str(source), "bytes": source.stat().st_size, "sha256": digest}}}

    def test_actual_archive_is_copied_once_and_rehashed(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source, native = self.fixture(root)
            first = platform.retain_runtime_artifacts(native, root / "store")
            copy = Path(first["reform"]["path"])
            self.assertEqual(copy.read_bytes(), source.read_bytes())
            before = copy.stat().st_mtime_ns
            self.assertEqual(first, platform.retain_runtime_artifacts(native, root / "store"))
            self.assertEqual(copy.stat().st_mtime_ns, before)

    def test_changed_archive_cannot_pass_its_earlier_observation(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source, native = self.fixture(root)
            source.write_bytes(b"different-runtime-input!")
            with self.assertRaisesRegex(ValueError, "differs from its native observation"):
                platform.retain_runtime_artifacts(native, root / "store")

    def test_corrupt_existing_copy_is_not_overwritten_or_accepted(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source, native = self.fixture(root)
            first = platform.retain_runtime_artifacts(native, root / "store")
            copy = Path(first["reform"]["path"])
            copy.write_bytes(b"corrupt")
            with self.assertRaisesRegex(ValueError, "Retained runtime archive differs"):
                platform.retain_runtime_artifacts(native, root / "store")
            self.assertEqual(copy.read_bytes(), b"corrupt")

    def test_symlink_is_not_used_as_actual_runtime_archive(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source, native = self.fixture(root)
            alias = root / "alias.jar"
            alias.symlink_to(source)
            native["runtimeArtifacts"]["reform"]["path"] = str(alias)
            with self.assertRaisesRegex(ValueError, "differs from its native observation"):
                platform.retain_runtime_artifacts(native, root / "store")


class PlatformOutcomeTests(unittest.TestCase):
    @staticmethod
    def held_stops():
        return [{"status": "PASS", "phase": phase, "writes": writes,
                 "savedDistance": distance, "closedBeforeRelease": True,
                 "queuedRepliesOnly": True, "outstandingCalls": 0,
                 "editorReportValid": False, "receiptPresent": bool(writes),
                 **({"persistence": "SAVED", "application": "UNAVAILABLE",
                     "privateObservationPresent": False} if writes else {})}
                for phase, writes, distance in [("PREPARE", 0, 7), ("RETURN", 1, 9)]]

    def setUp(self):
        archive = Path("actual/library.jar").resolve()
        self.process = {"exitCode": 0, "termination": None}
        self.native = {"status": "PASS", "shutdownClosed": True, "librarySha256": "a" * 64,
                       "java": "25.0.4+101", "loadedLibrary": archive.as_uri(),
                       "minecraft": "26.3", "loader": "0.20.1"}
        self.native["runtimeArtifacts"] = {"reform": {
            "path": str(archive), "bytes": 100, "sha256": "a" * 64,
            "witness": "design/inherent/reform/minecraft/configuration/ServerSettings.class",
            "witnessSha256": "b" * 64, "resource": "jar:" + archive.as_uri() + "!/witness.class",
            "resourceMatchesArchive": True}}
        self.library = SimpleNamespace(sha256="a" * 64)
        self.target = {"java": 25, "minecraftVersion": "26.3"}

    def accepted(self):
        return successful_boot(self.process, self.native, self.library, self.target, "0.20.1")

    def test_complete_native_outcome(self):
        self.assertTrue(self.accepted())

    def test_windows_runtime_archive_requires_a_drive_or_unc_root(self):
        with patch.object(platform, "Path", PureWindowsPath):
            for value in [r"C:\actual\library.jar", r"\\host\share\library.jar"]:
                self.native["runtimeArtifacts"]["reform"]["path"] = value
                self.assertTrue(self.accepted(), value)
            for value in ["/actual/library.jar", r"\actual\library.jar", r"C:library.jar", "relative.jar"]:
                self.native["runtimeArtifacts"]["reform"]["path"] = value
                self.assertFalse(self.accepted(), value)

    def test_native_recipe_exit_requires_queued_origin_and_completed_disconnect(self):
        fields = ("nativeDisconnectDeferredOutsideObserverTick", "nativeDisconnectOriginRetained",
                  "nativeDisconnectCompleted")
        facts = {"status": "PASS", **{key: True for key in fields}}
        self.native["nativeRecipes"] = facts
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("nativeRecipes",))
        self.assertTrue(accepted())
        for key in fields:
            for value in (False, None):
                with self.subTest(key=key, value=value):
                    facts[key] = value
                    self.assertFalse(accepted())
            facts.pop(key)
            self.assertFalse(accepted())
            facts[key] = True

    def test_echoed_original_without_runtime_archive_is_not_success(self):
        self.native.pop("runtimeArtifacts")
        self.assertFalse(self.accepted())

    def test_unremapped_runtime_archive_must_match_original(self):
        self.native["runtimeArtifacts"]["reform"]["sha256"] = "c" * 64
        self.assertFalse(self.accepted())

    def test_remapped_runtime_records_its_distinct_actual_hash(self):
        self.target["remapMinecraft"] = True
        self.native["runtimeArtifacts"]["reform"]["sha256"] = "c" * 64
        self.assertTrue(self.accepted())

    def test_runtime_archive_requires_matching_class_resource(self):
        self.native["runtimeArtifacts"]["reform"]["resourceMatchesArchive"] = False
        self.assertFalse(self.accepted())

    def test_installed_viewer_cannot_omit_runtime_archive(self):
        self.native["recipeViewers"] = {"emi": "1.1.24"}
        self.assertFalse(self.accepted())

    def test_unremapped_viewer_archive_must_match_selected_original(self):
        self.native["recipeViewers"] = {"emi": "1.1.24"}
        fact = dict(self.native["runtimeArtifacts"]["reform"])
        fact.update(path=str(Path("actual/emi.jar").resolve()), witness="dev/emi/emi/api/EmiApi.class", sha256="c" * 64)
        self.native["runtimeArtifacts"]["emi"] = fact
        original = {"provider": "emi", "version": "1.1.24", "sha256": "d" * 64}
        self.assertFalse(platform.runtime_artifacts_match(self.native, self.library, self.target, original))
        original["sha256"] = "c" * 64
        self.assertTrue(platform.runtime_artifacts_match(self.native, self.library, self.target, original))

    def test_both_runtime_viewers_require_both_selected_identities(self):
        originals = []
        for provider, witness, digest in [("jei", "mezz/jei/api/IModPlugin.class", "c" * 64),
                                           ("emi", "dev/emi/emi/api/EmiApi.class", "d" * 64)]:
            fact = dict(self.native["runtimeArtifacts"]["reform"])
            fact.update(path=str((Path("actual") / (provider + ".jar")).resolve()), witness=witness, sha256=digest)
            self.native["runtimeArtifacts"][provider] = fact
            originals.append({"provider": provider, "version": "19" if provider == "jei" else "1", "sha256": digest})
        self.native["recipeViewers"] = {"jei": "19", "emi": "1"}
        inputs = {"provider": "both", "inputs": originals}
        self.assertTrue(platform.runtime_artifacts_match(self.native, self.library, self.target, inputs))
        originals[1]["sha256"] = "e" * 64
        self.assertFalse(platform.runtime_artifacts_match(self.native, self.library, self.target, inputs))
        self.target["remapMinecraft"] = True
        self.assertTrue(platform.runtime_artifacts_match(self.native, self.library, self.target, inputs))
        inputs["inputs"] = originals[:1]
        self.assertFalse(platform.runtime_artifacts_match(self.native, self.library, self.target, inputs))

    def test_remapped_viewer_still_requires_exact_loaded_version(self):
        self.target["remapMinecraft"] = True
        self.native["recipeViewers"] = {"jei": "19.71.0.470"}
        fact = dict(self.native["runtimeArtifacts"]["reform"])
        fact.update(path=str(Path("actual/jei-remapped.jar").resolve()), witness="mezz/jei/api/IModPlugin.class", sha256="c" * 64)
        self.native["runtimeArtifacts"]["jei"] = fact
        original = {"provider": "jei", "version": "19.71.0.470", "sha256": "d" * 64}
        self.assertTrue(platform.runtime_artifacts_match(self.native, self.library, self.target, original))
        self.native["recipeViewers"]["jei"] = "19.76.1.481"
        self.assertFalse(platform.runtime_artifacts_match(self.native, self.library, self.target, original))
        self.native["recipeViewers"]["jei"] = "19.71.0.470"
        for value in (None, "", True):
            with self.subTest(version=value):
                original["version"] = value
                self.assertFalse(platform.runtime_artifacts_match(self.native, self.library, self.target, original))

    def test_loader_mod_version_may_differ_from_maven_but_must_match_exactly(self):
        self.native["recipeViewers"] = {"emi": "1.1.24+1.21.1+neoforge"}
        fact = dict(self.native["runtimeArtifacts"]["reform"])
        fact.update(path=str(Path("actual/emi.jar").resolve()), witness="dev/emi/emi/api/EmiApi.class", sha256="c" * 64)
        self.native["runtimeArtifacts"]["emi"] = fact
        original = {"provider": "emi", "version": "1.1.24+1.21.1", "sha256": "c" * 64,
                    "modVersion": "1.1.24+1.21.1+neoforge"}
        for remapped in (False, True):
            with self.subTest(remapped=remapped):
                self.target["remapMinecraft"] = remapped
                self.assertTrue(platform.runtime_artifacts_match(self.native, self.library, self.target, original))
                self.native["recipeViewers"]["emi"] = "1.1.23+1.21.1+neoforge"
                self.assertFalse(platform.runtime_artifacts_match(self.native, self.library, self.target, original))
                self.native["recipeViewers"]["emi"] = "1.1.24+1.21.1+neoforge"

    def test_runtime_archive_rejects_invalid_or_unbounded_facts(self):
        fact = self.native["runtimeArtifacts"]["reform"]
        for key, value in [("path", "relative.jar"), ("bytes", 0),
                           ("bytes", 64 * 1024 * 1024 + 1), ("bytes", True),
                           ("sha256", "not-a-hash"), ("witnessSha256", ""),
                           ("witness", "wrong.class"), ("resource", "")]:
            with self.subTest(key=key, value=value):
                original = fact[key]
                fact[key] = value
                self.assertFalse(self.accepted())
                fact[key] = original

    def test_normal_exit_without_native_report_is_not_success(self):
        self.native = {}
        self.assertFalse(self.accepted())

    def test_failed_or_unclosed_native_scope_is_not_success(self):
        for field, value in [("status", "FAIL"), ("shutdownClosed", False)]:
            with self.subTest(field=field):
                original = self.native[field]
                self.native[field] = value
                self.assertFalse(self.accepted())
                self.native[field] = original

    def test_wrong_runtime_or_product_is_not_success(self):
        for field, value in [("java", "21.0.8"), ("librarySha256", "other"),
                             ("minecraft", "1.21.1"), ("loader", "other"),
                             ("loadedLibrary", "file:/source/classes/")]:
            with self.subTest(field=field):
                original = self.native[field]
                self.native[field] = value
                self.assertFalse(self.accepted())
                self.native[field] = original

    def test_terminated_or_failed_process_is_not_success(self):
        for field, value in [("exitCode", 1), ("termination", "deadline")]:
            with self.subTest(field=field):
                original = self.process[field]
                self.process[field] = value
                self.assertFalse(self.accepted())
                self.process[field] = original

    def test_client_requires_visible_value_pixels_and_retained_image(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target, "0.20.1", True)
        self.assertFalse(accepted())
        self.native.update(visibleLabelPixels=444, imageSha256="a" * 64,
                           shutdownEditorReady=True, shutdownEditorClosed=True)
        self.assertTrue(accepted())
        self.native["visibleLabelPixels"] = 0
        self.assertFalse(accepted())

    def test_client_runtime_closure_does_not_prove_editor_closure(self):
        self.native.update(visibleLabelPixels=444, imageSha256="a" * 64,
                           shutdownEditorReady=True, shutdownEditorClosed=True)
        for field in ["shutdownEditorReady", "shutdownEditorClosed"]:
            with self.subTest(field=field):
                del self.native[field]
                self.assertFalse(successful_boot(self.process, self.native, self.library,
                                                 self.target, "0.20.1", True))
                self.native[field] = False
                self.assertFalse(successful_boot(self.process, self.native, self.library,
                                                 self.target, "0.20.1", True))
                self.native[field] = True

    def test_workflow_success_requires_every_native_lifetime_closed(self):
        fields = ("workflowClosed", "independentClosed", "shutdownClosed")
        self.native["workflow"] = {"status": "PASS", **dict.fromkeys(fields, True)}
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("workflow",))
        self.assertTrue(accepted())
        for field in fields:
            for value in [None, False, 1, "true"]:
                with self.subTest(field=field, value=value):
                    self.native["workflow"][field] = value
                    self.assertFalse(accepted())
            self.native["workflow"][field] = True

    def test_requested_native_scenario_needs_its_own_success(self):
        for name in ["world", "recipe", "authoring", "initializationFailure", "nativeCommands", "nativeSearch", "connector", "clientCommands", "workspace", "workflow", "operations", "customControls", "choiceCaptions"]:
            with self.subTest(scenario=name):
                def accepted():
                    return successful_boot(self.process, self.native, self.library,
                                           self.target, "0.20.1", required_scenarios=(name,))
                self.assertFalse(accepted())
                for child in [None, "PASS", ["PASS"], {}, {"status": "FAIL"}]:
                    self.native[name] = child
                    self.assertFalse(accepted())
                self.native[name] = {"status": "PASS"}
                if name == "workspace":
                    self.assertFalse(accepted())
                    self.native["nativeItemShutdown"] = NativeItemShutdownTests.complete()
                if name == "world":
                    self.assertFalse(accepted())
                    self.native[name]["heldStops"] = self.held_stops()
                if name == "workflow":
                    self.assertFalse(accepted())
                    self.native[name].update(workflowClosed=True, independentClosed=True, shutdownClosed=True)
                if name == "recipe":
                    self.assertFalse(accepted())
                    self.native[name]["advanced"] = {"status": "PASS"}
                    self.assertFalse(accepted())
                    self.native[name]["advanced"]["shutdownClosed"] = True
                if name == "connector":
                    self.assertFalse(accepted())
                    self.target.update(connectorVersion="connector-pin", forgifiedFabricApiVersion="api-pin")
                    self.native[name].update(connectorVersion="connector-pin", fabricApiVersion="api-pin")
                    self.assertTrue(accepted())
                    self.native[name]["connectorVersion"] = "unselected-pin"
                    self.assertFalse(accepted())
                    self.native[name]["connectorVersion"] = "connector-pin"
                if name == "clientCommands":
                    self.assertFalse(accepted())
                    self.native[name]["variants"] = {"status": "PASS"}
                    self.assertFalse(accepted())
                    self.native[name]["shutdownOwnerClosed"] = True
                    self.assertFalse(accepted())
                    self.native[name]["held"] = {"status": "PASS"}
                    self.assertFalse(accepted())
                    self.native[name]["held"]["contextClosed"] = True
                self.assertTrue(accepted())
                del self.native[name]

    def test_mounted_preview_success_requires_all_subjects_native_draws_and_retirement(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticPreviews",))
        replacement = {
            "held": {"entries": 18, "inputBytes": 512, "enteredDone": False},
            "queued": {"entries": 18, "inputBytes": 512, "enteredDone": False, "bEntered": False,
                       "cEntered": False, "bDone": True, "bState": "STALE"},
            "drained": {"entries": 19, "enteredDone": True, "oldState": "CANCELLED",
                        "currentIsC": True, "candidateMatches": True, "cameraMatches": True},
            "close": {"entries": 20, "inputBytes": 512, "enteredDone": False, "ownerClosed": True}}
        complete = {"status": "PASS", "passed": True, "prepares": 20, "subjects": 12,
                    "draws": 15, "visiblePixels": 64, "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0,
                    "replacement": replacement}
        self.assertFalse(accepted())
        self.native["semanticPreviews"] = dict(complete)
        self.assertTrue(accepted())
        for field, value in complete.items():
            wrong = [None, "missing", False] if type(value) is not int else [None, str(value), True, -1]
            for replacement in wrong:
                with self.subTest(field=field, replacement=replacement):
                    self.native["semanticPreviews"][field] = replacement
                    self.assertFalse(accepted())
            self.native["semanticPreviews"][field] = value
        self.native["semanticPreviews"]["draws"] = 14
        self.assertFalse(accepted())
        del self.native["semanticPreviews"]

    def test_preview_replacement_requires_one_entered_worker_latest_only_and_charged_close(self):
        import copy
        value = {
            "held": {"entries": 18, "inputBytes": 512, "enteredDone": False},
            "queued": {"entries": 18, "inputBytes": 512, "enteredDone": False, "bEntered": False,
                       "cEntered": False, "bDone": True, "bState": "STALE"},
            "drained": {"entries": 19, "enteredDone": True, "oldState": "CANCELLED",
                        "currentIsC": True, "candidateMatches": True, "cameraMatches": True},
            "close": {"entries": 20, "inputBytes": 512, "enteredDone": False, "ownerClosed": True}}
        self.assertTrue(platform.preview_replacement_match(value))
        for phase, key, replacement in (
                ("held", "enteredDone", True), ("held", "inputBytes", 0), ("held", "inputBytes", True),
                ("queued", "entries", 19), ("queued", "bEntered", True), ("queued", "cEntered", True),
                ("queued", "bState", "READY"), ("queued", "bDone", False),
                ("drained", "entries", 20), ("drained", "oldState", "READY"), ("drained", "oldState", "FAILED"),
                ("drained", "currentIsC", False), ("drained", "candidateMatches", False),
                ("close", "inputBytes", 0), ("close", "enteredDone", True), ("close", "ownerClosed", False)):
            wrong = copy.deepcopy(value); wrong[phase][key] = replacement
            self.assertFalse(platform.preview_replacement_match(wrong), (phase, key))

    def test_grid_requires_observed_spans_not_just_a_claimed_flag(self):
        import copy
        wide = {"list": {"x": 0, "y": 0, "width": 100, "height": 80},
                "artwork": {"x": 0, "y": 200, "width": 220, "height": 80},
                "preview": {"x": 112, "y": 0, "width": 100, "height": 100}}
        compact = {"list": dict(wide["list"]), "artwork": dict(wide["artwork"]),
                   "preview": {"x": 0, "y": 300, "width": 80, "height": 80}}
        complete = {"status": "PASS", "passed": True, "prepares": 6, "visiblePixels": 64,
                    "wideLayout": True, "compactLayout": True, "returnedLayout": True,
                    "retiredSelection": True, "firstSelectionActivated": True, "inspectionDidNotEdit": True,
                    "combinedDraft": True, "sameValueActivated": True, "noReturnPrepare": True,
                    "restored": True, "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0,
                    "captures": ["one", "two", "three", "four"], "gridMode": True, "gridSpans": True,
                    "layoutObservations": {"wide": wide, "compact": compact, "returned": copy.deepcopy(wide)}}
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticPreviewGrid",))
        self.assertFalse(accepted())
        self.native["semanticPreviewGrid"] = complete
        self.assertTrue(accepted())
        for key, value in list(complete.items()):
            for wrong in (None, False, "missing"):
                complete[key] = wrong
                self.assertFalse(accepted(), key)
            complete[key] = value
        for mode in ("wide", "returned"):
            original = copy.deepcopy(complete["layoutObservations"][mode])
            for key, wrong in (("width", 99), ("y", 99), ("x", 1)):
                complete["layoutObservations"][mode]["artwork"][key] = wrong
                self.assertFalse(accepted(), (mode, key))
                complete["layoutObservations"][mode] = copy.deepcopy(original)
        del self.native["semanticPreviewGrid"]

    def test_section_requires_real_owner_native_input_guard_and_one_factory(self):
        wide = {"list": {"x": 0, "y": 0, "width": 100, "height": 80},
                "artwork": {"x": 0, "y": 100, "width": 100, "height": 80},
                "preview": {"x": 112, "y": 0, "width": 100, "height": 100}}
        compact = {"list": dict(wide["list"]), "artwork": dict(wide["artwork"]),
                   "preview": {"x": 0, "y": 200, "width": 80, "height": 80}}
        complete = {"status": "PASS", "passed": True, "prepares": 7, "visiblePixels": 64,
                    "wideLayout": True, "compactLayout": True, "returnedLayout": True,
                    "retiredSelection": True, "firstSelectionActivated": True, "inspectionDidNotEdit": True,
                    "combinedDraft": True, "sameValueActivated": True, "noReturnPrepare": True,
                    "restored": True, "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0,
                    "canonicalOwner": True, "invalidSiblingRetained": True, "nativeInputRetained": True,
                    "sectionMode": True, "sectionMetadataReturn": True, "sectionFactories": 1,
                    "captures": ["one", "two", "three", "four", "five"],
                    "layoutObservations": {"wide": wide, "compact": compact, "returned": wide}}
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticPreviewSection",))
        self.assertFalse(accepted())
        self.native["semanticPreviewSection"] = complete
        self.assertTrue(accepted())
        for key, value in list(complete.items()):
            for wrong in (None, False, "missing"):
                complete[key] = wrong
                self.assertFalse(accepted(), key)
            complete[key] = value
        complete["sectionFactories"] = 2
        self.assertFalse(accepted())
        complete["sectionFactories"] = 1
        compact["preview"]["y"] = 150
        self.assertFalse(accepted())
        del self.native["semanticPreviewSection"]

    def test_measured_layout_requires_actual_nonoverlap_stack_return_and_lifetime(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticPreviewLayout",))
        wide = {"list": {"x": 0, "y": 0, "width": 100, "height": 80},
                "artwork": {"x": 0, "y": 100, "width": 100, "height": 80},
                "preview": {"x": 112, "y": 0, "width": 100, "height": 100}}
        compact = {"list": dict(wide["list"]), "artwork": dict(wide["artwork"]),
                   "preview": {"x": 0, "y": 200, "width": 80, "height": 80}}
        complete = {"status": "PASS", "passed": True, "prepares": 6, "visiblePixels": 64,
                    "wideLayout": True, "compactLayout": True, "returnedLayout": True,
                    "retiredSelection": True, "firstSelectionActivated": True, "inspectionDidNotEdit": True,
                    "combinedDraft": True, "sameValueActivated": True, "noReturnPrepare": True,
                    "restored": True, "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0,
                    "captures": ["one", "two", "three", "four"],
                    "layoutObservations": {"wide": wide, "compact": compact, "returned": wide}}
        self.assertFalse(accepted())
        self.native["semanticPreviewLayout"] = complete
        self.assertTrue(accepted())
        for field, value in list(complete.items()):
            for wrong in [None, "missing", False]:
                with self.subTest(field=field, wrong=wrong):
                    complete[field] = wrong
                    self.assertFalse(accepted())
            complete[field] = value
        wide["preview"]["x"] = 99
        self.assertFalse(accepted())
        wide["preview"]["x"] = 112
        compact["preview"]["y"] = 150
        self.assertFalse(accepted())
        compact["preview"]["y"] = 200
        compact["preview"]["width"] = True
        self.assertFalse(accepted())
        del self.native["semanticPreviewLayout"]

    def test_inline_preview_requires_actual_edit_activation_and_retirement_without_replay(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticPreviewSelections",))
        complete = {"status": "PASS", "passed": True, "prepares": 6, "visiblePixels": 64,
                    "firstSelectionActivated": True, "inspectionDidNotEdit": True,
                    "combinedDraft": True, "sameValueActivated": True, "noReturnPrepare": True,
                    "restored": True, "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0}
        self.assertFalse(accepted())
        self.native["semanticPreviewSelections"] = dict(complete)
        self.assertTrue(accepted())
        for field, value in complete.items():
            wrong = [None, "missing", False] if type(value) is not int else [None, str(value), True, -1]
            for replacement in wrong:
                with self.subTest(field=field, replacement=replacement):
                    self.native["semanticPreviewSelections"][field] = replacement
                    self.assertFalse(accepted())
            self.native["semanticPreviewSelections"][field] = value
        self.native["semanticPreviewSelections"]["prepares"] = 5
        self.assertFalse(accepted())
        del self.native["semanticPreviewSelections"]

    def test_clip_preview_requires_charged_scene_quiet_draws_and_real_release(self):
        import copy
        sample = {"phase": "READY", "closing": False, "prepares": 1, "componentOpen": True,
                  "outputBytes": 512, "nativeBytes": 1024, "attempts": 4, "draws": 3,
                  "widgetX": 20, "widgetY": 40, "widgetWidth": 800, "widgetHeight": 160,
                  "guiScale": 2.0, "framebufferHeight": 1800,
                  "nativeComposites": 4, "nativeClipMismatches": 0,
                  "nativeComposite": {"enabled": True, "matches": True,
                                      "raster": [20, 40, 800, 160],
                                      "path": "native-extracted-blit", "units": "gui",
                                      "actual": [520, 40, 300, 160], "expected": [520, 40, 300, 160]},
                  "meshInsidePixels": 64, "meshOutsidePixels": 0,
                  "outstandingUses": 0, "markerPixels": 128}
        samples = {phase: copy.deepcopy(sample) for phase in ("visible", "empty", "settled-empty", "returned")}
        samples["empty"]["markerPixels"] = 0
        samples["empty"]["meshInsidePixels"] = 0
        samples["empty"]["widgetWidth"] = 400
        samples["settled-empty"]["widgetWidth"] = 400
        samples["returned"]["draws"] = 5
        samples["returned"]["nativeComposites"] = 5
        facts = {"passed": True, "status": "PASS", "prepares": 1, "clipQuiet": True,
                 "resourcesRetained": True, "recovered": True, "released": True,
                 "callerOwned": False, "noWorkflow": False, "borrowedEditorRetained": False,
                 "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0, "samples": samples}
        self.assertTrue(platform.clip_preview_match(facts))
        caller = copy.deepcopy(facts)
        for key in ("callerOwned", "noWorkflow", "borrowedEditorRetained"): caller[key] = True
        self.assertTrue(platform.clip_preview_match(caller, caller=True))
        self.assertFalse(platform.clip_preview_match(caller))
        caller["borrowedEditorRetained"] = False
        self.assertFalse(platform.clip_preview_match(caller, caller=True))
        for key, value in (("prepares", 2), ("released", False), ("nativeBytes", 1), ("clipQuiet", False)):
            wrong = copy.deepcopy(facts); wrong[key] = value
            self.assertFalse(platform.clip_preview_match(wrong), key)
        for phase, key, value in (("settled-empty", "attempts", 5), ("settled-empty", "nativeBytes", 0),
                                  ("settled-empty", "outstandingUses", 1), ("empty", "markerPixels", False),
                                  ("empty", "widgetWidth", 501), ("returned", "draws", 3),
                                  ("visible", "componentOpen", False), ("visible", "nativeComposites", 0),
                                  ("returned", "nativeClipMismatches", 1), ("empty", "meshInsidePixels", 2),
                                  ("visible", "meshOutsidePixels", 1), ("visible", "meshOutsidePixels", False),
                                  ("settled-empty", "nativeComposites", 5)):
            wrong = copy.deepcopy(facts); wrong["samples"][phase][key] = value
            self.assertFalse(platform.clip_preview_match(wrong), (phase, key))
        self.native["semanticClipPreview"] = facts
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticClipPreview",)))
        self.native["semanticClipPreview"]["released"] = False
        self.assertFalse(successful_boot(self.process, self.native, self.library, self.target,
                                        "0.20.1", required_scenarios=("semanticClipPreview",)))
        del self.native["semanticClipPreview"]

    def test_native_clip_requires_actual_intersection_in_the_native_coordinate_system(self):
        import copy
        sample = {"widgetX": 20, "widgetY": 40, "widgetWidth": 800, "widgetHeight": 160,
                  "guiScale": 2.0, "framebufferHeight": 1800,
                  "nativeComposite": {"enabled": True, "matches": True,
                                      "raster": [20, 40, 800, 160],
                                      "path": "native-gl-composite", "units": "framebuffer",
                                      "actual": [1040, 1400, 600, 320], "expected": [1040, 1400, 600, 320]}}
        self.assertTrue(platform.native_clip_composite_match(sample))
        fitted = copy.deepcopy(sample)
        fitted["nativeComposite"]["raster"] = [60, 50, 700, 140]
        fitted["nativeComposite"]["actual"] = [1040, 1420, 480, 280]
        fitted["nativeComposite"]["expected"] = [1040, 1420, 480, 280]
        self.assertTrue(platform.native_clip_composite_match(fitted))
        fitted["nativeComposite"]["actual"] = [1040, 1400, 600, 320]
        self.assertFalse(platform.native_clip_composite_match(fitted))
        for key, value in (("actual", [40, 1400, 1600, 320]), ("expected", [1040, 1400, 601, 320]),
                           ("enabled", False), ("matches", False), ("units", "gui"),
                           ("actual", [1040, 1400, True, 320])):
            wrong = copy.deepcopy(sample); wrong["nativeComposite"][key] = value
            self.assertFalse(platform.native_clip_composite_match(wrong), key)
        for scale in (True, 0, float("inf"), float("nan")):
            wrong = copy.deepcopy(sample); wrong["guiScale"] = scale
            self.assertFalse(platform.native_clip_composite_match(wrong), scale)

    def test_popup_only_scope_requires_own_restoration_and_keeps_hover_unqualified(self):
        import copy
        observed = {phase: {"raw": "fixture:profile_00", "cursor": 2, "selected": "xtu", "focused": True,
                           "narratedPopup": phase != "partial", "inputNarratedPopup": phase != "partial", "generation": 1, "searches": 1}
                    for phase in ("wide", "partial", "returned")}
        facts = {"scopeMode": "completion-only", "passed": True, "status": "PASS", "factories": 1, "retirements": 1,
                 "activations": 0, "lookups": 0, "popupClosed": True, "recoveryQuiet": True,
                 "clippedEnterPreserved": True,
                 "enter": {"pressed": True, "handled": False, "focused": True, "wholeDraftUnchanged": True,
                           "sameOwner": True, "sourceUnchanged": True, "rootPopup": False, "inputPopup": False,
                           "raw": "fixture:profile_00", "cursor": 2, "selected": "xtu", "generation": 1, "searches": 1},
                 "hoverPositive": False, "hoverNegative": False, "tooltipSchedules": 0, "facts": observed}
        self.assertTrue(platform.clip_completion_match(facts))
        self.assertFalse(platform.clip_overlays_match(facts))
        for key, value in (("scopeMode", "completion-and-hover"), ("retirements", 0), ("lookups", 1),
                           ("hoverPositive", True), ("tooltipSchedules", 2), ("passed", False),
                           ("clippedEnterPreserved", False)):
            wrong = copy.deepcopy(facts); wrong[key] = value
            self.assertFalse(platform.clip_completion_match(wrong), key)
        for key, value in (("generation", 2), ("searches", 2), ("cursor", True), ("selected", "")):
            wrong = copy.deepcopy(facts); wrong["facts"]["returned"][key] = value
            self.assertFalse(platform.clip_completion_match(wrong), key)
        wrong = copy.deepcopy(facts); wrong["facts"]["partial"]["inputNarratedPopup"] = True
        self.assertFalse(platform.clip_completion_match(wrong))
        for key, value in (("wholeDraftUnchanged", False), ("sameOwner", False), ("sourceUnchanged", False),
                           ("raw", "fixture:profile_000"), ("rootPopup", True), ("inputPopup", True),
                           ("searches", 2), ("generation", True), ("cursor", 5), ("selected", ""),
                           ("pressed", False), ("handled", 0)):
            wrong = copy.deepcopy(facts); wrong["enter"][key] = value
            self.assertFalse(platform.clip_completion_match(wrong), key)
        handled = copy.deepcopy(facts); handled["enter"]["handled"] = True
        self.assertTrue(platform.clip_completion_match(handled))
        self.native["semanticClipCompletion"] = facts
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticClipCompletion",)))
        self.native["semanticClipCompletion"]["retirements"] = 0
        self.assertFalse(successful_boot(self.process, self.native, self.library, self.target,
                                        "0.20.1", required_scenarios=("semanticClipCompletion",)))
        del self.native["semanticClipCompletion"]

    def test_clip_overlays_require_closed_popup_quiet_recovery_and_both_hover_controls(self):
        import copy
        observed = {phase: {"raw": "fixture:profile_00", "cursor": 2, "selected": "xtu", "focused": True,
                           "narratedPopup": phase == "wide", "inputNarratedPopup": phase == "wide", "generation": 2, "searches": 1}
                    for phase in ("wide", "partial", "returned", "hover-visible", "hover-clipped", "hover-returned")}
        facts = {"passed": True, "status": "PASS", "factories": 1, "retirements": 1,
                 "activations": 0, "lookups": 0, "popupClosed": True, "recoveryQuiet": True,
                 "hoverPositive": True, "hoverNegative": True, "tooltipSchedules": 5, "facts": observed}
        self.assertTrue(platform.clip_overlays_match(facts))
        for key, value in (("recoveryQuiet", False), ("hoverNegative", False), ("tooltipSchedules", 0),
                           ("lookups", 1), ("retirements", True)):
            wrong = copy.deepcopy(facts); wrong[key] = value
            self.assertFalse(platform.clip_overlays_match(wrong), key)
        cached = copy.deepcopy(facts)
        cached["facts"]["returned"]["narratedPopup"] = True
        self.assertTrue(platform.clip_overlays_match(cached))
        exposed = copy.deepcopy(facts)
        exposed["facts"]["partial"]["narratedPopup"] = True
        self.assertFalse(platform.clip_overlays_match(exposed))
        exposed = copy.deepcopy(facts)
        exposed["facts"]["partial"]["inputNarratedPopup"] = True
        self.assertFalse(platform.clip_overlays_match(exposed))
        for key, value in (("generation", 3), ("searches", 2), ("selected", ""), ("cursor", True)):
            wrong = copy.deepcopy(facts); wrong["facts"]["returned"][key] = value
            self.assertFalse(platform.clip_overlays_match(wrong), key)
        facts["helpPolicy"] = HelpPolicyTests.packet()
        self.native["semanticClipOverlays"] = facts
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticClipOverlays",)))
        self.native["semanticClipOverlays"]["hoverPositive"] = False
        self.assertFalse(successful_boot(self.process, self.native, self.library, self.target,
                                        "0.20.1", required_scenarios=("semanticClipOverlays",)))
        del self.native["semanticClipOverlays"]

    def test_clipped_native_controls_require_actual_descendant_retention_and_cleanup(self):
        import copy
        geometry = {phase: {"rootX": 0, "rootY": 0, "rootWidth": 300, "rootHeight": 52,
                    "inputX": 4 if phase == "clipped" else 232, "inputY": 4, "inputWidth": 64,
                    "inputFocused": phase != "clipped", "rootDragging": phase == "visible",
                    "raw": "65", "cursor": 1, "selected": "5"}
                    for phase in ("visible", "clipped", "returned")}
        facts = {"passed": True, "status": "PASS", "factories": 1, "components": 1,
                 "disposals": 1, "tabs": 16, "checks": ["actual native check"] * 32,
                 "geometry": geometry}
        self.assertTrue(platform.clip_controls_match(facts))
        for key, value in (("disposals", 0), ("factories", 2), ("tabs", True), ("geometry", None)):
            wrong = copy.deepcopy(facts)
            wrong[key] = value
            self.assertFalse(platform.clip_controls_match(wrong), key)
        for phase, key, value in (("clipped", "inputFocused", True), ("clipped", "rootDragging", True),
                                   ("clipped", "inputX", 232), ("returned", "cursor", True),
                                   ("returned", "raw", "69"), ("returned", "selected", "")):
            wrong = copy.deepcopy(facts)
            wrong["geometry"][phase][key] = value
            self.assertFalse(platform.clip_controls_match(wrong), (phase, key))
        self.native["semanticClipControls"] = facts
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticClipControls",)))
        self.native["semanticClipControls"]["disposals"] = 0
        self.assertFalse(successful_boot(self.process, self.native, self.library, self.target,
                                        "0.20.1", required_scenarios=("semanticClipControls",)))
        del self.native["semanticClipControls"]

    def test_clipping_requires_both_native_hosts_retention_callbacks_paint_and_close(self):
        import copy
        pixels = {phase: {"imageWidth": 1280, "guiWidth": 640,
                  "inner": {"pixels": 20 if phase != "denied" else 0, "width": 460},
                  "outer": {"pixels": 40 if phase != "denied" else 0, "width": 520}}
                  for phase in ("wide", "empty", "returned", "denied")}
        facts = {"passed": True, "status": "PASS", "cases": [
            {"host": host, "passed": True, "scopeRetired": True,
             "factories": 1, "partialActions": 1, "hiddenActions": 0, "publicActions": 1,
             "recovered": {"query": "held", "cursor": 1, "highlighted": "el"}, "afterReadWithdrawalQuery": "", "pixels": copy.deepcopy(pixels)}
            for host in ("framework", "caller")]}
        self.assertTrue(platform.clipping_match(facts))
        for key, value in (("scopeRetired", False), ("factories", 2), ("hiddenActions", 1),
                           ("partialActions", 0), ("recovered", None)):
            wrong = copy.deepcopy(facts)
            wrong["cases"][0][key] = value
            self.assertFalse(platform.clipping_match(wrong), key)
        for key, value in (("query", "lost"), ("cursor", True), ("highlighted", "")):
            wrong = copy.deepcopy(facts)
            wrong["cases"][0]["recovered"][key] = value
            self.assertFalse(platform.clipping_match(wrong), key)
        for phase, role, key, value in (("wide", "inner", "width", 520),
                                       ("returned", "outer", "pixels", 0),
                                       ("denied", "inner", "pixels", 1)):
            wrong = copy.deepcopy(facts)
            wrong["cases"][1]["pixels"][phase][role][key] = value
            self.assertFalse(platform.clipping_match(wrong), (phase, role, key))
        wrong = copy.deepcopy(facts)
        wrong["cases"][1]["host"] = "framework"
        self.assertFalse(platform.clipping_match(wrong))
        self.native["semanticClipping"] = facts
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticClipping",)))
        self.native["semanticClipping"]["cases"][0]["hiddenActions"] = 1
        self.assertFalse(successful_boot(self.process, self.native, self.library, self.target,
                                        "0.20.1", required_scenarios=("semanticClipping",)))
        del self.native["semanticClipping"]

    def test_padding_requires_both_hosts_geometry_identity_and_actual_feedback_pixels(self):
        import copy
        facts = {"passed": True, "status": "PASS", "cases": [
            {"host": host, "passed": True, "outsideWidth": 220, "insideWidth": 200,
             "factories": 1, "readWithdrawn": True,
             "pixels": {"wide": 20, "refused": 20, "returned": 20, "denied": 0}}
            for host in ("framework", "caller")]}
        self.native["semanticPadding"] = facts
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticPadding",)))
        for field, bad in (("outsideWidth", 200), ("insideWidth", 220), ("factories", True), ("readWithdrawn", False),
                           ("host", "framework"), ("pixels", {"wide": 20, "refused": 0, "returned": 20})):
            wrong = copy.deepcopy(facts)
            wrong["cases"][1][field] = bad
            self.assertFalse(platform.padding_match(wrong))
        wrong = copy.deepcopy(facts)
        wrong["cases"][0]["pixels"]["denied"] = 1
        self.assertFalse(platform.padding_match(wrong))
        wrong = copy.deepcopy(facts)
        wrong["cases"] = wrong["cases"][:1]
        self.assertFalse(platform.padding_match(wrong))
        wrong["cases"] = [None, None]
        self.assertFalse(platform.padding_match(wrong))
        del self.native["semanticPadding"]

    def test_background_requires_ordered_exact_bounds_and_absent_denied_pixels(self):
        import copy
        frames = {}
        for phase in ("wide", "refused", "returned", "denied"):
            frames[phase] = {"imageWidth": 2000, "imageHeight": 1000, "guiWidth": 1000, "guiHeight": 500,
                             **{role: {"pixels": 20, "x": x, "y": 10, "width": width, "height": height}
                                for role, x, width, height in (("outer", 10, 480, 100), ("nested", 36, 440, 72),
                                                               ("inner", 600, 400, 72), ("private", 10, 100, 60))}}
            if phase in ("refused", "denied"):
                frames[phase]["private"] = {"pixels": 0, "x": -1, "y": -1, "width": 0, "height": 0}
        facts = {"passed": True, "status": "PASS", "decorativeBackgrounds": True, "cases": [
            {"host": host, "passed": True, "outsideWidth": 220, "insideWidth": 200, "factories": 1,
             "readWithdrawn": True, "backgroundOrder": True, "paintedReadWithdrawn": True, "backgrounds": copy.deepcopy(frames),
             "pixels": {"wide": 20, "refused": 20, "returned": 20, "denied": 0}}
            for host in ("framework", "caller")]}
        self.native["semanticBackground"] = facts
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticBackground",)))
        for role, field, bad in (("outer", "width", 440), ("nested", "x", 35), ("nested", "height", 73),
                                 ("inner", "pixels", True), ("inner", "pixels", -1), ("private", "pixels", 0)):
            wrong = copy.deepcopy(facts)
            wrong["cases"][0]["backgrounds"]["wide"][role][field] = bad
            self.assertFalse(platform.background_match(wrong))
        for phase in ("refused", "denied"):
            wrong = copy.deepcopy(facts)
            wrong["cases"][1]["backgrounds"][phase]["private"] = copy.deepcopy(frames["wide"]["private"])
            self.assertFalse(platform.background_match(wrong))
        for field, bad in (("backgroundOrder", False), ("paintedReadWithdrawn", False), ("backgrounds", [])):
            wrong = copy.deepcopy(facts)
            wrong["cases"][1][field] = bad
            self.assertFalse(platform.background_match(wrong))
        geometry = copy.deepcopy(facts)
        geometry["measuredChildGeometry"] = True
        for case in geometry["cases"]:
            case["childBoundsChecked"] = True
            for phase in ("wide", "returned"):
                case["backgrounds"][phase]["fixedControl"] = {"x": 20, "y": 10, "width": 220, "height": 20}
                case["backgrounds"][phase]["fixed"] = {"x": 40, "width": 440, "pixels": 20}
        self.native["semanticChildGeometry"] = geometry
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticChildGeometry",)))
        for field, bad in (("width", 2000), ("x", 0), ("pixels", True)):
            wrong = copy.deepcopy(geometry)
            wrong["cases"][0]["backgrounds"]["wide"]["fixed"][field] = bad
            self.assertFalse(platform.child_geometry_match(wrong))
        wrong = copy.deepcopy(geometry)
        wrong["cases"][1]["childBoundsChecked"] = False
        self.assertFalse(platform.child_geometry_match(wrong))
        del self.native["semanticChildGeometry"]
        del self.native["semanticBackground"]

    def test_editor_first_preview_close_requires_real_lifetime_and_empty_ledgers(self):
        import copy
        facts = {"passed": True, "status": "PASS", "cases": [
            {"phase": phase, "editorClosed": True, "scopeClosed": True, "workflowClosed": True,
             "fileUnchanged": True, "inputBytes": 0, "outputBytes": 0, "nativeBytes": 0,
             "providerEntries": index, "drawsBeforeClose": index, "outputBytesBeforeClose": index * 20,
             "nativeBytesBeforeClose": index * 30} for index, phase in enumerate(("IDLE", "READY"))]}
        self.native["semanticPreviewClose"] = facts
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticPreviewClose",)))
        for index, field, bad in ((0, "phase", "HIDDEN"), (1, "editorClosed", False), (1, "scopeClosed", False),
                                  (1, "fileUnchanged", False), (0, "providerEntries", 1), (1, "inputBytes", True),
                                  (1, "nativeBytes", 1), (1, "drawsBeforeClose", 0), (1, "nativeBytesBeforeClose", 0)):
            wrong = copy.deepcopy(facts);wrong["cases"][index][field] = bad
            self.assertFalse(platform.preview_close_match(wrong))
        wrong = copy.deepcopy(facts);wrong["cases"].reverse()
        self.assertFalse(platform.preview_close_match(wrong))
        del self.native["semanticPreviewClose"]

    def test_scoped_theme_requires_both_hosts_and_measured_pixels_after_withdrawal(self):
        import copy
        complete = {"passed": True, "status": "PASS", "cases": [
            {"host": host, "passed": True, "wideListHeight": 120, "factories": 5,
             "pixels": {phase: {"teal": 20, "yellow": 2, "private": 0 if phase == "withdrawn" else 20}
                        for phase in ("wide", "compact", "withdrawn")}}
            for host in ("framework", "caller")]}
        self.native["semanticThemes"] = complete
        self.assertTrue(successful_boot(self.process, self.native, self.library, self.target,
                                       "0.20.1", required_scenarios=("semanticThemes",)))
        for key, invalid in (("passed", False), ("cases", []), ("cases", [None, None]),
                             ("cases", complete["cases"][:1])):
            wrong = copy.deepcopy(complete)
            wrong[key] = invalid
            self.assertFalse(platform.scoped_themes_match(wrong))
        for key, invalid in (("host", "framework"), ("factories", True), ("wideListHeight", True),
                             ("pixels", {"wide": {"teal": "20"}})):
            wrong = copy.deepcopy(complete)
            wrong["cases"][1][key] = invalid
            self.assertFalse(platform.scoped_themes_match(wrong))
        wrong = copy.deepcopy(complete)
        wrong["cases"][0]["pixels"]["withdrawn"]["private"] = 1
        self.assertFalse(platform.scoped_themes_match(wrong))
        del self.native["semanticThemes"]

    def test_caller_graphics_requires_exact_draft_and_loaded_entries(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticCallerGraphics",))
        complete = {"status": "PASS", "passed": True, "draftPrepares": 2, "loadedPrepares": 1}
        self.assertFalse(accepted())
        self.native["semanticCallerGraphics"] = complete
        self.assertTrue(accepted())
        for key, invalid in (("passed", False), ("status", "INCOMPLETE"),
                             ("draftPrepares", True), ("draftPrepares", 1),
                             ("loadedPrepares", True), ("loadedPrepares", 0)):
            old = complete[key]
            complete[key] = invalid
            self.assertFalse(accepted())
            complete[key] = old
        del self.native["semanticCallerGraphics"]

    def test_composed_profile_browser_requires_native_journey_reflow_and_guarded_basis(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticProfileBrowser",))
        flags = ("browserJourney", "browserQueryNative", "browserChoiceNative", "browserRoleNative", "browserCameraRetained",
                 "wideLayout", "compactLayout", "returnedLayout", "privateWithdrawn", "explicitRecovery", "noReturnPrepare")
        complete = {"status": "PASS", "passed": True, "prepares": 5, "visiblePixels": 64,
                    "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0,
                    "layoutObservations": {key: {} for key in ("wide", "compact", "returned")},
                    **{key: True for key in flags}}
        self.native["semanticProfileBrowser"] = complete
        self.assertTrue(accepted())
        for key in flags + ("passed",):
            complete[key] = False
            self.assertFalse(accepted())
            complete[key] = True
        for key, bad in (("prepares", 4), ("prepares", True), ("inputBytes", 1), ("visiblePixels", 0),
                         ("layoutObservations", {"wide": {}, "compact": {}})):
            previous = complete[key]
            complete[key] = bad
            self.assertFalse(accepted())
            complete[key] = previous

    def test_composed_caller_browser_requires_no_workflow_and_complete_native_journey(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticCallerBrowser",))
        flags = ("callerOwned", "noWorkflow", "callerHandoffGuards", "callerReturned", "browserJourney", "browserQueryNative", "browserChoiceNative", "browserRoleNative", "browserCameraRetained",
                 "wideLayout", "compactLayout", "returnedLayout", "privateWithdrawn", "explicitRecovery", "noReturnPrepare")
        complete = {"status": "PASS", "passed": True, "prepares": 5, "visiblePixels": 64,
                    "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0,
                    "layoutObservations": {key: {} for key in ("wide", "compact", "returned")},
                    **{key: True for key in flags}}
        self.native["semanticCallerBrowser"] = complete
        self.assertTrue(accepted())
        for key in flags + ("passed",):
            complete[key] = False
            self.assertFalse(accepted())
            complete[key] = True
        for key, bad in (("prepares", 4), ("prepares", True), ("inputBytes", 1), ("visiblePixels", 0),
                         ("layoutObservations", {"wide": {}, "compact": {}})):
            previous = complete[key]
            complete[key] = bad
            self.assertFalse(accepted())
            complete[key] = previous

    def test_readonly_native_provider_requires_real_charged_both_permissions_and_drain(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticPreviewReadonly",))
        complete = dict(status="PASS", passed=True, reviewPreviewVerified=True, readOnlyPreviewVerified=True,
                        readOnlySourceUnchanged=True, prepares=2, readOnlyEditorOpens=1,
                        visiblePixels=128, inputBytes=0, nativeBytes=0, sceneBytes=0,
                        readOnlyProviderFacts=[dict(writable=w, inputBytes=625, distance=77,
                                                   basis="DRAFT") for w in (True, False)])
        self.assertFalse(accepted())
        self.native["semanticPreviewReadonly"] = complete
        self.assertTrue(accepted())
        for key, bad in (("status", "INCOMPLETE"), ("prepares", 1), ("readOnlyEditorOpens", True), ("visiblePixels", 127),
                         ("reviewPreviewVerified", False), ("readOnlyPreviewVerified", False),
                         ("readOnlySourceUnchanged", False), ("inputBytes", 1),
                         ("nativeBytes", 1), ("sceneBytes", 1), ("passed", False)):
            old = complete[key]
            complete[key] = bad
            self.assertFalse(accepted())
            complete[key] = old
        for key, bad in (("writable", True), ("distance", 64), ("basis", "AUDITION"),
                         ("inputBytes", 0)):
            old = complete["readOnlyProviderFacts"][1][key]
            complete["readOnlyProviderFacts"][1][key] = bad
            self.assertFalse(accepted())
            complete["readOnlyProviderFacts"][1][key] = old

    def test_mounted_basis_requires_privacy_recovery_no_autoreturn_and_actual_release(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticPreviewBasis",))
        complete = {"status": "PASS", "passed": True, "prepares": 6, "visiblePixels": 64,
                    "privateWithdrawn": True, "explicitRecovery": True, "noReturnPrepare": True,
                    "lateReadVerified": True, "lateRead": LatePreviewReadTests.sample(),
                    "inputBytes": 0, "nativeBytes": 0, "sceneBytes": 0}
        self.assertFalse(accepted())
        self.native["semanticPreviewBasis"] = dict(complete)
        self.assertTrue(accepted())
        for field, value in complete.items():
            wrong = [None, "missing", False] if type(value) is not int else [None, str(value), True, -1]
            for replacement in wrong:
                with self.subTest(field=field, replacement=replacement):
                    self.native["semanticPreviewBasis"][field] = replacement
                    self.assertFalse(accepted())
            self.native["semanticPreviewBasis"][field] = value
        self.native["semanticPreviewBasis"]["prepares"] = 4
        self.assertFalse(accepted())
        del self.native["semanticPreviewBasis"]

    def test_audition_success_requires_typed_basis_counts_and_actual_retirement(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticAuditions",))
        complete = {"status": "PASS", "passed": True, "prepares": 9, "legacyPrepares": 1,
                    "inputBytes": 0, "inputObjects": 0, "nativeBytes": 0, "sceneBytes": 0,
                    "peakInputBytes": 700, "fullBasisVerified": True, "cameraRetained": True,
                    "sourceUnchanged": True, "closedNoPublication": True,
                    "leasedDraftVerified": True, "sourceFailureVerified": True}
        self.assertFalse(accepted())
        self.native["semanticAuditions"] = dict(complete)
        self.assertTrue(accepted())
        for field, value in complete.items():
            wrong = [None, "missing", False] if type(value) is not int else [None, str(value), True, -1]
            for replacement in wrong:
                with self.subTest(field=field, replacement=replacement):
                    self.native["semanticAuditions"][field] = replacement
                    self.assertFalse(accepted())
            self.native["semanticAuditions"][field] = value
        del self.native["semanticAuditions"]

    def test_picker_success_requires_current_owner_source_and_retirement_facts(self):
        def accepted():
            return successful_boot(self.process,self.native,self.library,self.target,"0.20.1",required_scenarios=("semanticPickers",))
        complete={"status":"PASS","passed":True,"sourceUnchanged":True,"scopesRetired":True,"completionVerified":True,"completionDismissed":True,"completionBlur":True,"completionPointer":True,"completionStale":True,"completionStaleFeedback":True,"completionReflow":True,"standaloneCompletion":True,"completionReadWithdrawal":True,"completionSourceDrain":True,"pickerReturnVerified":True,"pickerFocusOverrideVerified":True,"standaloneFactories":1,"standaloneCloses":1,"factories":6,"searches":5,"lookups":2}
        complete["factories"] = 7
        complete["completionFeedback"] = {"completeStatus": True, "allTextWithinClip": True,
            "baselineFactories": 6, "sourceFactories": 1,
            "frame": 10, "lineCount": 2, "status": "Reference source changed; refresh its choices",
            "lines": [{"text": text, "contained": True,
                "bounds": {"left": 12, "top": y, "right": 170, "bottom": y+9},
                "clip": {"left": 10, "top": 10, "right": 190, "bottom": 110}}
                for text, y in (("Reference source changed;", 80), ("refresh its choices", 89))]}
        self.native["semanticPickers"]=dict(complete)
        self.assertTrue(accepted())
        for field in complete:
            for wrong in [None,False,"true",{},[]]:
                with self.subTest(field=field,wrong=wrong):
                    self.native["semanticPickers"][field]=wrong
                    self.assertFalse(accepted())
            self.native["semanticPickers"][field]=complete[field]
        facts = complete["completionFeedback"]
        self.assertTrue(platform.completion_feedback_match(facts))
        for change in ("clipped", "missing", "boolean"):
            wrong = json.loads(json.dumps(facts))
            if change == "clipped": wrong["lines"][1]["bounds"]["right"] = 191
            if change == "missing": wrong["lines"].pop()
            if change == "boolean": wrong["lineCount"] = True
            self.assertFalse(platform.completion_feedback_match(wrong), change)

    def test_loading_requires_real_requests_in_both_hosts_and_retired_ui_payloads(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticLoading",))
        host = {"requests": 5, "providerEntries": 5, "valueFactories": 2, "valueCloses": 2,
                "uses": 1, "uiBytes": 0, "uiScopes": 0, "paintReads": 0, "paints": 8,
                "readingStable": True, "readingWithdrawn": True,
                "pendingReading": "Working", "failedReading": "Request failed\nPrevious result (not current)\nObserved result"}
        self.native["semanticLoading"] = {"status": "PASS", "sourceUnchanged": True,
            "framework": dict(host), "caller": dict(host), "captures": list(range(13))}
        self.assertTrue(accepted())
        for name in ("framework", "caller"):
            for key in host:
                if name == "framework" and key == "paints":
                    continue
                for wrong in (None, False, "0", -1):
                    with self.subTest(host=name, key=key, wrong=wrong):
                        self.native["semanticLoading"][name][key] = wrong
                        self.assertFalse(accepted())
                self.native["semanticLoading"][name][key] = host[key]
        for wrong in (None, False, "thirteen", []):
            self.native["semanticLoading"]["captures"] = wrong
            self.assertFalse(accepted())

    def test_unavailable_requires_both_hosts_all_modes_and_honest_cleanup(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticUnavailable",))
        cases = [{"case": f"{host}-{mode}", "guarded": True, "retired": True,
                  "inspectionPolls": 0, "cleanup": mode == "cleanup", "recovered": mode != "cleanup"}
                 for host in ("framework", "caller") for mode in ("plain", "disclosure", "cleanup")]
        state = {"status": "PASS", "passed": True, "sourceUnchanged": True, "retired": True, "cases": cases}
        self.native["semanticUnavailable"] = state
        self.assertTrue(accepted())
        for index, key, bad in [(0, "case", "caller-plain"), (0, "guarded", False),
                                (0, "retired", False), (0, "inspectionPolls", True),
                                (0, "inspectionPolls", 1), (0, "recovered", False),
                                (0, "cleanup", True), (2, "cleanup", False), (2, "recovered", True)]:
            previous = cases[index][key]
            cases[index][key] = bad
            self.assertFalse(accepted())
            cases[index][key] = previous
        state["cases"] = cases[:-1]
        self.assertFalse(accepted())

    def test_queued_status_requires_both_real_boundaries_and_reentrant_packets(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticQueuedStatus",))
        cases = [{"case": f"{host}-{mode}", "boundaryInjections": 0 if mode == "reentrant" else 1,
                  "inspectionPolls": 0, "reentrant": mode == "reentrant", "recovered": mode != "reentrant",
                  "constructionPacketGuarded": mode == "reentrant",
                  "guarded": True, "retired": True} for host in ("framework", "caller") for mode in ("observe", "poll", "reentrant")]
        state = {"status": "PASS", "passed": True, "sourceUnchanged": True, "retired": True, "cases": cases}
        self.native["semanticQueuedStatus"] = state
        self.assertTrue(accepted())
        for index, key, bad in [(0, "case", "caller-observe"), (0, "guarded", False), (0, "retired", False),
                                (0, "boundaryInjections", True), (0, "boundaryInjections", 0),
                                (0, "inspectionPolls", False), (0, "inspectionPolls", 1),
                                (0, "recovered", False), (0, "reentrant", True),
                                (2, "recovered", True), (2, "reentrant", False), (2, "boundaryInjections", 1),
                                (2, "constructionPacketGuarded", False)]:
            previous = cases[index][key]
            cases[index][key] = bad
            self.assertFalse(accepted())
            cases[index][key] = previous
        state["cases"] = cases[:-1]
        self.assertFalse(accepted())

    def test_flow_requires_both_hosts_all_modes_actual_keys_and_admission_checks(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticFlows",))
        flags = ("immediateWithdrawal", "noInspectionPolls", "oldPacketsDenied", "predicateCannotRevive",
                 "freshAdmission", "ancestorRetained", "publicNativeAction", "callbacksStopped", "retired")
        cases = [{"case": f"{host}-{mode}", "actions": 2, "sourcePolls": 3,
                  **{key: True for key in flags}} for host in ("framework", "caller")
                 for mode in ("show", "switch", "keyed", "row-failed", "key-failed", "disclosure")]
        state = {"status": "PASS", "passed": True, "sourceUnchanged": True, "retired": True, "cases": cases}
        self.native["semanticFlows"] = state
        self.assertTrue(accepted())
        for field in ("passed", "sourceUnchanged", "retired"):
            state[field] = False
            self.assertFalse(accepted())
            state[field] = True
        for field, bad in [(key, False) for key in flags] + [("case", "caller-show"), ("actions", True),
                           ("actions", 1), ("sourcePolls", False), ("sourcePolls", 0)]:
            original = cases[0][field]
            cases[0][field] = bad
            self.assertFalse(accepted())
            cases[0][field] = original
        state["cases"] = cases[:-1]
        self.assertFalse(accepted())
        state["cases"] = cases
        self.assertTrue(accepted())

    def test_field_text_requires_all_fields_search_edit_inspection_and_retirement(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticFieldText",))
        flags = ("complete", "captionHelp", "helpSearch", "nativeEdit", "inspection", "reflow", "sourceUnchanged", "retired")
        state = {key: True for key in flags}
        state["status"] = "PASS"
        state["fieldCount"] = 133
        self.native["semanticFieldText"] = state
        self.assertTrue(accepted())
        state["status"] = "FAIL"
        self.assertFalse(accepted())
        state["status"] = "PASS"
        for key in flags:
            state[key] = False
            self.assertFalse(accepted())
            state[key] = True
        for wrong in (132, 134, "133", True):
            state["fieldCount"] = wrong
            self.assertFalse(accepted())
        state["fieldCount"] = 133
        self.assertTrue(accepted())

    def test_withdrawal_pass_requires_every_independent_cleanup_and_hidden_source_guard(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticWithdrawals",))
        names = [f"{host}-{mode}" for host in ("framework", "caller")
                 for mode in ("clean", "failed", "independent-rows", "independent-early")]
        names += ["caller-hide-a", "caller-hide-b"]
        cases = [{"case": name, "updatesStable": True, "cleanupWrites": 3,
                  "suspends": [1, 1, 1], "diagnosticAdmissionVerified": True,
                  "inspectionSourceReads": 0} for name in names]
        self.native["semanticWithdrawals"] = {"status": "PASS", "passed": True,
            "sourceUnchanged": True, "retired": True, "cases": cases}
        self.assertTrue(accepted())
        for field, bad in [("case", "caller-hide-a"), ("suspends", [1, 0, 1]),
                           ("diagnosticAdmissionVerified", False), ("inspectionSourceReads", 1),
                           ("inspectionSourceReads", False)]:
            original = cases[0][field]
            cases[0][field] = bad
            self.assertFalse(accepted())
            cases[0][field] = original
        self.native["semanticWithdrawals"]["cases"] = cases[:-1]
        self.assertFalse(accepted())

    def test_error_boundary_pass_requires_both_hosts_retirement_and_unchanged_source(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticErrors",))
        complete = {"status": "PASS", "frameworkBuilds": 2, "callerBuilds": 2,
                    "frameworkCloses": 2, "callerCloses": 2,
                    "frameworkPrivateCloses": 2, "callerPrivateCloses": 2,
                    "frameworkPrivateWithdrawn": True, "callerPrivateWithdrawn": True,
                    "frameworkPrivateRecovered": True, "callerPrivateRecovered": True,
                    "frameworkBytes": 0, "callerBytes": 0,
                    "sourceUnchanged": True, "retired": True, "captures": list(range(5)),
                    "frameworkFocusRecovered": True, "callerFocusRecovered": True,
                    "frameworkDisabledFocusRecovered": True, "callerDisabledFocusRecovered": True, "transientEffects": 0,
                    "frameworkStatusRequested": True, "callerStatusRequested": True, "editingDeferred": True, "lateStatusSuppressed": True,
                    "nativeStatusRequests": ["Recovery status: Needs attention", "Recovery status: Ready"] * 2}
        self.native["semanticErrors"] = dict(complete)
        self.assertTrue(accepted())
        for field in complete:
            for wrong in [None, "true", False, {}, []]:
                with self.subTest(field=field, wrong=wrong):
                    self.native["semanticErrors"][field] = wrong
                    self.assertFalse(accepted())
            self.native["semanticErrors"][field] = complete[field]

    def test_component_status_without_exact_mount_cleanup_and_source_facts_is_refused(self):
        def accepted():
            return successful_boot(self.process, self.native, self.library, self.target,
                                   "0.20.1", required_scenarios=("semanticComponents",))
        complete = {"status": "PASS", "passed": True, "sourceUnchanged": True,
                    "retiredUiDataZero": True, "keyedRowsVerified": True, "boundFieldsVerified": True, "boundFieldOperations": ["first", "second"], "textInputVerified": True, "disclosureVerified": True, "disclosureFactories": 2, "disclosureCloses": 2, "fieldPartsVerified": True, "standaloneFieldPartsVerified": True, "standaloneFieldPartFactories": 1, "standaloneFieldPartCloses": 1, "fieldPartFactories": 1, "fieldPartCloses": 1, "secondFieldPartFactories": 1, "secondFieldPartCloses": 1, "textInputOperations": ["raw", "repair"], "keyedRowFactories": 4, "keyedRowCloses": 4, "frameworkFactories": 1, "frameworkCloses": 1,
                    "externalFactories": 1, "externalCloses": 1, "externalDraws": 8,
                    "nativeChoicesVerified": True, "nativeQuerySubmits": 2,
                    "mountLifecycleUpdates": 8, "mountLifecycleSuspends": 2}
        self.native["semanticComponents"] = dict(complete)
        self.assertTrue(accepted())
        for field in complete:
            for wrong in [None, "true", False, {}, []]:
                with self.subTest(field=field, wrong=wrong):
                    self.native["semanticComponents"][field] = wrong
                    self.assertFalse(accepted())
            self.native["semanticComponents"][field] = complete[field]

    def test_held_stop_requires_truthful_storage_and_closed_delivery(self):
        for broken in [None, [], self.held_stops()[:1], list(reversed(self.held_stops()))]:
            with self.subTest(stops=broken):
                self.assertFalse(platform.complete_held_stops({"heldStops": broken}))
        for index, field, value in [(0, "writes", 1), (0, "receiptPresent", True),
                                     (1, "writes", 0), (1, "savedDistance", 7),
                                     (1, "persistence", "UNKNOWN"),
                                     (1, "application", "APPLIED"),
                                     (1, "privateObservationPresent", True)]:
            with self.subTest(index=index, field=field, value=value):
                stops = self.held_stops()
                stops[index][field] = value
                self.assertFalse(platform.complete_held_stops({"heldStops": stops}))
        self.assertTrue(platform.complete_held_stops({"heldStops": self.held_stops()}))

    def test_chooser_needs_actual_native_dialog_outcome(self):
        self.native["chooser"] = {"status": "PASS"}
        def accepted():
            return successful_boot(self.process, self.native, self.library,
                                   self.target, "0.20.1", required_scenarios=("chooser",))
        self.assertFalse(accepted())
        self.native["chooser"]["nativeFileDialogExercised"] = False
        self.assertFalse(accepted())
        self.native["chooser"]["nativeFileDialogExercised"] = True
        self.assertTrue(accepted())


class NativeItemShutdownTests(unittest.TestCase):
    @staticmethod
    def complete():
        return {"status": "PASS", "epilogueConfirmed": True, "workflowOpenAtStop": True,
                "outstandingUsesAtStop": 1, "nativeBytesAtStop": 1024, "outputBytesAtStop": 64,
                "rendererReturn": {"releaseCompleted": True, "released": True,
                                   "workflowClosed": True, "sourceUnchanged": True,
                                   "outstandingUses": 0, "nativeBytes": 0,
                                   "nativeResources": 0, "outputBytes": 0}}

    def test_pre_stop_success_cannot_qualify_shutdown(self):
        complete = self.complete()
        self.assertTrue(platform.complete_native_item_shutdown(complete))
        for key in complete:
            value = self.complete()
            del value[key]
            self.assertFalse(platform.complete_native_item_shutdown(value), key)
        for key in ("workflowOpenAtStop", "epilogueConfirmed"):
            value = self.complete()
            value[key] = False
            self.assertFalse(platform.complete_native_item_shutdown(value), key)
        value = self.complete()
        value["status"] = "RUNNING"
        self.assertFalse(platform.complete_native_item_shutdown(value))

    def test_renderer_return_must_prove_actual_release(self):
        for key in self.complete()["rendererReturn"]:
            for wrong in (None, "0", 1 if key in ("outstandingUses", "nativeBytes", "nativeResources", "outputBytes") else False):
                value = self.complete()
                value["rendererReturn"][key] = wrong
                self.assertFalse(platform.complete_native_item_shutdown(value), (key, wrong))
        for key in ("outstandingUsesAtStop", "nativeBytesAtStop", "outputBytesAtStop"):
            for wrong in (0, None, True):
                value = self.complete()
                value[key] = wrong
                self.assertFalse(platform.complete_native_item_shutdown(value), (key, wrong))


class SegmentedQualificationTests(unittest.TestCase):
    def test_match_requires_actual_values_and_complete_scope(self):
        checks = ["late-loaded section title reaches native navigation", "language reload relabels native navigation"] + [f"check-{i}" for i in range(13)]
        value = dict(status="PASS", closed=True, stage=14, authors=1, calls=9, checks=checks,
                     observations=[dict(accepted=v, calls=c) for v,c in zip((2,2,0,1), (3,4,6,9))], captures=[{}, {}, {}, {}])
        self.assertTrue(platform.segmented_match(value))
        for key, bad in (("authors",2), ("calls",10), ("closed",False), ("captures", []), ("observations", [])):
            changed = dict(value); changed[key] = bad
            self.assertFalse(platform.segmented_match(changed), key)


class PopupHostQualificationTests(unittest.TestCase):
    def test_all_eight_actual_capture_roles_are_retained_and_foreign_roles_refuse(self):
        with tempfile.TemporaryDirectory() as temporary:
            fixture = Path(temporary) / 'fixture'
            reports = Path(temporary) / 'reports'
            fixture.mkdir(); reports.mkdir()
            roles = platform.POPUP_CAPTURES
            self.assertEqual(8, len(roles))
            for name in roles:
                (fixture / name).write_bytes(b'fixture image payload')
            for reopen in (False, True):
                kept = retain_captures(fixture, reports, sorted(roles), roles, reopen)
                self.assertEqual(8, len(kept))
                self.assertTrue(all((reports / row['file']).is_file() for row in kept))
            with self.assertRaises(ValueError):
                retain_captures(fixture, reports, ['foreign.png'], roles, False)

    def packet(self):
        checks = [
            'saved background callback cannot act while covered',
            'covered callbacks never revive authority',
            'old callbacks remain revoked after parent resumes',
            'refused Escape keeps the original layer and persistent local feedback',
            'outside press dismisses only the nested popover',
            'native child suspends the whole modal flow',
            'old anchor does not silently retarget a later node',
            'originating branch retirement disposes only its popup',
            'all independent retirement hooks run and cleanup failure stays inspectable',
            'partial construction leaves the original root usable and releases child scopes',
        ]
        checks.extend(['final borrowed mount closure retires layers without closing its owner', 'READ withdrawal immediately hides popup traversal and narration', 'first Escape discards only the actual local text proposal', 'opening key repeats enter only one borrowed popup body', 'canonical popup edits the one original draft without persistence', 'auxiliary return restores the original settings owner and its edited draft', 'accepted canonical input clears its stale native error feedback', 'popup state charges the original root budget and failed admission releases its child', 'eight layers share one root and the ninth refuses before construction', 'closing an ancestor retires every descendant and releases aggregate scopes', 'GUI scale retains the original buffer caret selection and reachable Close', 'release outside a captured inner drag is not an outside dismissal press', 'active host closure finally retires its layers and old native callbacks'])
        return dict(status='PASS', stage=50, rootAuthors=1, borrowedBodies=1, borrowedEffects=1, settingsAuthors=1, closeAliasReady=True, closeAliasInvoked=True, checks=checks,
                    observations=[dict(phase=phase, subject='kept') for phase in
                                  ('wide', 'narrow', 'nested', 'anchored', 'closed')],
                    captures=[{} for _ in range(8)])

    def test_exit_or_pass_label_cannot_replace_modal_behavior_evidence(self):
        value = self.packet()
        self.assertTrue(platform.popup_hosts_match(value))
        for key, bad in [('stage', 41), ('closeAliasReady', False), ('closeAliasInvoked', False), ('rootAuthors', 2), ('observations', []),
                         ('checks', []), ('captures', []), ('status', 'RUNNING')]:
            changed = dict(value); changed[key] = bad
            self.assertFalse(platform.popup_hosts_match(changed), key)

    def test_missing_failure_or_stale_callback_case_refuses(self):
        value = self.packet()
        for omitted in value['checks']:
            changed = dict(value)
            changed['checks'] = [name for name in value['checks'] if name != omitted]
            self.assertFalse(platform.popup_hosts_match(changed), omitted)
        value['observations'][1]['subject'] = 'reset'
        self.assertFalse(platform.popup_hosts_match(value))

    def test_cli_admits_the_selected_popup_scene_before_any_native_launch(self):
        result = subprocess.run([sys.executable, str(Path(platform.__file__)), '--help'],
                                capture_output=True, text=True, timeout=10)
        self.assertEqual(0, result.returncode)
        self.assertIn('popup-hosts', result.stdout)


class ComposedPreviewEvidenceTests(unittest.TestCase):
    def test_retention_accepts_every_declared_capture_and_rejects_an_extra(self):
        names = [capture["file"].removeprefix("first-") for capture in self.packet()["captures"]]
        self.assertEqual(set(names), platform.COMPOSED_PREVIEW_CAPTURES)
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); fixture = root / "fixture"; reports = root / "reports"
            fixture.mkdir(); reports.mkdir()
            for name in names:
                (fixture / name).write_bytes(("capture retention fixture:" + name).encode())
            retained = retain_captures(fixture, reports, names, platform.COMPOSED_PREVIEW_CAPTURES, False)
            self.assertEqual(len(retained), len(platform.COMPOSED_PREVIEW_CAPTURES))
            for row in retained:
                self.assertEqual(row["sha256"], hashlib.sha256((reports / row["file"]).read_bytes()).hexdigest())
            with self.assertRaises(ValueError):
                retain_captures(fixture, reports, names + ["unexpected.png"], platform.COMPOSED_PREVIEW_CAPTURES, False)

    def packet(self):
        checks = ["invalid B cannot prevent initial applied A", "repaired B uses validated draft provenance",
                  "both native panes submit the same installed phase", "both native panes use the original shared camera",
                  "foreign frame cannot replace installed geometry", "out of order phase preserves both panes",
                  "focused viewports name the two semantic roles", "proven equal inputs release redundant B without discarding draft",
                  "later invalid B leaves applied A usable", "actual native retirement releases all three ledgers",
                  "previewing never writes settings", "actual held native uses defer the complete phase",
                  "focused descriptions include invalid distinct and equal comparison states",
                "equal candidate stays quiet while the original baseline role remains available",
                  "resource READ withdrawal immediately withholds cached metadata and private description",
                  "same provider ID with changed resource bytes replaces applied A",
                  "old generation port refuses late frames",
                  "original subject accepts the new complete value",
                  "subject replacement refuses an obsolete grouped frame",
                  "replacement subject keeps its source and original owner",
                  "hidden composition retires graphics without starting more preparation",
                  "reopened composition retains the subject camera editor and source",
                  "translated scaled viewport retains native focus and original state",
                  "two-branch replacement waits behind actual native uses",
                  "candidate removal invalidates the obsolete complete batch",
                  "remaining baseline admits a fresh independent phase",
                  "original Undo restores the previous field while A stays prepared",
                  "original Redo restores its field without replacing the baseline",
                  "original Revert restores its captured document without a write",
                  "Revert equality retires B and retains the same applied request",
                  "both native adapters retain real prior uses", "rapid grouped poses coalesce without claiming rendered work"]
        names = ["platform-composed-" + name + ".png" for name in ("applied-only", "initial", "motion", "scrub", "narrow", "equal", "generation", "scaled", "loading-initial", "loading-turn", "loading-revealed")]
        return dict(status="PASS", stage=17, phases=40, checks=checks,
                    loadingObservations=["short-wait-quiet", "long-wait-visible", "same-episode-later", "reveal-fresh", "reveal-long-wait-visible", "resolved-immediately-quiet"], loadingReducedMotion=True,
                    semanticDescriptions=True, privateMetadataWithdrawn=True,
                    lifecycleVerified=True, localizedScaled=True, obsoleteBatchInvalidated=True, historyVerified=True,
                    observations=[{} for _ in names], captures=[dict(file="first-"+name, sha256="a"*64) for name in names],
                    captureFrames={name: dict(requestedAfterFrame=10, capturedAfterFrame=14) for name in names},
                    finalOwnership={role: dict(bytes=0, resources=0) for role in ("native", "input", "output")})

    def test_requires_actual_named_results_capture_boundaries_and_all_retired_ledgers(self):
        packet = self.packet()
        self.assertTrue(platform.composed_previews_match(packet))
        for key in packet:
            changed = self.packet(); changed.pop(key)
            self.assertFalse(platform.composed_previews_match(changed), key)
        for check in packet["checks"]:
            changed = self.packet(); changed["checks"].remove(check)
            self.assertFalse(platform.composed_previews_match(changed), check)
        for role in ("native", "input", "output"):
            changed = self.packet(); changed["finalOwnership"][role]["bytes"] = 1
            self.assertFalse(platform.composed_previews_match(changed), role)
        changed = self.packet(); changed["checks"] = None
        self.assertFalse(platform.composed_previews_match(changed))
        for field in ("semanticDescriptions", "privateMetadataWithdrawn", "lifecycleVerified", "localizedScaled", "obsoleteBatchInvalidated", "historyVerified"):
            for invalid in (False, 1, "true", None):
                changed = self.packet(); changed[field] = invalid
                self.assertFalse(platform.composed_previews_match(changed), (field, invalid))
        for name in packet["captureFrames"]:
            changed = self.packet(); changed["captureFrames"][name]["capturedAfterFrame"] = 13
            self.assertFalse(platform.composed_previews_match(changed), name)

    def test_requires_retained_capture_identities_not_only_requested_names(self):
        packet = self.packet()
        for bad in ("platform-composed-initial.png", {}, dict(file="first-platform-composed-initial.png", sha256="unknown")):
            changed = self.packet(); changed["captures"][0] = bad
            self.assertFalse(platform.composed_previews_match(changed))
