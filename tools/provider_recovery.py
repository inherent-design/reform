"""Recover only the qualified historical receipt refusal that preceded provider entry."""

from datetime import datetime, timezone
import hashlib
import io
import json
import subprocess
import zipfile

from .provider_adapters import require
from .provider_http import Refused
from .provider_state import canonical

# This source raised the unique read-back refusal from save(submitting), before create().
# It is deliberately not a generic way to reset an unknown provider operation.
SOURCE = "d4ae140b8c883a724239a96fe5c5aa6d844b271e"
WITNESSES = {"tools/publish_providers.py": "ff26f555f018627a0fba414fc4cc696b4087ba16e102f3cc5f580461f6b2078f",
             "tools/provider_state.py": "4257230a636a651cf93164d88d00b0f2275f222c4844c779383f58ea5e28f3d4"}
REASON = "Publication receipt read-back differs; no further upload is permitted"


def timestamp(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def recover_pre_entry(github, state, publication, entries, failed_run):
    require(bool(entries) and all(e["provider"] == "curseforge" for e in entries),
            "This recovery is restricted to the original CurseForge receipt failure")
    run = github.api(f"actions/runs/{failed_run}")
    require(run["status"] == "completed" and run["conclusion"] == "failure" and run["run_attempt"] == 1
            and run["head_sha"] == SOURCE and run["path"] == ".github/workflows/providers.yml"
            and run["head_repository"]["full_name"] == github.repository,
            "Failed run does not match the qualified pre-entry source/terminal boundary")
    for path, checksum in WITNESSES.items():
        require(hashlib.sha256(github.source(path, SOURCE)).hexdigest() == checksum,
                "Original pre-entry source witness differs")
    artifacts = github.api(f"actions/runs/{failed_run}/artifacts?per_page=100")
    require(artifacts["total_count"] == len(artifacts["artifacts"]), "Failed-run artifact inventory is incomplete")
    selected = [a for a in artifacts["artifacts"] if a["name"] == f"provider-results-{failed_run}-1" and not a["expired"]]
    require(len(selected) == 1, "Original failure artifact is unavailable or ambiguous")
    artifact = selected[0]
    try:
        raw = subprocess.check_output(["gh", "api", f"repos/{github.repository}/actions/artifacts/{artifact['id']}/zip"],
                                      stderr=subprocess.PIPE, timeout=60)
    except (OSError, subprocess.SubprocessError):
        raise Refused("Could not retrieve the original failure artifact; no state changed") from None
    require(len(raw) <= 16 * 1024 * 1024, "Failure artifact exceeds its allowance")
    if artifact.get("digest"):
        require(artifact["digest"] == "sha256:" + hashlib.sha256(raw).hexdigest(), "Failure artifact checksum differs")
    tag = publication["tag"]
    with zipfile.ZipFile(io.BytesIO(raw)) as archive:
        expected = {tag + "/result.json", tag + "/plan.json"}
        require({i.filename for i in archive.infolist() if not i.is_dir()} == expected
                and all(i.file_size <= 8 * 1024 * 1024 for i in archive.infolist()), "Unexpected failure artifact members")
        report = json.loads(archive.read(tag + "/result.json"))
        original = json.loads(archive.read(tag + "/plan.json"))
    require(report["mode"] == "publish" and report["tag"] == tag
            and original["releaseId"] == publication["releaseId"]
            and original["sourceRevision"] == publication["sourceRevision"], "Original release identity differs")
    prepared = []
    for entry in entries:
        findings = [r for r in report["results"] if r.get("provider") == "curseforge" and r.get("target") == entry["target"]]
        old_entries = [e for e in original["entries"] if e["key"] == entry["key"]]
        require(len(findings) == len(old_entries) == 1 and findings[0]["state"] == "held"
                and findings[0]["reason"] == REASON and findings[0]["intentDigest"] == entry["intentDigest"]
                and canonical(old_entries[0]) == canonical(entry), "Original refusal/intent is not this exact pre-entry case")
        record, revision = state.read(entry["key"])
        require(record is not None and record["intentDigest"] == entry["intentDigest"] and not record.get("providerId"),
                "Publication state has changed or already contains an accepted ID")
        if record["state"] == "not_entered" and record.get("recovery", {}).get("failedRun") == failed_run:
            continue
        history = github.api(f"commits?sha=provider-publications&path={state.path(entry['key'])}&per_page=2")
        require(record["state"] == "submitting" and len(history) == 1
                and timestamp(run["run_started_at"]) <= timestamp(record["observedAt"]) <= timestamp(run["updated_at"])
                and timestamp(run["run_started_at"]) <= timestamp(history[0]["commit"]["committer"]["date"]) <= timestamp(run["updated_at"]),
                "An additional attempt/history change prevents pre-entry recovery")
        prepared.append((entry, record, revision))
    # Prove every selected case before changing any marker; each write still uses its original CAS.
    for entry, record, revision in prepared:
        recovered = {**record, "state": "not_entered", "recovery": {"failedRun": failed_run, "source": SOURCE,
                     "artifactId": artifact["id"], "artifactSha256": hashlib.sha256(raw).hexdigest(),
                     "originalBlobSha": revision, "reason": REASON,
                     "recoveredAt": datetime.now(timezone.utc).isoformat()}}
        state.write(entry["key"], recovered, revision)
    return [{"provider": e["provider"], "target": e["target"], "state": "not_entered", "failedRun": failed_run}
            for e in entries]
