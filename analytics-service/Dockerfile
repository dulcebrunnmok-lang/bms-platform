# AI 分析服务镜像（T71）
# 构建上下文为仓库根目录：
#   docker build -f analytics-service/Dockerfile -t bms/analytics-service:1.0.0 .
FROM python:3.12-slim
WORKDIR /app
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    TZ=Asia/Shanghai
COPY analytics-service/pyproject.toml ./
COPY analytics-service/src ./src
RUN pip install --no-cache-dir .
EXPOSE 8000
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8000/health').read()" || exit 1
CMD ["uvicorn", "analytics_service.app:app", "--host", "0.0.0.0", "--port", "8000"]
