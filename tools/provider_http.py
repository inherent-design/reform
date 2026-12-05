"""Bounded HTTPS transport: retry reads only; never follow an authenticated redirect."""

import hashlib
import json
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request


class Refused(ValueError):
    def __init__(self, message, details=None):
        super().__init__(message)
        self.details = details


class HttpFailure(Exception):
    def __init__(self, status, method, location=None):
        self.status, self.method, self.location = status, method, location
        super().__init__(f"{method} returned HTTP {status}; request metadata was not changed")


class UnknownWrite(Exception):
    pass


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


class Http:
    def __init__(self, sleep=time.sleep):
        self.opener = urllib.request.build_opener(NoRedirect)
        self.sleep = sleep

    def request(self, method, url, headers=None, data=None, maximum=100 * 1024 * 1024):
        if urllib.parse.urlsplit(url).scheme != "https":
            raise Refused("Provider transport requires HTTPS")
        headers = {"User-Agent": "inherent-design/reform release promotion", **(headers or {})}
        for attempt in range(3 if method == "GET" else 1):
            try:
                with self.opener.open(urllib.request.Request(url, data, headers, method=method), timeout=60) as response:
                    body = response.read(maximum + 1)
                    if len(body) > maximum:
                        raise Refused("Response exceeded its declared byte allowance")
                    return body
            except urllib.error.HTTPError as error:
                location = error.headers.get("Location")
                error.close()
                if method == "GET" and error.code in {429, 500, 502, 503, 504} and attempt < 2:
                    self.sleep(2 ** attempt)
                    continue
                # A server error after a write can follow a committed operation.
                if method != "GET" and (error.code >= 500 or error.code in {408, 409, 429} or 300 <= error.code < 400):
                    raise UnknownWrite(f"{method} outcome is unknown after HTTP {error.code}") from None
                raise HttpFailure(error.code, method, location) from None
            except (OSError, TimeoutError):
                if method != "GET":
                    raise UnknownWrite(f"{method} response was lost; reconcile before another creation") from None
                if attempt == 2:
                    raise Refused("Read failed after three attempts; absence is unproven") from None
                self.sleep(2 ** attempt)

    def json(self, method, url, headers=None, value=None):
        data = None if value is None else json.dumps(value).encode()
        raw = self.request(method, url, {"Content-Type": "application/json", **(headers or {})}, data,
                           maximum=16 * 1024 * 1024)
        try:
            return json.loads(raw)
        except (ValueError, UnicodeError):
            if method != "GET":
                raise UnknownWrite("Creation returned an unreadable response; reconcile its identity") from None
            raise Refused("Expected a complete JSON response") from None

    def download(self, url, expected=None):
        allowed = {"github.com", "api.github.com", "release-assets.githubusercontent.com",
                   "objects.githubusercontent.com", "cdn.modrinth.com", "mediafilez.forgecdn.net",
                   "edge.forgecdn.net", "media.forgecdn.net"}
        for _ in range(6):
            if urllib.parse.urlsplit(url).hostname not in allowed:
                raise Refused("Download host is outside the reviewed asset hosts")
            # No credentials enter this route, including redirects.
            try:
                data = self.request("GET", url)
                if expected and any(hashlib.new(a, data).hexdigest() != h for a, h in expected.items()):
                    raise Refused("Downloaded file hash differs from the publication intent")
                return data
            except HttpFailure as error:
                if error.status not in {301, 302, 303, 307, 308}:
                    raise
                if not error.location:
                    raise Refused("Asset redirect omitted its destination") from None
                url = urllib.parse.urljoin(url, error.location)
        raise Refused("Too many download redirects")


def multipart(metadata_name, metadata, filename, data):
    boundary = "reform-" + secrets.token_hex(20)
    if not filename.isascii() or any(c in filename for c in '\r\n"/\\'):
        raise Refused("Unsafe multipart filename")
    body = (f'--{boundary}\r\nContent-Disposition: form-data; name="{metadata_name}"\r\n'
            'Content-Type: application/json\r\n\r\n').encode() + json.dumps(metadata).encode()
    body += (f'\r\n--{boundary}\r\nContent-Disposition: form-data; name="file"; '
             f'filename="{filename}"\r\nContent-Type: application/java-archive\r\n\r\n').encode()
    body += data + f"\r\n--{boundary}--\r\n".encode()
    return {"Content-Type": f"multipart/form-data; boundary={boundary}"}, body
