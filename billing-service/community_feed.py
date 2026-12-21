"""Read-only mirror for the two public feeds supported by the Android client."""
from threading import Lock
from time import monotonic
from urllib.error import URLError
from urllib.request import HTTPRedirectHandler, Request, build_opener

from fastapi import HTTPException
from fastapi.responses import PlainTextResponse

SOURCES = {
    "github": "https://raw.githubusercontent.com/peasoft/NoMoreWalls/master/list.txt",
    "telegram": "https://t.me/s/ConfigsHUB",
}
MAX_BYTES = 512_000
FRESH_SECONDS = 300
STALE_SECONDS = 6 * 3600
RETRY_SECONDS = 30
_locks = {source: Lock() for source in SOURCES}
_cache: dict[str, tuple[float, str]] = {}
_retry_after: dict[str, float] = {}


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def fetch(source: str) -> str:
    request = Request(SOURCES[source], headers={"User-Agent": "Donino-CommunityFeed/1"})
    with build_opener(NoRedirect()).open(request, timeout=5) as response:
        payload = response.read(MAX_BYTES + 1)
    if not payload or len(payload) > MAX_BYTES:
        raise ValueError("Invalid public feed size")
    return payload.decode("utf-8")


def community_feed(source: str):
    if source not in SOURCES:
        raise HTTPException(404, "UNKNOWN_COMMUNITY_SOURCE")
    with _locks[source]:
        current = monotonic()
        entry = _cache.get(source)
        if entry is None or current - entry[0] >= FRESH_SECONDS:
            if current >= _retry_after.get(source, 0):
                try:
                    entry = (monotonic(), fetch(source))
                    _cache[source] = entry
                except (URLError, OSError, ValueError):
                    _retry_after[source] = monotonic() + RETRY_SECONDS
        if entry is None or current - entry[0] >= STALE_SECONDS:
            raise HTTPException(503, "COMMUNITY_SOURCE_UNAVAILABLE")
        stale = monotonic() - entry[0] >= FRESH_SECONDS
        return PlainTextResponse(entry[1], headers={
            "Cache-Control": "public, max-age=30" if stale else "public, max-age=120",
            "X-Content-Type-Options": "nosniff",
            "X-Feed-Stale": str(stale).lower(),
        })
