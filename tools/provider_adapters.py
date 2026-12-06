"""Provider-specific metadata and authoritative read-back; never repair rejected metadata."""

import json
import re
from html.parser import HTMLParser

from .provider_http import HttpFailure, Refused, UnknownWrite, multipart


def require(condition, message, details=None):
    if not condition:
        raise Refused(message, details)


def candidate(value, entry):
    return (value.get("version_number") == entry["metadata"]["version_number"]
            or any(f.get("filename") == entry["filename"] or f.get("hashes", {}).get("sha512") == entry["sha512"]
                   for f in value.get("files", [])))


class Modrinth:
    name = "modrinth"

    def __init__(self, http, token):
        self.http = http
        self.headers = {"Authorization": token} if token else {}
        self.authenticated = bool(token)

    def api(self, path, public=False):
        return self.http.json("GET", "https://api.modrinth.com/v2/" + path,
                              {} if public else self.headers)

    def preflight(self, project):
        require(self.authenticated, "Modrinth needs MODRINTH_TOKEN for authenticated reconciliation")
        value = self.api("project/" + project)
        require(value["id"] == project, "Modrinth project identity differs")
        require(value["status"] not in {"rejected", "withheld"}, "Modrinth project is rejected or withheld")
        return {"project": project, "projectStatus": value["status"]}

    def reconcile(self, entry, receipt):
        project = entry["metadata"]["project_id"]
        self.preflight(project)
        values = self.api("project/" + project + "/version")
        require(isinstance(values, list) and len({v["id"] for v in values}) == len(values),
                "Modrinth version inventory is malformed or incomplete")
        matches = [v for v in values if candidate(v, entry)]
        if receipt.get("providerId") and not matches:
            matches = [self.api("version/" + str(receipt["providerId"]))]
        require(len(matches) <= 1, "Multiple Modrinth entries claim this publication identity")
        if matches:
            require(not receipt.get("providerId") or matches[0]["id"] == receipt["providerId"],
                    "Modrinth entry differs from the original acknowledged ID")
            current = self.api("version/" + matches[0]["id"])
            self.compare(current, entry)
            return current
        return None

    def compare(self, value, entry):
        expected = entry["metadata"]
        for key in ("project_id", "version_number", "name", "version_type", "changelog", "environment", "featured"):
            require(value.get(key) == expected[key], "Modrinth metadata conflict: " + key)
        for key in ("game_versions", "loaders"):
            require(sorted(value.get(key, [])) == sorted(expected[key]), "Modrinth target conflict: " + key)
        observed = sorted((d.get("project_id"), d.get("version_id"), d["dependency_type"])
                          for d in value.get("dependencies", []))
        wanted = sorted((d["project_id"], None, d["dependency_type"]) for d in expected["dependencies"])
        require(observed == wanted, "Modrinth dependency relationships differ")
        require(len(value["files"]) == 1, "Modrinth publication has unexpected attachments")
        file = value["files"][0]
        require(file["filename"] == entry["filename"] and file["primary"]
                and file["size"] == entry["size"] and file["hashes"]["sha512"] == entry["sha512"],
                "Modrinth file identity/hash conflict")

    def prepare(self, entry):
        games = self.api("tag/game_version")
        loaders = self.api("tag/loader")
        require(all(any(g["version"] == name for g in games) for name in entry["metadata"]["game_versions"]),
                "Modrinth does not admit the declared game version")
        require(all(any(l["name"] == name for l in loaders) for name in entry["metadata"]["loaders"]),
                "Modrinth does not admit the declared loader")
        # Resolve all required and optional declared relationships before entering any upload.
        for dep in entry["metadata"]["dependencies"]:
            require(self.api("project/" + dep["project_id"])["id"] == dep["project_id"],
                    "Modrinth dependency identity could not be resolved")
        return entry["metadata"]

    def create(self, entry, data, metadata):
        headers, body = multipart("data", metadata, entry["filename"], data)
        raw = self.http.request("POST", "https://api.modrinth.com/v2/version",
                                {**self.headers, **headers}, body)
        try:
            result = json.loads(raw)
            require(isinstance(result.get("id"), str), "Missing Modrinth version ID")
            return result["id"]
        except (ValueError, KeyError, TypeError):
            raise UnknownWrite("Modrinth creation response omitted a usable ID") from None

    def verify_public(self, entry, value):
        """Verify delivery, then observe anonymous visibility separately."""
        require(value.get("status") in {"listed", "unlisted"}, "Modrinth version is not released")
        # Authenticated read-back establishes identity; verify its exact bytes even
        # when project privacy/moderation prevents an anonymous API lookup.
        self.http.download(value["files"][0]["url"], {"sha256": entry["sha256"], "sha512": entry["sha512"]})
        try:
            self.api("project/" + entry["metadata"]["project_id"], public=True)
            current = self.api("version/" + value["id"], public=True)
        except HttpFailure as error:
            if error.status in {403, 404}:
                return {"state": "verified", "providerStatus": value.get("status"),
                        "anonymousVisible": False,
                        "reason": "Files verified; anonymous project/version visibility is unavailable"}
            raise
        self.compare(current, entry)
        require(current["status"] in {"listed", "unlisted"}, "Modrinth version is not released")
        if current["files"][0]["url"] != value["files"][0]["url"]:
            self.http.download(current["files"][0]["url"], {"sha256": entry["sha256"], "sha512": entry["sha512"]})
        return {"state": "public", "url": current["files"][0]["url"],
                "providerStatus": current["status"], "anonymousVisible": True}


