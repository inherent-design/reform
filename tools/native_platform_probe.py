#!/usr/bin/env python3
"""Run one checked target's independent packaged consumer in disposable native fixtures."""

import argparse
import math
import hashlib
import json
import os
from pathlib import Path
import shutil
import stat
import tomllib
import uuid
import urllib.request
import zipfile

if __package__:
    from .native_config_probe import execute
    from .native_form_probe import create_fixture, cleanup_fixture, console_evidence, crash_evidence, configure_dedicated_fixture
    from .native_library import select_library
    from .targets import load_targets
else:
    from native_config_probe import execute
    from native_form_probe import create_fixture, cleanup_fixture, console_evidence, crash_evidence, configure_dedicated_fixture
    from native_library import select_library
    from targets import load_targets

ROOT = Path(__file__).resolve().parents[1]

FLOW_CASES = tuple(f"{host}-{mode}" for host in ("framework", "caller")
                   for mode in ("show", "switch", "keyed", "row-failed", "key-failed", "disclosure"))
QUEUED_CASES = tuple(f"{host}-{mode}" for host in ("framework", "caller")
                     for mode in ("observe", "poll", "reentrant"))

FLOW_FLAGS = ("immediateWithdrawal", "noInspectionPolls", "oldPacketsDenied", "predicateCannotRevive",
              "freshAdmission", "ancestorRetained", "publicNativeAction", "callbacksStopped", "retired")

PICKER_CAPTURES = {"platform-pickers-completion-feedback.png","platform-pickers-completion-stale.png","platform-pickers-completion-narrow.png","platform-pickers-completion-returned.png","platform-pickers-completion-standalone.png","platform-pickers-completion.png","platform-pickers-surface-diagnostic.png","platform-pickers-pointer.png","platform-pickers-task.png","platform-pickers-task-returned.png","platform-pickers-inline.png","platform-pickers-narrow.png"}


PREVIEW_CAPTURES = {"platform-preview-waiting-inspection.png"} | PICKER_CAPTURES | {f"platform-preview-keyboard-{phase}-{size}.png" for phase in ("idle", "ready", "preparing", "cancelled") for size in range(2)} | {"platform-previews-ready.png", "platform-previews-returned.png", "platform-preview-cancellation-debounced.png", "platform-preview-cancellation-queued.png", "platform-preview-cancellation-terminal.png", "platform-preview-cancellation-standalone.png", "platform-preview-basis-ready.png", "platform-profile-browser-wide.png", "platform-profile-browser-compact.png", "platform-profile-browser-returned.png", "platform-preview-selections-ready.png", "platform-preview-layout-wide.png", "platform-preview-layout-compact.png", "platform-preview-layout-returned.png", "platform-preview-section-input.png", "platform-preview-readonly-review.png", "platform-preview-readonly-nowrite.png"}

WORKSPACE_CAPTURES = {
    'platform-review-feedback-values.png',
    'platform-review-feedback-source.png',
    'platform-time-lane-initial.png',
    'platform-time-lane-point-initial.png',
    'platform-time-lane-point-preview.png',
    *{f'platform-time-transport-{phase}.png' for phase in ('initial', 'pending', 'held', 'withdrawn')},
    *{f'platform-time-lane-point-entry-{phase}.png' for phase in ('initial', 'preview', 'invalid', 'reflow')},
    'platform-time-lane-overlap.png',
    'platform-owner-gestures-pending.png',
    'platform-owner-gestures-readonly.png',
    'platform-owner-gestures-restored.png',
    'platform-caller-gestures-pending.png',
    'platform-caller-gestures-restored.png',
    'platform-form-gestures-pending.png',
    'platform-form-gestures-restored.png',
    'platform-field-order.png',
    'platform-recipe-viewer.png',
    'platform-form-root-actions-narrow.png',
    'platform-form-root-actions-wide.png',
    'platform-form-root-batch-changes.png',
    'platform-form-root-batch-narrow.png',
    'platform-form-root-batch-wide.png',
    'platform-form-root-close-narrow.png',
    'platform-form-root-close-wide.png',
    'platform-form-root-conflict.png',
    'platform-form-root-import-narrow.png',
    'platform-form-root-import-wide.png',
    'platform-form-root-inspection-narrow.png',
    'platform-form-root-inspection-wide.png',
    'platform-form-root-review-choices-narrow.png',
    'platform-form-root-review-choices-wide.png',
    'platform-form-workspace-actions-lifetime.png',
    'platform-form-workspace-chooser-adjacent.png',
    'platform-form-workspace-chooser-focused.png',
    'platform-form-workspace-chooser-return.png',
    'platform-form-workspace-defaults.png',
    'platform-form-workspace-information-inline.png',
    'platform-form-workspace-information-wide.png',
    'platform-form-workspace-long-navigation.png',
    'platform-form-workspace-narrow.png',
    'platform-form-workspace-reference-invalid.png',
    'platform-form-workspace-reference-manual-id.png',
    'platform-form-workspace-reference-titles.png',
    'platform-form-workspace-wide.png',
    'platform-loaded-sprite-block.png',
    'platform-loaded-sprite-before-prepare.png',
    'platform-loaded-sprite-before-draw.png',
    'platform-loaded-sprite-gui.png',
    'platform-loaded-block-0.png',
    'platform-loaded-block-1.png',
    'platform-loaded-block-3.png',
    'platform-isolated-chest-0.png',
    'platform-isolated-chest-1.png',
    'platform-isolated-chest-2.png',
    'platform-isolated-chest-3.png',
    'platform-curated-entity-0.png',
    'platform-curated-entity-1.png',
    'platform-curated-entity-2.png',
    'platform-curated-entity-3.png',


    'platform-loaded-item-stone.png',
    'platform-loaded-item-stone-orbit.png',
    'platform-loaded-item-1.png',
    'platform-loaded-item-2.png',
    'platform-loaded-item-small.png',
    'platform-loaded-item-returned.png',
    'platform-loaded-texture-small.png',
    'platform-loaded-texture.png',
    'platform-operation-small.png',
    'platform-operation-wide.png',
    'platform-operation-close-pending.png',
    'platform-operation-close-terminal.png',
    'platform-shell-canvas-failure.png',
    'platform-shell-document.png',
    'platform-shell-home.png',
    'platform-shell-maximum-hierarchy.png',
    'platform-task-catalogue.png',
    'platform-task-preview-before-prepare.png',
    'platform-task-preview-refused.png',
    'platform-task-preview-pre-draw.png',
    'platform-task-preview-small.png',
    'platform-task-preview.png',
    'platform-theme-input-alpha-0.png',
    'platform-theme-input-alpha-128.png',
    'platform-theme-input-alpha-255.png',
    'platform-theme-input-alpha-3.png',
    'platform-theme-input-native-alpha-3.png',
}


AUTHORING_CAPTURES = {
    'platform-form-catalog-localized.png',
    'platform-form-catalog-narrow.png',
    'platform-form-catalog-wide.png',
    'platform-form-collection-choices.png',
    'platform-form-collection-unbound.png',
    'platform-form-collection-previews.png',
    'platform-form-collection-preview-empty.png',
    'platform-form-collection-preview-one.png',
    'platform-form-conflict-invalid.png',
    'platform-form-conflict-narrow.png',
    'platform-form-conflict-review.png',
    'platform-form-dependencies-final.png',
    'platform-form-dependencies-inactive.png',
    'platform-form-graphic-texture.png',
    'platform-form-graphic-layers.png',
    'platform-form-graphic-orbit.png',
    'platform-form-import-repairable.png',
    'platform-form-import-review.png',
    'platform-form-numeric-initial.png',
    'platform-form-numeric-invalid.png',
    'platform-form-numeric-narrow.png',
    'platform-form-numeric-range.png',
    'platform-form-numeric-open-captions.png',
    'platform-form-numeric-caption-review.png',
    'platform-form-reference-block.png',
    'platform-form-reference-missing.png',
    'platform-form-review-diagnostics.png',
    'platform-form-review-export.png',
    'platform-form-review-narrow.png',
    'platform-form-structured-invalid.png',
    'platform-form-structured-ready.png',
    'platform-form-structured-composite.png',
    'platform-form-workflow-narrow.png',
    'platform-form-workflow-wide.png',
}


def retain_native_report(source, reports, reopen, role="native"):
    """Preserve the actual payload before capture admission or later interpretation can fail."""
    if not source.exists():
        return None
    if source.is_symlink() or not source.is_file() or source.stat().st_size > 16 * 1024 * 1024:
        raise ValueError("Native report is not a bounded regular file")
    if role not in {"native", "scene-failure", "native-unload", "native-process-exit"}:
        raise ValueError("Unrecognized native report role")
    saved = reports / (("reopen-" if reopen else "first-") + role + ".json")
    shutil.copy2(source, saved)
    return {"file": saved.name, "sha256": hashlib.sha256(saved.read_bytes()).hexdigest()}


def retain_structured_source(fixture, reports, reopen, token):
    """Retain this producer's source witness, including a partial failed-run observation."""
    marker = fixture / ".reform-form-fixture.json"
    expected = {"token": token, "purpose": "independent-native-form"}
    if fixture.is_symlink() or marker.is_symlink() or json.loads(marker.read_text()) != expected:
        raise ValueError("Structured source requires its original owned fixture")
    source = fixture / "config/reform_platform_example/structured.json"
    for parent in (fixture / "config", source.parent):
        if (parent.is_symlink() or parent.exists() and
                getattr(parent.lstat(), "st_file_attributes", 0)
                & getattr(stat, "FILE_ATTRIBUTE_REPARSE_POINT", 0)):
            raise ValueError("Structured source parent must not be a symbolic link")
    if not source.exists() and not source.is_symlink():
        return None
    identity = lambda value: (value.st_dev, value.st_ino, value.st_size, value.st_mtime_ns)
    metadata = lambda value: (*identity(value), value.st_ctime_ns)
    observed = source.stat(follow_symlinks=False)
    if (not stat.S_ISREG(observed.st_mode)
            or getattr(observed, "st_file_attributes", 0)
            & getattr(stat, "FILE_ATTRIBUTE_REPARSE_POINT", 0)):
        raise ValueError("Structured source must not be a link or reparse point")
    flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) | getattr(os, "O_BINARY", 0)
    with os.fdopen(os.open(source, flags), "rb") as stream:
        before = os.fstat(stream.fileno())
        if identity(observed) != identity(before):
            raise ValueError("Structured source changed before witness reading: "
                             f"path identity {identity(observed)}, open identity {identity(before)}")
        if not stat.S_ISREG(before.st_mode) or not 0 < before.st_size <= 1024 * 1024:
            raise ValueError("Structured source is not a bounded regular file")
        body = stream.read(1024 * 1024 + 1)
        after = os.fstat(stream.fileno())
    final_path = source.stat(follow_symlinks=False)
    # Windows path stat and fstat can report different meanings for ctime. Keep both
    # timestamp guards, comparing each API to itself rather than dropping that check.
    if (len(body) != before.st_size or metadata(before) != metadata(after)
            or metadata(observed) != metadata(final_path)
            or identity(after) != identity(final_path)
            or json.loads(marker.read_text()) != expected):
        raise ValueError("Structured source changed during witness retention")
    saved = reports / (("reopen-" if reopen else "first-") + "structured-source.json")
    with saved.open("xb") as stream:
        stream.write(body)
    return dict(file=saved.name, sha256=hashlib.sha256(body).hexdigest(), bytes=len(body),
                sourceDevice=before.st_dev, sourceInode=before.st_ino,
                observation="after command return; native exit evidence is separate")


def retain_captures(fixture, reports, names, allowed, reopen):
    if not isinstance(names, list):
        raise ValueError("Native capture list exceeds its bound")
    if names and not allowed:
        raise ValueError("Unrecognized native capture")
    if len(names) > len(allowed):
        raise ValueError("Native capture list exceeds its bound")
    seen = set()
    for name in names:
        if not isinstance(name, str) or name not in allowed:
            raise ValueError("Unrecognized native capture")
        if name in seen:
            raise ValueError("Duplicate native capture")
        seen.add(name)
    captures = []
    for name in names:
        source = fixture / name
        if source.is_symlink() or not source.is_file() or source.stat().st_size > 8 * 1024 * 1024:
            raise ValueError("Native capture is absent or exceeds its bound")
        saved = reports / (("reopen-" if reopen else "first-") + name)
        shutil.copy2(source, saved)
        captures.append({"file": saved.name, "sha256": hashlib.sha256(saved.read_bytes()).hexdigest()})
    return captures


def complete_held_stops(world):
    stops = world.get("heldStops")
    return (isinstance(stops, list) and len(stops) == 2
            and all(isinstance(stop, dict) and stop.get("status") == "PASS"
                    and stop.get("phase") == phase and stop.get("writes") == writes
                    and stop.get("savedDistance") == distance
                    and stop.get("closedBeforeRelease") is True
                    and stop.get("queuedRepliesOnly") is True
                    and stop.get("outstandingCalls") == 0
                    and stop.get("editorReportValid") is False
                    and stop.get("receiptPresent") is bool(writes)
                    and (not writes or (stop.get("persistence") == "SAVED"
                                        and stop.get("application") == "UNAVAILABLE"
                                        and stop.get("privateObservationPresent") is False))
                    for stop, (phase, writes, distance) in
                    zip(stops, [("PREPARE", 0, 7), ("RETURN", 1, 9)])))


def complete_native_item_shutdown(value):
    if not isinstance(value, dict):
        return False
    closed = value.get("rendererReturn")
    return (value.get("status") == "PASS" and value.get("epilogueConfirmed") is True
            and value.get("workflowOpenAtStop") is True
            and all(type(value.get(k)) is int and value[k] > 0
                    for k in ("outstandingUsesAtStop", "nativeBytesAtStop", "outputBytesAtStop"))
            and isinstance(closed, dict)
            and all(closed.get(k) is True
                    for k in ("releaseCompleted", "released", "workflowClosed", "sourceUnchanged"))
            and all(type(closed.get(k)) is int and closed[k] == 0
                    for k in ("outstandingUses", "nativeBytes", "nativeResources", "outputBytes")))


def runtime_artifacts_match(native, library, target, viewer_input=None):
    artifacts = native.get("runtimeArtifacts")
    viewers = native.get("recipeViewers", {})
    witnesses = {"reform": "design/inherent/reform/minecraft/configuration/ServerSettings.class",
                 "jei": "mezz/jei/api/IModPlugin.class", "emi": "dev/emi/emi/api/EmiApi.class"}
    if (not isinstance(artifacts, dict) or not isinstance(viewers, dict)
            or not set(viewers).issubset({"jei", "emi"})
            or set(artifacts) != {"reform"} | set(viewers)):
        return False
    originals = [] if viewer_input is None else viewer_input.get("inputs", [viewer_input])
    if {original["provider"] for original in originals} != set(viewers):
        return False
    if any(not isinstance(original.get("version"), str) or not original["version"]
           or not isinstance(original.get("modVersion", original["version"]), str)
           or not original.get("modVersion", original["version"])
           or viewers.get(original["provider"]) != original.get("modVersion", original["version"])
           for original in originals):
        return False
    for identity, fact in artifacts.items():
        if (not isinstance(fact, dict) or not isinstance(fact.get("path"), str)
                or not Path(fact["path"]).is_absolute() or not fact["path"].endswith(".jar")
                or type(fact.get("bytes")) is not int or not 0 < fact["bytes"] <= 64 * 1024 * 1024
                or fact.get("witness") != witnesses[identity]
                or fact.get("resourceMatchesArchive") is not True
                or not isinstance(fact.get("resource"), str) or not fact["resource"]):
            return False
        for key in ("sha256", "witnessSha256"):
            value = fact.get(key)
            if not isinstance(value, str) or len(value) != 64 or any(c not in "0123456789abcdef" for c in value):
                return False
    if target.get("remapMinecraft") is True:
        return True
    return (artifacts["reform"]["sha256"] == library.sha256
            and all(artifacts.get(original["provider"], {}).get("sha256") == original["sha256"]
                    for original in originals))


def retain_runtime_artifacts(native, store):
    """Rehash actual reported loader archives and retain one immutable copy per content hash."""
    retained = {}
    store.mkdir(parents=True, exist_ok=True)
    for identity, fact in native["runtimeArtifacts"].items():
        source = Path(fact["path"])
        if (source.is_symlink() or not source.is_file() or source.stat().st_size != fact["bytes"]
                or hashlib.sha256(source.read_bytes()).hexdigest() != fact["sha256"]):
            raise ValueError("Actual runtime archive differs from its native observation: " + identity)
        destination = store / (fact["sha256"] + ".jar")
        if not destination.exists():
            with source.open("rb") as read, destination.open("xb") as write:
                shutil.copyfileobj(read, write)
        if (destination.is_symlink() or not destination.is_file()
                or destination.stat().st_size != fact["bytes"]
                or hashlib.sha256(destination.read_bytes()).hexdigest() != fact["sha256"]):
            raise ValueError("Retained runtime archive differs from its identity: " + identity)
        retained[identity] = {"path": str(destination), "sha256": fact["sha256"], "bytes": fact["bytes"]}
    return retained


def viewport_navigation_match(facts):
    if (not isinstance(facts, dict) or facts.get("passed") is not True or facts.get("status") != "PASS"
            or any(type(facts.get(key)) is not int or facts[key] != value for key, value in (
                ("stage", 10), ("preparations", 3), ("documentOwners", 0), ("finalNativeBytes", 0),
                ("finalNativeResources", 0), ("finalInputBytes", 0), ("finalOutputBytes", 0),
                ("finalInputResources", 0), ("finalOutputResources", 0)))
            or type(facts.get("draws")) is not int or facts["draws"] < 6
            or not isinstance(facts.get("checks"), list) or len(facts["checks"]) < 40):
        return False
    required = {"plain wheel stays unhandled for the parent", "plain wheel leaves the camera unchanged",
                "actual Shift is held for viewport wheel", "actual Shift-left drag pans horizontally",
                "released Shift restores parent wheel admission", "viewport does not install redundant navigation tooltip"}
    if not required.issubset(facts["checks"]):
        return False
    inputs = facts.get("inputObservations")
    if (type(facts.get("inactiveWindowTicks")) is not int or not 0 <= facts["inactiveWindowTicks"] <= 600
            or not isinstance(inputs, list) or len(inputs) != 11):
        return False
    for row in inputs:
        if (not isinstance(row, dict) or row.get("viewState") != "READY"
                or any(row.get(key) is not True for key in (
                    "windowActive", "sameScreen", "sameChild", "widgetActive", "widgetVisible",
                    "viewVisible", "currentPrepared", "admitted"))):
            return False
    pixels = facts.get("pixelSamples")
    if (not isinstance(pixels, list) or len(pixels) != 3
            or [row.get("label") for row in pixels if isinstance(row, dict)] != ["initial", "navigated", "reflow"]):
        return False
    for row in pixels:
        if (type(row.get("coloredPixels")) is not int or type(row.get("regionPixels")) is not int
                or not 128 <= row["coloredPixels"] <= row["regionPixels"]):
            return False
    samples = facts.get("samples")
    if not isinstance(samples, list) or len(samples) != 3:
        return False
    return [row.get("label") for row in samples if isinstance(row, dict)] == ["initial", "navigated", "reflow"] and all(
        isinstance(row.get("camera"), dict) and all(
            type(row["camera"].get(key)) in (int, float) and math.isfinite(row["camera"][key])
            for key in ("yaw", "pitch", "zoom", "panX", "panY"))
        and type(row.get("draws")) is int and row["draws"] > 0 for row in samples)


def measured_layout_matches(facts):
    if not isinstance(facts, dict):
        return False
    observed = facts.get("layoutObservations")
    if not isinstance(observed, dict):
        return False
    for mode in ("wide", "compact", "returned"):
        item = observed.get(mode)
        if not isinstance(item, dict):
            return False
        for name in ("list", "artwork", "preview"):
            box = item.get(name)
            if (not isinstance(box, dict)
                    or any(type(box.get(axis)) is not int for axis in ("x", "y", "width", "height"))
                    or box["width"] < 1 or box["height"] < 1):
                return False
        choices, artwork, preview = item["list"], item["artwork"], item["preview"]
        if mode == "compact":
            if abs(choices["x"] - preview["x"]) > 16 or preview["y"] <= artwork["y"] + artwork["height"]:
                return False
        elif choices["x"] + choices["width"] > preview["x"]:
            return False
    return True


def measured_grid_matches(facts):
    if not isinstance(facts, dict) or facts.get("gridMode") is not True or facts.get("gridSpans") is not True:
        return False
    if not measured_layout_matches(facts):
        return False
    for mode in ("wide", "returned"):
        boxes = facts["layoutObservations"][mode]
        models, artwork, preview = boxes["list"], boxes["artwork"], boxes["preview"]
        if (artwork["width"] <= models["width"] or artwork["x"] != models["x"]
                or artwork["y"] <= preview["y"] + preview["height"]):
            return False
    return True


WITHDRAWAL_CASES = tuple(f"{host}-{mode}" for host in ("framework", "caller")
                         for mode in ("clean", "failed", "independent-rows", "independent-early")) + ("caller-hide-a", "caller-hide-b")

SCOPED_THEME_CAPTURES = {f"platform-theme-{host}-{phase}.png" for host in ("framework", "caller") for phase in ("wide", "compact", "withdrawn")}
PADDING_CAPTURES = {f"platform-padding-{host}-{phase}.png" for host in ("framework", "caller") for phase in ("wide", "refused", "returned", "denied")}
BACKGROUND_CAPTURES = {name.replace("padding-", "background-") for name in PADDING_CAPTURES}
CLIP_CAPTURES = {f"platform-clip-{host}-{phase}.png" for host in ("framework", "caller") for phase in ("wide", "empty", "returned", "denied")}


CLIP_CONTROL_CAPTURES = {f"platform-clip-control-{phase}.png" for phase in ("visible", "clipped", "returned")}


CLIP_OVERLAY_CAPTURES = {f"platform-clip-overlay-{phase}.png" for phase in
                         ("wide", "partial", "returned", "hover-baseline", "hover-visible", "hover-clipped", "hover-returned")}


CLIP_COMPLETION_CAPTURES = {f"platform-clip-overlay-{phase}.png" for phase in ("wide", "partial", "returned")}


