"""AI 分析服务的 HTTP 入口（M13）。

平台核心服务不依赖本服务：本服务停止时除 AI 结果外的所有功能保持可用。
"""

from __future__ import annotations

from fastapi import FastAPI
from pydantic import BaseModel, Field

from analytics_service.detector import Point, detect

__version__ = "0.1.0"

app = FastAPI(title="BMS Analytics Service", version=__version__)


class SeriesPoint(BaseModel):
    ts: int = Field(description="采样时间（Unix 毫秒）")
    usage: float = Field(description="小时用量")


class MeterSeries(BaseModel):
    meter_id: str
    points: list[SeriesPoint]


class WeatherPoint(BaseModel):
    ts: int
    temp: float


class DetectRequest(BaseModel):
    series: list[MeterSeries]
    weather: list[WeatherPoint] = []
    threshold: float = 3.5
    min_effect: float = 0.5


class AnomalyItem(BaseModel):
    meterId: str
    ts: int
    actual: float
    expected: float
    score: float
    reason: str


class DetectResponse(BaseModel):
    anomalies: list[AnomalyItem]
    checkedPoints: int
    model: str


@app.get("/health")
def health() -> dict[str, str]:
    """健康检查。"""
    return {"status": "UP", "service": "analytics-service", "version": __version__}


@app.post("/detect", response_model=DetectResponse)
def detect_anomalies(request: DetectRequest) -> DetectResponse:
    """检测小时用量异常；无历史或样本不足时不返回异常，不影响平台其他功能。"""
    series = {
        meter.meter_id: [Point(point.ts, point.usage) for point in meter.points]
        for meter in request.series
    }
    weather = [Point(point.ts, point.temp) for point in request.weather]
    outcome = detect(series, weather, threshold=request.threshold, min_effect=request.min_effect)
    return DetectResponse(
        anomalies=[
            AnomalyItem(
                meterId=item.meter_id,
                ts=item.ts,
                actual=item.actual,
                expected=item.expected,
                score=item.score,
                reason=item.reason,
            )
            for item in outcome.anomalies
        ],
        checkedPoints=outcome.checked_points,
        model=outcome.model,
    )
