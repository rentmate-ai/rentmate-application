from fastapi.testclient import TestClient

from app.main import app
from app.providers.llm import _extract_external_posts_deterministic

client = TestClient(app)


def test_deterministic_external_post_extractor_parses_contacts_and_links():
    raw = """
    Private Room available in Kondapur Hyderabad - Rent Rs 19,500/mo, furnished with AC & wifi.
    Contact +91 9876543210 or email owner.hyd@example.com or https://wa.me/919876543210
    Post link: https://facebook.com/groups/hydflats/posts/555123
    """
    posts = _extract_external_posts_deterministic(raw, "https://facebook.com/groups/hydflats", "FB Group")
    assert len(posts) == 1
    p = posts[0]
    assert p.cityName == "Hyderabad"
    assert p.rentMajor == 19500
    assert p.contactPhone == "+919876543210"
    assert p.contactEmail == "owner.hyd@example.com"
    assert p.contactWhatsapp == "https://wa.me/919876543210"
    assert p.externalPostUrl == "https://facebook.com/groups/hydflats/posts/555123"


def test_ingestion_extract_posts_endpoint_returns_data():
    res = client.post(
        "/api/v1/ai/ingestion/extract-posts",
        json={
            "sourceUrl": "https://example.com/public-rentals",
            "sourceName": "Public Classifieds",
            "rawText": "Furnished 2BHK in Koramangala Bengaluru rent 32000 call 9988776655 email test@example.com",
        },
    )
    assert res.status_code == 200
    body = res.json()["data"]
    assert len(body["posts"]) >= 1
    assert "9988776655" in (body["posts"][0].get("contactPhone") or "")
    assert body["posts"][0].get("contactEmail") == "test@example.com"