def clip_preview_match(facts, caller=False):
    if (not isinstance(facts, dict) or facts.get("passed") is not True or facts.get("status") != "PASS"
            or any(facts.get(k) is not caller for k in ("callerOwned", "noWorkflow", "borrowedEditorRetained"))
            or type(facts.get("prepares")) is not int or facts["prepares"] != 1
            or any(facts.get(k) is not True for k in ("clipQuiet", "resourcesRetained", "recovered", "released"))
            or any(type(facts.get(k)) is not int or facts[k] != 0 for k in ("inputBytes", "nativeBytes", "sceneBytes"))):
        return False
    s = facts.get("samples")
    if not isinstance(s, dict) or set(s) != {"visible", "empty", "settled-empty", "returned"}:
        return False
    if any(not isinstance(v, dict) for v in s.values()):
        return False
    if any(s[k].get("phase") != "READY" or s[k].get("closing") is not False or type(s[k].get("prepares")) is not int or s[k]["prepares"] != 1
           or s[k].get("componentOpen") is not True
           or any(type(s[k].get(n)) is not int or s[k][n] < 0 for n in ("attempts", "draws", "widgetWidth", "outstandingUses"))
           or type(s[k].get("outputBytes")) is not int or s[k]["outputBytes"] <= 0
           or type(s[k].get("nativeBytes")) is not int or s[k]["nativeBytes"] <= 0 for k in s):
        return False
    return (all(native_clip_composite_match(s[k]) for k in ("visible", "returned"))
            and all(type(s[k].get("nativeComposites")) is int and s[k]["nativeComposites"] > 0
                    and type(s[k].get("nativeClipMismatches")) is int and s[k]["nativeClipMismatches"] == 0 for k in s)
            and s["empty"]["nativeComposites"] == s["settled-empty"]["nativeComposites"]
            and s["returned"]["nativeComposites"] > s["settled-empty"]["nativeComposites"]
            and all(type(s[k].get("meshInsidePixels")) is int and s[k]["meshInsidePixels"] > 32
                    for k in ("visible", "returned"))
            and type(s["empty"].get("meshInsidePixels")) is int and s["empty"]["meshInsidePixels"] == 0
            and all(type(s[k].get("meshOutsidePixels")) is int and s[k]["meshOutsidePixels"] == 0
                    for k in ("visible", "empty", "returned"))
            and all(type(s[k].get("markerPixels")) is int for k in ("empty", "visible", "returned"))
            and s["empty"].get("markerPixels") == 0
            and s["empty"]["widgetWidth"] <= 500
            and s["visible"].get("markerPixels", 0) > 64 and s["returned"].get("markerPixels", 0) > 64
            and s["empty"].get("attempts") == s["settled-empty"].get("attempts")
            and s["returned"].get("draws", 0) > s["settled-empty"].get("draws", 0)
            and s["settled-empty"].get("outstandingUses") == 0)


def native_clip_composite_match(sample):
    value = sample.get("nativeComposite")
    if (not isinstance(value, dict) or value.get("enabled") is not True or value.get("matches") is not True
            or any(type(sample.get(k)) is not int for k in ("widgetX", "widgetY", "widgetWidth", "widgetHeight"))):
        return False
    raster = value.get("raster")
    if (not isinstance(raster, list) or len(raster) != 4 or any(type(n) is not int for n in raster)
            or min(raster[2:]) <= 0):
        return False
    left, top = max(sample["widgetX"] + 500, raster[0]), max(sample["widgetY"], raster[1])
    expected = [left, top, min(sample["widgetX"] + sample["widgetWidth"], raster[0] + raster[2]) - left,
                min(sample["widgetY"] + sample["widgetHeight"], raster[1] + raster[3]) - top]
    if min(expected[2:]) <= 0:
        return False
    if value.get("path") == "native-gl-composite" and value.get("units") == "framebuffer":
        scale = sample.get("guiScale")
        if (type(scale) not in (int, float) or not math.isfinite(scale) or scale <= 0
                or type(sample.get("framebufferHeight")) is not int):
            return False
        expected = [int(expected[0] * scale), int(sample["framebufferHeight"] - (expected[1] + expected[3]) * scale),
                    int(expected[2] * scale), int(expected[3] * scale)]
    elif not (value.get("path") == "native-extracted-blit" and value.get("units") == "gui"):
        return False
    return all(isinstance(value.get(k), list) and len(value[k]) == 4
               and all(type(n) is int for n in value[k]) and value[k] == expected for k in ("actual", "expected"))


def empty_query_feedback_match(value):
    return (isinstance(value, dict)
            and value.get("source") == "READY" and value.get("searching") == "READY"
            and type(value.get("choices")) is int and value["choices"] == 0
            and all(value.get(key) is False for key in ("after", "available", "nativeListActive"))
            and value.get("code") == "reference.no_choices"
            and value.get("reason") == "No matching choices. Change the search."
            and isinstance(value.get("reading"), str)
            and "No matching choices. Change the search." in value["reading"]
            and "Wait for available choices" not in value["reading"])


def query_wheel_match(value):
    return (isinstance(value, dict)
            and all(value.get(key) is True for key in
                    ("handled", "sameList", "sameDraft", "activeUnchanged", "noSourceWork"))
            and type(value.get("beforeY")) is int and type(value.get("afterY")) is int
            and value["beforeY"] == value["afterY"]
            and value.get("anchor") == "fixture:profile_001")


def query_thumb_match(value):
    return (isinstance(value, dict)
            and all(value.get(k) is True for k in (
                "downHandled", "capturedAfterDown", "capturedAfterFrames", "dragHandled",
                "capturedAfterDrag", "releasedOutside", "sameList", "sameDraft",
                "activeUnchanged", "noSourceWork"))
            and value.get("postReleaseDragHandled") is False
            and value.get("anchor") == "fixture:profile_001")


def readonly_preview_match(value):
    if not isinstance(value, dict):
        return False
    facts = value.get("readOnlyProviderFacts")
    return (all(value.get(k) is True for k in (
                "passed", "reviewPreviewVerified", "readOnlyPreviewVerified", "readOnlySourceUnchanged"))
            and type(value.get("prepares")) is int and value["prepares"] == 2
            and type(value.get("readOnlyEditorOpens")) is int and value["readOnlyEditorOpens"] == 1
            and type(value.get("visiblePixels")) is int and value["visiblePixels"] >= 128
            and all(type(value.get(k)) is int and value[k] == 0
                    for k in ("inputBytes", "nativeBytes", "sceneBytes"))
            and isinstance(facts, list) and len(facts) == 2
            and all(isinstance(f, dict) and f.get("writable") is writable
                    and type(f.get("inputBytes")) is int and f["inputBytes"] > 0
                    and type(f.get("distance")) is int and f["distance"] == 77
                    and f.get("basis") == "DRAFT"
                    for f, writable in zip(facts, (True, False))))


def late_preview_read_match(value):
    if not isinstance(value, dict):
        return False
    if not all(value.get(k) is True for k in (
            "producedBeforeWithdrawal", "cancelledBeforeDelivery", "returnedLateResult",
            "sameAttempt", "sameDraft", "restoreDidNotPrepare")):
        return False
    positive = ("inputBytesHeld", "chargedBeforeDelivery", "drawsBefore", "drawsAfter")
    zero = ("nativeBeforeDelivery", "outputBeforeDelivery", "inputAfterDrain",
            "nativeAfterDrain", "outputAfterDrain")
    return (all(type(value.get(k)) is int and value[k] > 0 for k in positive)
            and all(type(value.get(k)) is int and value[k] == 0 for k in zero)
            and value["inputBytesHeld"] == value["chargedBeforeDelivery"]
            and value["drawsBefore"] == value["drawsAfter"]
            and value.get("resultState") in ("CANCELLED", "STALE", "REFUSED"))


def preview_cancellation_match(value):
    if not isinstance(value, dict) or value.get("passed") is not True:
        return False
    if (type(value.get("prepares")) is not int or value["prepares"] != 5
            or value.get("sourceUnchanged") is not True
            or value.get("scopesRetired") is not True
            or not all(type(value.get(k)) is int and value[k] == 0
                       for k in ("inputBytes", "nativeBytes", "sceneBytes"))):
        return False
    samples = value.get("cancellation")
    names = ("idle", "ready", "debounceBefore", "debounceAfter", "queuedBefore",
             "queuedAfter", "queuedDrained", "enteredBefore", "enteredAfter", "terminal")
    if not isinstance(samples, dict) or not all(isinstance(samples.get(k), dict) for k in names):
        return False
    counts = dict(zip(names, (0, 1, 1, 1, 3, 3, 3, 5, 5, 5)))
    phases = {"idle": "IDLE", "ready": "READY", "debounceBefore": "DEBOUNCING",
              "queuedBefore": "QUEUED", "enteredBefore": "PREPARING",
              "enteredAfter": "CANCELLING", "terminal": "CANCELLED"}
    for name in names:
        row = samples[name]
        if type(row.get("prepares")) is not int or row["prepares"] != counts[name]:
            return False
        if row.get("cancelActive") is not (name in ("debounceBefore", "queuedBefore", "enteredBefore")):
            return False
        if name in phases and row.get("phase") != phases[name]:
            return False
    pending, quiet = samples["debounceBefore"], samples["debounceAfter"]
    before, after = samples["queuedBefore"], samples["queuedAfter"]
    entered, draining = samples["enteredBefore"], samples["enteredAfter"]
    pending_reading, pending_issues = pending.get("rootNarration"), pending.get("issueCodes")
    if (not isinstance(pending_reading, str) or "Preview update pending…" in pending_reading
            or "prepare it again" in pending_reading.lower()
            or not isinstance(pending_issues, list)
            or any(not isinstance(code, str) or not code or code == "preview.stale"
                   for code in pending_issues)):
        return False
    if (pending.get("pending") is not True or quiet.get("pending") is not False
            or type(quiet.get("quietMillis")) is not int or quiet["quietMillis"] < 240
            or before.get("oldDone") is not False or before.get("queuedDone") is not False
            or after.get("oldDone") is not False or after.get("queuedDone") is not True
            or after.get("queuedState") != "CANCELLED"
            or entered.get("attemptDone") is not False or draining.get("attemptDone") is not False
            or samples["queuedDrained"].get("oldDone") is not True
            or samples["queuedDrained"].get("oldState") != "CANCELLED"
            or samples["terminal"].get("attemptDone") is not True):
        return False
    for a, b in ((before, after), (entered, draining)):
        if (type(a.get("inputBytes")) is not int or a["inputBytes"] <= 0
                or type(b.get("inputBytes")) is not int or a["inputBytes"] != b["inputBytes"]):
            return False
    return all(type(samples[name].get(k)) is int and samples[name][k] == 0
               for name in ("queuedDrained", "terminal")
               for k in ("inputBytes", "nativeBytes", "sceneBytes"))


def field_disclosure_geometry_match(value):
    if (not field_disclosure_match(value) or type(value.get("geometryVersion")) is not int
            or value["geometryVersion"] != 1 or value.get("environmentRestored") is not True):
        return False
    cases = value.get("environments")
    if not isinstance(cases, list) or len(cases) != 4:
        return False

    def box(row):
        return (isinstance(row, dict)
                and all(type(row.get(k)) is int for k in ("x", "y", "width", "height"))
                and row["width"] > 0 and row["height"] > 0)

    def contains(clip, at):
        return (box(clip) and box(at) and at["x"] >= clip["x"] and at["y"] >= clip["y"]
                and at["x"] + at["width"] <= clip["x"] + clip["width"]
                and at["y"] + at["height"] <= clip["y"] + clip["height"])

    for index, case in enumerate(cases):
        language, scale = ("en_us" if index < 2 else "de_de"), (2 if index % 2 == 0 else 3)
        if (not isinstance(case, dict) or type(case.get("index")) is not int or case["index"] != index
                or case.get("language") != language or case.get("requestedScale") != scale
                or type(case.get("actualScale")) not in (int, float) or case["actualScale"] != scale
                or case.get("sameInput") is not True or case.get("sourceUnchanged") is not True
                or type(case.get("caret")) is not int or case["caret"] != 1 or case.get("selection") != "ad"
                or type(case.get("guiWidth")) is not int or case["guiWidth"] <= 0
                or type(case.get("guiHeight")) is not int or case["guiHeight"] <= 0
                or type(case.get("framebufferWidth")) is not int or case["framebufferWidth"] <= 0
                or type(case.get("framebufferHeight")) is not int or case["framebufferHeight"] <= 0
                or type(case.get("resourceLanguageReloaded")) is not bool
                or index == 2 and case["resourceLanguageReloaded"] is not True):
            return False
        facts = case.get("observations")
        if (not isinstance(facts, dict) or not isinstance(facts.get("error"), str) or not facts["error"]
                or not isinstance(facts.get("collapsedNarration"), str)
                or facts["error"] not in facts["collapsedNarration"]
                or facts.get("focused") is not True or facts.get("inputHidden") is not True
                or facts.get("raw") != "bad id"):
            return False
        geometry = case.get("geometry")
        if not isinstance(geometry, dict) or set(geometry) != {"expanded", "collapsed"}:
            return False
        for phase, row in geometry.items():
            if (not isinstance(row, dict) or row.get("phase") != phase
                    or any(row.get(k) is not True for k in ("focused", "sameDraft", "sameOwner", "sourceUnchanged", "textFits"))
                    or type(row.get("requestedAfterFrame")) is not int):
                return False
            error, neighbor = row.get("error"), row.get("neighbor")
            if not isinstance(error, dict) or not isinstance(neighbor, dict):
                return False
            for draw in (error, neighbor):
                if (not contains(draw.get("clip"), draw.get("bounds"))
                        or type(draw.get("frame")) is not int
                        or draw["frame"] < row["requestedAfterFrame"] + 2):
                    return False
            if not contains(error["clip"], row.get("control")):
                return False
            required = 12 if phase == "expanded" else 10
            above = error["bounds"]["y"] - row["control"]["y"] - row["control"]["height"]
            below = neighbor["bounds"]["y"] - error["bounds"]["y"] - error["bounds"]["height"]
            if (row.get("requiredAboveGap") != required or row.get("requiredFollowingGap") != 10
                    or row.get("aboveErrorGap") != above or above < required
                    or row.get("followingGap") != below or below < 10):
                return False
            wrap = row.get("descriptionWrap")
            if (not isinstance(wrap, dict) or type(wrap.get("lines")) is not int or wrap["lines"] < 2
                    or not contains(wrap.get("clip"), wrap.get("bounds"))
                    or type(wrap.get("frame")) is not int
                    or wrap["frame"] < row["requestedAfterFrame"] + 2):
                return False
    return True


def field_disclosure_footer_match(value):
    if (not field_disclosure_geometry_match(value)
            or type(value.get("footerVersion")) is not int or value["footerVersion"] != 1
            or value.get("reviewCauseVisible") is not True or value.get("reviewReturned") is not True):
        return False
    facts = value["observations"]
    repaired = facts.get("repairedDocumentNarration")
    if (facts.get("repairedFooterCleared") is not True or not isinstance(repaired, str)
            or facts["error"] in repaired):
        return False
    for case in value["environments"]:
        error = case["observations"]["error"]
        for sample in case["geometry"].values():
            summary = sample.get("validationSummary")
            reading = sample.get("documentNarration")
            draw = sample.get("statusPaint")
            if (not isinstance(summary, str) or not summary or not isinstance(reading, str)
                    or summary not in reading or error in reading or summary in repaired
                    or type(sample.get("footerCausePaints")) is not int
                    or sample["footerCausePaints"] != 0 or not isinstance(draw, dict)
                    or draw.get("kind") != "document-status"
                    or type(draw.get("frame")) is not int
                    or draw["frame"] < sample["requestedAfterFrame"] + 2):
                return False
            at = draw.get("bounds")
            if (not isinstance(at, dict)
                    or any(type(at.get(k)) is not int for k in ("x", "y", "width", "height"))
                    or at["x"] < 0 or at["y"] < 0 or at["width"] <= 0 or at["height"] <= 0
                    or at["x"] + at["width"] > case["guiWidth"]
                    or at["y"] + at["height"] > case["guiHeight"]):
                return False
    return True


def field_disclosure_reading_match(value):
    return (field_disclosure_footer_match(value)
            and type(value.get("readingVersion")) is int and value["readingVersion"] == 1
            and all(sample["validationSummary"] + "\n" in sample["documentNarration"]
                    and sample["validationSummary"] + ". " not in sample["documentNarration"]
                    and isinstance(sample.get("controlNarration"), str)
                    and case["observations"]["error"] in sample["controlNarration"]
                    for case in value["environments"] for sample in case["geometry"].values()))


def field_review_geometry_match(value):
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or type(value.get("reviewGeometryVersion")) is not int
            or value["reviewGeometryVersion"] != 1):
        return False
    cases, captures, frames = (value.get(k) for k in ("reviewGeometry", "captures", "captureFrames"))
    original = value.get("observations")
    navigation = value.get("reviewNavigationVersion") == 1
    if (not isinstance(cases, list) or len(cases) != 4
            or not isinstance(captures, list) or len(captures) != (17 if navigation else 13)
            or not isinstance(frames, dict) or not isinstance(original, dict)
            or not isinstance(original.get("error"), str) or not original["error"]):
        return False
    names = set()
    for capture in captures:
        if (not isinstance(capture, dict) or not isinstance(capture.get("file"), str)
                or not capture["file"].startswith(("first-", "reopen-"))
                or not isinstance(capture.get("sha256"), str) or len(capture["sha256"]) != 64):
            return False
        names.add(capture["file"].removeprefix("first-").removeprefix("reopen-"))
    required = {f"platform-field-disclosure-{i}-{phase}.png" for i in range(4)
                for phase in ("expanded", "collapsed")}
    required |= {f"platform-field-disclosure-review-{i}.png" for i in range(4)}
    required.add("platform-field-disclosure-repaired.png")
    if navigation:
        required |= {f"platform-field-disclosure-navigation-{i}.png" for i in range(4)}
    if names != required:
        return False

    def box(row):
        return (isinstance(row, dict)
                and all(type(row.get(k)) is int for k in ("x", "y", "width", "height"))
                and row["width"] > 0 and row["height"] > 0)

    def contains(clip, at):
        return (box(clip) and box(at) and at["x"] >= clip["x"] and at["y"] >= clip["y"]
                and at["x"] + at["width"] <= clip["x"] + clip["width"]
                and at["y"] + at["height"] <= clip["y"] + clip["height"])

    for index, case in enumerate(cases):
        if (not isinstance(case, dict) or type(case.get("index")) is not int or case["index"] != index
                or case.get("language") != ("en_us" if index < 2 else "de_de")
                or type(case.get("actualScale")) not in (int, float)
                or case["actualScale"] != (2 if index % 2 == 0 else 3)
                or any(case.get(k) is not True for k in ("focused", "sameOwner", "sameDraft", "sourceUnchanged"))
                or any(type(case.get(k)) is not int for k in (
                    "guiWidth", "guiHeight", "requestedAfterFrame", "nativeTabs", "nativeScrolls"))
                or case["requestedAfterFrame"] < 0
                or not 1 <= case["nativeTabs"] <= 128 or not 0 <= case["nativeScrolls"] <= 18
                or case.get("error") != original["error"]
                or not isinstance(case.get("controlNarration"), str) or not case["controlNarration"]):
            return False
        window = dict(x=0, y=0, width=case["guiWidth"], height=case["guiHeight"])
        wrap, lines = case.get("wrap"), case.get("glyphLines")
        if (not isinstance(wrap, dict)
                or any(type(wrap.get(k)) is not int for k in ("x", "y", "width"))
                or not contains(window, wrap.get("bounds"))
                or not contains(wrap.get("clip"), wrap["bounds"])
                or not contains(wrap["clip"], case.get("control"))
                or not contains(window, case["control"])
                or type(wrap.get("frame")) is not int
                or wrap["frame"] < case["requestedAfterFrame"] + 2
                or type(wrap.get("lines")) is not int or not 1 <= wrap["lines"] <= 32
                or not isinstance(lines, list) or len(lines) != wrap["lines"]):
            return False
        for at, line in enumerate(lines):
            if (not isinstance(line, dict) or type(line.get("line")) is not int or line["line"] != at
                    or not isinstance(line.get("text"), str) or not line["text"]
                    or line.get("frame") != wrap["frame"]
                    or not contains(window, line.get("bounds"))
                    or not contains(line.get("clip"), line["bounds"])
                    or not contains(wrap["bounds"], line["bounds"])
                    or line["bounds"]["x"] != wrap["x"]
                    or line["bounds"]["y"] != wrap["y"] + at * line["bounds"]["height"]):
                return False
        if "".join("".join(line["text"] for line in lines).split()) != "".join(case["error"].split()):
            return False
        name = f"platform-field-disclosure-review-{index}.png"
        frame = frames.get(name)
        if (case.get("capture") != name or not isinstance(frame, dict)
                or any(type(frame.get(k)) is not int for k in ("requestedAfterFrame", "capturedAfterFrame"))
                or frame["requestedAfterFrame"] < wrap["frame"]
                or frame["capturedAfterFrame"] < frame["requestedAfterFrame"] + 4
                or frame.get("screen") != "design.inherent.reform.minecraft.client.ReviewScreen"):
            return False
    return True


def field_review_navigation_match(value, require_neutral_counter=True):
    if (type(require_neutral_counter) is not bool
            or not isinstance(value, dict) or value.get("status") != "PASS"
            or type(value.get("reviewNavigationVersion")) is not int
            or value["reviewNavigationVersion"] != 1
            or not isinstance(value.get("reviewNavigationTarget"), str)
            or not value["reviewNavigationTarget"]):
        return False
    cases, frames = value.get("reviewNavigation"), value.get("captureFrames")
    if not isinstance(cases, list) or len(cases) != 4 or not isinstance(frames, dict):
        return False
    for index, row in enumerate(cases):
        if (not isinstance(row, dict) or type(row.get("index")) is not int or row["index"] != index
                or row.get("language") != ("en_us" if index < 2 else "de_de")
                or type(row.get("actualScale")) not in (int, float)
                or row["actualScale"] != (2 if index % 2 == 0 else 3)
                or row.get("targetField") != value["reviewNavigationTarget"]
                or any(row.get(k) is not True for k in (
                    "beforeFocusMatched", "beforeContained", "afterFocusMatched", "afterContained",
                    "afterCaptureFocusMatched", "sameOwner", "sameDraft", "sourceUnchanged", "collapsed"))
                or row.get("raw") != "bad id"
                or row.get("returnRefused") is not False
                or type(row.get("nativeTabs")) is not int or not 0 <= row["nativeTabs"] <= 128
                or type(row.get("enterHandled")) is not bool
                or type(row.get("neutralCounter")) is not bool
                or require_neutral_counter and row["neutralCounter"] is not True
                or not isinstance(row.get("reviewReading"), str)
                or not isinstance(row.get("expectedCounter"), str) or not row["expectedCounter"]
                or require_neutral_counter and row["expectedCounter"] not in row["reviewReading"]
                or any(type(row.get(k)) is not int for k in ("requestedAfterFrame", "frame"))
                or row["requestedAfterFrame"] < 0 or row["frame"] < row["requestedAfterFrame"] + 4):
            return False
        for prefix, root, caption in (
                ("before", "ReviewScreen", row.get("goToCaption")),
                ("after", "SettingsScreen", row.get("triggerCaption")),
                ("afterCapture", "SettingsScreen", row.get("triggerCaption"))):
            path = row.get("afterCapturedPath" if prefix == "afterCapture" else prefix + "Path")
            if (not isinstance(path, list) or not 2 <= len(path) <= 32
                    or any(not isinstance(p, dict) or not isinstance(p.get("class"), str)
                           or not p["class"] or type(p.get("identity")) is not int for p in path)
                    or path[0]["class"] != "design.inherent.reform.minecraft.client." + root
                    or not isinstance(caption, str) or not caption or path[-1].get("caption") != caption
                    or type(row.get(prefix + "TargetIdentity")) is not int
                    or path[-1]["identity"] != row[prefix + "TargetIdentity"]):
                return False
        name = f"platform-field-disclosure-navigation-{index}.png"
        frame = frames.get(name)
        if (row.get("capture") != name or not isinstance(frame, dict)
                or any(type(frame.get(k)) is not int for k in ("requestedAfterFrame", "capturedAfterFrame"))
                or frame["requestedAfterFrame"] < row["frame"]
                or frame["capturedAfterFrame"] < frame["requestedAfterFrame"] + 4
                or type(row.get("afterCaptureFrame")) is not int
                or row["afterCaptureFrame"] < frame["capturedAfterFrame"]
                or frame.get("screen") != "design.inherent.reform.minecraft.client.SettingsScreen"):
            return False
    return True


