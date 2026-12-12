import logging

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from sqlalchemy.exc import SQLAlchemyError
from starlette.middleware.cors import CORSMiddleware

from app.api.routes import ai, auth, hazards, reports, users, verification
from app.core.config import get_settings
from app.middleware.rate_limit import InMemoryRateLimitMiddleware

settings = get_settings()
logger = logging.getLogger("pathsense.api")

app = FastAPI(
    title=settings.app_name,
    description=(
        "Backend API for PathSense AI accessibility hazard reports. Community reports, AI model detections, "
        "verification history, and proximity search are stored and exposed as distinct resources."
    ),
    version="1.0.0",
    openapi_tags=[
        {"name": "Authentication", "description": "Registration, JWT login, account details, and token revocation."},
        {"name": "Users and preferences", "description": "Accessibility and navigation preferences."},
        {"name": "Hazards", "description": "Community hazard report lifecycle and proximity lookup."},
        {"name": "Community reports", "description": "User-submitted reports and possible duplicate discovery."},
        {"name": "Verification and history", "description": "Community verification votes and hazard audit history."},
        {"name": "AI detections", "description": "Transient model detections kept separate from verified map reports."},
    ],
)

origins = settings.cors_origin_list
app.add_middleware(
    CORSMiddleware,
    allow_origins=origins,
    allow_credentials="*" not in origins,
    allow_methods=["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"],
    allow_headers=["Authorization", "Content-Type", "Accept"],
    expose_headers=["Retry-After", "X-RateLimit-Limit", "X-RateLimit-Remaining"],
)
app.add_middleware(
    InMemoryRateLimitMiddleware,
    default_per_minute=settings.rate_limit_per_minute,
    auth_per_minute=settings.auth_rate_limit_per_minute,
)

api_prefix = "/api"
app.include_router(auth.router, prefix=api_prefix)
app.include_router(users.router, prefix=api_prefix)
app.include_router(hazards.router, prefix=api_prefix)
app.include_router(reports.router, prefix=api_prefix)
app.include_router(verification.router, prefix=api_prefix)
app.include_router(ai.router, prefix=api_prefix)


@app.get("/health", tags=["Health"], summary="Check API process health")
def health():
    """Liveness endpoint for local orchestration and deployment probes."""
    return {"status": "ok"}


@app.exception_handler(SQLAlchemyError)
async def database_error_handler(_request: Request, exc: SQLAlchemyError):
    logger.error("Database request failed", exc_info=(type(exc), exc, exc.__traceback__))
    return JSONResponse(status_code=500, content={"detail": "Database request failed"})
