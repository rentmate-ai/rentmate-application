from fastapi.testclient import TestClient

from app.agents.listing_draft_extractor import extract_listing_draft_deterministic
from app.main import app

client = TestClient(app)


def test_deterministic_listing_draft_extracts_indian_rental_details():
    draft = extract_listing_draft_deterministic(
        "Leaving my furnished 2BHK private room in Koramangala Bengaluru near Sony Signal, "
        "rent 16k, 2 months deposit, no brokerage, wifi ac washing machine attached bathroom, PIN 560034"
    )
    assert draft.listingType == "REPLACEMENT"
    assert draft.propertyType == "APARTMENT"
    assert draft.cityName == "Bengaluru"
    assert draft.localityName == "Koramangala"
    assert draft.stateName == "Karnataka"
    assert draft.postalCode == "560034"
    assert draft.rentMajor == 16000
    assert draft.depositMajor == 32000
    assert draft.brokerageType == "NO_BROKERAGE"
    assert draft.bhk == "2BHK"
    assert set(["WIFI", "AC", "WASHING_MACHINE", "ATTACHED_BATHROOM"]).issubset(set(draft.amenities))
    assert "Koramangala" in draft.title
    assert draft.missingFields == []


def test_listing_draft_endpoint_returns_structured_draft():
    res = client.post(
        "/api/v1/ai/listings/draft-from-text",
        json={
            "prompt": "2bhk flat in Gachibowli Hyderabad, rent 28k, deposit 56k, semi furnished, parking lift balcony"
        },
    )
    assert res.status_code == 200
    body = res.json()["data"]
    assert body["cityName"] == "Hyderabad"
    assert body["localityName"] == "Gachibowli"
    assert body["stateName"] == "Telangana"
    assert body["rentMajor"] == 28000
    assert body["depositMajor"] == 56000
    assert body["furnishing"] == "SEMI_FURNISHED"
    assert set(["PARKING", "LIFT", "BALCONY"]).issubset(set(body["amenities"]))


def test_listing_draft_extracts_setup_cost_maid_cook_maintenance_and_custom_costs():
    res = client.post(
        "/api/v1/ai/listings/draft-from-text",
        json={
            "prompt": (
                "Room in 3BHK Golf Edge Hyderabad, rent 15k, setup cost 8k, maintenance 2k, "
                "made is there 1500/month, cook available 2k, electricity split equally, "
                "male flatmate, veg only, no smoking, notice period 1 month"
            )
        },
    )
    assert res.status_code == 200
    body = res.json()["data"]
    assert body["cityName"] == "Hyderabad"
    assert body["rentMajor"] == 15000
    assert body["setupCostMajor"] == 8000
    assert body["maintenanceMonthlyMajor"] == 2000
    assert body["maidAvailable"] is True
    assert body["maidCostMonthlyMajor"] == 1500
    assert body["cookAvailable"] is True
    assert body["cookCostMonthlyMajor"] == 2000
    assert body["genderPreference"] == "MALE"
    assert body["dietPreference"] == "VEG_ONLY"
    assert "No smoking" in body["houseRules"]
    labels = {item["label"]: item["value"] for item in body["customAttributes"]}
    assert "Electricity" in labels
    assert "Notice Period" in labels


def test_deterministic_prestige_high_fields_fractional_bhk_and_commas():
    prompt = """
Male Flatmate Replacement Required – Prestige High Fields, Financial District, Hyderabad

Looking for a male flatmate(no smoking/drinking) to replace an existing flatmate in a preoccupied fully furnished 3.5 BHK flat.

Room: Private bedroom with attached bathroom, AC, geyser and cupboard.

📅 Available From: 23rd January 2027

📍 Location: Prestige High Fields, Nanakramguda, ISB Road – Behind Continental Hospitals, Financial District, Hyderabad.
Map: https://maps.google.com/?q=17.419,78.347

💰 Cost Breakdown:
- Rent: ₹21,666(including maintenance) - Agreement till Feb 2028
- Security Deposit: ₹28900 (recoverable from the replacement)
- Initial Setup Cost: ₹21000 (recoverable from the replacement)
- Maid: Shared equally
"""
    draft = extract_listing_draft_deterministic(prompt)
    assert draft.listingType == "REPLACEMENT"
    assert draft.bhk == "3.5BHK"
    assert draft.rentMajor == 21666
    assert draft.maintenanceMonthlyMajor == 0
    assert draft.depositMajor == 28900
    assert draft.setupCostMajor == 21000
    assert draft.maidAvailable is True
    assert draft.availableFrom == "2027-01-23"
    assert draft.cityName == "Hyderabad"
    assert draft.localityName == "Financial District"
    assert draft.buildingName == "Prestige High Fields"
    assert draft.locationUrl == "https://maps.google.com/?q=17.419,78.347"
    assert draft.tenantPreference == "MALE"
    assert draft.genderPreference == "MALE"
    assert "No smoking" in draft.houseRules
    assert "No alcohol" in draft.houseRules
    labels = {a.label: a.value for a in draft.customAttributes}
    assert labels.get("Maid") == "Shared equally"
    assert labels.get("Agreement Till") == "Feb 2028"

    family_draft = extract_listing_draft_deterministic(
        "Semi-furnished 3BHK in Gachibowli Hyderabad for family only, rent 35k"
    )
    assert family_draft.tenantPreference == "FAMILY"


def test_long_listing_prompt_over_2000_chars_extracts_all_details(monkeypatch):
    from app.api.conversations import orchestrator
    monkeypatch.setattr(orchestrator.llm, "api_key", "")

    filler_notes = (
        "Spacious ventilated balcony facing the central park, 24x7 water supply, "
        "covered two-wheeler and car parking, walkable grocery stores, gyms, cafes, "
        "and calm residential lanes near major IT parks. "
    ) * 20
    assert len(filler_notes) > 2200

    long_prompt = (
        "Male flatmate replacement needed in furnished 3BHK flat at Golf Edge, "
        "Financial District, Hyderabad.\n"
        f"{filler_notes}\n"
        "Rent: ₹24,500/month\n"
        "Security Deposit: ₹50,000\n"
        "Setup Cost: ₹12,000\n"
        "Maid: available ₹1,500/month\n"
        "Amenities: AC, WiFi, Washing Machine, Fridge"
    )
    assert len(long_prompt) > 2400

    res = client.post(
        "/api/v1/ai/listings/draft-from-text",
        json={"prompt": long_prompt},
    )
    assert res.status_code == 200
    body = res.json()["data"]
    assert body["listingType"] == "REPLACEMENT"
    assert body["cityName"] == "Hyderabad"
    assert body["rentMajor"] == 24500
    assert body["depositMajor"] == 50000
    assert body["setupCostMajor"] == 12000
    assert body["maidAvailable"] is True
    assert body["maidCostMonthlyMajor"] == 1500
    assert len(body["description"]) <= 4800

    bachelors_draft = extract_listing_draft_deterministic(
        "2BHK in Kondapur Hyderabad open for bachelors, rent 24k"
    )
    assert bachelors_draft.tenantPreference == "BACHELORS"


def test_deterministic_listing_draft_ignores_past_available_from_dates():
    draft_iso = extract_listing_draft_deterministic(
        "Furnished room in Koramangala Bengaluru, rent 16k, available from 2024-01-15"
    )
    assert draft_iso.availableFrom is None

    draft_text = extract_listing_draft_deterministic(
        "Furnished room in Koramangala Bengaluru, rent 16k, available from 15 Jan 2025"
    )
    assert draft_text.availableFrom is None