def field_disclosure_match(value):
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or any(value.get(key) is not True for key in ("passed", "restored", "sourceUnchanged"))
            or any(type(value.get(key)) is not int or value[key] != 1 for key in ("factories", "retires"))):
        return False
    row = value.get("observations")
    if not isinstance(row, dict):
        return False
    error = row.get("error")
    return (isinstance(error, str) and bool(error)
            and isinstance(row.get("collapsedNarration"), str)
            and error in row["collapsedNarration"]
            and row.get("focused") is True and row.get("inputHidden") is True
            and row.get("raw") == "bad id"
            and row.get("repairedErrorCleared") is True
            and isinstance(row.get("repairedNarration"), str)
            and error not in row["repairedNarration"])


def preview_keyboard_match(value):
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or any(value.get(k) is not True for k in ("passed", "sourceUnchanged", "scopesRetired"))
            or type(value.get("prepares")) is not int or value["prepares"] != 2
            or any(type(value.get(k)) is not int or value[k] != 0
                   for k in ("inputBytes", "nativeBytes", "sceneBytes"))):
        return False
    captures = value.get("captures")
    frames = value.get("captureFrames")
    expected_names = {f"platform-preview-keyboard-{phase}-{size}.png"
                      for phase in ("idle", "ready", "preparing", "cancelled") for size in range(2)}
    if (not isinstance(captures, list) or len(captures) != 8
            or not isinstance(frames, dict) or set(frames) != expected_names):
        return False
    actual_names = set()
    for capture in captures:
        if (not isinstance(capture, dict) or not isinstance(capture.get("file"), str)
                or not capture["file"].startswith(("first-", "reopen-"))
                or not isinstance(capture.get("sha256"), str) or len(capture["sha256"]) != 64):
            return False
        actual_names.add(capture["file"].removeprefix("first-").removeprefix("reopen-"))
    if actual_names != expected_names:
        return False
    for frame in frames.values():
        if (not isinstance(frame, dict)
                or any(type(frame.get(k)) is not int for k in ("requestedAfterFrame", "capturedAfterFrame"))
                or frame["requestedAfterFrame"] < 0
                or frame["capturedAfterFrame"] < frame["requestedAfterFrame"] + 4):
            return False
    rows = value.get("samples")
    if not isinstance(rows, list) or not rows or len(rows) > 32:
        return False
    seen = set()
    for row in rows:
        if (not isinstance(row, dict)
                or row.get("phase") not in ("IDLE", "READY", "PREPARING", "CANCELLED")
                or row.get("size") not in ("regular", "compact")
                or row.get("target") not in ("Subject preview", "Rotate right", "Prepare preview", "Cancel preparation")
                or any(row.get(k) is not True for k in ("focused", "contained"))
                or type(row.get("tabs")) is not int or not 0 <= row["tabs"] <= 128
                or not isinstance(row.get("narration"), str) or row["target"] not in row["narration"]
                or not isinstance(row.get("rootNarration"), str) or not row["rootNarration"]
                or type(row.get("frame")) is not int or row["frame"] < 1):
            return False
        bounds = row.get("bounds")
        if (not isinstance(bounds, list) or len(bounds) != 4
                or any(type(x) is not int for x in bounds) or min(bounds[2:]) <= 0):
            return False
        dimensions = (row.get("windowWidth"), row.get("windowHeight"))
        if (any(type(x) is not int for x in dimensions)
                or dimensions != ((960, 720) if row["size"] == "regular" else (854, 480))
                or any(type(row.get(k)) is not int or row[k] < 1 for k in ("guiWidth", "guiHeight"))
                or type(row.get("draws")) is not int or row["draws"] < 0
                or row["phase"] == "READY" and row["target"] == "Subject preview" and row["draws"] < 1):
            return False
        if (type(row.get("configuredGuiScale")) is not int or row["configuredGuiScale"] != 2
                or type(row.get("rasterGuiScale")) not in (int, float) or row["rasterGuiScale"] != 2):
            return False
        expected_prepares = {"IDLE": 0, "READY": 1, "PREPARING": 2, "CANCELLED": 2}[row["phase"]]
        if type(row.get("prepares")) is not int or row["prepares"] != expected_prepares:
            return False
        key = row["phase"], row["size"], row["target"]
        if key in seen:
            return False
        seen.add(key)
    return all((phase, size, target) in seen
               for phase in ("IDLE", "READY", "PREPARING", "CANCELLED")
               for size in ("regular", "compact")
               for target in ("Subject preview", "Cancel preparation" if phase == "PREPARING" else "Prepare preview"))


def preview_feedback_match(value):
    if (not isinstance(value, dict) or type(value.get("feedbackVersion")) is not int
            or value["feedbackVersion"] != 3):
        return False
    samples = value.get("feedback")
    if not isinstance(samples, dict) or set(samples) != {"pending", "terminal", "standalone"}:
        return False
    cancellation = value.get("cancellation")
    if (not isinstance(cancellation, dict) or not isinstance(cancellation.get("debounceAfter"), dict)
            or cancellation["debounceAfter"].get("phase") != "CANCELLED"):
        return False
    for name, row in samples.items():
        if not isinstance(row, dict):
            return False
        frames = [row.get(k) for k in ("frame", "requestedAfterFrame", "frameSequence")]
        if (any(type(v) is not int for v in frames) or frames[1] < 0
                or frames[0] < frames[1] + 2 or not 0 <= frames[2] - frames[0] <= 2):
            return False
        texts = row.get("paneTexts")
        issues = row.get("issues")
        expected = "Prepare a preview" if name == "standalone" else (
            issues[0].get("text") if isinstance(issues, list) and issues and isinstance(issues[0], dict)
            else "No prepared preview.")
        if (not isinstance(texts, list) or not texts or len(texts) > 16
                or any(text != expected for text in texts)
                or not isinstance(row.get("narration"), str)):
            return False
        if name == "standalone":
            if (row.get("hostPhase") != "IDLE" or row.get("viewClosed") is not True
                    or row.get("editorStillOpen") is not True
                    or type(row.get("unexpectedSourceCalls")) is not int
                    or row["unexpectedSourceCalls"] != 0 or expected not in row["narration"]):
                return False
        else:
            if (row.get("taskPhase") != "CANCELLED"
                    or row.get("hostPhase") != ("STALE" if name == "pending" else "CANCELLED")):
                return False
            reading = row.get("rootNarration")
            if (not isinstance(reading, str) or "Preview preparation cancelled." not in reading
                    or name == "pending" and row.get("newDemandReset") is not True):
                return False
            issues = row.get("issues")
            if (not isinstance(issues, list) or not issues
                    or any(not isinstance(issue, dict) or not isinstance(issue.get("code"), str)
                           or not issue["code"] or not isinstance(issue.get("text"), str) or not issue["text"]
                           or issue["text"] not in row["narration"] or issue["text"] not in reading for issue in issues)):
                return False
    return True


def preview_replacement_match(value):
    if not isinstance(value, dict) or set(value) != {"held", "queued", "drained", "close"}:
        return False
    if any(not isinstance(v, dict) for v in value.values()):
        return False
    for key, count in (("held", 18), ("queued", 18), ("drained", 19), ("close", 20)):
        sample = value[key]
        if type(sample.get("entries")) is not int or sample["entries"] != count:
            return False
    for key in ("held", "queued", "close"):
        sample = value[key]
        if (type(sample.get("inputBytes")) is not int or sample["inputBytes"] <= 0
                or sample.get("enteredDone") is not False):
            return False
    queued, drained = value["queued"], value["drained"]
    return (queued.get("bEntered") is False and queued.get("cEntered") is False
            and queued.get("bDone") is True and queued.get("bState") == "STALE"
            and drained.get("enteredDone") is True
            and drained.get("oldState") in ("CANCELLED", "STALE", "REFUSED")
            and all(drained.get(k) is True for k in ("currentIsC", "candidateMatches", "cameraMatches"))
            and value["close"].get("ownerClosed") is True)


def completion_feedback_match(value):
    if (not isinstance(value, dict) or value.get("completeStatus") is not True
            or value.get("allTextWithinClip") is not True
            or value.get("status") != "Reference source changed; refresh its choices"
            or type(value.get("frame")) is not int or value["frame"] < 1
            or type(value.get("lineCount")) is not int or not 2 <= value["lineCount"] <= 32
            or value.get("baselineFactories") != 6
            or type(value.get("sourceFactories")) is not int or value["sourceFactories"] not in (0, 1)
            or not isinstance(value.get("lines"), list)
            or len(value["lines"]) != value["lineCount"]):
        return False
    texts = []
    for line in value["lines"]:
        if (not isinstance(line, dict) or line.get("contained") is not True
                or not isinstance(line.get("text"), str) or not line["text"].strip()):
            return False
        bounds, clip = line.get("bounds"), line.get("clip")
        if any(not isinstance(box, dict) or any(type(box.get(k)) is not int for k in
                ("left", "top", "right", "bottom")) for box in (bounds, clip)):
            return False
        if not (clip["left"] <= bounds["left"] < bounds["right"] <= clip["right"]
                and clip["top"] <= bounds["top"] < bounds["bottom"] <= clip["bottom"]):
            return False
        texts.append(line["text"].strip())
    return " ".join(texts) == value["status"]


def clip_completion_match(facts):
    if (not isinstance(facts, dict) or facts.get("scopeMode") != "completion-only"
            or facts.get("passed") is not True or facts.get("status") != "PASS"
            or any(type(facts.get(key)) is not int or facts[key] != value for key, value in
                   (("factories", 1), ("retirements", 1), ("activations", 0), ("lookups", 0), ("tooltipSchedules", 0)))
            or any(facts.get(key) is not True for key in ("popupClosed", "recoveryQuiet", "clippedEnterPreserved"))
            or any(facts.get(key) is not False for key in ("hoverPositive", "hoverNegative"))):
        return False
    observed = facts.get("facts")
    if not isinstance(observed, dict) or set(observed) != {"wide", "partial", "returned"}:
        return False
    for phase, item in observed.items():
        if (not isinstance(item, dict) or item.get("raw") != "fixture:profile_00"
                or item.get("focused") is not True or type(item.get("cursor")) is not int
                or item["cursor"] != 2 or item.get("selected") != "xtu"
                or type(item.get("narratedPopup")) is not bool
                or type(item.get("inputNarratedPopup")) is not bool
                or phase != "returned" and any(item[key] is not (phase == "wide")
                    for key in ("narratedPopup", "inputNarratedPopup"))):
            return False
    for key in ("generation", "searches"):
        values = [item.get(key) for item in observed.values()]
        if any(type(value) is not int or value < 1 for value in values) or len(set(values)) != 1:
            return False
    enter = facts.get("enter")
    return (isinstance(enter, dict)
            and all(enter.get(k) is True for k in ("pressed", "focused", "wholeDraftUnchanged", "sameOwner", "sourceUnchanged"))
            and type(enter.get("handled")) is bool
            and all(enter.get(k) is False for k in ("rootPopup", "inputPopup"))
            and enter.get("raw") == "fixture:profile_00" and type(enter.get("cursor")) is int
            and enter["cursor"] == 2 and enter.get("selected") == "xtu"
            and all(type(enter.get(k)) is int and enter[k] == observed["partial"][k]
                    for k in ("generation", "searches")))


def help_policy_match(value):
    if not isinstance(value, dict):
        return False
    if any(value.get(key) is not True for key in (
            "complete", "leaveQuiet", "removedQuiet", "helpNavigationPreservedDraft", "restoredOwner")):
        return False
    for phase in ("delayedHover", "rehover", "keyboardFocus"):
        observation = value.get(phase)
        if (not isinstance(observation, dict) or observation.get("clock") != "native Util.getMillis"
                or any(type(observation.get(key)) is not int or observation[key] <= 0
                       for key in ("refreshes", "schedules"))):
            return False
        first = observation.get("first")
        if (not isinstance(first, dict)
                or any(type(first.get(key)) is not int or first[key] < 0
                       for key in ("eligibleAtMillis", "scheduledAtMillis", "elapsedMillis"))
                or first["scheduledAtMillis"] - first["eligibleAtMillis"] != first["elapsedMillis"]
                or any(type(first.get(key)) is not bool for key in ("hovered", "focused", "keyboard"))):
            return False
        if phase == "keyboardFocus":
            if not first["focused"] or not first["keyboard"] or first["hovered"]:
                return False
        elif first["elapsedMillis"] < 300 or not first["hovered"]:
            return False
    return True


def clip_overlays_match(facts):
    if (not isinstance(facts, dict) or facts.get("passed") is not True or facts.get("status") != "PASS"
            or any(type(facts.get(key)) is not int or facts[key] != value
                   for key, value in (("factories", 1), ("retirements", 1), ("activations", 0), ("lookups", 0)))
            or any(facts.get(key) is not True for key in ("popupClosed", "recoveryQuiet", "hoverPositive", "hoverNegative"))
            or type(facts.get("tooltipSchedules")) is not int or facts["tooltipSchedules"] < 2):
        return False
    observed = facts.get("facts")
    if not isinstance(observed, dict) or set(observed) != {"wide", "partial", "returned", "hover-visible", "hover-clipped", "hover-returned"}:
        return False
    for phase in ("wide", "partial", "returned"):
        item = observed[phase]
        if (not isinstance(item, dict) or item.get("raw") != "fixture:profile_00"
                or item.get("focused") is not True or type(item.get("cursor")) is not int
                or item["cursor"] != 2 or item.get("selected") != "xtu"
                or type(item.get("narratedPopup")) is not bool
                or phase != "returned" and item["narratedPopup"] is not (phase == "wide")
                or type(item.get("inputNarratedPopup")) is not bool
                or phase == "partial" and item["inputNarratedPopup"] is not False):
            return False
    a, b = observed["partial"], observed["returned"]
    if any(type(a.get(key)) is not int or type(b.get(key)) is not int or a[key] != b[key]
           for key in ("generation", "searches")):
        return False
    return True


def clip_controls_match(facts):
    if (not isinstance(facts, dict) or facts.get("passed") is not True or facts.get("status") != "PASS"
            or any(type(facts.get(key)) is not int or facts[key] != value
                   for key, value in (("factories", 1), ("components", 1), ("disposals", 1), ("tabs", 16)))
            or not isinstance(facts.get("checks"), list) or len(facts["checks"]) < 30):
        return False
    geometry = facts.get("geometry")
    if not isinstance(geometry, dict) or set(geometry) != {"visible", "clipped", "returned"}:
        return False
    for phase in ("visible", "clipped", "returned"):
        item = geometry[phase]
        if (not isinstance(item, dict) or item.get("raw") != "65"
                or type(item.get("cursor")) is not int or item["cursor"] != 1
                or item.get("selected") != "5" or item.get("inputFocused") is not (phase != "clipped")
                or any(type(item.get(key)) is not int for key in
                       ("rootX", "rootY", "rootWidth", "rootHeight", "inputX", "inputY", "inputWidth"))):
            return False
        if phase == "clipped":
            if item.get("rootDragging") is not False or item["inputX"] + item["inputWidth"] >= item["rootX"] + 214:
                return False
        elif item["inputX"] < item["rootX"] + 214:
            return False
    return True


def clipping_match(facts):
    if (not isinstance(facts, dict) or facts.get("passed") is not True
            or facts.get("status") != "PASS" or not isinstance(facts.get("cases"), list)
            or len(facts["cases"]) != 2):
        return False
    hosts = []
    for case in facts["cases"]:
        if (not isinstance(case, dict) or case.get("passed") is not True
                or case.get("scopeRetired") is not True
                or any(type(case.get(key)) is not int or case[key] != value for key, value in
                       (("factories", 1), ("partialActions", 1), ("hiddenActions", 0), ("publicActions", 1)))
                or not isinstance(case.get("recovered"), dict)
                or case["recovered"].get("query") != "held"
                or type(case["recovered"].get("cursor")) is not int
                or case["recovered"]["cursor"] != 1
                or case["recovered"].get("highlighted") != "el"):
            return False
        pixels = case.get("pixels")
        if not isinstance(pixels, dict) or set(pixels) != {"wide", "empty", "returned", "denied"}:
            return False
        for phase in ("wide", "returned", "denied"):
            item = pixels.get(phase)
            if (not isinstance(item, dict) or any(type(item.get(key)) is not int or item[key] < 1
                    for key in ("imageWidth", "guiWidth"))):
                return False
            for role, expected in (("inner", 230), ("outer", 260)):
                bounds = item.get(role)
                if not isinstance(bounds, dict) or type(bounds.get("pixels")) is not int:
                    return False
                if phase == "denied":
                    if bounds["pixels"] != 0:
                        return False
                elif (bounds["pixels"] <= 0 or type(bounds.get("width")) is not int
                        or bounds["width"] != round(expected * item["imageWidth"] / item["guiWidth"])):
                    return False
        hosts.append(case.get("host"))
    return sorted(hosts, key=str) == ["caller", "framework"]


def padding_match(facts):
    if (not isinstance(facts, dict) or facts.get("passed") is not True
            or facts.get("status") != "PASS" or not isinstance(facts.get("cases"), list)
            or len(facts["cases"]) != 2):
        return False
    hosts = []
    for case in facts["cases"]:
        if (not isinstance(case, dict) or case.get("passed") is not True
                or case.get("readWithdrawn") is not True
                or any(type(case.get(k)) is not int or case[k] != expected
                       for k, expected in (("outsideWidth", 220), ("insideWidth", 200), ("factories", 1)))
                or not isinstance(case.get("pixels"), dict)
                or any(type(case["pixels"].get(p)) is not int or case["pixels"][p] <= 10
                       for p in ("wide", "refused", "returned"))
                or type(case["pixels"].get("denied")) is not int or case["pixels"]["denied"] != 0):
            return False
        hosts.append(case.get("host"))
    return sorted(hosts, key=str) == ["caller", "framework"]


def background_match(facts):
    if not padding_match(facts) or facts.get("decorativeBackgrounds") is not True:
        return False
    for case in facts["cases"]:
        if (case.get("backgroundOrder") is not True or case.get("paintedReadWithdrawn") is not True
                or not isinstance(case.get("backgrounds"), dict)):
            return False
        for phase in ("wide", "refused", "returned", "denied"):
            frame = case["backgrounds"].get(phase)
            if not isinstance(frame, dict) or any(type(frame.get(k)) is not int or frame[k] < 1
                                                for k in ("imageWidth", "imageHeight", "guiWidth", "guiHeight")):
                return False
            for role in ("outer", "inner", "nested", "private"):
                bounds = frame.get(role)
                if not isinstance(bounds, dict) or any(type(bounds.get(k)) is not int for k in ("pixels", "x", "y", "width", "height")):
                    return False
                count, width, height = bounds["pixels"], bounds["width"], bounds["height"]
                if count == 0:
                    if (bounds["x"], bounds["y"], width, height) != (-1, -1, 0, 0):
                        return False
                elif (count < 1 or width < 1 or height < 1 or count > width * height
                      or bounds["x"] < 0 or bounds["y"] < 0
                      or bounds["x"] + width > frame["imageWidth"] or bounds["y"] + height > frame["imageHeight"]):
                    return False
            if phase in ("wide", "returned"):
                if any(frame[role]["pixels"] <= 10 for role in ("outer", "inner", "nested", "private")):
                    return False
                iw, ih, gw, gh = (frame[k] for k in ("imageWidth", "imageHeight", "guiWidth", "guiHeight"))
                if (any(frame[role]["width"] * gw != expected * iw
                        for role, expected in (("outer", 240), ("nested", 220), ("inner", 200)))
                        or (frame["nested"]["x"] - frame["outer"]["x"]) * gw != 13 * iw
                        or (frame["outer"]["height"] - frame["nested"]["height"]) * gh != 14 * ih):
                    return False
            elif frame["private"]["pixels"] != 0:
                return False
    return True


def child_geometry_match(facts):
    if not background_match(facts) or facts.get("measuredChildGeometry") is not True:
        return False
    for case in facts["cases"]:
        if case.get("childBoundsChecked") is not True:
            return False
        for phase in ("wide", "returned"):
            frame = case["backgrounds"][phase]
            control, paint = frame.get("fixedControl"), frame.get("fixed")
            if (not isinstance(control, dict) or not isinstance(paint, dict)
                    or any(type(control.get(k)) is not int for k in ("x", "y", "width", "height"))
                    or any(type(paint.get(k)) is not int for k in ("x", "width", "pixels"))
                    or control["width"] != 220 or control["height"] < 1 or paint["pixels"] <= 10
                    or paint["width"] * frame["guiWidth"] != control["width"] * frame["imageWidth"]
                    or paint["x"] * frame["guiWidth"] != control["x"] * frame["imageWidth"]):
                return False
    return True


def preview_close_match(facts):
    if (not isinstance(facts, dict) or facts.get("passed") is not True or facts.get("status") != "PASS"
            or not isinstance(facts.get("cases"), list) or len(facts["cases"]) != 2):
        return False
    for index, phase in enumerate(("IDLE", "READY")):
        case = facts["cases"][index]
        if (not isinstance(case, dict) or case.get("phase") != phase
                or any(case.get(key) is not True for key in ("editorClosed", "scopeClosed", "workflowClosed", "fileUnchanged"))
                or any(type(case.get(key)) is not int or case[key] != 0 for key in ("inputBytes", "outputBytes", "nativeBytes"))
                or type(case.get("providerEntries")) is not int or case["providerEntries"] != index):
            return False
        for key in ("drawsBeforeClose", "outputBytesBeforeClose", "nativeBytesBeforeClose"):
            if type(case.get(key)) is not int or (case[key] <= 0 if index else case[key] != 0):
                return False
    return True


def scoped_themes_match(facts):
    if (not isinstance(facts, dict) or facts.get("passed") is not True
            or facts.get("status") != "PASS" or not isinstance(facts.get("cases"), list)
            or len(facts["cases"]) != 2):
        return False
    hosts = []
    for case in facts["cases"]:
        if (not isinstance(case, dict) or case.get("passed") is not True
                or type(case.get("wideListHeight")) is not int or case["wideListHeight"] <= 100
                or type(case.get("factories")) is not int or case["factories"] != 5
                or not isinstance(case.get("pixels"), dict)):
            return False
        hosts.append(case.get("host"))
        for phase in ("wide", "compact", "withdrawn"):
            pixels = case["pixels"].get(phase)
            if not isinstance(pixels, dict) or any(type(pixels.get(k)) is not int or pixels[k] < 0 for k in ("teal", "yellow", "private")):
                return False
        wide = case["pixels"]["wide"]
        if wide["teal"] <= 10 or wide["yellow"] <= 0 or wide["private"] <= 10 or case["pixels"]["withdrawn"]["private"] != 0:
            return False
    return sorted(hosts, key=str) == ["caller", "framework"]


