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
# Generate secure random strings for secrets in backend/.env: openssl rand -base64 32 
docker compose up -d --build
```

| Service | URL |
|---|---|
| Web UI | http://localhost:4200 |
| Rest API | http://localhost:8080 |
| Swagger | http://localhost:8080/swagger-ui.html |

On initial startup, the web UI launches the onboarding wizard to configure the workspace and create the `owner`. 

If you want users to be able to register themselves, set `REGISTRATION_ENABLED=true`. If you host the application behind a reverse proxy (Caddy, NGINX), configure `CORS_ALLOWED_ORIGINS` inside `docker-compose.yml`.

### Backups and schemas updates

Persistent state is stored in Docker volumes `postgres_data` (DB records) and `uploads_data` (file attachments).

Dump database state:

```bash
docker compose exec postgres-db pg_dump -U user crm_db > backup.sql
```

Apply codebase updates:

```bash
git pull && docker compose up -d --build
```

> Warning: Database DDL is updated via Hibernate (ddl-auto=update). Always export a database backup prior to pulling updates.


### Development setup

```bash
# Start local PostgreSQL container
docker compose up -d postgres-db

# Start Spring Boot API - Java 21
cd backend  && ./gradlew bootRun  

# Start Angular app 
cd frontend && npm install && npm start  
```

## Testing

```bash
# Run backend unit and integration tests (requires Docker / Testcontainers)
cd backend  && ./gradlew test     

# Validate frontend build compilation
cd frontend && npx ng build
```
