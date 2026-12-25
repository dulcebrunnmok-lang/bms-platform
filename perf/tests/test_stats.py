from __future__ import annotations

import pytest

from perflib.stats import Recorder, percentile


def test_percentile_nearest_rank() -> None:
    values = [float(value) for value in range(1, 101)]
    assert percentile(values, 50) == 50.0
    assert percentile(values, 95) == 95.0
    assert percentile(values, 99) == 99.0
    assert percentile(values, 0) == 1.0
    assert percentile(values, 100) == 100.0
    assert percentile([], 95) is None


def test_recorder_summary_counts_and_errors() -> None:
    recorder = Recorder()
    for _ in range(20):
        recorder.record(10.0)
    recorder.record(100.0, error=True)
    recorder.stop()
    summary = recorder.summary()
    assert summary.count == 21
    assert summary.errors == 1
    assert summary.min_ms == pytest.approx(10.0)
    assert summary.max_ms == pytest.approx(100.0)
    assert summary.p95_ms == pytest.approx(10.0)
    assert summary.throughput_per_s > 0


def test_recorder_empty_summary() -> None:
    recorder = Recorder()
    recorder.stop()
    summary = recorder.summary()
    assert summary.count == 0
    assert summary.p95_ms is None
    assert summary.mean_ms is None
