<div align="center">

# CRM

**Open-source, self-hosted CRM built for Italian small businesses. It manages contacts, quotes and invoices with VAT, SDI e-invoicing, tickets and includes a built-in MCP server for AI integrations**

[Live demo](https://crm.alessio.hackclub.app) · [Screenshots](#screenshots) · [Installation](#installation) · [Tech Stack](#tech-stack)

![NorthLeap CRM dashboard](docs/screenshots/dashboard.png)

</div>

## Live demo

Test the deployment with sample data at crm.alessio.hackclub.app:

| Credential | Role | Access level |
|--- | --- | --- |
|`viewer@northleap.it` | `viewer` | Read-only access to records, quotes, invoices and tickets |
|`demo@northleap.it` | `owner` | Full write and admin access | 
| Password | `HackClub-Demo-2026!` | Applies to both test accounts |

> Note: outgoing email is disabled in the demo env.

## Core architecture and features

- **Metadata-driven schemas**: Object types and fields are stored as JSONB metadata (`ObjectType`, `FieldDef`, `Record`). Custom entities or fields require no database schema migrations or backend code changes.
- **Italian invoicing and VAT**: Native handling of quotes, orders, delivery notes (DDT), invoices, VAT rates, and XML generation for SDI / FatturaPA e-invoicing.
- **MCP Server integration**: Built-in MCP endpoint for LLMs and AI agent integrations to query and manipulate CRM entities.
- **Progressive Web app**: Fully installable PWA for desktop and mobile devices 

## Screenshots

| Quote with VAT lines | Full-text search |
|---|---|
| ![Quote](docs/screenshots/quote.png) | ![Search](docs/screenshots/search.png) |

| Customer accepts online | NPS survey |
|---|---|
| ![Accepted](docs/screenshots/quote-accepted.png) | ![NPS](docs/screenshots/nps.png) |

## Tech stack
- Frontend: Angular 22
- Backend: Java Spring
- Db: PostgreSql
- Architecture: Docker

## Installation

A basic server is enough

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

Navigating to the web UI on initial startup launches the onboarding wizard to configure the workspace and create the initial `owner` user. The wizard endpoint automatically locks after first execution.

When hosting behind a reverse proxy (Caddy, NGINX), configure `CORS_ALLOWED_ORIGINS` inside `docker-compose.yml`.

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

Hope you like this project :)