class Curseforge:
    name = "curseforge"
    RELATIONS = {"required": 3, "optional": 2, "incompatible": 5, "embedded": 1}

    def __init__(self, http, token, read_key):
        self.http, self.token, self.read_key = http, token, read_key

    def catalog(self, path, public=False):
        require(bool(self.read_key), "CurseForge reconciliation needs CURSEFORGE_API_TOKEN; upload-token access is separate")
        return self.http.json("GET", "https://api.curseforge.com/v1/" + path,
                              {"x-api-key": self.read_key})

    def author(self, path):
        require(bool(self.token), "CurseForge upload/tag lookup needs CURSEFORGE_TOKEN")
        return self.http.json("GET", "https://minecraft.curseforge.com/api/" + path,
                              {"X-Api-Token": self.token})

    def preflight(self, project):
        require(bool(self.token), "CurseForge needs CURSEFORGE_TOKEN")
        current = self.catalog("mods/" + str(project))["data"]
        require(current["id"] == project, "CurseForge project identity differs")
        files = self.inventory(project)
        if files:
            self.catalog(f"mods/{project}/files/{files[0]['id']}/changelog")
        return {"project": project, "projectStatus": current.get("status"), "readableFiles": len(files),
                "limit": "Catalog absence does not establish absence of moderated/private uploads"}

    def inventory(self, project):
        values, index, total = [], 0, None
        while True:
            page = self.catalog(f"mods/{project}/files?index={index}&pageSize=50")
            pagination = page["pagination"]
            require(pagination["index"] == index and pagination["resultCount"] == len(page["data"]),
                    "CurseForge inventory page is incomplete")
            if total is None:
                total = pagination["totalCount"]
            require(total == pagination["totalCount"] and total <= 10000, "CurseForge inventory changed or exceeds bounds")
            values.extend(page["data"])
            index += len(page["data"])
            if index == total:
                break
            require(bool(page["data"]) and index < total, "CurseForge pagination ended early")
        require(len({v["id"] for v in values}) == total, "CurseForge inventory duplicated a page")
        return values

    def reconcile(self, entry, receipt):
        self.preflight(entry["projectId"])
        values = self.inventory(entry["projectId"])
        matches = [v for v in values if v["fileName"] == entry["filename"]
                   or v["displayName"] == entry["metadata"]["displayName"]
                   or any(h["algo"] == 1 and h["value"] == entry["sha1"] for h in v.get("hashes", []))]
        if receipt.get("providerId") and not matches:
            try:
                matches = [self.catalog(f"mods/{entry['projectId']}/files/{receipt['providerId']}")["data"]]
            except HttpFailure as error:
                if error.status == 404:
                    return None  # Keep the original accepted/unknown receipt; do not create again.
                raise
        require(len(matches) <= 1, "Multiple CurseForge entries claim this publication identity")
        if matches:
            require(not receipt.get("providerId") or matches[0]["id"] == receipt["providerId"],
                    "CurseForge entry differs from the original acknowledged ID")
            current = self.catalog(f"mods/{entry['projectId']}/files/{matches[0]['id']}")["data"]
            require(current["id"] == matches[0]["id"] and current["modId"] == entry["projectId"]
                    and current["fileName"] == entry["filename"], "CurseForge file identity conflict")
            # Processing records can expose tags/hashes incrementally. They are
            # not final metadata and cannot establish a verified delivery.
            if current["fileStatus"] in {4, 10}:
                self.compare(current, entry)
            return current
        return None

    def compare(self, value, entry):
        expected = entry["metadata"]
        require(value["modId"] == entry["projectId"] and value["fileName"] == entry["filename"]
                and value["displayName"] == expected["displayName"] and value["fileLength"] == entry["size"],
                "CurseForge file identity conflict")
        require(value["releaseType"] == {"release": 1, "beta": 2, "alpha": 3}[expected["releaseType"]],
                "CurseForge release channel differs")
        # CurseForge accepts Java tags but omits them from file read-back. USER
        # confirmed the saved UI values; submit Java IDs unchanged and compare
        # only the game/loader/environment tags exposed by this read route.
        def readable(names):
            return {n for n in names if not re.fullmatch(r"Java [0-9]+", n)}
        wanted = readable(entry["gameVersionNames"])
        reported = readable(value["gameVersions"])
        require(reported == wanted, "CurseForge game/loader/environment tags differ",
                {"providerId": value["id"], "fileStatus": value.get("fileStatus"),
                 "expectedGameVersionNames": sorted(wanted),
                 "observedGameVersionNames": sorted(reported)[:32],
                 "observedCount": len(reported),
                 "observedSortableGameVersions": [{k: v.get(k) for k in ("gameVersionName", "gameVersion", "gameVersionTypeId")}
                                                  for v in value.get("sortableGameVersions", [])[:16]
                                                  if not re.fullmatch(r"Java [0-9]+", v.get("gameVersionName") or "")]})
        observed = sorted((d["modId"], d["relationType"]) for d in value["dependencies"])
        required = sorted((d["projectID"], self.RELATIONS[d["kind"]]) for d in entry["relations"])
        require(observed == required, "CurseForge dependency relationships differ")
        hashes = {h["algo"]: h["value"] for h in value["hashes"]}
        require(hashes.get(1) == entry["sha1"], "CurseForge content hash differs")
        # Changelog is a separate endpoint; a file listing cannot verify it.
        changelog = self.catalog(f"mods/{entry['projectId']}/files/{value['id']}/changelog")["data"]
        parser = ChangelogText()
        parser.feed(changelog)
        require("".join(parser.text) == entry["notes"], "CurseForge changelog differs from the reviewed notes")

    def prepare(self, entry):
        tags = self.author("game/versions")
        types = self.author("game/version-types")
        ids = []
        for name, kind in entry["gameVersionTypes"]:
            categories = [t["id"] for t in types if t["name"] == kind]
            require(len(categories) == 1, "CurseForge version category is ambiguous or unavailable: " + kind)
            matches = [tag["id"] for tag in tags if tag["name"] == name and tag["gameVersionTypeID"] == categories[0]]
            require(len(matches) == 1, "CurseForge target tag could not be resolved uniquely: " + name)
            ids.extend(matches)
        for dep in entry["relations"]:
            value = self.catalog("mods/" + str(dep["projectID"]))["data"]
            require(value["id"] == dep["projectID"] and value["slug"] == dep["slug"],
                    "CurseForge dependency identity could not be resolved")
        return {**entry["metadata"], "gameVersions": ids}

    def create(self, entry, data, metadata):
        headers, body = multipart("metadata", metadata, entry["filename"], data)
        raw = self.http.request("POST", f"https://minecraft.curseforge.com/api/projects/{entry['projectId']}/upload-file",
                                {"X-Api-Token": self.token, **headers}, body)
        try:
            result = json.loads(raw)
            require(type(result.get("id")) is int and result["id"] > 0, "Missing CurseForge file ID")
            return result["id"]
        except (ValueError, KeyError, TypeError):
            raise UnknownWrite("CurseForge creation response omitted a usable ID") from None

    def verify_public(self, entry, value):
        status = value["fileStatus"]
        terminal = {2: ("rejected", "changes_required"), 5: ("rejected", "rejected"),
                    6: ("rejected", "malware_detected"), 7: ("withdrawn", "deleted"),
                    8: ("withdrawn", "archived"), 12: ("withdrawn", "deprecated"),
                    15: ("rejected", "failed_publishing")}
        if status in terminal:
            state, label = terminal[status]
            return {"state": state, "providerStatus": status, "providerStatusName": label,
                    "reason": "Inspect the original provider file; another upload is not selected"}
        if status not in {4, 10} or not value.get("isAvailable") or not value.get("downloadUrl"):
            return {"state": "pending", "providerStatus": status,
                    "reason": "File is processing, moderated, or not yet downloadable; do not upload again"}
        try:
            self.http.download(value["downloadUrl"], {"sha256": entry["sha256"], "sha512": entry["sha512"]})
        except HttpFailure as error:
            if error.status in {403, 404}:
                return {"state": "pending", "providerStatus": status,
                        "reason": "Approved file is not yet anonymously downloadable; retain its original ID"}
            raise
        return {"state": "public", "providerStatus": status, "url": value["downloadUrl"]}


class ChangelogText(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.text = []

    def handle_data(self, data):
        self.text.append(data)

    def handle_starttag(self, tag, attrs):
        require(tag == "pre" and not attrs, "CurseForge changelog markup changed; review before reuse")

    def handle_endtag(self, tag):
        require(tag == "pre", "CurseForge changelog markup changed; review before reuse")
