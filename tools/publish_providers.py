"""Promote existing checked GitHub assets; do not build or silently retry creation."""

import argparse
import hashlib
import html
import json
import os
from pathlib import Path
import re
import sys
import tomllib
from urllib.parse import quote
from datetime import datetime, timezone

from .provider_http import Http, HttpFailure, Refused, UnknownWrite
from .provider_adapters import Modrinth, Curseforge, require
from .provider_state import Github, GithubState, canonical
from .provider_recovery import recover_pre_entry
from .targets import artifact_names, resolve_targets

ROOT = Path(__file__).resolve().parents[1]


def digest(value):
    return hashlib.sha256(canonical(value)).hexdigest()


def config(path):
    value = json.loads(path.read_text())
    require(set(value) == {"schemaVersion", "modrinth", "curseforge", "publication"}
            and value["schemaVersion"] == 2, "Unsupported provider configuration")
    require(set(value["modrinth"]) == {"projectId"}
            and re.fullmatch(r"[A-Za-z0-9]{8}", value["modrinth"]["projectId"]), "Invalid Modrinth project ID")
    require(set(value["curseforge"]) == {"projectId"}
            and type(value["curseforge"]["projectId"]) is int and value["curseforge"]["projectId"] > 0,
            "Invalid CurseForge project ID")
    policy = value["publication"]
    require(set(policy) == {"environment", "dependencies"}
            and policy["environment"] == "client_or_server_prefers_both", "Unreviewed environment policy")
    seen = set()
    for dep in policy["dependencies"]:
        require(set(dep) == {"targetKey", "type", "modrinth", "curseforge"}
                and dep["type"] in {"required", "optional"}
                and dep["targetKey"] in {"fabricApiVersion", "modMenuVersion", "jeiVersion", "emiVersion"}
                and dep["targetKey"] not in seen, "Malformed or duplicated dependency policy")
        seen.add(dep["targetKey"])
        require(re.fullmatch(r"[A-Za-z0-9]{8}", dep["modrinth"])
                and set(dep["curseforge"]) == {"projectId", "slug"}
                and type(dep["curseforge"]["projectId"]) is int and dep["curseforge"]["projectId"] > 0
                and re.fullmatch(r"[a-z0-9][a-z0-9-]*", dep["curseforge"]["slug"]), "Invalid dependency identity")
    require(seen == {"fabricApiVersion", "modMenuVersion", "jeiVersion", "emiVersion"},
            "Required reviewed relationship policies are missing")
    return value


def checksums(data, algorithm, expected):
    result = {}
    for line in data.decode("ascii").splitlines():
        match = re.fullmatch(r"([a-f0-9]+)  ([A-Za-z0-9_.+-]+)", line)
        require(match is not None, "Malformed checksum manifest")
        checksum, name = match.groups()
        require(len(checksum) == hashlib.new(algorithm).digest_size * 2 and name not in result,
                "Duplicate or invalid checksum")
        result[name] = checksum
    require(set(result) == expected, "Checksum manifest is not the complete release asset selection")
    return result


