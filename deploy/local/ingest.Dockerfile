# 本地体验部署：直接使用宿主构建的 bootJar，避免容器内重复下载 Gradle 依赖
# 构建（在仓库根目录）：docker build -f deploy/local/ingest.Dockerfile -t bms/ingest-service:local .
FROM eclipse-temurin:21-jre-jammy
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl tzdata \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY deploy/local/artifacts/ingest-service.jar /app/app.jar
ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseContainerSupport"
EXPOSE 8081
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS http://localhost:8081/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
