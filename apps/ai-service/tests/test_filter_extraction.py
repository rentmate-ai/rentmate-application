import json
from pathlib import Path

from app.agents.filter_extractor import extract_filters_deterministic
from app.agents.models import SearchFilters


def test_eval_dataset_filter_extraction():
    dataset_path = Path(__file__).parent / "eval" / "dataset.json"
    dataset = json.loads(dataset_path.read_text(encoding="utf-8"))

    for case in dataset["cases"]:
        res = extract_filters_deterministic(case["query"])
        if case.get("expectClarification"):
            assert res.clarificationQuestion is not None, f"{case['id']} expected clarification"
            continue

        expected = case["expected"]
        for field, expected_val in expected.items():
            actual_val = getattr(res.filters, field)
            assert actual_val == expected_val, (
                f"Case {case['id']} mismatch on {field}: expected {expected_val}, got {actual_val}"
            )


def test_followup_refinement_preserves_prior_constraints():
    turn1 = extract_filters_deterministic("Private room in Hyderabad under 15k")
    assert turn1.filters.city == "Hyderabad"
    assert turn1.filters.maxRentMinor == 1500000
    assert turn1.filters.listingTypes == ["PRIVATE_ROOM"]

    turn2 = extract_filters_deterministic(
        "Make it furnished with attached bathroom and AC", previous=turn1.filters
    )
    assert turn2.filters.city == "Hyderabad"
    assert turn2.filters.maxRentMinor == 1500000
    assert turn2.filters.listingTypes == ["PRIVATE_ROOM"]
    assert turn2.filters.furnishing == ["FURNISHED"]
    assert set(turn2.filters.amenities) == {"ATTACHED_BATHROOM", "AC"}

    turn3 = extract_filters_deterministic("Reset filters and search Pune", previous=turn2.filters)
    assert turn3.resetFilters is True
    assert turn3.filters.city == "Pune"
    assert turn3.filters.maxRentMinor is None
    assert turn3.filters.amenities == []


def test_landmark_and_nearby_resolution_for_amb_mall():
    res = extract_filters_deterministic("2bhk near amb mall under 30k")
    assert res.filters.city == "Hyderabad"
    assert "Kondapur" in res.filters.localities
    assert res.filters.latitude is not None
    assert res.filters.longitude is not None
    assert res.filters.radiusKm == 5.0
    assert res.filters.maxRentMinor == 3000000

    from fastapi.testclient import TestClient
    from app.main import app

    client = TestClient(app)
    resp = client.post("/api/v1/ai/locations/resolve-nearby", json={"query": "near amb mall"})
    assert resp.status_code == 200
    data = resp.json()["data"]
    assert data["city"] == "Hyderabad"
    assert data["primaryLocality"] in {"Kondapur", "Gachibowli", "HITEC City"}
    assert any(loc in data["nearbyLocalities"] for loc in ("Kondapur", "Gachibowli", "HITEC City"))
    assert data["latitude"] is not None
    assert data["longitude"] is not None


def test_amazon_hyderabad_male_replacement_extraction():
    res = extract_filters_deterministic(
        "find replacement male occupancy flat near amazon hyderabad office"
    )
    assert res.filters.city == "Hyderabad"
    assert res.filters.listingTypes == ["REPLACEMENT"]
    assert res.filters.tenantPreference == "MALE"
    assert "Financial District" in res.filters.localities
    assert "Nanakramguda" in res.filters.localities
    assert res.filters.latitude is not None
    assert res.filters.longitude is not None
    assert res.filters.radiusKm == 8.0
