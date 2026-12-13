from tests.conftest import login_user, register_user


def headers_for(client, email):
    register_user(client, email)
    return {"Authorization": f"Bearer {login_user(client, email)}"}


def test_verification_records_votes_and_blocks_reporter(client):
    owner_headers = headers_for(client, "owner@example.com")
    voter_headers = headers_for(client, "voter@example.com")
    created = client.post(
        "/api/hazards",
        headers=owner_headers,
        json={
            "category": "pothole",
            "description": "Large pothole on the main walking path",
            "latitude": 11,
            "longitude": 77,
        },
    )
    hazard_id = created.json()["id"]

    own_vote = client.post(f"/api/hazards/{hazard_id}/verification", headers=owner_headers, json={"status": "verified"})
    assert own_vote.status_code == 403
    vote = client.post(
        f"/api/hazards/{hazard_id}/verification",
        headers=voter_headers,
        json={"status": "verified", "note": "Confirmed on site"},
    )
    assert vote.status_code == 201
    assert vote.json()["status"] == "verified"
    assert client.get(f"/api/hazards/{hazard_id}").json()["verification_status"] == "verified"
    assert len(client.get(f"/api/hazards/{hazard_id}/verification").json()) == 1


def test_disputed_and_resolved_votes_update_report_state(client):
    owner_headers = headers_for(client, "state-owner@example.com")
    first_voter_headers = headers_for(client, "state-voter-one@example.com")
    second_voter_headers = headers_for(client, "state-voter-two@example.com")
    created = client.post(
        "/api/hazards",
        headers=owner_headers,
        json={"category": "obstacle", "description": "Temporary barrier across path", "latitude": 12, "longitude": 78},
    )
    hazard_id = created.json()["id"]
    disputed = client.post(
        f"/api/hazards/{hazard_id}/verification", headers=first_voter_headers, json={"status": "disputed"}
    )
    assert disputed.status_code == 201
    assert client.get(f"/api/hazards/{hazard_id}").json()["verification_status"] == "disputed"
    repeated = client.post(
        f"/api/hazards/{hazard_id}/verification", headers=first_voter_headers, json={"status": "verified"}
    )
    assert repeated.status_code == 201
    assert client.get(f"/api/hazards/{hazard_id}").json()["verification_status"] == "verified"
    resolved = client.post(
        f"/api/hazards/{hazard_id}/verification", headers=second_voter_headers, json={"status": "resolved"}
    )
    assert resolved.status_code == 201
    report = client.get(f"/api/hazards/{hazard_id}").json()
    assert report["status"] == "resolved"
    assert report["verification_status"] == "verified"
    assert len(client.get(f"/api/hazards/{hazard_id}/verification").json()) == 3
    assert client.post(
        f"/api/hazards/{hazard_id}/verification", headers=owner_headers, json={"status": "verified"}
    ).status_code == 409


def test_ai_events_are_validated_and_not_added_to_community_map(client):
    headers = headers_for(client, "device@example.com")
    payload = {
        "detected": True,
        "hazards": [
            {
                "class": "pothole",
                "confidence": 0.94,
                "direction": "center",
                "distance_category": "near",
                "severity": "HIGH",
                "bbox": [120, 100, 300, 250],
            }
        ],
        "location": {"latitude": 11.0168, "longitude": 76.9558},
    }
    response = client.post("/api/ai/detections", headers=headers, json=payload)
    assert response.status_code == 201, response.text
    assert response.json()["is_community_report"] is False
    assert response.json()["hazards"][0]["class"] == "pothole"
    assert client.get("/api/hazards").json()["total"] == 0

    invalid = {**payload, "hazards": [{**payload["hazards"][0], "confidence": 1.4}]}
    assert client.post("/api/ai/detections", headers=headers, json=invalid).status_code == 422
    invalid_bbox = {**payload, "hazards": [{**payload["hazards"][0], "bbox": [120, 100, 10, 50]}]}
    assert client.post("/api/ai/detections", headers=headers, json=invalid_bbox).status_code == 422
    mismatched_flag = {"detected": False, "hazards": payload["hazards"], "location": payload["location"]}
    assert client.post("/api/ai/detections", headers=headers, json=mismatched_flag).status_code == 422


def test_accessibility_preferences_can_be_updated(client):
    headers = headers_for(client, "prefs@example.com")
    initial = client.get("/api/users/me/preferences", headers=headers)
    assert initial.status_code == 200
    assert initial.json()["accessible_mode"] is True
    updated = client.put(
        "/api/users/me/preferences",
        headers=headers,
        json={"notification_radius_m": 750, "min_severity": "HIGH", "category_filters": ["pothole"]},
    )
    assert updated.status_code == 200
    assert updated.json()["notification_radius_m"] == 750
    assert updated.json()["category_filters"] == ["pothole"]
    invalid = client.put("/api/users/me/preferences", headers=headers, json={"category_filters": ["missing"]})
    assert invalid.status_code == 422


def test_non_nullable_preferences_reject_explicit_null(client):
    headers = headers_for(client, "prefs-null@example.com")
    client.get("/api/users/me/preferences", headers=headers)
    for invalid_update in (
        {"accessible_mode": None},
        {"voice_guidance_enabled": None},
        {"notification_radius_m": None},
        {"min_severity": None},
        {"category_filters": None},
    ):
        response = client.put("/api/users/me/preferences", headers=headers, json=invalid_update)
        assert response.status_code == 422, response.text
