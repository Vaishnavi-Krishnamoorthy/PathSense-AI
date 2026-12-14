from datetime import datetime, timedelta, timezone
import uuid

from tests.conftest import login_user, register_user


def hazard_payload(**updates):
    payload = {
        "category": "pothole",
        "description": "Large pothole blocks half of the sidewalk",
        "latitude": 11.0168,
        "longitude": 76.9558,
        "severity": "HIGH",
    }
    payload.update(updates)
    return payload


def authenticated(client, email):
    register_user(client, email)
    return {"Authorization": f"Bearer {login_user(client, email)}"}


def test_create_read_update_and_soft_delete_hazard(client):
    headers = authenticated(client, "reporter@example.com")
    created = client.post("/api/hazards", headers=headers, json=hazard_payload())
    assert created.status_code == 201, created.text
    hazard = created.json()
    assert hazard["verification_status"] == "unverified"

    fetched = client.get(f"/api/hazards/{hazard['id']}")
    assert fetched.status_code == 200
    assert fetched.json()["category"] == "pothole"

    changed = client.put(
        f"/api/hazards/{hazard['id']}",
        headers=headers,
        json={"severity": "CRITICAL", "description": "Urgent deep pothole on the walking route"},
    )
    assert changed.status_code == 200
    assert changed.json()["severity"] == "CRITICAL"

    deleted = client.delete(f"/api/hazards/{hazard['id']}", headers=headers)
    assert deleted.status_code == 204
    assert client.get(f"/api/hazards/{hazard['id']}").status_code == 404


def test_report_owner_is_required_for_update_and_delete(client):
    owner_headers = authenticated(client, "owner@example.com")
    other_headers = authenticated(client, "other@example.com")
    created = client.post("/api/hazards", headers=owner_headers, json=hazard_payload())
    hazard_id = created.json()["id"]

    assert client.put(f"/api/hazards/{hazard_id}", headers=other_headers, json={"severity": "LOW"}).status_code == 403
    assert client.delete(f"/api/hazards/{hazard_id}", headers=other_headers).status_code == 403


def test_non_nullable_hazard_fields_reject_explicit_null(client):
    headers = authenticated(client, "null-update@example.com")
    created = client.post("/api/hazards", headers=headers, json=hazard_payload())
    hazard_id = created.json()["id"]

    for invalid_update in (
        {"description": None},
        {"category": None},
        {"latitude": None, "longitude": None},
        {"severity": None},
        {"confidence": None},
        {"status": None},
    ):
        response = client.put(f"/api/hazards/{hazard_id}", headers=headers, json=invalid_update)
        assert response.status_code == 422, response.text


def test_category_update_is_reflected_in_hazard_history(client):
    headers = authenticated(client, "category-history@example.com")
    created = client.post("/api/hazards", headers=headers, json=hazard_payload())
    hazard_id = created.json()["id"]
    updated = client.put(f"/api/hazards/{hazard_id}", headers=headers, json={"category": "obstacle"})
    assert updated.status_code == 200
    history = client.get(f"/api/hazards/{hazard_id}/history").json()
    assert history[-1]["snapshot"]["category"] == "obstacle"


def test_invalid_coordinates_category_and_payload_are_rejected(client):
    headers = authenticated(client, "reporter@example.com")
    invalid = client.post("/api/hazards", headers=headers, json=hazard_payload(latitude=95))
    assert invalid.status_code == 422
    unknown_category = client.post("/api/hazards", headers=headers, json=hazard_payload(category="unknown"))
    assert unknown_category.status_code == 422
    malformed_id = client.get("/api/hazards/not-a-uuid")
    assert malformed_id.status_code == 422


def test_nearby_uses_radius_distance_and_filters(client):
    headers = authenticated(client, "reporter@example.com")
    created = client.post("/api/hazards", headers=headers, json=hazard_payload())
    hazard_id = created.json()["id"]
    nearby = client.get(
        "/api/hazards/nearby",
        params={"latitude": 11.0169, "longitude": 76.9558, "radius_m": 100, "severity": "HIGH"},
    )
    assert nearby.status_code == 200, nearby.text
    assert len(nearby.json()) == 1
    assert nearby.json()[0]["id"] == hazard_id
    assert 0 < nearby.json()[0]["distance_m"] < 100
    assert client.get("/api/hazards/nearby", params={"latitude": 0, "longitude": 0, "radius_m": 20}).json() == []
    assert client.get("/api/hazards/nearby", params={"latitude": -91, "longitude": 0}).status_code == 422


def test_hazard_list_filters_and_pagination(client):
    categories = client.get("/api/hazards/categories")
    assert categories.status_code == 200
    assert {category["slug"] for category in categories.json()} == {
        "pothole",
        "obstacle",
        "construction",
        "stairs",
        "blocked_path",
        "uneven_surface",
        "traffic",
        "other",
    }
    headers = authenticated(client, "list@example.com")
    high = client.post("/api/hazards", headers=headers, json=hazard_payload())
    low = client.post("/api/hazards", headers=headers, json=hazard_payload(severity="LOW", category="obstacle"))
    assert high.status_code == 201 and low.status_code == 201

    filtered = client.get("/api/hazards", params={"severity": "HIGH", "category": "pothole"})
    assert filtered.status_code == 200
    assert filtered.json()["total"] == 1
    assert filtered.json()["items"][0]["id"] == high.json()["id"]
    page = client.get("/api/hazards", params={"limit": 1, "offset": 1})
    assert page.json()["total"] == 2
    assert len(page.json()["items"]) == 1


def test_temporary_hazards_expire_and_history_is_recorded(client):
    headers = authenticated(client, "reporter@example.com")
    created = client.post(
        "/api/hazards",
        headers=headers,
        json=hazard_payload(expires_at=(datetime.now(timezone.utc) + timedelta(seconds=30)).isoformat()),
    )
    hazard_id = created.json()["id"]
    # SQLite drops timezone metadata, so force the expiry into the past for this service-path check.
    from app.database.connection import SessionLocal
    from app.models.hazard import HazardReport
    with SessionLocal() as db:
        hazard = db.get(HazardReport, uuid.UUID(hazard_id))
        hazard.expires_at = datetime.now(timezone.utc) - timedelta(seconds=1)
        db.commit()

    listed = client.get("/api/hazards")
    assert listed.status_code == 200
    assert listed.json()["items"] == []
    history = client.get(f"/api/hazards/{hazard_id}/history")
    assert history.status_code == 200
    assert any(item["action"] == "expired" for item in history.json())


def test_report_endpoint_returns_possible_duplicate_ids(client):
    headers = authenticated(client, "reporter@example.com")
    first = client.post("/api/reports", headers=headers, json=hazard_payload())
    second = client.post("/api/reports", headers=headers, json=hazard_payload(description="Another report of same pothole"))
    assert first.status_code == 201
    assert second.status_code == 201
    assert first.json()["possible_duplicate_ids"] == []
    assert first.json()["hazard"]["id"] in second.json()["possible_duplicate_ids"]
