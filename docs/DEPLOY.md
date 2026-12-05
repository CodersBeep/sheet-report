# Deploying SheetReport

One server runs everything with Docker Compose: Postgres, the API (with PDF export through Chromium) and Caddy, which serves the app, routes `/api` to the API and gets HTTPS certificates automatically.

```
browser ──HTTPS──> web (Caddy) ──/api──> api (Spring Boot + Node/Chromium) ──> db (Postgres)
                      └── the Angular app
```

## 1. Server

- Any Linux VPS with **2 GB RAM or more** (Hetzner CX22, DigitalOcean 2 GB, Lightsail 2 GB). The API image is large (about 1.2 GB) because it carries Chromium for PDFs.
- Install Docker: `curl -fsSL https://get.docker.com | sh`
- Open ports 80 and 443 only (and SSH).

## 2. Domain

Create a DNS **A record** for the app (e.g. `app.yourdomain.com`) pointing at the server's IP. Do this first: Caddy needs it to get the certificate.

## 3. Configure

```sh
git clone <repo> /opt/sheet-report && cd /opt/sheet-report
cp .env.example .env
openssl rand -base64 48   # paste as APP_AUTH_JWT_SECRET
openssl rand -base64 48   # paste as DB_PASSWORD
nano .env                 # SITE_ADDRESS, APP_PUBLIC_URL, SMTP_*, APP_MAIL_FROM
```

The API refuses to start if `APP_AUTH_JWT_SECRET`, the database settings or `APP_PUBLIC_URL` are missing, rather than running with unsafe defaults.

## 4. Start

```sh
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml logs -f api   # wait for "Started SheetReportApiApplication"
```

Open `https://app.yourdomain.com`, sign up, upload a file and download a PDF.

## 5. Update to a new version

```sh
git pull
docker compose -f docker-compose.prod.yml up -d --build
```

Database migrations (Flyway) run automatically when the API starts.

## 6. Backups

```sh
crontab -e
15 3 * * * cd /opt/sheet-report && deploy/backup.sh >> backups/backup.log 2>&1
```

This keeps 14 days of database dumps in `backups/`. Also copy them off the server (object storage or another machine). Restore with:

```sh
gunzip -c backups/sheetreport-YYYYMMDD-HHMMSS.sql.gz | docker compose -f docker-compose.prod.yml exec -T db psql -U sheetreport -d sheetreport
```

Generated PDFs live in the `exports` volume; they can be regenerated from saved reports, so backing them up is optional.

## 7. Email

Until `SMTP_HOST` is set, no email is sent (the API logs a warning). Sign-up needs email verification, so either set up SMTP first or set `APP_REQUIRE_VERIFIED_EMAIL=false` while testing. For a provider (Postmark, SES, SendGrid), add the SPF, DKIM and DMARC records it gives you for the sending domain.

## 8. Stripe (optional)

Set the `STRIPE_*` values in `.env`, then register the webhook in Stripe at `https://app.yourdomain.com/api/billing/webhook`. Run a test-mode checkout end to end before switching to live keys.

## Try it locally first

```sh
cat > /tmp/sr.env <<'X'
SITE_ADDRESS=:80
APP_PUBLIC_URL=http://localhost:8088
HTTP_PORT=8088
HTTPS_PORT=8443
APP_AUTH_JWT_SECRET=local-test-secret-at-least-thirty-two-characters
DB_PASSWORD=local-test
APP_REQUIRE_VERIFIED_EMAIL=false
X
docker compose --env-file /tmp/sr.env -f docker-compose.prod.yml up -d --build
# open http://localhost:8088 ; stop with: docker compose --env-file /tmp/sr.env -f docker-compose.prod.yml down
```

## Development is unchanged

`docker compose up -d` (database), `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` and `ng serve`. The UI now calls `/api` on its own origin; `ng serve` forwards it to `localhost:8080` (`proxy.conf.json`), so restart `ng serve` once after pulling this change.
