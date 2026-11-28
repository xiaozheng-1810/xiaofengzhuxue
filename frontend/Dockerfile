FROM node:24.15.0-bookworm-slim AS build
WORKDIR /workspace
RUN npm install --global pnpm@12.18.0
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
COPY admin/package.json ./admin/package.json
COPY h5/package.json ./h5/package.json
COPY shared/package.json ./shared/package.json
RUN pnpm install --frozen-lockfile
COPY admin ./admin
COPY h5 ./h5
COPY shared ./shared
ARG VITE_ENABLE_CAMERA_CHECK=false
RUN pnpm --filter @xiaofeng/admin build && pnpm --filter @xiaofeng/h5 build

FROM nginx:1.28.0-alpine
COPY nginx/http.conf /etc/nginx/conf.d/default.conf
COPY nginx/routes.conf /etc/nginx/xiaofeng-routes.conf
COPY --from=build /workspace/admin/dist /usr/share/nginx/html/admin
COPY --from=build /workspace/h5/dist/build/h5 /usr/share/nginx/html/h5
