"""延迟采样与吞吐统计（T70）。

只依赖标准库，便于在没有第三方包的环境下做结果汇总与单元测试。
延迟一律以毫秒记录；分位数采用 nearest-rank（与常见压测工具口径一致）。
"""

from __future__ import annotations

import math
import threading
import time
from dataclasses import dataclass, field
from typing import Any


@dataclass
class LatencySummary:
    """一次压测的统计结果。"""

    count: int
    errors: int
    duration_s: float
    min_ms: float | None
    mean_ms: float | None
    p50_ms: float | None
    p95_ms: float | None
    p99_ms: float | None
    max_ms: float | None
    throughput_per_s: float

    def to_dict(self) -> dict[str, Any]:
        return {
            "count": self.count,
            "errors": self.errors,
            "durationSeconds": round(self.duration_s, 3),
            "minMs": _round(self.min_ms),
            "meanMs": _round(self.mean_ms),
            "p50Ms": _round(self.p50_ms),
            "p95Ms": _round(self.p95_ms),
            "p99Ms": _round(self.p99_ms),
            "maxMs": _round(self.max_ms),
            "throughputPerSecond": round(self.throughput_per_s, 3),
        }


def _round(value: float | None) -> float | None:
    return None if value is None else round(value, 3)


def percentile(sorted_values: list[float], pct: float) -> float | None:
    """nearest-rank 分位数；pct 取 0~100。空列表返回 None。"""
    if not sorted_values:
        return None
    if pct <= 0:
        return sorted_values[0]
    if pct >= 100:
        return sorted_values[-1]
    rank = math.ceil(pct / 100.0 * len(sorted_values))
    return sorted_values[min(max(rank - 1, 0), len(sorted_values) - 1)]


class Recorder:
    """线程安全的延迟记录器。"""

    def __init__(self) -> None:
        self._latencies: list[float] = []
        self._errors = 0
        self._lock = threading.Lock()
        self._started_at = time.monotonic()
        self._stopped_at: float | None = None

    def record(self, latency_ms: float, *, error: bool = False) -> None:
        with self._lock:
            self._latencies.append(latency_ms)
            if error:
                self._errors += 1

    def add_error(self) -> None:
        with self._lock:
            self._errors += 1

    def stop(self) -> None:
        self._stopped_at = time.monotonic()

    @property
    def error_count(self) -> int:
        with self._lock:
            return self._errors

    def summary(self) -> LatencySummary:
        stopped = self._stopped_at if self._stopped_at is not None else time.monotonic()
        duration = max(stopped - self._started_at, 1e-9)
        with self._lock:
            values = sorted(self._latencies)
            errors = self._errors
        if values:
            mean = sum(values) / len(values)
            minimum = values[0]
            maximum = values[-1]
            p50 = percentile(values, 50)
            p95 = percentile(values, 95)
            p99 = percentile(values, 99)
        else:
            mean = minimum = maximum = p50 = p95 = p99 = None
        return LatencySummary(
            count=len(values),
            errors=errors,
            duration_s=duration,
            min_ms=minimum,
            mean_ms=mean,
            p50_ms=p50,
            p95_ms=p95,
            p99_ms=p99,
            max_ms=maximum,
            throughput_per_s=len(values) / duration,
        )


@dataclass
class ScenarioResult:
    """压测场景结果：指标 + 已达标判定所需的目标值。"""

    scenario: str
    summary: LatencySummary
    targets: dict[str, float] = field(default_factory=dict)
    details: dict[str, Any] = field(default_factory=dict)

    def to_dict(self) -> dict[str, Any]:
        return {
            "scenario": self.scenario,
            "summary": self.summary.to_dict(),
            "targets": self.targets,
            "details": self.details,
        }
