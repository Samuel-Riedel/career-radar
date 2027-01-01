# Career Radar

A personal job-search assistant: it collects job offers, filters and classifies them, scores how well each
one fits (0–100 with a transparent breakdown) and shows them in a dashboard for review.

**Nothing is ever sent automatically.** The system prepares everything (the right CV, the conditions, a draft)
and a human confirms every application. It never generates or edits CVs: it only serves fixed PDF files.

Stack: Java 21, Spring Boot 4, plain JDBC + PostgreSQL, and a framework-free HTML/CSS/JS dashboard.

## Features

- **Ingestion and filtering** – blocked domains (and their subdomains) are skipped; cold-sales roles are
  flagged, not hidden. Categories (`DEV`, `IT`, `MOD_OPS`, `CALL_CENTER`, `BACK_OFFICE`) can be switched on and off.
- **Classification** – category, language (ES/EN/CA; Catalan offers use the Spanish CV), work mode, level, contract, weekly hours, salary
  (monthly salaries annualised ×12, never estimated) and technologies.
- **Daily sheet import** – upload a CSV of your own job sheet: preview first (nothing saved), then import through the same filters and score; a queue filter hides or shows those offers
- **Compatibility score** – role 30, technologies 25, level 15, conditions 15, location and language 15.
  Offers scoring 90 or more go straight to the review queue.
- **History is never lost** – offers cannot be deleted and every state change is stored; inserts are
  idempotent (URL and a normalised company + title + portal hash).
- **Automatic search** – three times a day (8:00, 14:00, 20:00 Madrid time) and on demand. Only public or
  official APIs: InfoJobs, Adzuna and Jooble (free developer keys), the Get on Board public API (remote or
  Spain-based offers only), the Feina Activa open-data file (Generalitat de Catalunya) and the public job boards of companies on Greenhouse, Lever and Ashby. It never logs in, never uses candidate accounts, never applies, sends an honest
  User-Agent, waits between requests and stops a source as soon as it answers 429/403. Sites whose
  `robots.txt` forbids automated access (e.g. Tecnoempleo's RSS) and LinkedIn/Indeed are not used.
- **Dashboard** (`http://127.0.0.1:8095/`):
  - review queue with the assigned CV (view / download), hours, contract, channel, draft to copy and a
    confirmed state change;
  - salary analytics (published vs hidden, averages, ranges), contracts and weekly hours;
  - market: which kinds of job, tools, places and contracts the stored ads ask for, by period and category, with what
    the ads leave out counted apart, and new offers per week;
  - junior radar, call probability and the most requested technologies (marked if they are in your stack);
  - conversion funnel and advance / hire rates by company and category;
  - portal account directory (it stores *where* a password is kept, never the password);
  - search sources: what each one found last time, switch on/off, add searches or company boards, run now;
  - settings: own password and API token, users (admins only), active categories, blocked domains and CV status.
- **Several users** – each one has their own offers, states, analytics, portal accounts, searches, active categories
  and CV folder, and never sees anyone else's. A search two users share is requested only once.
- **Login** – every page, CV and API call needs a session or an API token. Passwords are stored as BCrypt hashes
  and tokens as SHA-256 hashes; repeated failures are locked out for 15 minutes.

## Running it

1. Copy `.env.example` to `.env` and fill in the PostgreSQL connection (an existing instance; the app uses its
   own `career_radar` schema). `.env` is git-ignored.
2. Apply the schema once: `psql "$DATABASE_URL" -f db/schema.sql` (idempotent).
3. Put each user's CV PDFs in `./cvs/<username>/` with the exact names listed in `CLAUDE.md` (they are git-ignored and never
   committed).
4. Optional: put free API keys in `.env` (`INFOJOBS_CLIENT_ID`, `INFOJOBS_CLIENT_SECRET`, `ADZUNA_APP_ID`,
   `ADZUNA_APP_KEY`, `JOOBLE_API_KEY`); sources
   without a key are skipped.
5. Create the first admin. It asks for the password without showing it (never pass it as an argument):
   `./mvnw -q package -DskipTests && java -jar target/career-radar-0.1.0-SNAPSHOT.jar --crear-admin=<name>`, or with
   Docker, once the container is up: `docker exec -it career-radar java -jar /app/app.jar --crear-admin=<name>`.
   `--cambiar-clave=<name>` resets a forgotten password.
6. `./mvnw spring-boot:run` and open `http://127.0.0.1:8095/`, or run it in Docker with
   `docker compose up -d --build` (connects to an existing PostgreSQL container's network; see
   `docker-compose.yml`). Scheduled search runs only when `CAREER_RADAR_SEARCH_ENABLED=true`.

The app listens on `127.0.0.1` unless `CAREER_RADAR_HOST` says otherwise. It speaks plain HTTP: keep it on a private
network, or put HTTPS in front and set `CAREER_RADAR_COOKIE_SECURE=true`.

## Development

- `./mvnw test` – the whole suite runs against a temporary embedded PostgreSQL (no Docker, no real database).
- Dashboard preview with **fake** data: `com.careerradar.demo.DemoServer` (test code) starts a throwaway
  PostgreSQL, loads invented offers and serves the dashboard on `http://127.0.0.1:8096/` (it prints the demo user).

## API (short)

Scripts send `Authorization: Bearer cr_...` (create the token in Configuración → Mi cuenta). The browser uses the
session cookie and must send the `XSRF-TOKEN` cookie back as `X-XSRF-TOKEN` in every request that changes data.

| Method | Path | What it does |
|---|---|---|
| GET | `/api/health` | Public: `UP` (200) or `DOWN` (503), for uptime monitors |
| POST | `/api/auth/login`, `/api/auth/logout` | Sign in / out |
| GET / POST | `/api/auth/me`, `/api/auth/cambiar-clave` | Own account; change own password |
| POST / DELETE | `/api/auth/token` | Create or rotate (shown once) / revoke the API token |
| GET/POST/PATCH | `/api/usuarios` | Users, admins only (deactivate, never delete) |
| POST | `/api/ofertas` | Analyse and store an offer (201 created, 200 duplicate or excluded) |
| GET | `/api/ofertas/cola` | Review queue (filters: state, category, cold sales, minimum score) |
| GET | `/api/ofertas/{id}` | Offer detail with score breakdown and history |
| PATCH | `/api/ofertas/{id}/estado` | Change state (recorded in the history) |
| GET | `/api/analytics` | Dashboard figures |
| GET | `/api/market` | What the stored ads ask for (`period`, `category`) |
| GET | `/api/cvs`, `/api/cvs/{file}` | Status of your own CVs; serve one as is |
| GET/POST/PUT | `/api/cuentas-portales` | Portal accounts (no passwords) |
| GET/POST/PATCH | `/api/dominios-bloqueados` | Blocked domains (only admins change them) |
| GET / PUT | `/api/perfil` | Own candidate profile (the one offers are scored with) |
| GET/PATCH | `/api/categorias` | Enable / disable categories |
| GET/POST/PATCH | `/api/search/sources` | Search sources (keyword searches and company boards) |
| GET / POST | `/api/search/status`, `/api/search/run` | Last run; start a run now (202, 409 if one is running) |

Errors use RFC 9457 problem details.
