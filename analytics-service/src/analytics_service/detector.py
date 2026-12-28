"""能耗异常检测算法（M13）。

按“表 + 星期几 + 小时”建立稳健基线（中位数 + MAD），用残差 z 分数判定异常；
安装 LightGBM 时额外训练残差模型并与基线结果融合，未安装时自动退化为纯基线模型，
保证平台在分析服务依赖缺失时仍可运行。
"""

from __future__ import annotations

import statistics
from dataclasses import dataclass
from datetime import UTC, datetime

try:  # pragma: no cover - 取决于部署环境是否安装 lightgbm
    import lightgbm as lgb  # type: ignore
except Exception:  # noqa: BLE001
    lgb = None

MIN_BASELINE_SAMPLES = 3
NIGHT_HOURS = frozenset({0, 1, 2, 3, 4, 5, 6})


@dataclass(frozen=True)
class Point:
    """小时用量或气象采样。"""

    ts: int
    value: float


@dataclass(frozen=True)
class DetectedAnomaly:
    """一条检测结果。"""

    meter_id: str
    ts: int
    actual: float
    expected: float
    score: float
    reason: str


@dataclass(frozen=True)
class DetectionOutcome:
    """检测汇总。"""

    anomalies: list[DetectedAnomaly]
    checked_points: int
    model: str


def detect(
    series: dict[str, list[Point]],
    weather: list[Point] | None = None,
    threshold: float = 3.5,
    min_effect: float = 0.5,
) -> DetectionOutcome:
    """检测所有表的小时用量异常。

    ``min_effect`` 为最小绝对残差占比：残差超过 ``min_effect * max(|baseline|, 1)``
    才判定为异常，避免夜间小基线被微小波动触发。
    """

    weather_map = {_hour_key(point.ts): point.value for point in (weather or [])}
    baseline_anomalies: list[DetectedAnomaly] = []
    training_rows: list[tuple[list[float], float]] = []
    checked = 0

    for meter_id, points in series.items():
        buckets: dict[tuple[int, int], list[float]] = {}
        for point in points:
            buckets.setdefault(_bucket_key(point.ts), []).append(point.value)
        for point in points:
            checked += 1
            bucket = buckets.get(_bucket_key(point.ts), [])
            if len(bucket) < 2:
                continue
            history = _without_current(bucket, point.value)
            if not history:
                continue
            expected = statistics.median(history)
            deviation = statistics.median(abs(value - expected) for value in history)
            scale = max(1.4826 * deviation, 0.1 * abs(expected), 0.5)
            residual = point.value - expected
            score = residual / scale
            threshold_value = min_effect * max(abs(expected), 1.0)
            if score > threshold and residual > threshold_value:
                reason = _reason(point.ts, expected)
                baseline_anomalies.append(
                    DetectedAnomaly(
                        meter_id, point.ts, point.value, expected, round(score, 3), reason
                    )
                )
            training_rows.append(
                (
                    _features(point.ts, weather_map.get(_hour_key(point.ts))),
                    point.value,
                )
            )

    model = "robust-baseline"
    if lgb is not None and len(training_rows) >= 48:  # pragma: no cover - 需安装 LightGBM
        anomalies = _lightgbm_anomalies(series, training_rows, threshold, min_effect)
        if anomalies is not None:
            return DetectionOutcome(anomalies, checked, "lightgbm+baseline")

    # 夜间未关闭的设备：夜间用量显著高于夜间基线，即使 z 分数未达阈值也提示。
    known = {(item.meter_id, item.ts) for item in baseline_anomalies}
    for meter_id, points in series.items():
        night_values = [point.value for point in points if _hour(point.ts) in NIGHT_HOURS]
        if len(night_values) < MIN_BASELINE_SAMPLES:
            continue
        night_baseline = statistics.median(night_values)
        for point in points:
            if _hour(point.ts) not in NIGHT_HOURS or (meter_id, point.ts) in known:
                continue
            if point.value > max(night_baseline * 2.0, night_baseline + 1.0):
                baseline_anomalies.append(
                    DetectedAnomaly(
                        meter_id,
                        point.ts,
                        point.value,
                        night_baseline,
                        round((point.value - night_baseline) / max(night_baseline, 1.0), 3),
                        "NIGHT_NOT_OFF",
                    )
                )
    return DetectionOutcome(baseline_anomalies, checked, model)


def _lightgbm_anomalies(
    series: dict[str, list[Point]],
    training_rows: list[tuple[list[float], float]],
    threshold: float,
    min_effect: float,
) -> list[DetectedAnomaly] | None:  # pragma: no cover - 需安装 LightGBM
    try:
        dataset = lgb.Dataset(
            [row[0] for row in training_rows], label=[row[1] for row in training_rows]
        )
        booster = lgb.train(
            {"objective": "regression", "verbosity": -1, "num_leaves": 15, "min_data_in_leaf": 5},
            dataset,
            num_boost_round=60,
        )
        predictions = booster.predict([row[0] for row in training_rows])
        residuals = [
            row[1] - prediction
            for row, prediction in zip(training_rows, predictions, strict=True)
        ]
        scale = max(
            statistics.pstdev(residuals),
            0.1 * statistics.mean(abs(r) for r in residuals),
            0.5,
        )
    except Exception:  # noqa: BLE001
        return None

    anomalies: list[DetectedAnomaly] = []
    index = 0
    for meter_id, points in series.items():
        for point in points:
            expected = float(predictions[index])
            residual = point.value - expected
            index += 1
            score = residual / scale
            if score > threshold and residual > min_effect * max(abs(expected), 1.0):
                anomalies.append(
                    DetectedAnomaly(meter_id, point.ts, point.value, round(expected, 3),
                                    round(score, 3), _reason(point.ts, expected))
                )
    return anomalies


def _features(ts: int, temperature: float | None) -> list[float]:
    moment = datetime.fromtimestamp(ts / 1000, tz=UTC)
    return [float(moment.weekday()), float(moment.hour), float(temperature or 0.0)]


def _reason(ts: int, expected: float) -> str:
    if _hour(ts) in NIGHT_HOURS:
        return "NIGHT_NOT_OFF"
    return "USAGE_SPIKE" if expected > 0 else "UNEXPECTED_USAGE"


def _bucket_key(ts: int) -> tuple[int, int]:
    moment = datetime.fromtimestamp(ts / 1000, tz=UTC)
    return (moment.weekday(), moment.hour)


def _hour_key(ts: int) -> int:
    return ts // 3_600_000


def _without_current(values: list[float], current: float) -> list[float]:
    """留一法：从同桶历史中移除当前点（按值最接近的一条），避免异常点抬高基线。"""

    remaining = list(values)
    if not remaining:
        return remaining
    index = min(range(len(remaining)), key=lambda item: abs(remaining[item] - current))
    remaining.pop(index)
    return remaining


def _hour(ts: int) -> int:
    return datetime.fromtimestamp(ts / 1000, tz=UTC).hour
