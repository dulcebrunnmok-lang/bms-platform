# 平台核心服务镜像（T71）
# 构建上下文为仓库根目录：
#   docker build -f platform-server/Dockerfile -t bms/platform-server:1.0.0 .
FROM gradle:8.10.2-jdk21 AS build
WORKDIR /workspace
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
COPY shared-lib ./shared-lib
COPY timeseries-lib ./timeseries-lib
COPY platform-server ./platform-server
COPY ingest-service ./ingest-service
COPY edge-gateway ./edge-gateway
COPY contracts ./contracts
RUN gradle :platform-server:bootJar --no-daemon -x test

FROM eclipse-temurin:21-jre-jammy
# 健康检查与运维排障需要 curl
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl tzdata \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /workspace/platform-server/build/libs/*.jar /app/app.jar
ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseContainerSupport"
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
