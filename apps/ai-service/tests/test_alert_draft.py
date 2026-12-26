from fastapi.testclient import TestClient

from app.agents.filter_extractor import build_alert_draft_deterministic
from app.main import app

client = TestClient(app)


def test_deterministic_alert_draft_preserves_custom_words_and_structured_filters():
    draft = build_alert_draft_deterministic(
        "Male replacement in Prestige High Fields Financial District Hyderabad under 25k furnished with gym and attached bath"
    )
    assert draft.filters.city == "Hyderabad"
    assert "Financial District" in draft.filters.localities
    assert "REPLACEMENT" in draft.filters.listingTypes
    assert draft.filters.currency == "INR"
    assert draft.filters.maxRentMinor == 2500000
    assert "FURNISHED" in draft.filters.furnishing
    assert "ATTACHED_BATHROOM" in draft.filters.amenities
    assert draft.filters.q is not None
    assert "Prestige High Fields" in draft.filters.q
    assert "male" in draft.filters.q.lower()
    assert len(draft.summaryTags) >= 4
    assert draft.notificationEnabled is True


def test_alert_draft_endpoint_returns_structured_alert():
    res = client.post(
        "/api/v1/ai/alerts/draft-from-text",
        json={
            "prompt": "Semi-furnished 2BHK in Koramangala Bengaluru under 28k no brokerage wifi parking"
        },
    )
    assert res.status_code == 200
    body = res.json()["data"]
    assert body["filters"]["city"] == "Bengaluru"
    assert "Koramangala" in body["filters"]["localities"]
    assert body["filters"]["maxRentMinor"] == 2800000
    assert body["filters"]["currency"] == "INR"
    assert body["filters"]["brokerageType"] == "NO_BROKERAGE"
    assert "2BHK" in (body["filters"]["q"] or "")
    assert body["notificationEnabled"] is True
