from fastapi.testclient import TestClient

from analytics_service.app import app


def test_health_when_called_should_return_up() -> None:
    client = TestClient(app)

    response = client.get("/health")

    assert response.status_code == 200
    assert response.json()["status"] == "UP"
    assert response.json()["service"] == "analytics-service"
