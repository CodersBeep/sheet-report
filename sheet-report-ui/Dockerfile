# The web front: builds the Angular app and serves it with Caddy, which also routes /api to the API
# and gets HTTPS certificates automatically. Build context: sheet-report-ui.

FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npx ng build --configuration production

FROM caddy:2-alpine
COPY --from=build /app/dist/sheet-report-ui/browser /srv
COPY Caddyfile /etc/caddy/Caddyfile