def color_capture_reflow_match(value):
    facts = value.get("facts") if isinstance(value, dict) else None
    capture = facts.get("captureReflow") if isinstance(facts, dict) else None
    if (not isinstance(capture, dict) or capture.get("complete") is not True
            or capture.get("outsideBounds") is not True):
        return False
    states = []
    for phase in ("before", "narrow", "returned"):
        state = capture.get(phase)
        if not isinstance(state, dict) or any(state.get(key) is not True for key in (
                "windowActive", "sameAuxiliary", "sameOriginalWidget", "focused")):
            return False
        if (state.get("stageActive") is not False
                or type(state.get("draftVersion")) is not int or state["draftVersion"] < 0
                or type(state.get("ownerRed")) not in (int, float) or state["ownerRed"] != 0.1
                or not isinstance(state.get("proposalMessage"), str)
                or not 0 < len(state["proposalMessage"]) <= 512):
            return False
        bounds = state.get("bounds")
        if (not isinstance(bounds, list) or len(bounds) != 4
                or any(type(number) is not int for number in bounds)
                or bounds[2] <= 0 or bounds[3] <= 0):
            return False
        states.append(state)
    return (states[0]["bounds"] != states[1]["bounds"]
            and states[0]["bounds"] == states[2]["bounds"]
            and len({state["proposalMessage"] for state in states}) == 1
            and len({state["draftVersion"] for state in states}) == 1)


def color_boundaries_match(value):
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or type(value.get("stage")) is not int or value["stage"] != 29):
        return False
    facts = value.get("facts")
    boundary = facts.get("boundaries") if isinstance(facts, dict) else None
    if not isinstance(boundary, dict) or any(boundary.get(key) is not True for key in (
            "draftRevisionRevokedProposal", "freshProposalAfterExplicitReopen",
            "originalOwnerClosureRevoked", "closedOwnerCallbackInert",
            "closedOwnerReturnPreservedWorkflow")):
        return False
    expected = ((4, -2, -2, 1), (-2, 4, -2, 0))
    samples = boundary.get("acceptedExtremes")
    if not isinstance(samples, list) or len(samples) != len(expected):
        return False
    for sample, values in zip(samples, expected):
        if not isinstance(sample, dict) or set(sample) != {"red", "green", "blue", "alpha"}:
            return False
        for channel, expected_value in zip(("red", "green", "blue", "alpha"), values):
            actual = sample[channel]
            if type(actual) not in (int, float) or actual != expected_value:
                return False
    costs = boundary.get("callbackCosts")
    if not isinstance(costs, dict) or costs.get("scope") != (
            "Synchronous fixture-dispatched native callbacks in this JVM; excludes async work, rendering and physical input"):
        return False
    for kind in ("text", "pointer"):
        if type(costs.get(kind + "Events")) is not int or costs[kind + "Events"] <= 0:
            return False
        mean, maximum = costs.get(kind + "MeanMillis"), costs.get(kind + "MaximumMillis")
        if (type(mean) not in (int, float) or type(maximum) not in (int, float)
                or not 0 <= mean <= maximum < float("inf")):
            return False
    return True


def color_persistence_match(value):
    if not isinstance(value, dict) or value.get("status") != "PASS" or value.get("stage") != 14:
        return False
    f = value.get("facts")
    if (not isinstance(f, dict) or type(f.get("reopened")) is not bool
            or any(f.get(k) is not True for k in ("loadedClean", "savedClean", "sameEditor", "unselectedDataPreserved", "sourceUntouchedUntilSave", "schemaPreserved", "closed"))
            or f.get("persistence") != "SAVED" or not isinstance(f.get("application"), str)):
        return False
    original, authored = (0.1, 0x123456, "0x8012ab34"), (0.15, 0xabcdef, "0x44112233")
    loaded, saved = (authored, original) if f["reopened"] else (original, authored)
    if (tuple(f.get("loaded" + k) for k in ("Red", "Packed", "Hex")) != loaded
            or tuple(f.get("saved" + k) for k in ("Red", "Packed", "Hex")) != saved
            or type(f.get("stagesBeforeSave")) is not int or f["stagesBeforeSave"] != (0 if f["reopened"] else 3)):
        return False
    for k in ("loadedSourceSha256", "savedSourceSha256"):
        h = f.get(k)
        if not isinstance(h, str) or len(h) != 64 or any(c not in "0123456789abcdef" for c in h):
            return False
    return (f["loadedSourceSha256"] != f["savedSourceSha256"]
            and f.get("savedRevision") == "sha256:" + f["savedSourceSha256"])


def inspection_panel_match(value):
    """An explicit native inspection needs original target, input, withdrawal and retirement facts."""
    if not isinstance(value, dict) or value.get("status") != "PASS" or value.get("sourceUnchanged") is not True:
        return False
    counts = {"captureCalls": 3, "pageAdvances": 1, "targetActions": 0, "factories": 1,
              "paintReads": 0, "targetScopes": 0, "targetBytes": 0,
              "inspectorScopes": 0, "inspectorBytes": 0}
    if not all(type(value.get(k)) is int and value[k] == expected for k, expected in counts.items()):
        return False
    if type(value.get("nativeTabs")) is not int or not 1 <= value["nativeTabs"] <= 64:
        return False
    facts = value.get("facts")
    if not isinstance(facts, dict) or not all(facts.get(k) is True for k in (
            "pointerCapture", "keyboardPage", "narrowRetention", "readWithdrawn",
            "readRestoredFresh", "targetRetired", "staleCaptureInert")):
        return False
    samples = value.get("captureObservations")
    if not isinstance(samples, list) or len(samples) != 2:
        return False
    for index, sample in enumerate(samples, 1):
        if (not isinstance(sample, dict) or type(sample.get("capture")) is not int
                or sample["capture"] != index or sample.get("locallyAttached") is not True
                or not all(type(sample.get(k)) is int and sample[k] > 0
                           for k in ("scopes", "nodes", "parts", "controls"))
                or not all(type(sample.get(k)) is int and sample[k] == 0
                           for k in ("extraReads", "extraProjections", "extraFactories", "extraActions"))):
            return False
    return (isinstance(value.get("checks"), list) and len(value["checks"]) >= 20
            and isinstance(value.get("captures"), list) and len(value["captures"]) == 5)


def multiline_insertion_match(value):
    """Native insertion must retain the original owner and whole UTF-16 code points."""
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or type(value.get("stage")) is not int or value["stage"] != 11):
        return False
    facts = value.get("facts")
    if not isinstance(facts, dict):
        return False
    cases = facts.get("nativeInsertionBoundaries")
    expected = (("selected_over_limit", "B" * 58 + "123456", 64, 64),
                ("astral_prefix_no_room", "Q" * 63, 63, 63),
                ("selected_astral_no_room", "R" * 63 + "S", 64, 63))
    if not isinstance(cases, list) or len(cases) != len(expected):
        return False
    for case, (name, raw, caret, anchor) in zip(cases, expected):
        if (not isinstance(case, dict) or case.get("name") != name
                or case.get("route") != "native_buffer_insertText"
                or case.get("candidatePresent") is not True or case.get("sourceUnchanged") is not True
                or any(case.get(key) != list(map(ord, raw))
                       for key in ("widgetUnits", "ownerUnits", "candidateUnits"))
                or type(case.get("caret")) is not int or case["caret"] != caret
                or type(case.get("anchor")) is not int or case["anchor"] != anchor):
            return False
    return True


def workflow_inspection_match(value):
    """A sibling inspector must preserve the existing actual editor and host lifecycle."""
    if not isinstance(value, dict) or value.get("status") != "PASS":
        return False
    facts = value.get("workflowInspector")
    if not isinstance(facts, dict) or not all(facts.get(key) is True for key in (
            "noTargetOnShow", "sectionCaptured", "hideRetiredRoot", "absentTargetRefused",
            "showReplacedRoot", "customCaptured", "ownerCloseRevoked", "closedTargetRefused",
            "workflowCloseRetired", "sourceUnchanged")):
        return False
    if not all(type(facts.get(key)) is int and facts[key] == expected
               for key, expected in (("targetCalls", 5), ("finalScopes", 0), ("finalPayloadBytes", 0))):
        return False
    original = value.get("inspection")
    return (isinstance(original, dict) and original.get("sectionMode") is True
            and all(type(original.get(key)) is int and original[key] > 0
                    for key in ("scopes", "nodes", "controls", "parts", "attachment"))
            and isinstance(value.get("checks"), list) and len(value["checks"]) >= 35
            and isinstance(value.get("captures"), list) and len(value["captures"]) == 3)


def owner_gestures_match(value):
    """Original history effects and retirement need actual native-path facts, not process success."""
    if not isinstance(value, dict) or value.get("status") != "PASS" or type(value.get("stage")) is not int or value["stage"] != 28:
        return False
    facts = value.get("facts")
    if not isinstance(facts, dict) or not all(facts.get(key) is True for key in (
            "windowActiveAtInput", "unfocusedPointerCapture", "pointerOneEdit", "undoRedoExact", "escapeNoEntry", "keyboardOneEdit",
            "wheelOneEdit", "reflowRetained", "outsideOneEdit", "staleOwnerRefused", "editWithdrawalNoEntry",
            "readWithdrawalNoEntry", "noRevival", "freshAfterGrant", "focusLossNoEntry", "closeNoEntry", "sourceUnchanged")):
        return False
    return (all(type(facts.get(key)) is int and facts[key] == expected for key, expected in (
                ("ownerCalls", 6), ("acceptedEdits", 5), ("finalScopes", 0), ("finalStates", 0), ("finalStateBytes", 0)))
            and type(facts.get("unrelatedValue")) in (int, float) and facts["unrelatedValue"] == 91
            and type(facts.get("wheelObservedMillis")) in (int, float) and facts["wheelObservedMillis"] >= 250
            and isinstance(value.get("checks"), list) and len(value["checks"]) >= 40
            and isinstance(value.get("captures"), list) and len(value["captures"]) == 3)


TIME_LANE_FACTS = (
    "originalOwnerOnly", "pointerOriginalSelection", "keyboardOriginalSelection",
    "overlapNoImplicitSelection", "overlapTextAndNarration", "readOnlyNoCommand",
    "readWithdrawalNoCommand", "oldLeaseDoesNotRevive", "freshAdmissionOriginalSelection",
    "exactOriginalStamps", "retiredNoCommand", "acceptedSelectionText", "acceptedSelectionTextAfterChange",
)


def time_lane_match(value):
    return (isinstance(value, dict) and value.get("status") == "PASS"
            and type(value.get("stage")) is int and value["stage"] == 10
            and type(value.get("commandCalls")) is int and value["commandCalls"] == 4
            and all(type(value.get(key)) is int and value[key] == 0
                    for key in ("documentOwners", "historyEdits"))
            and isinstance(value.get("facts"), dict)
            and all(value["facts"].get(key) is True for key in TIME_LANE_FACTS)
            and isinstance(value.get("checks"), list) and len(value["checks"]) >= 20
            and all(isinstance(check, str) and check for check in value["checks"]))


TIME_LANE_POINT_FACTS = (
    "originalPointAndOwner", "proposalsDoNotEdit", "oneCoupledHistoryEdit", "releaseRetiresCapture",
    "undoRestoresCompletePoint", "redoRestoresCompletePoint", "keyboardProposalOnly", "keyboardSameOwner",
    "escapeCancelsKeyboard", "outsideCaptureNoImplicitEdit", "escapeCancelsOutside", "authorityLossNoEdit",
    "changedStampNoPointEdit", "completeNonAxisAndUnrelatedData", "retiredNoPointEdit",
)


def time_lane_points_match(value):
    return (isinstance(value, dict) and value.get("status") == "PASS"
            and type(value.get("stage")) is int and value["stage"] == 14
            and type(value.get("pointEditCalls")) is int and value["pointEditCalls"] == 2
            and type(value.get("documentOwners")) is int and value["documentOwners"] == 0
            and isinstance(value.get("facts"), dict)
            and all(value["facts"].get(key) is True for key in TIME_LANE_POINT_FACTS)
            and all(type(value["facts"].get(key)) is int and value["facts"][key] == 0
                    for key in ("finalScopes", "finalStates", "finalStateBytes"))
            and isinstance(value.get("checks"), list) and len(value["checks"]) >= 25
            and all(isinstance(check, str) and check for check in value["checks"]))


TIME_LANE_OVERLAP_FACTS = (
    "originalSelectionOwner", "openingDoesNotSelect", "fullHitCountAndOriginalSelection",
    "lastHitBeyondFormerPrefix", "browsingDoesNotSelect", "keyboardRequestsExactOriginalKey",
    "reflowKeepsPickerAndInspectedKey", "pointerRequestsExactOriginalKey", "originalRefusalPreserved",
    "currentReadinessRechecked", "withdrawnReadDoesNotSelectOrNarratePrivateHits", "oldReadLeaseDoesNotRevive",
    "replacementClosesOldPickerWithoutSelecting", "escapeDismissesOnlyPicker", "outsideRowDismissesWithoutSelecting",
    "focusDepartureClosesPicker", "allEnteredStampsMatch", "allPickerPresentationStateRetired", "retiredPickerCannotSelect",
)

TIME_LANE_WINDOW_FACTS = (
    "windowNoopsDoNotLatch",
    "windowHelpAndOriginalOwner", "centeredKeyboardZoom", "keyboardWindowOnly",
    "fractionalWheelOneRequest", "revealWholeSelectedPoint", "middlePanOutsideBounds",
    "escapeRequestsOriginalWindow", "replacementEndsPanWithoutStaleRestore",
    "windowOriginalRefusalPreserved", "windowReadinessNoEntry", "focusLossKeepsObservedWindow",
    "windowReadWithdrawalEndsCapture", "windowOldReadLeaseDoesNotRevive",
)


def time_lane_window_match(value):
    if (not time_lane_overlap_match(value) or type(value.get("windowCalls")) is not int
            or value["windowCalls"] != 11
            or any(value["facts"].get(k) is not True for k in TIME_LANE_WINDOW_FACTS)):
        return False
    rows = value.get("windowObservations")
    phases = ("key-zoom", "key-pan-pair", "fractional-wheel", "reveal", "outside-pan", "escape-restore", "replacement", "focus-loss")
    calls = (1, 4, 5, 6, 7, 8, 9, 11)
    if (not isinstance(rows, list) or len(rows) != len(phases)
            or any(not isinstance(r, dict) for r in rows)
            or [r.get("phase") for r in rows] != list(phases)):
        return False
    for i, (row, expected_calls) in enumerate(zip(rows, calls)):
        if (type(row.get("calls")) is not int or row["calls"] != expected_calls
                or row.get("selected") != "dense:0" or type(row.get("revision")) is not int
                or row["revision"] != (1 if i < 6 else 2)
                or type(row.get("captured")) is not bool or row["captured"] != (i == 4)
                or type(row.get("plotWidth")) is not int or row["plotWidth"] < 1
                or type(row.get("widgetIdentity")) is not int
                or any(type(row.get(k)) not in (int, float) or not math.isfinite(row[k]) for k in ("first", "last", "minimumValue", "maximumValue"))
                or row["first"] >= row["last"] or row["minimumValue"] >= row["maximumValue"]):
            return False
    if (len({r["widgetIdentity"] for r in rows}) != 1
            or (rows[0]["first"], rows[0]["last"]) != (2.5, 7.5)
            or (rows[1]["first"], rows[1]["last"]) != (0, 10)
            or (rows[5]["first"], rows[5]["last"]) != (0, 10)
            or not rows[3]["first"] <= 2 <= rows[3]["last"]
            or not rows[3]["minimumValue"] <= 5 <= rows[3]["maximumValue"]):
        return False
    # Independent cursor-time/span check using the actual native raster width and wheel values.
    wheel = rows[2]
    width = wheel["plotWidth"]
    scale = .8 ** .375
    before_first = -12 * 10 / width
    anchor_time = before_first + 10 * .375
    return (math.isclose(wheel["last"] - wheel["first"], 10 * scale, rel_tol=1e-12)
            and math.isclose(wheel["first"] + (wheel["last"] - wheel["first"]) * .375, anchor_time, rel_tol=1e-12, abs_tol=1e-12))


def time_lane_overlap_match(value):
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or any(type(value.get(k)) is not int or value[k] != n for k, n in
                   (("stage", 16), ("commandCalls", 3), ("entries", 130), ("documentOwners", 0), ("historyEdits", 0)))
            or not isinstance(value.get("facts"), dict)
            or any(value["facts"].get(k) is not True for k in TIME_LANE_OVERLAP_FACTS)
            or any(type(value["facts"].get(k)) is not int or value["facts"][k] != 0
                   for k in ("finalScopes", "finalStates", "finalStateBytes"))
            or not isinstance(value.get("checks"), list) or len(value["checks"]) < 30
            or any(not isinstance(x, str) or not x for x in value["checks"])):
        return False
    rows = value.get("observations")
    if (not isinstance(rows, list) or len(rows) != 6 or any(not isinstance(x, dict) for x in rows)
            or [x.get("phase") for x in rows] != ["initial", "opened", "last-page", "reflow", "after-selection", "retired"]):
        return False
    for row, calls, selected in zip(rows, (0, 0, 0, 1, 2, 3), ("dense:0", "dense:0", "dense:0", "dense:1", "dense:129", "dense:129")):
        if (type(row.get("calls")) is not int or row["calls"] != calls or row.get("selected") != selected
                or not isinstance(row.get("narration"), str)
                or any(type(row.get(k)) is not int for k in ("widgetIdentity", "x", "y", "width", "height", "frame"))
                or min(row["width"], row["height"], row["frame"]) <= 0):
            return False
    if (len({row["widgetIdentity"] for row in rows[:5]}) != 1
            or not rows[3]["width"] < rows[2]["width"] or not rows[3]["height"] < rows[2]["height"]
            or "of 130" not in rows[1]["narration"] or "Selected dense:0." not in rows[1]["narration"]
            or any("Inspecting dense:129:" not in rows[i]["narration"] for i in (2, 3))
            or "dense:" in rows[5]["narration"]):
        return False
    return True


TIME_LANE_ENTRY_FACTS = (
    "nativeEditButtonActivation",
    "entryUsesOriginalOwner", "rawPairPreviewOnly", "invalidSubmitKeepsRawAndEntersNoOwner",
    "oneExactCoupledOriginalEdit", "entryPreservesUnrelatedPointAndCurve", "textEditOriginalUndo",
    "textEditOriginalRedo", "nativeRawCaretSelectionSurviveReflow", "filteredInsertionRefusedWhole",
    "oversizedInsertionRefusedWhole", "escapeDiscardsOnlyLocalEntry", "readOnlySelectionDoesNotEdit",
    "emptyEntryEscapeReturnsToHost", "entryScopesRetired", "retiredTextCannotEnterOwner",
    "nativeInsertOnlyNotOsClipboard", "nativeSelectionSetterNotPhysicalModifier", "noDisplayCoordinateProposalForText",
)


def time_lane_point_entry_match(value):
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or type(value.get("stage")) is not int or value["stage"] != 14
            or type(value.get("pointEditCalls")) is not int or value["pointEditCalls"] != 1
            or type(value.get("documentOwners")) is not int or value["documentOwners"] != 0
            or not isinstance(value.get("facts"), dict)
            or any(value["facts"].get(key) is not True for key in TIME_LANE_ENTRY_FACTS)
            or any(type(value["facts"].get(key)) is not int or value["facts"][key] != 0
                   for key in ("finalScopes", "finalStates", "finalStateBytes"))
            or not isinstance(value.get("checks"), list) or len(value["checks"]) < 30
            or any(not isinstance(check, str) or not check for check in value["checks"])):
        return False
    rows = value.get("textObservations")
    if (not isinstance(rows, list) or len(rows) != 6
            or any(not isinstance(row, dict) for row in rows)
            or [row.get("phase") for row in rows] != ["initial", "valid-preview", "invalid", "before-reflow", "reflow", "read-only"]):
        return False
    for index, (row, text) in enumerate(zip(rows, ("2.0", "0003.25", "3e", "5e", "5e", "3.25"))):
        if (row.get("time") != text or row.get("value") != ("2.0" if index == 0 else "4.5")
                or not isinstance(row.get("timeSelected"), str)
                or not isinstance(row.get("valueSelected"), str)
                or any(type(row.get(key)) is not int for key in ("timeCaret", "valueCaret", "timeWidgetIdentity", "timeX", "timeY", "timeWidth", "timeHeight"))
                or not 0 <= row["timeCaret"] <= len(text) or row["timeWidth"] <= 0 or row["timeHeight"] <= 0
                or not isinstance(row.get("owner"), dict) or type(row["owner"].get("pointCalls")) is not int
                or row["owner"]["pointCalls"] != (0 if index < 3 else 1)):
            return False
    for key, expected in (("parserNarration", "Enter a finite time and value"),
                          ("filteredInsertionNarration", "Nothing was inserted"),
                          ("inputLimitNarration", "complete text exceeds")):
        if not isinstance(value["facts"].get(key), str) or value["facts"][key].count(expected) != 1:
            return False
    final = value["facts"].get("finalOwner")
    if (not isinstance(final, dict) or final.get("captured") is not False
            or any(type(final.get(key)) is not int or final[key] != expected
                   for key, expected in (("curve", 3), ("pointCalls", 1), ("undo", 1), ("redo", 0)))
            or any(type(final.get(key)) not in (int, float) or final[key] != expected
                   for key, expected in (("time", 3.25), ("value", 4.5)))):
        return False
    readonly = rows[5]
    if (readonly.get("active") is not True or readonly.get("focused") is not True
            or readonly["timeCaret"] != 0 or readonly["timeSelected"] != "3.25"):
        return False
    before, after = rows[3:5]
    return (before["timeWidgetIdentity"] == after["timeWidgetIdentity"]
            and all(row["timeCaret"] == 0 and row["timeSelected"] == "5e" for row in (before, after))
            and any(before[key] != after[key] for key in ("timeX", "timeY", "timeWidth", "timeHeight")))


TIME_LANE_REFLOW_FACTS = tuple(name + effect for name in ("width", "height")
                               for effect in ("RetainsCapture", "FirstSampleRebases", "SameCaptureContinues", "EscapePreservesOwner")) + ("changedAxesCancelCapture",)


def time_lane_point_reflow_match(value):
    return (time_lane_points_match(value)
            and all(value["facts"].get(key) is True for key in TIME_LANE_REFLOW_FACTS)
            and isinstance(value.get("reflowObservations"), list)
            and [item.get("phase") for item in value["reflowObservations"] if isinstance(item, dict)]
                == [name + "-" + axis for axis in ("width", "height") for name in ("before", "after", "continued")]
            and all(item.get("sameWidget") is True and item.get("focused") is True
                    and item.get("captured") is True and item.get("ownerCalls") == 2
                    and all(type(item.get(key)) is int for key in ("width", "height", "draw", "projectionCalls", "ownerCalls"))
                    for item in value["reflowObservations"])
            and value["reflowObservations"][0]["width"] != value["reflowObservations"][1]["width"]
            and value["reflowObservations"][3]["height"] != value["reflowObservations"][4]["height"])


