from datetime import datetime, timedelta, timezone
import uuid

import jwt
from sqlalchemy import select

from app.database.connection import SessionLocal
from app.models.user import User
from app.core.security import verify_password
from tests.conftest import login_user, register_user


def test_register_hashes_password_and_login_works(client):
    created = register_user(client, "walker@example.com")
    assert created["email"] == "walker@example.com"
    assert "password" not in created
    assert "password_hash" not in created
    with SessionLocal() as db:
        stored_user = db.scalar(select(User).where(User.email == "walker@example.com"))
        assert stored_user.password_hash != "correct-horse-12"
        assert verify_password("correct-horse-12", stored_user.password_hash)

    token = login_user(client, "WALKER@example.com")
    response = client.get("/api/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert response.status_code == 200
    assert response.json()["id"] == created["id"]


def test_duplicate_email_is_rejected_case_insensitively(client):
    register_user(client, "walker@example.com")
    response = client.post(
        "/api/auth/register",
        json={"email": "WALKER@example.com", "display_name": "Walker Two", "password": "another-password-23"},
    )
    assert response.status_code == 409


def test_invalid_credentials_and_unauthorized_access_fail(client):
    register_user(client, "walker@example.com")
    bad_login = client.post("/api/auth/login", json={"email": "walker@example.com", "password": "wrong-password"})
    assert bad_login.status_code == 401
    assert client.get("/api/auth/me").status_code == 401
    assert client.post("/api/hazards", json={}).status_code == 401


def test_malformed_stored_password_hash_is_reported_as_invalid_credentials(client):
    register_user(client, "broken-hash@example.com")
    with SessionLocal() as db:
        stored_user = db.scalar(select(User).where(User.email == "broken-hash@example.com"))
        stored_user.password_hash = "not-a-valid-password-hash"
        db.commit()

    response = client.post(
        "/api/auth/login",
        json={"email": "broken-hash@example.com", "password": "correct-horse-12"},
    )
    assert response.status_code == 401
    assert response.json()["detail"] == "Invalid email or password"


def test_logout_revokes_access_token(client):
    register_user(client, "walker@example.com")
    token = login_user(client, "walker@example.com")
    headers = {"Authorization": f"Bearer {token}"}
    assert client.post("/api/auth/logout", headers=headers).status_code == 200
    assert client.get("/api/auth/me", headers=headers).status_code == 401


def test_expired_jwt_is_rejected(client):
    created = register_user(client, "expired@example.com")
    now = datetime.now(timezone.utc)
    token = jwt.encode(
        {
            "sub": created["id"],
            "jti": str(uuid.uuid4()),
            "iat": now - timedelta(minutes=2),
            "exp": now - timedelta(minutes=1),
        },
        "test-secret-key-for-pathsense-only",
        algorithm="HS256",
    )
    response = client.get("/api/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert response.status_code == 401
    malformed = client.get("/api/auth/me", headers={"Authorization": "Bearer not-a-jwt"})
    assert malformed.status_code == 401


def test_openapi_describes_auth_and_request_schemas(client):
    response = client.get("/openapi.json")
    assert response.status_code == 200
    spec = response.json()
    register = spec["paths"]["/api/auth/register"]["post"]
    login = spec["paths"]["/api/auth/login"]["post"]
    nearby = spec["paths"]["/api/hazards/nearby"]["get"]
    assert register["requestBody"]["content"]["application/json"]["schema"]["$ref"].endswith("UserCreate")
    assert "security" not in login
    assert login["responses"]["401"]["description"] == "Invalid email or password"
    assert any(parameter["name"] == "latitude" for parameter in nearby["parameters"])
    assert nearby.get("security") is None
