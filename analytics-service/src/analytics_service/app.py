"""AI 分析服务的 HTTP 入口。

一期只提供健康检查；能耗异常检测的拉取、计算与回写接口在 T63 实现。
"""

from fastapi import FastAPI

__version__ = "0.1.0"

app = FastAPI(title="BMS Analytics Service", version=__version__)


@app.get("/health")
def health() -> dict[str, str]:
    """健康检查。

    平台核心服务不依赖本服务：本服务停止时，除 AI 结果外的所有功能应保持可用
    （architecture.md 3.3 第 7 条）。
    """
    return {"status": "UP", "service": "analytics-service", "version": __version__}
