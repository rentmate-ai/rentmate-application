from fastapi.testclient import TestClient
from app.main import app

client = TestClient(app)


def test_health_endpoint():
    response = client.get("/health", headers={"X-Request-Id": "ai-req-1"})
    assert response.status_code == 200
    body = response.json()
    assert body["data"]["service"] == "rentmate-ai-service"
    assert body["data"]["status"] == "UP"
    assert body["data"]["database"] == "mongodb"
    assert body["data"]["defaultCountry"] == "IN"
    assert body["meta"]["requestId"] == "ai-req-1"
