import threading
import time
from collections import defaultdict, deque

from starlette.middleware.base import BaseHTTPMiddleware
from starlette.requests import Request
from starlette.responses import JSONResponse, Response


class InMemoryRateLimitMiddleware(BaseHTTPMiddleware):
    """Small per-process limiter for auth and write endpoints; use a shared gateway for multi-worker deployments."""

    def __init__(self, app, default_per_minute: int, auth_per_minute: int):
        super().__init__(app)
        self.default_per_minute = default_per_minute
        self.auth_per_minute = auth_per_minute
        self.events: dict[tuple[str, str], deque[float]] = defaultdict(deque)
        self.lock = threading.Lock()

    async def dispatch(self, request: Request, call_next) -> Response:
        client_host = request.client.host if request.client else "unknown"
        bucket = "auth" if request.url.path.startswith("/api/auth/") else "default"
        limit = self.auth_per_minute if bucket == "auth" else self.default_per_minute
        now = time.monotonic()
        key = (client_host, bucket)
        with self.lock:
            events = self.events[key]
            while events and now - events[0] >= 60:
                events.popleft()
            if len(events) >= limit:
                retry_after = max(1, int(60 - (now - events[0])))
                return JSONResponse(
                    status_code=429,
                    content={"detail": "Rate limit exceeded. Try again shortly."},
                    headers={"Retry-After": str(retry_after)},
                )
            events.append(now)
            remaining = max(0, limit - len(events))
            if len(self.events) > 10_000:
                cutoff = now - 60
                for stale_key in list(self.events):
                    stale_events = self.events[stale_key]
                    while stale_events and stale_events[0] < cutoff:
                        stale_events.popleft()
                    if not stale_events:
                        del self.events[stale_key]
        response = await call_next(request)
        response.headers["X-RateLimit-Limit"] = str(limit)
        response.headers["X-RateLimit-Remaining"] = str(remaining)
        return response
