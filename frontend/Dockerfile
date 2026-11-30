# D-040: build cu Vite, servit de nginx.
FROM node:26.13.1-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-fund --no-audit
COPY . .
RUN npm run build

FROM nginx:1.31.9-alpine
# Configurarea e un șablon; la pornire imaginea pune DNS-ul Docker (NGINX_LOCAL_RESOLVERS) și
# scrie /etc/nginx/conf.d/default.conf.
ENV NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
