import os
from pathlib import Path

from dotenv import dotenv_values
from sqlalchemy.engine import make_url


def resolve_test_database_url(test_database_url: str | None) -> str:
    """Allow destructive test fixtures only on the isolated local test database."""
    if not test_database_url:
        return "sqlite+pysqlite:///:memory:"

    try:
        url = make_url(test_database_url)
    except Exception:
        raise RuntimeError("TEST_DATABASE_URL must be a valid SQLAlchemy URL") from None

    if url.drivername != "postgresql+psycopg":
        raise RuntimeError("TEST_DATABASE_URL must use postgresql+psycopg")
    if url.database != "pathsense_test":
        raise RuntimeError("PostgreSQL tests are restricted to the pathsense_test database")
    if url.host not in {"localhost", "127.0.0.1", "::1"}:
        raise RuntimeError("PostgreSQL tests are restricted to a local database host")
    return test_database_url


backend_dir = Path(__file__).resolve().parents[1]
local_test_url = os.environ.get("PATHSENSE_TEST_DATABASE_URL") or dotenv_values(backend_dir / ".env").get(
    "TEST_DATABASE_URL"
)

os.environ["APP_ENV"] = "test"
os.environ["DATABASE_URL"] = resolve_test_database_url(local_test_url)
os.environ["JWT_SECRET_KEY"] = "test-secret-key-for-pathsense-only"
os.environ["ACCESS_TOKEN_EXPIRE_MINUTES"] = "60"
os.environ["RATE_LIMIT_PER_MINUTE"] = "1000"
os.environ["AUTH_RATE_LIMIT_PER_MINUTE"] = "1000"

import pytest
from fastapi.testclient import TestClient

from app.database.base import Base
from app.database.connection import SessionLocal, engine
from app.main import app
from app.services.hazard_service import ensure_categories


@pytest.fixture(autouse=True)
def reset_database():
    Base.metadata.drop_all(bind=engine)
    Base.metadata.create_all(bind=engine)
    with SessionLocal() as db:
        ensure_categories(db)
    yield
    Base.metadata.drop_all(bind=engine)


@pytest.fixture
def client():
    with TestClient(app) as test_client:
        yield test_client


def register_user(client: TestClient, email: str, password: str = "correct-horse-12") -> dict:
    response = client.post(
        "/api/auth/register",
        json={"email": email, "display_name": email.split("@")[0], "password": password},
    )
    assert response.status_code == 201, response.text
    return response.json()


def login_user(client: TestClient, email: str, password: str = "correct-horse-12") -> str:
    response = client.post("/api/auth/login", json={"email": email, "password": password})
    assert response.status_code == 200, response.text
    return response.json()["access_token"]