def plan(github, settings, tag, directory):
    require(re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", tag), "Select an existing stable v<major>.<minor>.<patch> release")
    release = github.api("releases/tags/" + quote(tag, safe=""))
    require(not release["draft"] and release["published_at"] and release["tag_name"] == tag,
            "Provider promotion requires an already published GitHub release")
    revision = github.api("commits/" + quote(tag, safe=""))["sha"]
    matrix = json.loads(github.source("gradle/minecraft-targets.json", revision))
    pins = tomllib.loads(github.source("gradle/libs.versions.toml", revision).decode())["versions"]
    targets = resolve_targets(matrix, pins)
    properties = github.source("gradle.properties", revision).decode().splitlines()
    require("mod_version=" + tag[1:] in properties, "Release tag and original source version differ")
    expected = {n for t in targets for n in artifact_names(t, tag[1:]).values()}
    expected.add(f"reform-{tag[1:]}-source.zip")
    assets = {a["name"]: a for a in release["assets"]}
    require(len(assets) == len(release["assets"]) and set(assets) == expected | {"SHA256SUMS", "SHA512SUMS"},
            "Release assets are incomplete, duplicated, or unexpected")
    require(all(a["state"] == "uploaded" and 0 < a["size"] <= 100 * 1024 * 1024 for a in assets.values())
            and sum(a["size"] for a in assets.values()) <= 300 * 1024 * 1024, "Release asset budget/state differs")
    sums = {a: checksums(github.http.download(assets[n]["browser_download_url"]), a, expected)
            for a, n in [("sha256", "SHA256SUMS"), ("sha512", "SHA512SUMS")]}
    directory.mkdir(parents=True, exist_ok=True)
    for name in sorted(expected):
        destination = directory / name
        hashes = {a: sums[a][name] for a in sums}
        if destination.exists():
            require(destination.is_file() and not destination.is_symlink(), "Unsafe retained release asset")
            data = destination.read_bytes()
            require(all(hashlib.new(a, data).hexdigest() == h for a, h in hashes.items()),
                    "Retained release asset conflicts; do not overwrite it")
        else:
            data = github.http.download(assets[name]["browser_download_url"], hashes)
            require(all(hashlib.new(a, data).hexdigest() == h for a, h in hashes.items()),
                    "Release asset hash differs from its manifests")
            with destination.open("xb") as stream:
                stream.write(data)
        require(len(data) == assets[name]["size"], "GitHub asset byte length differs")
    entries = []
    notes = release["body"] or ""
    require(bool(notes.strip()), "Release notes must be inspected and present")
    channel = "beta" if release["prerelease"] else "release"
    for target in targets:
        name = artifact_names(target, tag[1:])["binary"]
        data = (directory / name).read_bytes()
        common = {"repository": github.repository, "releaseId": release["id"], "tag": tag,
                  "sourceRevision": revision, "target": target["project"], "filename": name,
                  "size": len(data), "sha1": hashlib.sha1(data).hexdigest(),
                  "sha256": sums["sha256"][name], "sha512": sums["sha512"][name]}
        deps = [d for d in settings["publication"]["dependencies"] if target.get(d["targetKey"])]
        version = f"{tag[1:]}+mc{target['minecraftVersion']}-{target['loader']}"
        title = f"re:form {tag[1:]} · {target['minecraftVersion']} · {target['loader']}"
        mr = {"provider": "modrinth", **common, "metadata": {
            "project_id": settings["modrinth"]["projectId"], "version_number": version, "name": title,
            "changelog": notes, "game_versions": [target["minecraftVersion"]], "loaders": [target["loader"]],
            "version_type": channel, "featured": False, "status": "listed",
            "environment": settings["publication"]["environment"], "file_parts": ["file"], "primary_file": "file",
            "dependencies": [{"project_id": d["modrinth"], "dependency_type": d["type"]} for d in deps]}}
        loader = {"fabric": "Fabric", "neoforge": "NeoForge"}[target["loader"]]
        game = target["minecraftVersion"]
        family = "Minecraft " + ".".join(game.split(".")[:2]) if game.startswith("1.") else game
        types = [(game, family), (loader, "Modloader"), (f"Java {target['java']}", "Java"),
                 ("Client", "Environment"), ("Server", "Environment")]
        relations = [{"slug": d["curseforge"]["slug"], "projectID": d["curseforge"]["projectId"],
                      "kind": d["type"]} for d in deps]
        cf = {"provider": "curseforge", **common, "projectId": settings["curseforge"]["projectId"],
              "gameVersionTypes": types, "gameVersionNames": [n for n, _ in types], "relations": relations,
              "notes": notes, "metadata": {"displayName": title, "changelog": "<pre>" + html.escape(notes) + "</pre>",
                  "changelogType": "html", "releaseType": channel, "isMarkedForManualRelease": False,
                  "relations": {"projects": [{"slug": d["slug"], "projectID": d["projectID"],
                      "type": {"required": "requiredDependency", "optional": "optionalDependency"}[d["kind"]]}
                      for d in relations]}}}
        for entry in (mr, cf):
            project = entry.get("projectId", entry.get("metadata", {}).get("project_id"))
            entry["key"] = digest([github.repository, entry["provider"], project, tag, target["project"]])
            entry["intentDigest"] = digest(entry)
            entries.append(entry)
    require(github.api("releases/tags/" + quote(tag, safe="")) == release
            and github.api("commits/" + quote(tag, safe=""))["sha"] == revision,
            "Release metadata/assets or tag changed during verification; no upload")
    return {"schemaVersion": 1, "repository": github.repository, "tag": tag, "sourceRevision": revision,
            "releaseId": release["id"], "configurationDigest": digest(settings), "entries": entries}


def promote(entry, adapter, state, directory, mode):
    record, revision = state.read(entry["key"])
    if record is not None:
        require(record["intentDigest"] == entry["intentDigest"], "Existing publication intent conflicts; no upload")
    else:
        record = {"schemaVersion": 1, "intentDigest": entry["intentDigest"], "intent": entry, "state": "planned"}

    def save(**changes):
        nonlocal record, revision
        record = {**record, **changes, "observedAt": datetime.now(timezone.utc).isoformat()}
        revision = state.write(entry["key"], record, revision)

    value = adapter.reconcile(entry, record)
    if value is None:
        if record["state"] in {"submitting", "unknown", "accepted", "pending", "public"} or record.get("providerId"):
            raise Refused("Original upload is not currently observable; retain its receipt and reconcile, never create again")
        require(mode == "publish", "No matching publication exists; this command cannot create it")
        metadata = adapter.prepare(entry)
        # This durable CAS must be confirmed before entering the one non-idempotent request.
        save(state="submitting", submittedMetadata=metadata)
        try:
            provider_id = adapter.create(entry, (directory / entry["filename"]).read_bytes(), metadata)
        except UnknownWrite:
            save(state="unknown")
            raise
        except HttpFailure as error:
            save(state="rejected", rejectionStatus=error.status)
            raise
        save(state="accepted", providerId=provider_id)
        value = adapter.reconcile(entry, record)
        if value is None:
            save(state="pending", reason="Accepted ID is not yet readable; do not create again")
            return record
    save(state="accepted", providerId=value["id"])
    result = adapter.verify_public(entry, value)
    # These fields describe this observation. Git history retains prior outcomes;
    # an old pending reason or URL must not survive a fresh successful check.
    for field in ("reason", "url", "providerStatus", "providerStatusName", "anonymousVisible"):
        if field not in result:
            record.pop(field, None)
    save(**result)
    return record


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["plan", "preflight", "publish", "reconcile", "verify", "recover-pre-entry"])
    parser.add_argument("tag")
    parser.add_argument("--repository", default=os.environ.get("GITHUB_REPOSITORY", "inherent-design/reform"))
    parser.add_argument("--provider", choices=["all", "modrinth", "curseforge"], default="all")
    parser.add_argument("--target", help="One exact matrix project; omit for all targets")
    parser.add_argument("--failed-run", type=int, help="Exact terminal run for qualified pre-entry recovery; never an unknown upload reset")
    parser.add_argument("--directory", type=Path, default=ROOT / "build/provider-promotion")
    args = parser.parse_args(argv)
    http = Http()
    github = Github(http, args.repository, os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN"))
    output = args.directory / args.tag
    results = []
    try:
        settings = config(ROOT / "release-providers.json")
        publication = plan(github, settings, args.tag, output)
        (output / "plan.json").write_bytes(canonical(publication) + b"\n")
        selected = [e for e in publication["entries"] if (args.provider == "all" or e["provider"] == args.provider)
                    and (args.target is None or e["target"] == args.target)]
        require(bool(selected), "No exact target was selected")
        if args.mode == "plan":
            print(json.dumps(publication, indent=2))
            return 0
        adapters = {"modrinth": Modrinth(http, os.environ.get("MODRINTH_TOKEN")),
                    "curseforge": Curseforge(http, os.environ.get("CURSEFORGE_TOKEN"),
                                              os.environ.get("CURSEFORGE_API_TOKEN") or os.environ.get("CURSEFORGE_API_KEY"))}
        state = GithubState(github)
        if args.mode != "preflight":
            state.initialize()
        if args.mode == "recover-pre-entry":
            require(args.provider == "curseforge" and args.failed_run is not None,
                    "Pre-entry recovery requires --provider curseforge and --failed-run")
            results.extend(recover_pre_entry(github, state, publication, selected, args.failed_run))
            selected = []
        for entry in selected:
            result = {"provider": entry["provider"], "target": entry["target"], "intentDigest": entry["intentDigest"]}
            try:
                if args.mode == "preflight":
                    adapter = adapters[entry["provider"]]
                    project = entry.get("projectId", entry.get("metadata", {}).get("project_id"))
                    facts = adapter.preflight(project)
                    adapter.prepare(entry)
                    results.append({**result, "state": "ready", "readFacts": facts})
                    continue
                receipt = promote(entry, adapters[entry["provider"]], state, output, args.mode)
                result.update({k: receipt[k] for k in ("state", "providerId", "providerStatus", "providerStatusName", "anonymousVisible", "url", "reason") if k in receipt})
            except (Refused, HttpFailure, UnknownWrite, KeyError, TypeError, OSError) as error:
                # Never include raw provider bodies, tokens, headers or unexpected exception messages.
                result.update(state="held", reason=str(error) if isinstance(error, (Refused, HttpFailure, UnknownWrite))
                              else "Provider response/local state is incomplete; inspect the retained receipt")
                if isinstance(error, Refused) and error.details is not None:
                    result["details"] = error.details
                try:
                    known, _ = state.read(entry["key"])
                    if known and known["intentDigest"] == entry["intentDigest"] and known.get("providerId"):
                        result.update(providerId=known["providerId"], lastRecordedState=known["state"])
                except (Refused, HttpFailure, UnknownWrite, KeyError, TypeError, OSError, ValueError):
                    pass  # Do not replace the original failure or imply absence from a failed read.
            results.append(result)
    except (Refused, HttpFailure, UnknownWrite, KeyError, TypeError, OSError, ValueError) as error:
        results.append({"state": "held", "reason": str(error) if isinstance(error, (Refused, HttpFailure, UnknownWrite))
                        else "Release/configuration verification failed; no further publication selected"})
    summary = {"schemaVersion": 1, "mode": args.mode, "tag": args.tag, "results": results}
    output.mkdir(parents=True, exist_ok=True)
    (output / "result.json").write_bytes(canonical(summary) + b"\n")
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as stream:
            stream.write("## Provider promotion\n\n```json\n" + json.dumps(summary, indent=2) + "\n```\n")
    print(json.dumps(summary, indent=2))
    return 1 if any(r["state"] in {"held", "rejected", "withdrawn"} for r in results) else (2 if args.mode == "verify" and any(
        r["state"] not in {"public", "verified"} for r in results) else 0)


if __name__ == "__main__":
    sys.exit(main())
