# Web 前端镜像（T71）
# 构建上下文为仓库根目录：
#   docker build -f web/Dockerfile -t bms/web:1.0.0 .
FROM node:22-alpine AS build
WORKDIR /app
COPY web/package.json ./
RUN npm install --no-audit --no-fund
COPY web ./
RUN npm run build

FROM nginx:1.27-alpine
COPY deploy/nginx/lite.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80 443
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1/ || exit 1
