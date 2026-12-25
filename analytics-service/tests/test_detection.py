"""能耗异常检测验收测试：注入夜间未关闭与用量突增，检查检出率与误报率。"""

from __future__ import annotations

from datetime import UTC, datetime, timedelta

from fastapi.testclient import TestClient

from analytics_service.app import app
from analytics_service.detector import Point, detect

BASE_TS = int(datetime(2026, 3, 2, 0, tzinfo=UTC).timestamp() * 1000)
HOUR_MS = 3_600_000


def build_series(days: int = 14) -> tuple[dict[str, list[Point]], set[tuple[str, int]]]:
    """构造基线：工作日白天 10、夜间 2，周末白天 7；并注入 6 个异常。"""

    points: list[Point] = []
    injected: set[tuple[str, int]] = set()
    for day in range(days):
        for hour in range(24):
            ts = BASE_TS + (day * 24 + hour) * HOUR_MS
            weekday = datetime.fromtimestamp(ts / 1000, tz=UTC).weekday()
            if hour < 7:
                usage = 2.0
            elif weekday >= 5:
                usage = 7.0
            else:
                usage = 10.0
            points.append(Point(ts, usage))

    # 第 10 天夜间设备未关闭：3 个点用量接近白天水平。
    for hour in (1, 2, 3):
        ts = BASE_TS + (9 * 24 + hour) * HOUR_MS
        points = [Point(p.ts, 9.0) if p.ts == ts else p for p in points]
        injected.add(("M-1", ts))
    # 第 11 天白天用量突增：3 个点。
    for hour in (10, 11, 12):
        ts = BASE_TS + (10 * 24 + hour) * HOUR_MS
        points = [Point(p.ts, 40.0) if p.ts == ts else p for p in points]
        injected.add(("M-1", ts))
    return {"M-1": points}, injected


def evaluate() -> tuple[float, float]:
    series, injected = build_series()
    outcome = detect(series)
    detected = {(item.meter_id, item.ts) for item in outcome.anomalies}
    true_positive = len(detected & injected)
    recall = true_positive / len(injected)
    false_positive = len(detected - injected)
    checked = outcome.checked_points - len(injected)
    return recall, false_positive / max(checked, 1)


def test_detect_when_injected_should_meet_recall_and_false_positive_targets() -> None:
    recall, false_positive_rate = evaluate()

    assert recall >= 0.8
    assert false_positive_rate <= 0.1


def test_detect_when_normal_series_should_not_report_anomalies() -> None:
    points = [
        Point(BASE_TS + index * HOUR_MS, 2.0 if index % 24 < 7 else 10.0)
        for index in range(24 * 7)
    ]

    outcome = detect({"M-1": points})

    assert outcome.anomalies == []
    assert outcome.checked_points == len(points)


def test_detect_endpoint_when_called_should_return_anomalies() -> None:
    series, injection = build_series()
    client = TestClient(app)
    response = client.post(
        "/detect",
        json={
            "series": [
                {
                    "meter_id": "M-1",
                    "points": [{"ts": point.ts, "usage": point.value} for point in series["M-1"]],
                }
            ]
        },
    )

    assert response.status_code == 200
    body = response.json()
    assert body["checkedPoints"] == 24 * 14
    assert any(item["reason"] == "USAGE_SPIKE" for item in body["anomalies"])
    detected = {(item["meterId"], item["ts"]) for item in body["anomalies"]}
    assert len(detected & injection) >= 5