def time_lane_point_paint_match(value):
    if not time_lane_points_match(value):
        return False
    rows = value.get("paintObservations")
    if not isinstance(rows, list) or len(rows) != 2:
        return False
    for phase, row in zip(("initial", "preview"), rows):
        if (not isinstance(row, dict) or row.get("phase") != phase
                or type(row.get("rootPaintAfter")) is not int
                or type(row.get("rootPaintBefore")) is not int
                or row["rootPaintAfter"] <= row["rootPaintBefore"]):
            return False
        palette = row.get("palette")
        if (not isinstance(palette, dict)
                or any(type(palette.get(key)) is not int or (palette[key] >> 24 & 255) != 255
                       for key in ("TEXT", "FOCUS", "LINE_SELECTED"))):
            return False
        points = row.get("points")
        if (not isinstance(points, list) or len(points) != 2
                or [p.get("key") for p in points if isinstance(p, dict)] != ["key:selected", "key:unrelated"]):
            return False
        if phase == "preview" and (not isinstance(row.get("proposal"), dict)
                                   or row["proposal"].get("key") != "proposal"):
            return False
        samples = points + ([row.get("proposal")] if phase == "preview" else [])
        roles = ["LINE_SELECTED", "TEXT"] + (["FOCUS"] if phase == "preview" else [])
        if any(not isinstance(p, dict) or type(p.get("argb")) is not int or p["argb"] != palette[role]
               for p, role in zip(samples, roles)):
            return False
        if any(not isinstance(p, dict) or type(p.get("matchedPixels")) is not int
               or p["matchedPixels"] <= 0 for p in samples):
            return False
    return True


def native_process_exit_match(value):
    return (isinstance(value, dict) and value.get("status") == "EXPORTED"
            and type(value.get("exitCode")) is int and value["exitCode"] == 0
            and isinstance(value.get("taskClass"), str) and bool(value["taskClass"])
            and value.get("task") in (":runClient", ":runServer"))


def structured_fields_match(value):
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or value.get("nestedComposition") is not True):
        return False
    checks = value.get("checks")
    return (isinstance(checks, list) and 4 <= len(checks) <= 256
            and all(isinstance(check, str) and bool(check) for check in checks)
            and "saved native recursive values match the authored profile" in checks
            and "saved nested pair retains typed value, nested optional and null sibling" in checks
            and any(check in checks for check in (
                "recursive close releases editor and restores parent",
                "clean recursive close returns parent")))


def review_feedback_match(value):
    """A completed read-only review must retain its original source and missing-value facts."""
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or value.get("complete") is not True
            or type(value.get("stage")) is not int or value["stage"] != 7):
        return False
    checks = value.get("checks")
    captures = value.get("captures")
    digest = value.get("sourceSHA256")
    return (isinstance(checks, list) and 18 <= len(checks) <= 64
            and all(isinstance(check, str) and check for check in checks)
            and all(check in checks for check in (
                "source bytes remain unchanged after inspection",
                "no effective handle was created by opening review",
                "closing form retires the actual editor"))
            and value.get("sourceAbsenceText") == "No effective value was reported for this capture."
            and value.get("valueAbsenceText") == "Value details unavailable"
            and isinstance(digest, str) and len(digest) == 64
            and all(c in "0123456789abcdef" for c in digest)
            and isinstance(captures, list) and len(captures) == 2)


def time_transport_match(value):
    if (not isinstance(value, dict) or value.get("status") != "PASS"
            or type(value.get("stage")) is not int or value["stage"] != 16):
        return False
    rows = value.get("observations")
    phases = ("initial", "pending-zero", "held", "foreign-superseded", "pointer-eight", "withdrawn")
    if (not isinstance(rows, list) or len(rows) != len(phases)
            or any(not isinstance(row, dict) for row in rows)
            or tuple(row.get("name") for row in rows) != phases):
        return False
    def exact(number, denominator="1"):
        return dict(numerator=str(number), denominator=denominator, unit="REPLAY_TICKS")
    initial, pending, held, foreign, pointer, withdrawn = rows
    stamp = initial.get("stamp")
    if (not isinstance(stamp, str) or not stamp
            or any(row.get("stamp") != stamp for row in rows)
            or any(type(row.get("calls")) is not int or type(row.get("mappingCalls")) is not int for row in rows)
            or initial["calls"] != 0 or initial["mappingCalls"] != 0
            or initial.get("processed") != exact(2)
            or pending["calls"] != 1 or pending.get("processed") != exact(2)
            or pending.get("requested") != exact(0) or pending.get("phase") != "PENDING"
            or held.get("processed") != exact(0) or held.get("requested") != exact(5, "4")
            or held.get("phase") != "HELD"
            or foreign.get("processed") != exact(4) or foreign.get("phase") != "SETTLED"
            or not isinstance(foreign.get("tracked"), dict) or foreign["tracked"].get("phase") != "SUPERSEDED"
            or pointer.get("requested") != exact(8) or pointer.get("processed") != exact(4)
            or pointer.get("captured") is not False or pointer["calls"] < 5
            or withdrawn["calls"] < pointer["calls"] or withdrawn.get("captured") is not False):
        return False
    usage = value.get("finalUsage")
    checks = value.get("checks")
    return (isinstance(usage, dict) and all(type(usage.get(k)) is int and usage[k] == 0 for k in ("scopes", "states", "stateBytes"))
            and isinstance(checks, list) and len(checks) >= 24 and all(isinstance(check, str) and check for check in checks)
            and "withdrawn owner readiness prevents new native request" in checks
            and "Escape retires only local capture without undoing entered requests" in checks)


def subject_catalogue_match(value):
    """Actual native input snapshots and explicit borrowed closure; status alone is insufficient."""
    if not isinstance(value, dict) or value.get("status") != "PASS":
        return False
    facts = value.get("facts", {})
    checks = value.get("checks", [])
    if not isinstance(facts, dict) or not isinstance(checks, list) or not all(isinstance(item, str) for item in checks):
        return False
    initial = facts.get("stage-2", {})
    final = facts.get("stage-12", {})
    if not isinstance(initial, dict) or not isinstance(initial.get("inputs"), dict) or not isinstance(initial.get("accepted"), dict) or not isinstance(final, dict):
        return False
    expected = {"enabled": True, "kind": 1, "caption": "reviewed", "amount": 0.371}
    return (value.get("stage") == 13 and value.get("presentationClosed") is True
            and value.get("authors") == 1 and value.get("customAuthors") == 1
            and len(set(checks)) >= 16
            and initial["inputs"].get("Amount") == "1e-"
            and initial["accepted"].get("amount") == 0.2
            and facts.get("stage-16", {}).get("inputs", {}).get("Amount") == "0.372"
            and facts.get("stage-16", {}).get("accepted", {}).get("amount") == 0.371
            and facts.get("stage-14", {}).get("accepted", {}).get("amount") == 0.2
            and final.get("accepted") == expected and final.get("display") == expected
            and final.get("currentScreen") is True
            and len(value.get("captures", [])) == 2)


def versioned_settings_match(value):
    if not isinstance(value, dict) or value.get("status") != "PASS":
        return False
    observations = value.get("observations")
    if not isinstance(observations, list) or len(observations) != 4:
        return False
    try:
        for index, path in enumerate(("generated", "workflow")):
            preview, ready = observations[index * 2:index * 2 + 2]
            if (preview["path"], preview["phase"], ready["path"], ready["phase"]) != (path, "preview", path, "ready"):
                return False
            old, new = json.loads(preview["file"]), json.loads(ready["file"])
            if old != {"schemaVersion": 1, "values": {"distance": 7, "label": "historical"}} or new != {"schemaVersion": 2, "values": {"distance": 8, "label": "historical"}}:
                return False
            if preview["transforms"] != index + 1 or ready["transforms"] != index + 1 or ready["lifecycle"] != "READY":
                return False
    except (KeyError, TypeError, ValueError):
        return False
    try:
        import uuid
        if value.get("extendedRecovery") is not True or not isinstance(value.get("automaticReopen"), bool):
            return False
        current = json.loads(value["alreadyCurrentText"])
        if current != {"schemaVersion": 2, "values": {"distance": 12, "label": "current"}}:
            return False
        recoveries = value["recoveries"]
        if not isinstance(recoveries, list) or len(recoveries) != 2:
            return False
        for row, path in zip(recoveries, ("generated", "workflow")):
            before = row["beforeText"]
            if (row["path"] != path or row["keyboard"] is not True or row["sameHostBack"] is not True
                    or row["initialAutomaticHold"] is not value["automaticReopen"]
                    or not 1 <= row["narrowWidth"] <= 440 or row["effectiveScale"] < 2):
                return False
            if json.loads(before) != {"schemaVersion": 2, "values": {"distance": 8, "label": "historical"}}:
                return False
            if json.loads(row["restoredText"]) != {"schemaVersion": 1, "values": {"distance": 7, "label": "historical"}}:
                return False
            if row["backupHash"] != hashlib.sha256(before.encode()).hexdigest():
                return False
            selected, actual = uuid.UUID(row["selectedPoint"]), uuid.UUID(row["restoreOperation"])
            if selected == actual or "Settings recovery" not in row["narration"] or "Opening editor" in row["narration"]:
                return False
    except (KeyError, TypeError, ValueError, AttributeError):
        return False
    return value.get("transforms") == 2 and len(value.get("checks", [])) >= 26 and len(value.get("captures", [])) == 8


def subject_proposals_match(value):
    if not isinstance(value, dict) or value.get("status") != "PASS" or value.get("stage") != 17:
        return False
    rows, consumed, drawn = value.get("observations"), value.get("consumed"), value.get("drawn")
    if not isinstance(rows, list) or not isinstance(consumed, list) or not isinstance(drawn, list):
        return False
    try:
        if len(rows) != 6 or len(consumed) != 7 or len(value.get("captures", [])) != 2:
            return False
        names = ("initial", "proposal", "restored", "released", "late-refused", "resources")
        for row, phase, count in zip(rows, names, (1, 2, 3, 4, 6, 7)):
            if row["phase"] != phase or row["preparations"] != count or row["drawn"] is not True:
                return False
            if row["request"] != consumed[count - 1]["request"] or row["request"] not in drawn:
                return False
            if row["display"] != consumed[count - 1]["subject"]:
                return False
        initial, proposed, restored, released, late, resource = rows
        return (initial["accepted"] == initial["display"] == restored["accepted"] == restored["display"] == 0.2
                and proposed["accepted"] == 0.2 and proposed["display"] not in (0, 0.2, 0.5, 1)
                and proposed["output"] == "PROPOSAL" and restored["output"] == "ACCEPTED"
                and released["accepted"] == released["display"] and released["output"] == "ACCEPTED"
                and value["obsolete"] == consumed[4]["request"] and value["obsolete"] not in drawn
                and consumed[0]["geometry"] != consumed[1]["geometry"])
    except (KeyError, TypeError, IndexError):
        return False


def author_starter_match(value):
    if not isinstance(value, dict) or value.get("status") != "PASS":
        return False
    checks = value.get("checks")
    if not isinstance(checks, list) or not all(isinstance(v, str) and v for v in checks):
        return False
    origin = value.get("loadedStarter", {}).get("resourceMatchesArchive") is True
    if value.get("path") == "screen":
        return (origin and all(value.get(key) is True for key in
                ("actualCommands", "sameParent", "freshScreen", "noSourceCreated", "worldClosed"))
                and "screen-only artifact contains no settings schema or registration class" in checks
                and len(set(checks)) >= 7 and len(value.get("captures", [])) >= 2)
    if value.get("path") != "both":
        return False
    before, after = value.get("before"), value.get("after")
    if not isinstance(before, dict) or not isinstance(after, dict):
        return False
    return (all(value.get(key) is True for key in
                ("actualCommands", "sameParent", "freshScreen", "invalidRetained", "conditionalRetained", "saved", "activeConsumed", "choiceOwner", "worldClosed"))
            and len(set(checks)) >= 12 and origin
            and before.get("distance") != after.get("distance")
            and after.get("label") == "Reviewed-" + str(after.get("distance"))
            and len(value.get("captures", [])) >= 2)


POPUP_CAPTURES = frozenset("platform-popup-" + name + ".png" for name in
                           ("dialog-wide", "dialog-narrow", "nested", "anchored", "parent-restored",
                            "borrowed", "canonical-field", "scaled"))


COMPOSED_PREVIEW_CAPTURES = frozenset("platform-composed-" + name + ".png" for name in
    ("applied-only", "initial", "motion", "scrub", "narrow", "equal", "generation", "scaled", "loading-initial", "loading-turn", "loading-revealed"))


def composed_previews_match(value):
    if not isinstance(value, dict) or value.get("status") != "PASS" or value.get("stage") != 17 or value.get("phases") != 40:
        return False
    if value.get("semanticDescriptions") is not True or value.get("privateMetadataWithdrawn") is not True:
        return False
    if (value.get("lifecycleVerified") is not True or value.get("localizedScaled") is not True
            or value.get("obsoleteBatchInvalidated") is not True or value.get("historyVerified") is not True):
        return False
    required = {"invalid B cannot prevent initial applied A", "repaired B uses validated draft provenance",
                "both native panes submit the same installed phase", "both native panes use the original shared camera",
                "foreign frame cannot replace installed geometry", "out of order phase preserves both panes",
                "focused viewports name the two semantic roles", "proven equal inputs release redundant B without discarding draft",
                "later invalid B leaves applied A usable", "actual native retirement releases all three ledgers",
                "actual held native uses defer the complete phase", "both native adapters retain real prior uses",
                "rapid grouped poses coalesce without claiming rendered work",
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
                "previewing never writes settings"}
    checks = value.get("checks")
    rows = value.get("observations")
    if value.get("loadingObservations") != ["short-wait-quiet", "long-wait-visible", "same-episode-later", "reveal-fresh", "reveal-long-wait-visible", "resolved-immediately-quiet"] or type(value.get("loadingReducedMotion")) is not bool:
        return False
    if not isinstance(checks, list) or not all(isinstance(check, str) for check in checks):
        return False
    if not required.issubset(set(checks)) or not isinstance(rows, list) or len(rows) < 6:
        return False
    ownership = value.get("finalOwnership", {})
    if not all(isinstance(ownership.get(role), dict) and ownership[role].get("bytes") == 0
               and ownership[role].get("resources") == 0 for role in ("native", "input", "output")):
        return False
    names = COMPOSED_PREVIEW_CAPTURES
    captures, frames = value.get("captures"), value.get("captureFrames")
    if not isinstance(captures, list) or len(captures) != len(names) or not isinstance(frames, dict):
        return False
    retained = set()
    for capture in captures:
        if (not isinstance(capture, dict) or not isinstance(capture.get("file"), str)
                or not capture["file"].startswith(("first-", "reopen-"))
                or not isinstance(capture.get("sha256"), str)
                or len(capture["sha256"]) != 64
                or any(c not in "0123456789abcdef" for c in capture["sha256"])):
            return False
        retained.add(capture["file"].removeprefix("first-").removeprefix("reopen-"))
    if retained != names:
        return False
    return all(isinstance(frames.get(name), dict)
               and type(frames[name].get("requestedAfterFrame")) is int
               and type(frames[name].get("capturedAfterFrame")) is int
               and frames[name]["capturedAfterFrame"] >= frames[name]["requestedAfterFrame"] + 4
               for name in names)


def popup_hosts_match(value):
    if not isinstance(value, dict) or value.get("status") != "PASS":
        return False
    checks, rows = value.get("checks", []), value.get("observations", [])
    required = {
        "saved background callback cannot act while covered",
        "covered callbacks never revive authority",
        "old callbacks remain revoked after parent resumes",
        "refused Escape keeps the original layer and persistent local feedback",
        "outside press dismisses only the nested popover",
        "native child suspends the whole modal flow",
        "old anchor does not silently retarget a later node",
        "originating branch retirement disposes only its popup",
        "all independent retirement hooks run and cleanup failure stays inspectable",
        "partial construction leaves the original root usable and releases child scopes",
        'final borrowed mount closure retires layers without closing its owner',
        'READ withdrawal immediately hides popup traversal and narration',
        'first Escape discards only the actual local text proposal',
        'opening key repeats enter only one borrowed popup body',
        'canonical popup edits the one original draft without persistence',
        'auxiliary return restores the original settings owner and its edited draft',
        'accepted canonical input clears its stale native error feedback',
        'popup state charges the original root budget and failed admission releases its child', 'eight layers share one root and the ninth refuses before construction',
        'closing an ancestor retires every descendant and releases aggregate scopes',
        'GUI scale retains the original buffer caret selection and reachable Close',
        'release outside a captured inner drag is not an outside dismissal press',
        'active host closure finally retires its layers and old native callbacks',
    }
    return (value.get("stage") == 50 and value.get("rootAuthors") == 1
            and value.get("borrowedBodies") == 1 and value.get("borrowedEffects") == 1
            and value.get("settingsAuthors") == 1
            and value.get("closeAliasReady") is True and value.get("closeAliasInvoked") is True
            and isinstance(checks, list) and required <= set(checks)
            and [row.get("phase") for row in rows] == ["wide", "narrow", "nested", "anchored", "closed"]
            and all(row.get("subject") == "kept" for row in rows)
            and len(value.get("captures", [])) == len(POPUP_CAPTURES))


def segmented_match(value):
    if not isinstance(value, dict) or value.get("status") != "PASS":
        return False
    checks, rows = value.get("checks", []), value.get("observations", [])
    return (value.get("closed") is True and value.get("stage") == 14
            and value.get("authors") == 1 and value.get("calls") == 9
            and isinstance(checks, list) and len(set(checks)) >= 15
            and [row.get("accepted") for row in rows] == [2, 2, 0, 1]
            and [row.get("calls") for row in rows] == [3, 4, 6, 9]
            and "late-loaded section title reaches native navigation" in checks
            and "language reload relabels native navigation" in checks
            and len(value.get("captures", [])) == 4)


def managed_hosts_match(value):
    if not isinstance(value, dict) or value.get("status") != "PASS":
        return False
    checks = value.get("checks", [])
    if not isinstance(checks, list) or not all(isinstance(check, str) and check for check in checks):
        return False
    return (value.get("closed") is True and value.get("authors") == 1 and value.get("stage") == 10
            and all(value.get(key) is True for key in ("wrongThreadRefused", "resourceReloaded", "budgetRefused", "customThemeRetained"))
            and value.get("shutdownOwnedHostClosed") is True
            and value.get("shutdownPresentationClosed") is True
            and value.get("shutdownAuthors") == 1 and value.get("shutdownRetirements") == 1
            and len(set(checks)) >= 20
            and len(value.get("captures", [])) == 1
            and "a closed parent cannot revive from its old child's return" in checks
            and "native failure after possible entry inspects the actual current child" in checks
            and "close and Back never navigate over another current screen" in checks
            and "nested native navigation retires only the abandoned parent" in checks
            and "native Back closes the component and returns to its original parent" in checks
            and "independent cleanup hooks are all attempted and failure remains observable" in checks
            and "repeated close never erases a prior cleanup failure" in checks)


