# Web 前端：构建静态资源 + Nginx（反代 /api、/ws 到同机后端）
#
# 构建（在 web 目录下）：
#   docker build -t workhours-web:latest .
#
# 默认基础镜像走 DaoCloud 代理（避免直连 registry-1.docker.io 超时/不可达）。
# 若你本机已配置 Docker Hub 镜像加速或网络正常，可强制用官方源：
#   docker build --build-arg NODE_IMAGE=node:22-alpine --build-arg NGINX_IMAGE=nginx:1.27-alpine -t workhours-web:latest .
#
# 运行：
#   docker run -d --name workhours-web -p 80:80 workhours-web:latest

ARG NODE_IMAGE=docker.m.daocloud.io/library/node:22-alpine
ARG NGINX_IMAGE=docker.m.daocloud.io/library/nginx:1.27-alpine

FROM ${NODE_IMAGE} AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm config set registry https://registry.npmmirror.com
RUN npm ci
COPY . .
ENV VITE_API_BASE=
ENV VITE_WS_BASE=
RUN npm run build

FROM ${NGINX_IMAGE}
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
