<div align="center">

# CRM

[About](#about) · [How it works](#how-it-works) · [How to use it](#how-to-use-it) · [Live demo](https://crm.alessio.hackclub.app) · [Installation](#installation) · [Tech Stack](#tech-stack)

![NorthLeap CRM dashboard](docs/screenshots/dashboard.png)

</div>

## About

This project is made for small and medium-sized Italian businesses; the idea behind it is to be able to manage your business's clients, invoices, tickets, all in one place, with SDI e-invoicing, Italian VAT, without paying a SaaS, and while maintaining your data private on your server. 
There's also a built-in MCP server for AI integrations.

Unlike most Italian CRMs, this is metadata-driven; it lets you create types of data and fields without having to touch code. 

## How it works

Data isn't stored in fixed tables: every record is JSON, object types and fields are saved in the db too. You create them from the settings page, with no migrations and no restarts.

### Features

- *Records*: filters, saved views, full-text search, tags, notes, attachments, change history, duplicate merge
- *Sales documents*: quote -> order -> delivery note -> invoice, line items with VAT, automatic numbering, PDF templates, online quote acceptance by the customer
- *E-invoicing*: FatturaPA XML validated against the official schema, SDI numbering, receipt parsing (submission is manual)
- *Communication*: SMTP email, IMAP mailboxes that turn emails into tickets, email campaigns with tracking, NPS surveys and public forms
- *Automation*: workflows with conditions and scheduled actions (inspired by n8n), webhooks, reports, charts (you can create them based on your needs), dashboard (customizable too), Google Calendar sync, also via Cal.com
- *Integrations*: built-in MCP server, API keys, Swagger docs and a customer portal
- *Security*: MFA, roles and permissions, httpOnly cookie login with CSRF protection, rate limiting

## How to use it

If you want to try it, without having to install it locally, here are the credentials of a shared workspace (remember, 1 workspace per installation) at crm.alessio.hackclub.app:

| Credential | Role | Access level |
|--- | --- | --- |
|`viewer@northleap.it` | `viewer` | Read-only access to records, quotes, invoices and tickets |
|`demo@northleap.it` | `owner` | Full write and admin access | 
| Password | `HackClub-Demo-2026!` | Applies to both test accounts |

## Tech stack
- Frontend: Angular 22
- Backend: Java Spring 
- Database: PostgreSQL
- Architecture: Docker

## Requirements

- Docker, Docker Compose. You need a small server, even a small VPS is okay.
- For contributing, you need Java 21, Node (Angular version required is 22) and npm

## Installation

```bash
git clone https://github.com/AlessioFerrari8/crm.git
cd crm
cp backend/.env.example backend/.env
# Fill in backend/.env before starting: DB_PASSWORD (openssl rand -hex 24) and
# JWT_ACCESS_SECRET, JWT_REFRESH_SECRET, JWT_PORTAL_SECRET, MFA_SECRET_KEY, QUOTE_ACCEPT_SECRET
# (openssl rand -base64 32, a different one for each)
docker compose up -d --build
```

| Service | URL |
|---|---|
| Web UI | http://localhost:4200 |
| Rest API | http://localhost:4200/api |
| Swagger | http://localhost:8080/swagger-ui.html (only with `SWAGGER_ENABLED=true`) |

On initial startup, the web UI launches the onboarding wizard to configure the workspace and create the `owner`. 

If you want users to be able to register themselves, set `REGISTRATION_ENABLED=true`.

### Production checklist

- Put a reverse proxy with HTTPS (Caddy, NGINX) in front of port 4200. It must pass `Host`, `X-Forwarded-For` and `X-Forwarded-Proto`, and accept 25 MB uploads. Nothing else has to be reachable: PostgreSQL and the backend only listen on `127.0.0.1`.
- Close port 4200 from outside: Docker publishes it past `ufw`. If the proxy runs on the same machine, change the mapping to `127.0.0.1:4200:80`.
- In `backend/.env` set `FRONTEND_BASE_URL`, `CORS_ALLOWED_ORIGINS` and `PUBLIC_API_URL` to the public address, e.g. `https://crm.example.com`.
- Keep `COOKIE_SECURE=true` and `SWAGGER_ENABLED=false`.
- Complete the onboarding before making the address public, or set `APP_SETUP_TOKEN` in `backend/.env`: without it, whoever opens it first becomes `owner`.
- Keep a copy of `MFA_SECRET_KEY` away from the server: without it the encrypted secrets in a backup are lost.

### Backups and schemas updates

Persistent state is stored in Docker volumes `postgres_data` (DB records) and `uploads_data` (file attachments).

Dump database state:

```bash
docker compose exec postgres-db pg_dump -U postgres crm_db > backup.sql
```

Apply codebase updates:

```bash
git pull && docker compose up -d --build
```

> Warning: Database DDL is updated via Hibernate (ddl-auto=update). Always export a database backup prior to pulling updates.

If your installation was created when `docker-compose.yml` contained `user`/`user`, add to `backend/.env` before updating:

```bash
DB_USERNAME=user
DB_PASSWORD=user
```

and set `PUBLIC_API_URL` to the same value as `FRONTEND_BASE_URL`: the API now lives under its `/api`. If the Google integration is on, `GOOGLE_REDIRECT_URI` moves there too, both in the file and in the Google console. Set `COOKIE_SECURE=false` only if you open the app over plain http from another machine.

The database keeps its volume and its user (use `pg_dump -U user` there). To change the password, run `ALTER USER "user" PASSWORD '...'` in `docker compose exec postgres-db psql -U user crm_db`, then write it in `backend/.env`. Links already sent by email that point to port 8080 stop working from outside.

### Development setup

```bash
# Start local PostgreSQL container
docker compose up -d postgres-db

# Start Spring Boot API - Java 21
cd backend && set -a && . ./.env && set +a && ./gradlew bootRun

# Start Angular app (http://localhost:4200, /api is proxied to port 8080)
cd frontend && npm install && npm start  
```

## Testing

```bash
# Run backend unit and integration tests (requires Docker / Testcontainers)
cd backend  && ./gradlew test     

# Validate frontend build compilation
cd frontend && npx ng build
```