def successful_boot(result, native, library, target, loader_version, client=False, required_scenarios=(), viewer_input=None):
    return (result["exitCode"] == 0 and result["termination"] is None
            and native.get("status") == "PASS" and native.get("shutdownClosed") is True
            and all(isinstance(native.get(name), dict) and native[name].get("status") == "PASS"
                    for name in required_scenarios)
            and ("composedPreviews" not in required_scenarios
                 or composed_previews_match(native.get("composedPreviews")))
            and ("popupHosts" not in required_scenarios
                 or (popup_hosts_match(native.get("popupHosts"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("segmented" not in required_scenarios or segmented_match(native.get("segmented")))
            and ("authorStarter" not in required_scenarios
                 or (author_starter_match(native.get("authorStarter"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("subjectProposals" not in required_scenarios
                 or (subject_proposals_match(native.get("subjectProposals"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("managedHosts" not in required_scenarios
                 or (managed_hosts_match(native.get("managedHosts"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("versionedSettings" not in required_scenarios
                 or (versioned_settings_match(native.get("versionedSettings"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("subjectCatalogue" not in required_scenarios
                 or (subject_catalogue_match(native.get("subjectCatalogue"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("structuredFields" not in required_scenarios
                 or (structured_fields_match(native.get("structuredFields"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("ownerGestures" not in required_scenarios or owner_gestures_match(native.get("ownerGestures")))
            and ("timeLane" not in required_scenarios or time_lane_match(native.get("timeLane")))
            and ("reviewFeedback" not in required_scenarios
                 or (review_feedback_match(native.get("reviewFeedback"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("timeTransport" not in required_scenarios
                 or (time_transport_match(native.get("timeTransport"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("timeLanePoints" not in required_scenarios or time_lane_points_match(native.get("timeLanePoints")))
            and ("timeLaneWindow" not in required_scenarios
                 or (time_lane_window_match(native.get("timeLaneWindow"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("timeLaneOverlap" not in required_scenarios
                 or (time_lane_overlap_match(native.get("timeLaneOverlap"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("timeLanePointEntry" not in required_scenarios
                 or (time_lane_point_entry_match(native.get("timeLanePointEntry"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("timeLanePointPaint" not in required_scenarios
                 or (time_lane_point_paint_match(native.get("timeLanePointPaint"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("timeLanePointReflow" not in required_scenarios
                 or (time_lane_point_reflow_match(native.get("timeLanePointReflow"))
                     and native_process_exit_match(result.get("nativeProcessExit"))))
            and ("colors" not in required_scenarios or color_boundaries_match(native["colors"]))
            and ("colors" not in required_scenarios or color_capture_reflow_match(native["colors"]))
            and ("colorPersistence" not in required_scenarios or color_persistence_match(native["colorPersistence"]))
            and ("nativeRecipes" not in required_scenarios or all(
                native["nativeRecipes"].get(key) is True for key in (
                    "nativeDisconnectDeferredOutsideObserverTick", "nativeDisconnectOriginRetained",
                    "nativeDisconnectCompleted")))
            and ("semanticPreviewKeyboard" not in required_scenarios
                 or preview_keyboard_match(native.get("semanticPreviewKeyboard")))
            and ("semanticPreviewCancel" not in required_scenarios
                 or (preview_cancellation_match(native.get("semanticPreviewCancel"))
                     and preview_feedback_match(native.get("semanticPreviewCancel"))))
            and ("semanticPreviews" not in required_scenarios or (
                native["semanticPreviews"].get("passed") is True
                and type(native["semanticPreviews"].get("prepares")) is int
                and native["semanticPreviews"]["prepares"] == 20
                and preview_replacement_match(native["semanticPreviews"].get("replacement"))
                and type(native["semanticPreviews"].get("subjects")) is int
                and native["semanticPreviews"]["subjects"] == 12
                and type(native["semanticPreviews"].get("draws")) is int
                and native["semanticPreviews"]["draws"] >= 15
                and type(native["semanticPreviews"].get("visiblePixels")) is int
                and native["semanticPreviews"]["visiblePixels"] >= 64
                and all(type(native["semanticPreviews"].get(key)) is int
                        and native["semanticPreviews"][key] == 0
                        for key in ("inputBytes", "nativeBytes", "sceneBytes"))))
            and ("semanticPreviewGrid" not in required_scenarios or (
                native["semanticPreviewGrid"].get("passed") is True
                and type(native["semanticPreviewGrid"].get("prepares")) is int
                and native["semanticPreviewGrid"]["prepares"] == 6
                and type(native["semanticPreviewGrid"].get("visiblePixels")) is int
                and native["semanticPreviewGrid"]["visiblePixels"] >= 64
                and all(native["semanticPreviewGrid"].get(key) is True
                        for key in ("wideLayout", "compactLayout", "returnedLayout", "retiredSelection",
                                    "firstSelectionActivated", "inspectionDidNotEdit", "combinedDraft",
                                    "sameValueActivated", "noReturnPrepare", "restored"))
                and all(type(native["semanticPreviewGrid"].get(key)) is int
                        and native["semanticPreviewGrid"][key] == 0
                        for key in ("inputBytes", "nativeBytes", "sceneBytes"))
                and measured_layout_matches(native["semanticPreviewGrid"])
                and measured_grid_matches(native["semanticPreviewGrid"])
                and isinstance(native["semanticPreviewGrid"].get("captures"), list)
                and len(native["semanticPreviewGrid"]["captures"]) == 4))
            and ("semanticInspection" not in required_scenarios or inspection_panel_match(native["semanticInspection"]))
            and ("workflowInspection" not in required_scenarios or workflow_inspection_match(native["workflowInspection"]))
            and ("multiline" not in required_scenarios or multiline_insertion_match(native["multiline"]))
            and ("semanticLoading" not in required_scenarios or (
                native["semanticLoading"].get("sourceUnchanged") is True
                and all(isinstance(native["semanticLoading"].get(host), dict)
                    and all(type(native["semanticLoading"][host].get(key)) is int
                        and native["semanticLoading"][host][key] == expected
                        for key, expected in (("requests", 5), ("providerEntries", 5),
                            ("valueFactories", 2), ("valueCloses", 2), ("uses", 1),
                            ("uiBytes", 0), ("uiScopes", 0), ("paintReads", 0)))
                    and native["semanticLoading"][host].get("readingStable") is True
                    and native["semanticLoading"][host].get("readingWithdrawn") is True
                    and isinstance(native["semanticLoading"][host].get("pendingReading"), str)
                    and "Working" in native["semanticLoading"][host]["pendingReading"]
                    and isinstance(native["semanticLoading"][host].get("failedReading"), str)
                    and all(text in native["semanticLoading"][host]["failedReading"]
                        for text in ("Request failed", "Previous result (not current)", "Observed result"))
                    for host in ("framework", "caller"))
                and type(native["semanticLoading"]["caller"].get("paints")) is int
                and native["semanticLoading"]["caller"]["paints"] >= 8
                and isinstance(native["semanticLoading"].get("captures"), list)
                and len(native["semanticLoading"]["captures"]) == 13))
            and ("semanticErrors" not in required_scenarios or (
                all(type(native["semanticErrors"].get(key)) is int and native["semanticErrors"][key] == 2
                    for key in ("frameworkBuilds", "callerBuilds", "frameworkCloses", "callerCloses", "frameworkPrivateCloses", "callerPrivateCloses"))
                and all(type(native["semanticErrors"].get(key)) is int and native["semanticErrors"][key] == 0
                    for key in ("frameworkBytes", "callerBytes"))
                and native["semanticErrors"].get("sourceUnchanged") is True
                and native["semanticErrors"].get("retired") is True
                and all(native["semanticErrors"].get(key) is True for key in
                    ("frameworkPrivateWithdrawn", "callerPrivateWithdrawn", "frameworkPrivateRecovered", "callerPrivateRecovered", "frameworkFocusRecovered", "callerFocusRecovered", "frameworkDisabledFocusRecovered", "callerDisabledFocusRecovered", "frameworkStatusRequested", "callerStatusRequested", "editingDeferred", "lateStatusSuppressed"))
                and type(native["semanticErrors"].get("transientEffects")) is int
                and native["semanticErrors"]["transientEffects"] == 0
                and isinstance(native["semanticErrors"].get("nativeStatusRequests"), list)
                and native["semanticErrors"]["nativeStatusRequests"].count("Recovery status: Needs attention") >= 2
                and native["semanticErrors"]["nativeStatusRequests"].count("Recovery status: Ready") >= 2
                and isinstance(native["semanticErrors"].get("captures"), list)
                and len(native["semanticErrors"]["captures"]) == 5))
            and ("semanticPreviewSection" not in required_scenarios or (
                native["semanticPreviewSection"].get("passed") is True
                and type(native["semanticPreviewSection"].get("prepares")) is int
                and native["semanticPreviewSection"]["prepares"] == 7
                and type(native["semanticPreviewSection"].get("visiblePixels")) is int
                and native["semanticPreviewSection"]["visiblePixels"] >= 64
                and all(native["semanticPreviewSection"].get(key) is True
                        for key in ("wideLayout", "compactLayout", "returnedLayout", "retiredSelection",
                                    "firstSelectionActivated", "inspectionDidNotEdit", "combinedDraft",
                                    "sameValueActivated", "noReturnPrepare", "restored", "canonicalOwner", "invalidSiblingRetained", "nativeInputRetained", "sectionMode", "sectionMetadataReturn"))
                and all(type(native["semanticPreviewSection"].get(key)) is int
                        and native["semanticPreviewSection"][key] == 0
                        for key in ("inputBytes", "nativeBytes", "sceneBytes"))
                and measured_layout_matches(native["semanticPreviewSection"])
                and type(native["semanticPreviewSection"].get("sectionFactories")) is int
                and native["semanticPreviewSection"]["sectionFactories"] == 1
                and isinstance(native["semanticPreviewSection"].get("captures"), list)
                and len(native["semanticPreviewSection"]["captures"]) == 5))
            and ("semanticPreviewLayout" not in required_scenarios or (
                native["semanticPreviewLayout"].get("passed") is True
                and type(native["semanticPreviewLayout"].get("prepares")) is int
                and native["semanticPreviewLayout"]["prepares"] == 6
                and type(native["semanticPreviewLayout"].get("visiblePixels")) is int
                and native["semanticPreviewLayout"]["visiblePixels"] >= 64
                and all(native["semanticPreviewLayout"].get(key) is True
                        for key in ("wideLayout", "compactLayout", "returnedLayout", "retiredSelection",
                                    "firstSelectionActivated", "inspectionDidNotEdit", "combinedDraft",
                                    "sameValueActivated", "noReturnPrepare", "restored"))
                and all(type(native["semanticPreviewLayout"].get(key)) is int
                        and native["semanticPreviewLayout"][key] == 0
                        for key in ("inputBytes", "nativeBytes", "sceneBytes"))
                and measured_layout_matches(native["semanticPreviewLayout"])
                and isinstance(native["semanticPreviewLayout"].get("captures"), list)
                and len(native["semanticPreviewLayout"]["captures"]) == 4))
            and ("semanticPreviewSelections" not in required_scenarios or (
                native["semanticPreviewSelections"].get("passed") is True
                and type(native["semanticPreviewSelections"].get("prepares")) is int
                and native["semanticPreviewSelections"]["prepares"] == 6
                and type(native["semanticPreviewSelections"].get("visiblePixels")) is int
                and native["semanticPreviewSelections"]["visiblePixels"] >= 64
                and all(native["semanticPreviewSelections"].get(key) is True
                        for key in ("firstSelectionActivated", "inspectionDidNotEdit", "combinedDraft",
                                    "sameValueActivated", "noReturnPrepare", "restored"))
                and all(type(native["semanticPreviewSelections"].get(key)) is int
                        and native["semanticPreviewSelections"][key] == 0
                        for key in ("inputBytes", "nativeBytes", "sceneBytes"))))
            and ("semanticThemes" not in required_scenarios or scoped_themes_match(native["semanticThemes"]))
            and ("semanticCallerClipPreview" not in required_scenarios or clip_preview_match(native["semanticCallerClipPreview"], caller=True))
            and ("semanticClipPreview" not in required_scenarios or clip_preview_match(native["semanticClipPreview"]))
            and ("semanticClipCompletion" not in required_scenarios or clip_completion_match(native["semanticClipCompletion"]))
            and ("semanticClipOverlays" not in required_scenarios or (
                clip_overlays_match(native["semanticClipOverlays"])
                and help_policy_match(native["semanticClipOverlays"].get("helpPolicy"))))
            and ("semanticClipControls" not in required_scenarios or clip_controls_match(native["semanticClipControls"]))
            and ("semanticClipping" not in required_scenarios or clipping_match(native["semanticClipping"]))
            and ("semanticPadding" not in required_scenarios or padding_match(native["semanticPadding"]))
            and ("semanticBackground" not in required_scenarios or background_match(native["semanticBackground"]))
            and ("semanticChildGeometry" not in required_scenarios or child_geometry_match(native["semanticChildGeometry"]))
            and ("semanticPreviewClose" not in required_scenarios or preview_close_match(native["semanticPreviewClose"]))
            and ("viewportNavigation" not in required_scenarios or viewport_navigation_match(native["viewportNavigation"]))
            and ("semanticCallerGraphics" not in required_scenarios or (
                native["semanticCallerGraphics"].get("passed") is True
                and native["semanticCallerGraphics"].get("status") == "PASS"
                and type(native["semanticCallerGraphics"].get("draftPrepares")) is int
                and native["semanticCallerGraphics"]["draftPrepares"] == 2
                and type(native["semanticCallerGraphics"].get("loadedPrepares")) is int
                and native["semanticCallerGraphics"]["loadedPrepares"] == 1))
            and ("semanticCallerBrowser" not in required_scenarios or (
                native["semanticCallerBrowser"].get("passed") is True
                and type(native["semanticCallerBrowser"].get("prepares")) is int
                and native["semanticCallerBrowser"]["prepares"] == 5
                and type(native["semanticCallerBrowser"].get("visiblePixels")) is int
                and native["semanticCallerBrowser"]["visiblePixels"] >= 64
                and all(native["semanticCallerBrowser"].get(key) is True for key in (
                    "callerOwned", "noWorkflow", "callerHandoffGuards", "callerReturned", "browserJourney", "browserQueryNative", "browserChoiceNative", "browserRoleNative", "browserCameraRetained",
                    "wideLayout", "compactLayout", "returnedLayout", "privateWithdrawn", "explicitRecovery", "noReturnPrepare"))
                and all(type(native["semanticCallerBrowser"].get(key)) is int and native["semanticCallerBrowser"][key] == 0
                        for key in ("inputBytes", "nativeBytes", "sceneBytes"))
                and isinstance(native["semanticCallerBrowser"].get("layoutObservations"), dict)
                and set(native["semanticCallerBrowser"]["layoutObservations"]) == {"wide", "compact", "returned"}))
            and ("semanticProfileBrowser" not in required_scenarios or (
                native["semanticProfileBrowser"].get("passed") is True
                and type(native["semanticProfileBrowser"].get("prepares")) is int
                and native["semanticProfileBrowser"]["prepares"] == 5
                and type(native["semanticProfileBrowser"].get("visiblePixels")) is int
                and native["semanticProfileBrowser"]["visiblePixels"] >= 64
                and all(native["semanticProfileBrowser"].get(key) is True for key in (
                    "browserJourney", "browserQueryNative", "browserChoiceNative", "browserRoleNative", "browserCameraRetained",
                    "wideLayout", "compactLayout", "returnedLayout", "privateWithdrawn", "explicitRecovery", "noReturnPrepare"))
                and all(type(native["semanticProfileBrowser"].get(key)) is int and native["semanticProfileBrowser"][key] == 0
                        for key in ("inputBytes", "nativeBytes", "sceneBytes"))
                and isinstance(native["semanticProfileBrowser"].get("layoutObservations"), dict)
                and set(native["semanticProfileBrowser"]["layoutObservations"]) == {"wide", "compact", "returned"}))
            and ("semanticPreviewReadonly" not in required_scenarios or
                 readonly_preview_match(native["semanticPreviewReadonly"]))
            and ("semanticPreviewBasis" not in required_scenarios or (
                native["semanticPreviewBasis"].get("passed") is True
                and type(native["semanticPreviewBasis"].get("prepares")) is int
                and native["semanticPreviewBasis"]["prepares"] == 6
                and native["semanticPreviewBasis"].get("lateReadVerified") is True
                and late_preview_read_match(native["semanticPreviewBasis"].get("lateRead"))
                and type(native["semanticPreviewBasis"].get("visiblePixels")) is int
                and native["semanticPreviewBasis"]["visiblePixels"] >= 64
                and all(native["semanticPreviewBasis"].get(key) is True
                        for key in ("privateWithdrawn", "explicitRecovery", "noReturnPrepare"))
                and all(type(native["semanticPreviewBasis"].get(key)) is int
                        and native["semanticPreviewBasis"][key] == 0
                        for key in ("inputBytes", "nativeBytes", "sceneBytes"))))
            and ("semanticAuditions" not in required_scenarios or (
                native["semanticAuditions"].get("passed") is True
                and type(native["semanticAuditions"].get("prepares")) is int
                and native["semanticAuditions"]["prepares"] == 9
                and type(native["semanticAuditions"].get("legacyPrepares")) is int
                and native["semanticAuditions"]["legacyPrepares"] == 1
                and all(native["semanticAuditions"].get(key) is True for key in
                        ("fullBasisVerified", "cameraRetained", "sourceUnchanged", "closedNoPublication",
                         "leasedDraftVerified", "sourceFailureVerified"))
                and all(type(native["semanticAuditions"].get(key)) is int
                        and native["semanticAuditions"][key] == 0
                        for key in ("inputBytes", "inputObjects", "nativeBytes", "sceneBytes"))
                and type(native["semanticAuditions"].get("peakInputBytes")) is int
                and native["semanticAuditions"]["peakInputBytes"] > 0))
            and ("semanticUnavailable" not in required_scenarios or (
                native["semanticUnavailable"].get("status") == "PASS"
                and all(native["semanticUnavailable"].get(key) is True for key in ("passed", "sourceUnchanged", "retired"))
                and isinstance(native["semanticUnavailable"].get("cases"), list)
                and len(native["semanticUnavailable"]["cases"]) == 6
                and {case.get("case") for case in native["semanticUnavailable"]["cases"] if isinstance(case, dict)}
                    == {f"{host}-{mode}" for host in ("framework", "caller") for mode in ("plain", "disclosure", "cleanup")}
                and all(isinstance(case, dict) and case.get("guarded") is True and case.get("retired") is True
                        and type(case.get("inspectionPolls")) is int and case["inspectionPolls"] == 0
                        and case.get("cleanup") is case.get("case", "").endswith("-cleanup")
                        and case.get("recovered") is (not case.get("case", "").endswith("-cleanup"))
                        for case in native["semanticUnavailable"]["cases"])))
            and ("semanticQueuedStatus" not in required_scenarios or (
                native["semanticQueuedStatus"].get("status") == "PASS"
                and all(native["semanticQueuedStatus"].get(key) is True for key in ("passed", "sourceUnchanged", "retired"))
                and isinstance(native["semanticQueuedStatus"].get("cases"), list)
                and len(native["semanticQueuedStatus"]["cases"]) == len(QUEUED_CASES)
                and {case.get("case") for case in native["semanticQueuedStatus"]["cases"] if isinstance(case, dict)} == set(QUEUED_CASES)
                and all(isinstance(case, dict) and case.get("guarded") is True and case.get("retired") is True
                        and type(case.get("inspectionPolls")) is int and case["inspectionPolls"] == 0
                        and type(case.get("boundaryInjections")) is int
                        and (case["boundaryInjections"] == 0 and case.get("reentrant") is True and case.get("recovered") is False and case.get("constructionPacketGuarded") is True
                             if case.get("case", "").endswith("-reentrant") else
                             case["boundaryInjections"] == 1 and case.get("reentrant") is False and case.get("recovered") is True)
                        for case in native["semanticQueuedStatus"]["cases"])))
            and ("semanticFlows" not in required_scenarios or (
                native["semanticFlows"].get("status") == "PASS"
                and all(native["semanticFlows"].get(key) is True for key in ("passed", "sourceUnchanged", "retired"))
                and isinstance(native["semanticFlows"].get("cases"), list)
                and len(native["semanticFlows"]["cases"]) == len(FLOW_CASES)
                and {case.get("case") for case in native["semanticFlows"]["cases"] if isinstance(case, dict)} == set(FLOW_CASES)
                and all(isinstance(case, dict)
                        and all(case.get(key) is True for key in FLOW_FLAGS)
                        and type(case.get("actions")) is int and case["actions"] == 2
                        and type(case.get("sourcePolls")) is int and case["sourcePolls"] > 0
                        for case in native["semanticFlows"]["cases"])))
            and ("semanticFieldDisclosure" not in required_scenarios
                 or (field_disclosure_reading_match(native.get("semanticFieldDisclosure"))
                     and field_review_geometry_match(native.get("semanticFieldDisclosure"))
                     and field_review_navigation_match(native.get("semanticFieldDisclosure"))))
            and ("semanticFieldText" not in required_scenarios or (
                native["semanticFieldText"].get("status") == "PASS"
                and all(native["semanticFieldText"].get(key) is True for key in
                    ("complete", "captionHelp", "helpSearch", "nativeEdit", "inspection", "reflow", "sourceUnchanged", "retired"))
                and type(native["semanticFieldText"].get("fieldCount")) is int
                and native["semanticFieldText"]["fieldCount"] == 133))
            and ("semanticWithdrawals" not in required_scenarios or (
                all(native["semanticWithdrawals"].get(key) is True for key in ("passed", "sourceUnchanged", "retired"))
                and isinstance(native["semanticWithdrawals"].get("cases"), list)
                and len(native["semanticWithdrawals"]["cases"]) == len(WITHDRAWAL_CASES)
                and {case.get("case") for case in native["semanticWithdrawals"]["cases"] if isinstance(case, dict)} == set(WITHDRAWAL_CASES)
                and all(isinstance(case, dict) and case.get("updatesStable") is True and case.get("cleanupWrites") == 3
                        and case.get("suspends") == [1, 1, 1]
                        and case.get("diagnosticAdmissionVerified") is True
                        and type(case.get("inspectionSourceReads")) is int and case["inspectionSourceReads"] == 0
                        for case in native["semanticWithdrawals"]["cases"])))
            and ("semanticQueries" not in required_scenarios or (
                all(native["semanticQueries"].get(key) is True for key in
                    ("passed", "queryMode", "queryImmediate", "queryTyped", "queryRefused", "queryRestored", "queryRefreshed", "sourceUnchanged", "scopesRetired"))
                and type(native["semanticQueries"].get("searches")) is int
                and native["semanticQueries"]["searches"] > 2
                and native["semanticQueries"].get("factories") == 2
                and native["semanticQueries"].get("lookups") == 0
                and empty_query_feedback_match(native["semanticQueries"].get("emptyQuery"))
                and query_wheel_match(native["semanticQueries"].get("queryWheel"))
                and query_thumb_match(native["semanticQueries"].get("queryThumb"))))
            and ("semanticPickers" not in required_scenarios or (
                native["semanticPickers"].get("passed") is True
                and completion_feedback_match(native["semanticPickers"].get("completionFeedback"))
                and all(native["semanticPickers"].get(field) is True for field in ("completionVerified", "completionDismissed", "completionBlur", "completionPointer", "completionStale", "completionStaleFeedback", "completionReflow", "standaloneCompletion", "completionReadWithdrawal", "completionSourceDrain", "pickerReturnVerified", "pickerFocusOverrideVerified"))
                and native["semanticPickers"].get("sourceUnchanged") is True
                and native["semanticPickers"].get("scopesRetired") is True
                and type(native["semanticPickers"].get("factories")) is int
                and native["semanticPickers"]["factories"] == 6 + native["semanticPickers"]["completionFeedback"]["sourceFactories"]
                and all(type(native["semanticPickers"].get(field)) is int and native["semanticPickers"][field] == 1 for field in ("standaloneFactories", "standaloneCloses"))
                and type(native["semanticPickers"].get("searches")) is int
                and native["semanticPickers"]["searches"] > 2
                and type(native["semanticPickers"].get("lookups")) is int
                and native["semanticPickers"]["lookups"] >= 2))
            and ("semanticComponents" not in required_scenarios
                 or (native["semanticComponents"].get("passed") is True
                     and native["semanticComponents"].get("sourceUnchanged") is True
                     and native["semanticComponents"].get("retiredUiDataZero") is True
                     and native["semanticComponents"].get("keyedRowsVerified") is True
                     and native["semanticComponents"].get("boundFieldsVerified") is True
                     and native["semanticComponents"].get("textInputVerified") is True
                     and native["semanticComponents"].get("disclosureVerified") is True
                     and native["semanticComponents"].get("nativeChoicesVerified") is True
                     and type(native["semanticComponents"].get("nativeQuerySubmits")) is int
                     and native["semanticComponents"]["nativeQuerySubmits"] == 2
                     and type(native["semanticComponents"].get("mountLifecycleUpdates")) is int
                     and native["semanticComponents"]["mountLifecycleUpdates"] > 0
                     and type(native["semanticComponents"].get("mountLifecycleSuspends")) is int
                     and native["semanticComponents"]["mountLifecycleSuspends"] >= 2
                     and type(native["semanticComponents"].get("disclosureFactories")) is int
                     and native["semanticComponents"]["disclosureFactories"] == 2
                     and type(native["semanticComponents"].get("disclosureCloses")) is int
                     and native["semanticComponents"]["disclosureCloses"] == 2
                     and native["semanticComponents"].get("fieldPartsVerified") is True
                     and native["semanticComponents"].get("standaloneFieldPartsVerified") is True
                     and type(native["semanticComponents"].get("standaloneFieldPartFactories")) is int
                     and native["semanticComponents"]["standaloneFieldPartFactories"] == 1
                     and type(native["semanticComponents"].get("standaloneFieldPartCloses")) is int
                     and native["semanticComponents"]["standaloneFieldPartCloses"] == 1
                     and type(native["semanticComponents"].get("fieldPartFactories")) is int
                     and native["semanticComponents"]["fieldPartFactories"] == 1
                     and type(native["semanticComponents"].get("fieldPartCloses")) is int
                     and native["semanticComponents"]["fieldPartCloses"] == 1
                     and type(native["semanticComponents"].get("secondFieldPartFactories")) is int
                     and native["semanticComponents"]["secondFieldPartFactories"] == 1
                     and type(native["semanticComponents"].get("secondFieldPartCloses")) is int
                     and native["semanticComponents"]["secondFieldPartCloses"] == 1
                     and type(native["semanticComponents"].get("textInputOperations")) is list
                     and len(native["semanticComponents"]["textInputOperations"]) == 2
                     and all(isinstance(value, str) and value for value in native["semanticComponents"]["textInputOperations"])
                     and type(native["semanticComponents"].get("boundFieldOperations")) is list
                     and len(native["semanticComponents"]["boundFieldOperations"]) == 2
                     and all(isinstance(value, str) and value for value in native["semanticComponents"]["boundFieldOperations"])
                     and all(type(native["semanticComponents"].get(key)) is int
                             and native["semanticComponents"][key] == 4
                             for key in ("keyedRowFactories", "keyedRowCloses"))
                     and all(type(native["semanticComponents"].get(key)) is int
                             and native["semanticComponents"][key] == 1
                             for key in ("frameworkFactories", "frameworkCloses", "externalFactories", "externalCloses"))
                     and type(native["semanticComponents"].get("externalDraws")) is int
                     and native["semanticComponents"]["externalDraws"] >= 4))
            and ("workspace" not in required_scenarios
                 or complete_native_item_shutdown(native.get("nativeItemShutdown")))
            and ("world" not in required_scenarios or complete_held_stops(native["world"]))
            and ("recipe" not in required_scenarios
                 or (isinstance(native["recipe"].get("advanced"), dict)
                     and native["recipe"]["advanced"].get("status") == "PASS"
                     and native["recipe"]["advanced"].get("shutdownClosed") is True))
            and ("connector" not in required_scenarios
                 or (native["connector"].get("connectorVersion") == target.get("connectorVersion")
                     and isinstance(target.get("connectorVersion"), str)
                     and native["connector"].get("fabricApiVersion") == target.get("forgifiedFabricApiVersion")
                     and isinstance(target.get("forgifiedFabricApiVersion"), str)))
            and ("clientCommands" not in required_scenarios
                 or (isinstance(native["clientCommands"].get("variants"), dict)
                     and native["clientCommands"]["variants"].get("status") == "PASS"
                     and isinstance(native["clientCommands"].get("held"), dict)
                     and native["clientCommands"]["held"].get("status") == "PASS"
                     and native["clientCommands"]["held"].get("contextClosed") is True
                     and native["clientCommands"].get("shutdownOwnerClosed") is True))
            and ("workflow" not in required_scenarios
                 or all(native["workflow"].get(key) is True
                        for key in ("workflowClosed", "independentClosed", "shutdownClosed")))
            and ("chooser" not in required_scenarios
                 or native["chooser"].get("nativeFileDialogExercised") is True)
            and native.get("librarySha256") == library.sha256
            and runtime_artifacts_match(native, library, target, viewer_input)
            and native.get("java", "").split(".", 1)[0] == str(target["java"])
            and native.get("minecraft") == target["minecraftVersion"]
            and native.get("loader") == loader_version
            and ".jar" in native.get("loadedLibrary", "")
            and (not client or (native.get("shutdownEditorReady") is True
                                and native.get("shutdownEditorClosed") is True
                                and type(native.get("visibleLabelPixels")) is int
                                and native["visibleLabelPixels"] >= 20
                                and isinstance(native.get("imageSha256"), str)
                                and len(native["imageSha256"]) == 64)))


def recipe_viewer_version(target, provider, minimum=False):
    if provider not in ("jei", "emi"):
        raise ValueError("Select an admitted recipe viewer")
    key = "jeiMinimumVersion" if minimum and provider == "jei" else provider + "Version"
    version = target.get(key)
    if not isinstance(version, str) or not version:
        raise ValueError("No declared recipe viewer input for this target and role")
    return version


def recipe_original(module, version, url):
    saved = ROOT / ".cache/recipe-viewers" / (module + "-" + version + ".jar")
    saved.parent.mkdir(parents=True, exist_ok=True)
    if saved.is_symlink():
        raise ValueError("Recipe input is not a bounded original file")
    if not saved.exists():
        with urllib.request.urlopen(url, timeout=60) as response:
            payload = response.read(64 * 1024 * 1024 + 1)
        if len(payload) > 64 * 1024 * 1024:
            raise ValueError("Recipe input exceeds its bound")
        saved.write_bytes(payload)
    if saved.is_symlink() or not saved.is_file() or not 0 < saved.stat().st_size <= 64 * 1024 * 1024:
        raise ValueError("Recipe input is not a bounded original file")
    return {"module": module, "version": version, "url": url,
            "sha256": hashlib.sha256(saved.read_bytes()).hexdigest(), "path": str(saved.relative_to(ROOT))}


def recipe_mod_version(original, provider, loader):
    """Read exact loader identity from the verified original, separately from its Maven version."""
    if provider not in ("jei", "emi") or loader not in ("fabric", "neoforge"):
        raise ValueError("Select an admitted recipe viewer and loader")
    path = ROOT / original["path"]
    if (path.is_symlink() or not path.is_file() or not 0 < path.stat().st_size <= 64 * 1024 * 1024
            or hashlib.sha256(path.read_bytes()).hexdigest() != original["sha256"]):
        raise ValueError("Recipe metadata requires the verified original archive")
    name = "fabric.mod.json" if loader == "fabric" else "META-INF/neoforge.mods.toml"
    with zipfile.ZipFile(path) as archive:
        entries = [entry for entry in archive.infolist() if entry.filename == name]
        if len(entries) != 1 or not 0 < entries[0].file_size <= 256 * 1024:
            raise ValueError("Recipe loader metadata is missing, duplicate, or exceeds its bound")
        payload = archive.read(entries[0]).decode("utf-8")
    if loader == "fabric":
        metadata = json.loads(payload)
        versions = [metadata.get("version")] if metadata.get("id") == provider else []
    else:
        metadata = tomllib.loads(payload)
        versions = [mod.get("version") for mod in metadata.get("mods", []) if mod.get("modId") == provider]
    if (len(versions) != 1 or not isinstance(versions[0], str) or not versions[0].strip()
            or len(versions[0]) > 256 or "${" in versions[0]):
        raise ValueError("Recipe loader metadata requires one literal matching mod version")
    return versions[0]


def configure_early_window_fixture(fixture, token):
    """Select the native FML setting only in a fresh, owned disposable fixture."""
    marker = fixture / ".reform-form-fixture.json"
    if (fixture.is_symlink() or marker.is_symlink() or not marker.is_file()
            or json.loads(marker.read_text()) != {"token": token, "purpose": "independent-native-form"}):
        raise ValueError("Early loading window control requires the owned fixture")
    config = fixture / "config"
    if config.is_symlink():
        raise ValueError("Expected the owned config directory")
    config.mkdir(exist_ok=True)
    path = config / "fml.toml"
    with path.open("x") as stream:
        stream.write("earlyWindowControl = false\n")
    return {"path": "config/fml.toml", "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
            "earlyWindowControl": False, "scope": "Explicit disposable fixture setting; normal startup remains unqualified"}


def run(project, java_home, timeout, version=None, tested_loader=False, client=False, synced_override=False, world_client=False, mod_menu=False, initialization_failure=False, recipe_client=False, authoring_client=False, chooser_client=False, connector=False, command_client=False, workspace_client=False, workflow_client=False, recipe_viewer=None, recipe_links_client=False, native_recipe_client=False, isolated_scene=None, minimum_recipe_viewer=False, report_root=None, early_window_off=False, author_starter=None):
    target = next((t for t in load_targets(ROOT) if t["project"] == project), None)
    if target is None:
        raise ValueError("Select an admitted native target")
    author_starter_input = None
    if author_starter is not None:
        if not client or isolated_scene != "author-starter":
            raise ValueError("Author starter requires its separate isolated client scene")
        source = Path(author_starter).absolute()
        if source.is_symlink() or not source.is_file() or not 1 <= source.stat().st_size <= 8 * 1024 * 1024:
            raise ValueError("Select a regular bounded exact author starter JAR")
        import zipfile
        with zipfile.ZipFile(source) as archive:
            metadata = archive.getinfo("reform-example-path.json")
            if not 1 <= metadata.file_size <= 128:
                raise ValueError("Author starter path metadata is outside its bound")
            path_mode = json.loads(archive.read(metadata))["path"]
        if path_mode not in ("screen", "both"):
            raise ValueError("This native journey selects generated screen or both paths")
        author_starter_input = {"path": str(source), "sha256": hashlib.sha256(source.read_bytes()).hexdigest(), "mode": path_mode}
    elif isolated_scene == "author-starter":
        raise ValueError("Author starter scene requires its exact packaged input")
    if early_window_off and (not client or target["loader"] != "neoforge"):
        raise ValueError("Early loading window control requires a separate NeoForge client fixture")
    if isolated_scene is not None and (isolated_scene not in ("composed-previews", "popup-hosts", "segmented", "author-starter", "subject-proposals", "subject-catalogue", "managed-hosts", "versioned-settings", "workflow-recovery", "setting-facts", "review-feedback", "time-transport", "time-lane-window", "time-lane-overlap", "time-lane-point-entry", "time-lane-point-paint", "time-lane-point-reflow", "time-lane-points", "time-lane", "gestures", "gestures-field", "caller-gestures", "owner-gestures", "typed-editor", "typed-section", "custom-json", "custom-json-owner-close", "custom-json-save", "recursive-mapped", "structured-fields", "multiline", "colors", "colors-save", "quantities", "root-batch", "history-focus", "history", "operations", "controls", "captions", "references", "entries", "batches", "components", "errors", "loading", "workflow-inspection", "inspection", "browser", "queries", "withdrawals", "field-text", "field-disclosure", "flow-disclosure", "queued-status", "unavailable", "pickers", "auditions", "previews", "preview-cancel", "preview-keyboard", "preview-return", "preview-basis", "preview-readonly", "profile-browser", "caller-graphics", "viewport-navigation", "caller-browser", "scoped-themes", "padding", "background", "child-geometry", "clipping", "clip-controls", "clip-overlays", "clip-completion", "clip-previews", "clip-previews-caller", "preview-close", "preview-selections", "preview-layout", "preview-grid", "preview-section") or not client or any((world_client, recipe_client, authoring_client, chooser_client, connector, command_client, workspace_client, workflow_client, native_recipe_client, recipe_links_client, recipe_viewer, mod_menu, initialization_failure, synced_override))):
        raise ValueError("Select a separate admitted isolated client scene")
    if connector and (client or synced_override or "connectorVersion" not in target):
        raise ValueError("Connector requires a declared dedicated NeoForge target")
    if workflow_client and (not client or any((world_client, recipe_client, authoring_client, chooser_client, command_client, workspace_client))):
        raise ValueError("Workflow requires a separate native client scenario")
    if workspace_client and (not client or any((world_client, recipe_client, authoring_client, chooser_client, command_client))):
        raise ValueError("Workspace requires a separate native client scenario")
    if command_client and (not client or any((world_client, recipe_client, authoring_client, chooser_client))):
        raise ValueError("Client commands require a separate native client scenario")
    if tested_loader and "testedLoaderVersion" not in target:
        raise ValueError("This target has no additional loader pin")
    if synced_override and (client or project != "neoforge-26_3"):
        raise ValueError("The native SYNCED world-override fixture requires the NeoForge 26.3 dedicated target")
    if world_client and not client:
        raise ValueError("The integrated world scenario requires the native client")
    if initialization_failure and not client:
        raise ValueError("The controlled initialization failure requires the native client")
    if recipe_client and (not client or world_client):
        raise ValueError("Unsaved creation requires a native client separate from the joined-world scenario")
    if authoring_client and (not client or world_client or recipe_client):
        raise ValueError("Authoring requires a separate native client scenario")
    if chooser_client and (not client or world_client or recipe_client or authoring_client):
        raise ValueError("The OS chooser requires a separate native client and external desktop driver")
    if mod_menu and (not client or target["loader"] != "fabric"):
        raise ValueError("Mod Menu qualification requires a Fabric native client")
    if recipe_links_client and (not client or any((workspace_client, workflow_client, world_client, recipe_client, authoring_client, chooser_client, command_client, mod_menu, native_recipe_client))):
        raise ValueError("Recipe links require their own native client scenario")
    if native_recipe_client and (not client or any((workspace_client, workflow_client, world_client, recipe_client, authoring_client, chooser_client, command_client, mod_menu, recipe_links_client))):
        raise ValueError("Native recipes require their own native client scenario")
    if recipe_viewer and not ((recipe_viewer == "jei" and recipe_links_client) or (recipe_viewer in ("emi", "both") and native_recipe_client and target.get("emiVersion"))):
        raise ValueError("The selected viewer requires its own declared recipe client target")
    if minimum_recipe_viewer:
        if recipe_viewer not in ("jei", "both"):
            raise ValueError("A minimum recipe viewer requires the declared JEI client scene")
        recipe_viewer_version(target, "jei", True)
    viewer_inputs = []
    for provider in (("jei", "emi") if recipe_viewer == "both" else (recipe_viewer,) if recipe_viewer else ()):
        if provider == "jei":
            viewer_version = recipe_viewer_version(target, "jei", minimum_recipe_viewer)
            module = "jei-" + target["minecraftVersion"] + "-" + target["loader"]
            url = "https://maven.blamejared.com/mezz/jei/" + module + "/" + viewer_version + "/" + module + "-" + viewer_version + ".jar"
        else:
            viewer_version = recipe_viewer_version(target, "emi", minimum_recipe_viewer)
            module = "emi-" + target["loader"]
            url = "https://maven.terraformersmc.com/releases/dev/emi/" + module + "/" + viewer_version + "/" + module + "-" + viewer_version + ".jar"
        original = recipe_original(module, viewer_version, url)
        viewer_inputs.append({"provider": provider, **original,
                              "modVersion": recipe_mod_version(original, provider, target["loader"])})
    viewer_companion = None
    if recipe_viewer in ("jei", "both") and target.get("jeiConfigVersion"):
        module = "mezz_config-" + target["minecraftVersion"] + "-" + target["loader"]
        pin = target["jeiConfigVersion"]
        url = "https://maven.blamejared.com/net/mezzdev/config/" + module + "/" + pin + "/" + module + "-" + pin + ".jar"
        viewer_companion = recipe_original(module, pin, url)
    viewer_input = ({"provider": "both", "inputs": viewer_inputs} if recipe_viewer == "both"
                    else viewer_inputs[0] if viewer_inputs else None)
    library = select_library(ROOT, project, version)
    example = ROOT / "examples/platform"
    fixture = example / "runs" / (project + ("-client" if client else ""))
    if fixture.exists() or fixture.is_symlink():
        raise FileExistsError("Platform fixture exists; inspect it before creating another")
    token = str(uuid.uuid4())
    role = "tested" if tested_loader else "minimum"
    loader_version = target["testedLoaderVersion" if tested_loader else "loaderVersion"]
    if client:
        mode = "client-" + isolated_scene if isolated_scene else "client-native-recipes" if native_recipe_client else "client-recipe-links" if recipe_links_client else "client-workflow" if workflow_client else "client-workspace" if workspace_client else "client-commands" if command_client else "client-chooser" if chooser_client else "client-authoring" if authoring_client else "client-recipe" if recipe_client else "client-world" if world_client else "client"
        if recipe_viewer:
            mode += "-" + recipe_viewer
        if minimum_recipe_viewer:
            mode += "-api-floor"
        if mod_menu:
            mode += "-modmenu"
        if initialization_failure:
            mode += "-init-failure"
    else:
        mode = "dedicated-connector" if connector else "dedicated-synced-override" if synced_override else "dedicated"
    reports = (report_root or ROOT / "build/reports/native-platform") / project / role / mode
    reports.mkdir(parents=True, exist_ok=report_root is None)
    create_fixture(fixture, token, client=client)
    early_window = configure_early_window_fixture(fixture, token) if early_window_off else None
    required_scenarios = tuple(name for name, enabled in
                               [("composedPreviews",isolated_scene=="composed-previews"),("popupHosts",isolated_scene=="popup-hosts"),("segmented",isolated_scene=="segmented"),("authorStarter",isolated_scene=="author-starter"),("subjectProposals",isolated_scene=="subject-proposals"),("managedHosts",isolated_scene=="managed-hosts"),("versionedSettings",isolated_scene=="versioned-settings"),("subjectCatalogue",isolated_scene=="subject-catalogue"),("workflowRecovery",isolated_scene=="workflow-recovery"),("settingFacts",isolated_scene=="setting-facts"),("reviewFeedback",isolated_scene=="review-feedback"),("timeTransport",isolated_scene=="time-transport"),("timeLaneWindow",isolated_scene=="time-lane-window"),("timeLaneOverlap",isolated_scene=="time-lane-overlap"),("timeLanePointEntry",isolated_scene=="time-lane-point-entry"),("timeLanePointPaint",isolated_scene=="time-lane-point-paint"),("timeLanePointReflow",isolated_scene=="time-lane-point-reflow"),("timeLanePoints",isolated_scene=="time-lane-points"),("timeLane",isolated_scene=="time-lane"),("quantities",isolated_scene=="quantities"),("colors",isolated_scene=="colors"),("colorPersistence",isolated_scene=="colors-save"),("customJson",isolated_scene=="custom-json"),("customJsonOwnerClose",isolated_scene=="custom-json-owner-close"),("customJsonSave",isolated_scene=="custom-json-save"),("recursiveMapped",isolated_scene=="recursive-mapped"),("structuredFields",isolated_scene=="structured-fields"),("multiline",isolated_scene=="multiline"),("callerGestures",isolated_scene=="caller-gestures"),("ownerGestures",isolated_scene=="owner-gestures"),("gestures",isolated_scene=="gestures"),("gesturesField",isolated_scene=="gestures-field"),("typedEditor",isolated_scene in ("typed-editor", "typed-section")),("rootBatch",isolated_scene=="root-batch"),("historyFocus",isolated_scene=="history-focus"),("historyHeader",isolated_scene=="history"),("semanticCallerClipPreview",isolated_scene=="clip-previews-caller"),("semanticClipPreview",isolated_scene=="clip-previews"),("semanticClipCompletion",isolated_scene=="clip-completion"),("semanticClipOverlays",isolated_scene=="clip-overlays"),("semanticClipControls",isolated_scene=="clip-controls"),("semanticClipping",isolated_scene=="clipping"),("semanticPreviewClose",isolated_scene=="preview-close"),("semanticChildGeometry",isolated_scene=="child-geometry"),("semanticBackground",isolated_scene=="background"),("semanticPadding",isolated_scene=="padding"),("semanticThemes",isolated_scene=="scoped-themes"),("semanticCallerBrowser",isolated_scene=="caller-browser"),("semanticCallerGraphics",isolated_scene=="caller-graphics"),("viewportNavigation",isolated_scene=="viewport-navigation"),("semanticProfileBrowser",isolated_scene=="profile-browser"),("semanticUnavailable",isolated_scene=="unavailable"),("semanticQueuedStatus",isolated_scene=="queued-status"),("semanticFlows",isolated_scene=="flow-disclosure"),("semanticFieldText",isolated_scene=="field-text"),("semanticFieldDisclosure",isolated_scene=="field-disclosure"),("semanticWithdrawals",isolated_scene=="withdrawals"),("semanticQueries",isolated_scene=="queries"),("semanticBrowser",isolated_scene=="browser"),("semanticLoading",isolated_scene=="loading"),("workflowInspection",isolated_scene=="workflow-inspection"),("semanticInspection",isolated_scene=="inspection"),("semanticErrors",isolated_scene=="errors"),("semanticPreviewSection",isolated_scene=="preview-section"),("semanticPreviewGrid",isolated_scene=="preview-grid"),("semanticPreviewLayout",isolated_scene=="preview-layout"),("semanticPreviewSelections",isolated_scene=="preview-selections"),("semanticPreviewReadonly",isolated_scene=="preview-readonly"),("semanticPreviewBasis",isolated_scene in ("preview-basis", "preview-return")),("semanticPreviewCancel",isolated_scene=="preview-cancel"),("semanticPreviewKeyboard",isolated_scene=="preview-keyboard"),("semanticPreviews",isolated_scene=="previews"),("semanticAuditions",isolated_scene=="auditions"),("semanticPickers",isolated_scene=="pickers"),("semanticComponents", isolated_scene == "components"), ("batchFailures", isolated_scene == "batches"), ("entrySlots", isolated_scene == "entries"), ("referencePresentation", isolated_scene == "references"), ("choiceCaptions", isolated_scene == "captions"), ("customControls", isolated_scene == "controls"), ("operations", isolated_scene == "operations"), ("nativeRecipes", native_recipe_client), ("recipeLinks", recipe_links_client), ("world", world_client), ("recipe", recipe_client), ("authoring", authoring_client),
                                ("initializationFailure", initialization_failure), ("chooser", chooser_client),
                                ("nativeCommands", not client), ("nativeSearch", not client),
                                ("clientCommands", command_client), ("workspace", workspace_client), ("workflow", workflow_client)] if enabled)
    if connector:
        required_scenarios += ("connector",)
    if synced_override:
        native = "platform-native-server.toml"
        global_file = fixture / "config" / native
        world_file = fixture / "world/syncedconfig" / native
        global_file.parent.mkdir(parents=True, exist_ok=True)
        world_file.parent.mkdir(parents=True, exist_ok=True)
        global_file.write_text('level = 21\nlabel = "installation"\n')
        world_file.write_text('#Native server source comment\nlevel = 4\nlabel = "native"\n')
    if client:
        configure_dedicated_fixture(fixture)
    command = [str(ROOT / "gradlew"), "--no-daemon"]
    if java_home:
        command.append("-Dorg.gradle.java.home=" + str(java_home))
    command.extend(["-Ptarget=" + project, "-PreformVersion=" + library.version,
                    "-PreformSha256=" + library.sha256, "-PtestedLoader=" + str(tested_loader).lower(),
                    "-PwithModMenu=" + str(mod_menu).lower(),
                    "-PwithConnector=" + str(connector).lower(),
                    "-PclientMode=" + str(client).lower(),
                    "-PnativeExitReport=" + str(fixture / "platform-native-process-exit.json"),
                    "runClient" if client else "runServer"])
    if author_starter_input:
        command.extend(["-PauthorStarterJar=" + author_starter_input["path"],
                        "-PauthorStarterSha256=" + author_starter_input["sha256"]])
    if viewer_input:
        hashes = (json.dumps({value["provider"]: value["sha256"] for value in viewer_inputs})
                  if recipe_viewer == "both" else viewer_input["sha256"])
        command.extend(["-PwithRecipeViewer=" + recipe_viewer, "-PviewerSha256=" + hashes])
        command.append("-PminimumRecipeViewer=" + str(minimum_recipe_viewer).lower())
    if viewer_companion:
        command.append("-PviewerCompanionSha256=" + viewer_companion["sha256"])
    report = {"authorStarterInput": author_starter_input, "earlyLoadingWindowFixture": early_window, "isolatedScene": isolated_scene, "nativeRecipeClient": native_recipe_client, "recipeLinksClient": recipe_links_client, "recipeViewer": viewer_input, "recipeViewerCompanion": viewer_companion, "minimumRecipeViewer": minimum_recipe_viewer, "status": "FAIL", "target": target, "version": library.version, "sha256": library.sha256,
              "launch": "Independent addon source container; verified Maven library; no library source roots",
              "loaderRole": role, "loaderVersion": loader_version, "mode": "client" if client else "dedicated", "syncedWorldOverride": synced_override, "worldClient": world_client, "recipeClient": recipe_client, "authoringClient": authoring_client, "chooserClient": chooser_client, "commandClient": command_client, "workspaceClient": workspace_client, "workflowClient": workflow_client, "modMenu": mod_menu, "connector": connector, "initializationFailure": initialization_failure, "boots": [],
              "sources": {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
                          for p in sorted(example.rglob("*")) if p.is_file()
                          and not any(part in {"build", "runs", ".gradle"} for part in p.relative_to(example).parts)}}
    try:
        for reopen in (False, True):
            output = fixture / "platform-report.json"
            output.unlink(missing_ok=True)
            unload_observation = fixture / "platform-native-unload.json"
            unload_observation.unlink(missing_ok=True)
            if authoring_client and not reopen:
                source = fixture / "config/reform_platform_example/numeric.json"
                source.parent.mkdir(parents=True, exist_ok=True)
                source.write_text("{invalid numeric fixture")
            if recipe_client:
                source = fixture / "config/reform_platform_example/future_invalid.json"
                source.parent.mkdir(parents=True, exist_ok=True)
                source.write_text("{invalid future defaults")
            (fixture / "platform-input.json").write_text(json.dumps({"authorStarterInput": author_starter_input, "isolatedScene": isolated_scene, "nativeRecipeClient": native_recipe_client, "recipeLinksClient": recipe_links_client, "recipeViewer": recipe_viewer, "reopen": reopen, "librarySha256": library.sha256, "syncedWorldOverride": synced_override, "worldClient": world_client, "recipeClient": recipe_client, "authoringClient": authoring_client, "chooserClient": chooser_client, "commandClient": command_client, "workspaceClient": workspace_client, "workflowClient": workflow_client, "modMenu": mod_menu, "connector": connector, "initializationFailure": initialization_failure}))
            process_exit = fixture / "platform-native-process-exit.json"
            process_exit.unlink(missing_ok=True)
            log = reports / ("reopen.log" if reopen else "first.log")
            if author_starter_input and hashlib.sha256(Path(author_starter_input["path"]).read_bytes()).hexdigest() != author_starter_input["sha256"]:
                raise ValueError("Author starter input changed before launch")
            result = execute(command, example, log, timeout,
                             chooser_report=output if chooser_client else None)
            if process_exit.is_file() and not process_exit.is_symlink():
                report.setdefault("rawNativeProcessExits", []).append(
                    retain_native_report(process_exit, reports, reopen, "native-process-exit"))
                result["nativeProcessExit"] = json.loads(process_exit.read_text())
            if unload_observation.is_file():
                report.setdefault("rawUnloadObservations", []).append(
                    retain_native_report(unload_observation, reports, reopen, "native-unload"))
            raw_report = retain_native_report(output, reports, reopen)
            if raw_report is not None:
                report.setdefault("rawNativeReports", []).append(raw_report)
            native = json.loads(output.read_text()) if output.is_file() else {}
            if author_starter_input and author_starter_match(native.get("authorStarter")):
                actual_starter = native["authorStarter"]["loadedStarter"]
                report.setdefault("retainedAuthorStarterArtifacts", []).append(
                    retain_runtime_artifacts({"runtimeArtifacts": {"reform_example": actual_starter}},
                                             ROOT / ".cache/native-runtime-artifacts"))

            if isolated_scene == "structured-fields":
                report.setdefault("structuredSourceObservations", []).append(
                    retain_structured_source(fixture, reports, reopen, token))
            if runtime_artifacts_match(native, library, target, viewer_input):
                report.setdefault("runtimeArtifactCopies", []).append(
                    retain_runtime_artifacts(native, ROOT / ".cache/native-runtime-artifacts"))
            failed_scene = fixture / "platform-scene-failure.json"
            if failed_scene.is_file() and not failed_scene.is_symlink() and failed_scene.stat().st_size <= 131072:
                report.setdefault("rawSceneFailures", []).append(
                    retain_native_report(failed_scene, reports, reopen, "scene-failure"))
                native["sceneFailure"] = json.loads(failed_scene.read_text())
            image = fixture / "platform-form.png"
            if client and image.is_file() and not image.is_symlink():
                copied = reports / ("reopen.png" if reopen else "first.png")
                shutil.copy2(image, copied)
                native["imageSha256"] = hashlib.sha256(copied.read_bytes()).hexdigest()
            if authoring_client and isinstance(native.get("authoring"), dict):
                native["authoring"]["captures"] = retain_captures(
                    fixture, reports, native["authoring"].get("captures", []), AUTHORING_CAPTURES, reopen)
            if isolated_scene == "batches":
                roles = {"platform-batch-edge-0.png", "platform-batch-edge-1.png"}
                for key in ("batchFailures", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene in ("clip-previews", "clip-previews-caller"):
                for key in ("semanticClipPreview", "semanticCallerClipPreview", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), {f"platform-clip-preview-{phase}.png" for phase in ("visible", "empty", "returned")}, reopen)
            elif isolated_scene == "clip-completion":
                for key in ("semanticClipCompletion", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), CLIP_COMPLETION_CAPTURES, reopen)
            elif isolated_scene == "clip-overlays":
                for key in ("semanticClipOverlays", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), CLIP_OVERLAY_CAPTURES, reopen)
            elif isolated_scene == "clip-controls":
                for key in ("semanticClipControls", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), CLIP_CONTROL_CAPTURES, reopen)
            elif isolated_scene == "clipping":
                for key in ("semanticClipping", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), CLIP_CAPTURES, reopen)
            elif isolated_scene in ("background", "child-geometry"):
                for key in ("semanticBackground", "semanticChildGeometry", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), BACKGROUND_CAPTURES, reopen)
            elif isolated_scene == "padding":
                for key in ("semanticPadding", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), PADDING_CAPTURES, reopen)
            elif isolated_scene == "scoped-themes":
                roles = SCOPED_THEME_CAPTURES
                for key in ("semanticThemes", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "composed-previews":
                roles = COMPOSED_PREVIEW_CAPTURES
                for key in ("composedPreviews", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "viewport-navigation":
                roles = {f"platform-viewport-{phase}.png" for phase in ("initial", "navigated", "reflow")}
                for key in ("viewportNavigation", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene in ("pickers", "previews", "preview-cancel", "preview-keyboard", "preview-return", "preview-basis", "preview-readonly", "profile-browser", "caller-graphics", "viewport-navigation", "caller-browser", "preview-selections", "preview-layout", "preview-grid", "preview-section"):
                roles = PREVIEW_CAPTURES
                for key in ("semanticCallerBrowser","semanticProfileBrowser","semanticPickers","semanticPreviews","semanticPreviewCancel","semanticPreviewKeyboard","semanticPreviewBasis","semanticPreviewReadonly","semanticPreviewSelections","semanticPreviewLayout","semanticPreviewGrid","semanticPreviewSection","sceneFailure"):
                    if isinstance(native.get(key),dict):
                        native[key]["captures"]=retain_captures(fixture,reports,native[key].get("captures",[]),roles,reopen)
            elif isolated_scene == "unavailable":
                roles = {f"platform-unavailable-{host}-{mode}.png" for host in ("framework", "caller") for mode in ("plain", "disclosure", "cleanup")}
                for key in ("semanticUnavailable", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "queued-status":
                roles = {f"platform-queued-{host}-{mode}.png" for host in ("framework", "caller") for mode in ("observe", "poll")}
                for key in ("semanticQueuedStatus", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "flow-disclosure":
                roles = {f"platform-flow-{host}-disclosure.png" for host in ("framework", "caller")}
                for key in ("semanticFlows", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "field-disclosure":
                roles = {f"platform-field-disclosure-{part}.png" for part in ("expanded", "collapsed", "repaired")} | {f"platform-field-disclosure-{index}-{phase}.png" for index in range(4) for phase in ("expanded", "collapsed")} | {f"platform-field-disclosure-review-{index}.png" for index in range(4)} | {f"platform-field-disclosure-navigation-{index}.png" for index in range(4)}
                for key in ("semanticFieldDisclosure", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "field-text":
                roles = {f"platform-field-text-{part}.png" for part in ("search", "review", "compact")}
                for key in ("semanticFieldText", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "withdrawals":
                roles = {f"platform-withdrawal-{case}.png" for case in WITHDRAWAL_CASES}
                for key in ("semanticWithdrawals", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "time-transport":
                roles = {f"platform-time-transport-{phase}.png" for phase in ("initial", "pending", "held", "withdrawn")}
                for key in ("timeTransport", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene in ("time-lane-overlap", "time-lane-window"):
                roles = {f"platform-time-lane-picker-{phase}.png" for phase in ("opened", "last", "reflow")}
                for key in ("timeLaneOverlap", "timeLaneWindow", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "time-lane-point-entry":
                roles = {f"platform-time-lane-point-entry-{phase}.png" for phase in ("initial", "preview", "invalid", "reflow")}
                for key in ("timeLanePointEntry", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene in ("time-lane-points", "time-lane-point-reflow", "time-lane-point-paint"):
                roles = {"platform-time-lane-point-initial.png", "platform-time-lane-point-preview.png"}
                for key in ("timeLanePoints", "timeLanePointReflow", "timeLanePointPaint", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "time-lane":
                roles = {"platform-time-lane-initial.png", "platform-time-lane-overlap.png"}
                for key in ("timeLane", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "owner-gestures":
                roles = {f"platform-owner-gestures-{part}.png" for part in ("pending", "readonly", "restored")}
                for key in ("ownerGestures", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "caller-gestures":
                roles = {"platform-caller-gestures-pending.png", "platform-caller-gestures-restored.png"}
                for key in ("callerGestures", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene in ("gestures", "gestures-field"):
                roles = {"platform-form-gestures-pending.png", "platform-form-gestures-restored.png"}
                for key in ("gestures", "gesturesField", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "quantities":
                roles = {"platform-quantities-before-undo.png", "platform-quantities-after-undo.png"}
                for key in ("quantities", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene in ("colors", "colors-save"):
                roles = ({"platform-colors-persistence.png"} if isolated_scene == "colors-save" else
                         {"platform-colors-record-proposal.png", "platform-colors-invalid-reflow.png"})
                for key in (("colorPersistence", "sceneFailure") if isolated_scene == "colors-save" else ("colors", "sceneFailure")):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "structured-fields":
                roles = {"platform-form-structured-invalid.png", "platform-form-structured-ready.png",
                         "platform-form-structured-composite.png"}
                for key in ("structuredFields", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "recursive-mapped":
                roles = {"platform-recursive-mapped-wide.png", "platform-recursive-mapped-reflow.png"}
                for key in ("recursiveMapped", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene in ("custom-json", "custom-json-owner-close", "custom-json-save"):
                roles = {"platform-custom-json-wide.png", "platform-custom-json-reflow.png"}
                if isolated_scene == "custom-json-save":
                    roles.update({"platform-custom-json-saved.png", "platform-custom-json-saved-reopen.png"})
                for key in ("customJson", "customJsonOwnerClose", "customJsonSave", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "multiline":
                roles = {"platform-multiline-before-wrap.png", "platform-multiline-reflow.png", "platform-multiline-scroll.png"}
                for key in ("multiline", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "author-starter":
                roles = {f"platform-author-starter-{part}.png" for part in ("screen", "settings", "subject")}
                for key in ("authorStarter", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene in ("typed-editor", "typed-section", "workflow-inspection"):
                roles = {"platform-typed-editor-invalid.png"}
                if isolated_scene == "workflow-inspection":
                    roles.update({"platform-workflow-inspector-section.png", "platform-workflow-inspector-custom.png"})
                for key in (("workflowInspection", "sceneFailure") if isolated_scene == "workflow-inspection"
                            else ("typedEditor", "sceneFailure")):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "root-batch":
                roles = {f"platform-form-root-batch-{part}.png" for part in ("wide", "narrow", "changes")}
                for key in ("rootBatch", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene in ("history", "history-focus"):
                roles = {"platform-history-focused.png", "platform-history-returned.png", "platform-history-compact.png", "platform-history-back-reflow.png", "platform-history-footer-focused.png", "platform-history-footer-reflow.png"}
                for key in ("historyHeader", "historyFocus", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "queries":
                roles = {"platform-queries-unavailable.png", "platform-queries-recovered.png", "platform-queries-empty.png", "platform-queries-wheel.png", "platform-queries-thumb.png"}
                for key in ("semanticQueries", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "browser":
                roles = {f"platform-browser-{mode}.png" for mode in ("tall", "short", "narrow", "returned", "themed", "reloaded")}
                roles.add("platform-browser-framework.png")
                for key in ("semanticBrowser", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "review-feedback":
                roles = {f"platform-review-feedback-{part}.png" for part in ("values", "source")}
                for key in ("reviewFeedback", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "inspection":
                roles = {f"platform-inspection-{part}.png" for part in ("wide", "narrow", "withdrawn", "restored", "retired")}
                for key in ("semanticInspection", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "loading":
                roles = {f"platform-loading-{host}-{step}.png" for host in ("framework", "caller")
                    for step in ("pending", "ready", "stale", "failed", "cancelled", "restored")}
                roles.add("platform-loading-framework-stale-narrow.png")
                for key in ("semanticLoading", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "errors":
                roles = {"platform-errors-framework-failed.png", "platform-errors-framework-recovered.png", "platform-errors-framework-narrow.png", "platform-errors-caller-failed.png", "platform-errors-caller-recovered.png"}
                for key in ("semanticErrors", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            elif isolated_scene == "components":
                roles = {"platform-components-framework.png", "platform-components-bound-fields.png", "platform-components-narrow.png", "platform-components-external.png", "platform-components-standalone.png"}
                for key in ("semanticComponents", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "subject-proposals":
                roles = {"platform-subject-proposals-drag.png", "platform-subject-proposals-accepted.png"}
                for key in ("subjectProposals", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "managed-hosts":
                roles = {"platform-managed-host-retained.png"}
                for key in ("managedHosts", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "versioned-settings":
                roles = {"platform-versioned-" + str(index) + "-" + phase + ".png"
                         for index in (0, 1) for phase in ("preview", "ready", "recovery-narrow", "restored")}
                for key in ("versionedSettings", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "popup-hosts":
                for key in ("popupHosts", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), POPUP_CAPTURES, reopen)
            if isolated_scene == "segmented":
                roles = {"platform-segmented-" + name + ".png" for name in ("wide", "narrow", "heading", "heading-reloaded")}
                for key in ("segmented", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "subject-catalogue":
                roles = {"platform-subject-catalogue-invalid.png", "platform-subject-catalogue-ready.png"}
                for key in ("subjectCatalogue", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "workflow-recovery":
                roles = {"platform-workflow-recovery-failed.png", "platform-workflow-recovery-ready.png"}
                for key in ("workflowRecovery", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "setting-facts":
                roles = {"platform-setting-facts-" + name + ".png" for name in
                         ("wide", "information", "information-compact", "narrow", "scaled", "saved")}
                for key in ("settingFacts", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "entries":
                roles = {"platform-entry-wide.png", "platform-entry-narrow.png", "platform-entry-failed.png"}
                for key in ("entrySlots", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "references":
                for key in ("referencePresentation", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), WORKSPACE_CAPTURES, reopen)
            if isolated_scene == "captions":
                roles = {"platform-choice-controls.png", "platform-choice-review.png", "platform-choice-boolean-review.png", "platform-choice-batch.png", "platform-choice-submission.png", "platform-choice-information.png", "platform-choice-invalid.png", "platform-choice-import.png", "platform-choice-conflict.png"}
                for key in ("choiceCaptions", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "controls":
                roles = {"platform-control-custom-wide.png", "platform-control-custom-narrow.png", "platform-control-custom-invalid-geometry.png", "platform-control-custom-rejected-input.png", "platform-control-workspace-dirty.png", "platform-control-workspace-localized.png"}
                for key in ("customControls", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if isolated_scene == "operations":
                roles = {"platform-operation-wide.png", "platform-operation-small.png", "platform-operation-close-pending.png", "platform-operation-close-terminal.png"}
                for key in ("operations", "sceneFailure"):
                    if isinstance(native.get(key), dict):
                        native[key]["captures"] = retain_captures(fixture, reports, native[key].get("captures", []), roles, reopen)
            if native_recipe_client and isinstance(native.get("nativeRecipes"), dict):
                native["nativeRecipes"]["captures"] = retain_captures(fixture, reports, native["nativeRecipes"].get("captures", []), {"platform-native-recipe-book.png", "platform-native-emi-viewer.png", "platform-native-dual-viewer.png"}, reopen)
            if native_recipe_client and isinstance(native.get("sceneFailure"), dict):
                native["sceneFailure"]["captures"] = retain_captures(fixture, reports, native["sceneFailure"].get("captures", []), {"platform-native-recipe-book.png", "platform-native-emi-viewer.png", "platform-native-dual-viewer.png"}, reopen)
            if recipe_links_client and isinstance(native.get("recipeLinks"), dict):
                native["recipeLinks"]["captures"] = retain_captures(
                    fixture, reports, native["recipeLinks"].get("captures", []), {"platform-recipe-viewer.png"}, reopen)
            if recipe_links_client and isinstance(native.get("sceneFailure"), dict):
                native["sceneFailure"]["captures"] = retain_captures(
                    fixture, reports, native["sceneFailure"].get("captures", []), {"platform-recipe-viewer.png"}, reopen)
            if workspace_client and isinstance(native.get("workspace"), dict):
                native["workspace"]["captures"] = retain_captures(
                    fixture, reports, native["workspace"].get("captures", []),
                    WORKSPACE_CAPTURES, reopen)
            if workspace_client and isinstance(native.get("sceneFailure"), dict):
                native["sceneFailure"]["captures"] = retain_captures(
                    fixture, reports, native["sceneFailure"].get("captures", []),
                    WORKSPACE_CAPTURES, reopen)
            if workflow_client and isinstance(native.get("workflow"), dict):
                native["workflow"]["captures"] = retain_captures(
                    fixture, reports, native["workflow"].get("captures", []),
                    {"platform-form-workflow-wide.png", "platform-form-workflow-narrow.png",
                     "platform-form-graphic-texture.png", "platform-form-graphic-layers.png", "platform-form-graphic-orbit.png"}, reopen)
            if workflow_client and isinstance(native.get("sceneFailure"), dict):
                native["sceneFailure"]["captures"] = retain_captures(
                    fixture, reports, native["sceneFailure"].get("captures", []),
                    {"platform-form-workflow-wide.png", "platform-form-workflow-narrow.png",
                     "platform-form-graphic-texture.png", "platform-form-graphic-layers.png", "platform-form-graphic-orbit.png"}, reopen)
            if recipe_client and isinstance(native.get("recipe"), dict):
                workflow = native["recipe"].get("advanced")
                if isinstance(workflow, dict):
                    workflow["captures"] = retain_captures(
                        fixture, reports, workflow.get("captures", []),
                        {"platform-form-recipe-preview.png", "platform-form-recipe.png",
                         "platform-form-defaults-source.png", "platform-form-defaults-import.png"}, reopen)
            log_text = log.read_text(errors="replace")
            original_cause_present = not initialization_failure or "IllegalStateException: reform-native-init-fault" in log_text
            expected_refusal_not_logged = not initialization_failure or "reform-native-expected-refusal" not in log_text
            report["boots"].append({"run": result, "native": native, "expectedOriginalCausePresent": original_cause_present,
                                    "expectedRefusalNotLogged": expected_refusal_not_logged,
                                    "consoleEvidence": console_evidence(log), "crashReports": crash_evidence(fixture)})
            if not original_cause_present or not expected_refusal_not_logged or not successful_boot(result, native, library, target, loader_version, client, required_scenarios, viewer_input):
                break
        else:
            report["status"] = "PASS"
    finally:
        cleanup_fixture(fixture, token)
        report["fixtureRemoved"] = not fixture.exists()
        destination = reports / "result.json"
        destination.write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps({"status": report["status"], "target": project, "report": str(destination),
                      "fixtureRemoved": report["fixtureRemoved"]}))
    return 0 if report["status"] == "PASS" else 1


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--isolated-scene", choices=["composed-previews", "popup-hosts", "segmented", "author-starter", "subject-proposals", "subject-catalogue", "managed-hosts", "versioned-settings", "workflow-recovery", "setting-facts", "review-feedback", "time-transport", "time-lane-window", "time-lane-overlap", "time-lane-point-entry", "time-lane-point-paint", "time-lane-point-reflow", "time-lane-points", "time-lane", "gestures", "gestures-field", "caller-gestures", "owner-gestures", "typed-editor", "typed-section", "custom-json", "custom-json-owner-close", "custom-json-save", "recursive-mapped", "structured-fields", "multiline", "colors", "colors-save", "quantities", "root-batch", "history-focus", "history", "operations", "controls", "captions", "references", "entries", "batches", "components", "errors", "loading", "workflow-inspection", "inspection", "browser", "queries", "withdrawals", "field-text", "field-disclosure", "flow-disclosure", "queued-status", "unavailable", "pickers", "auditions", "previews", "preview-cancel", "preview-keyboard", "preview-return", "preview-basis", "preview-readonly", "profile-browser", "caller-graphics", "viewport-navigation", "caller-browser", "scoped-themes", "padding", "background", "child-geometry", "clipping", "clip-controls", "clip-overlays", "clip-completion", "clip-previews", "clip-previews-caller", "preview-close", "preview-selections", "preview-layout", "preview-grid", "preview-section"], help="Separate native operation, control, or component qualification")
    parser.add_argument("--native-recipe-client", action="store_true", help="Actual owner-supplied native book and optional inventory viewer context")
    parser.add_argument("--recipe-links-client", action="store_true", help="Separate optional recipe-viewer and exact parent-return qualification")
    parser.add_argument("--recipe-viewer", choices=["jei", "emi", "both"], help="Recipe client with exact optional runtimes and original-input hash verification")
    parser.add_argument("--minimum-recipe-viewer", action="store_true", help="Use the target's separately declared JEI API-floor runtime, with the same original-input hash verification")
    parser.add_argument("--target", required=True, choices=[t["project"] for t in load_targets(ROOT)])
    parser.add_argument("--java-home", type=Path, help="Build JDK; game uses its declared target toolchain")
    parser.add_argument("--timeout", type=int, default=240, help="Each bounded build/server boot, 1..600 seconds")
    parser.add_argument("--author-starter", type=Path, help="Exact independent starter JAR for the separate author-starter client scene")
    parser.add_argument("--report-root", type=Path, help="Fresh report tree; refuses an existing target/role/mode to preserve prior evidence")
    parser.add_argument("--library-version", help="Frozen staged version; otherwise use the built POM")
    parser.add_argument("--tested-loader", action="store_true", help="Use the matrix's additional qualified-input pin")
    parser.add_argument("--client", action="store_true", help="Native GUI checks; requires current coordinated desktop access")
    parser.add_argument("--early-window-off", action="store_true", help="NeoForge client only: explicitly set native earlyWindowControl=false in the disposable fixture; does not qualify default startup")
    parser.add_argument("--synced-world-override", action="store_true", help="NeoForge 26.3 dedicated: retain distinct installation and actual world SYNCED source")
    parser.add_argument("--world-client", action="store_true", help="With --client: actual integrated world, typed chat, native links and repeated sessions")
    parser.add_argument("--mod-menu", action="store_true", help="Fabric client: qualify the real optional Mod Menu entry")
    parser.add_argument("--connector", action="store_true", help="Declared NeoForge dedicated target: Connector/FFAPI coexistence")
    parser.add_argument("--init-failure", action="store_true", help="Native client: controlled constructor failure must retain original cause without defaults")
    parser.add_argument("--recipe-client", action="store_true", help="With --client: actual unsaved creation, selected-view edits and native RegistryOps")
    parser.add_argument("--commands-client", action="store_true", help="With --client: actual typed client commands, suggestions, imports and conflicts")
    parser.add_argument("--authoring-client", action="store_true", help="With --client: native editors, source conflicts, catalog reload and save/reopen")
    parser.add_argument("--workspace-client", action="store_true", help="With --client: mixed owners, persistent navigation, aliases and retained auxiliary lifetimes")
    parser.add_argument("--workflow-client", action="store_true", help="With --client: retained multi-owner saves, revision conflicts and close/discard decisions")
    parser.add_argument("--chooser-client", action="store_true", help="With --client: actual OS file dialogs; requires a separate opt-in desktop driver")
    args = parser.parse_args()
    if not 1 <= args.timeout <= 600:
        parser.error("Expected a bounded 1..600 second timeout")
    raise SystemExit(run(args.target, args.java_home, args.timeout, args.library_version, args.tested_loader, args.client, args.synced_world_override, args.world_client, args.mod_menu, args.init_failure, args.recipe_client, args.authoring_client, args.chooser_client, args.connector, args.commands_client, args.workspace_client, args.workflow_client, args.recipe_viewer, args.recipe_links_client, args.native_recipe_client, args.isolated_scene, args.minimum_recipe_viewer, args.report_root, args.early_window_off, args.author_starter))
