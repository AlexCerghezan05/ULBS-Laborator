# Architecture — ULBS-Laborator

<!-- graffino-agentic:begin v1 -->
> How this repo is built, generated from the code at backfill and kept current by
> whoever changes the structure. The code wins: when this page is wrong, fix it.
<!-- graffino-agentic:end -->

## Overview
Scheletul (2026-11-19): un backend Spring Boot, un frontend React servit de nginx și
PostgreSQL, toate în Docker Compose (D-001, D-002, D-040). Funcții de business: încă
niciuna în API. Autentificarea (2026-11-25): login, sesiune pe server și roluri verificate pe
server (D-012, D-034–D-041, C-001); frontend-ul are DS-p21-login și cadrul DS-p21-app-shell. Schema bazei de date (2026-11-25, V1–V7 și
seed-ul) acoperă firma, utilizatorii, clienții, produsele, seriile, facturile, încasările,
chitanțele, cursurile BNR și reminder-ele; regulile de integritate stau în baza de date
(PATTERN-002).

## Parts
| Part | Path | Responsibility | Talks to |
|---|---|---|---|
| backend | `backend/` | API REST (Java 21, Spring Boot 4.1, Maven); rulează migrările Flyway la pornire | db |
| frontend | `frontend/` | UI React + TypeScript (Vite, react-router), servit de nginx; `/api/` trimis spre backend; rutele protejate cer `GET /api/me` (`src/auth.tsx`) | backend (prin nginx) |
| db | `docker-compose.yml` → `db` | PostgreSQL 18, volumul `db-data` | — |
| teste | `docker-compose.yml` → profilul `test` | `backend-test` rulează `mvn -B verify` pe `db-test` (tmpfs); `frontend-test` rulează `npm ci` și `vitest run` (D-040) | db-test |
| CI | `.github/workflows/ci.yml` | la fiecare push: testele backend și frontend (aceleași comenzi) și ledger-lint | — |

## Data flow
Browser → nginx (`frontend`, port 8090 pe host) → `/api/*` → `backend:8080` → PostgreSQL (`db`).
Autentificarea (C-001): `GET /api/csrf` pune cookie-ul `XSRF-TOKEN`; `POST /api/login` creează sesiunea (cookie `JSESSIONID`, HttpOnly, SameSite=Lax);
fiecare pagină protejată cere `GET /api/me`; un 401 trimite la `/login?next=…` (D-034). Fiecare cerere autentificată verifică `app_user.active` (D-041).

## State and storage
| What | Where | Owner | Notes |
|---|---|---|---|
| Cotele de TVA | tabelul `vat_rate` | migrarea `V1__vat_rate.sql` | D-020: o cotă nouă = o migrare nouă; motivul de scutire lipsește (Q-034) |
| Firma, utilizatorii | `company` (un rând, D-003), `app_user` (D-012, D-029) | `V2__company_users.sql`, `V10__line_gross_amounts.sql` | `rounding_rule` implicit `GROSS` (D-052) |
| Clienți, produse | `client` (PJ/PFA/PF), `product` | `V3__clients_products.sql` | D-010, D-019, D-021, D-022, D-032 |
| Serii și numerotare | `series` (cu `numbering`: CONTOR sau EXTERN), `series_counter`, funcțiile `allocate_number` și `assign_document_number` | `V4__series_numbering.sql`, `V9__external_series.sql` | D-048: la CONTOR numărul îl pune trigger-ul la INSERT; contor pe (serie, an), lock pe rând până la commit, fără goluri și fără duplicate; contorul se schimbă doar din trigger. La EXTERN (doar facturi) numărul vine de pe factura platformei, unic în serie (`invoice_external_number_unique`), fără contor și fără storno. Seria folosită nu-și mai schimbă numele, formatul sau numerotarea |
| Facturi, storno, proforme | `invoice`, `invoice_line`, `invoice_vat_summary`, `invoice_legal_note` | `V5__invoices.sql`, `V10__line_gross_amounts.sql` | Linia păstrează prețul cu TVA și TVA-ul ei (D-052); Copii la emitere, inclusiv procentul și categoria TVA (D-027); trigger-ele blochează orice schimbare pe FACTURA/STORNO după tranzacția care le-a creat; storno pe același client și aceeași monedă; tranzacția de emitere: PATTERN-003 |
| Încasări, chitanțe | `payment`, `receipt` | `V6__payments_receipts.sql` | D-028; chitanța doar pe numerar; chitanța și încasarea ei nemodificabile (D-033) |
| Cursuri BNR, reminder-e | `bnr_rate`, `reminder_settings` (un rând), `reminder_log` | `V7__bnr_reminders.sql` | Valorile reminder-elor: Q-019 |
| Seed local | firma și clienții S1–S5, 3 utilizatori de test, seriile `Aa` și `Bolt` (EXTERN), facturile S1–S5 | `db/seed/R__seed.sql` (repetabilă, idempotentă) | Încărcat doar prin `SPRING_FLYWAY_LOCATIONS` din Compose; S1–S4 își importă numerele și contorul 68 cu trigger-ele oprite (superuser), S5 trece prin trigger; nu rulează pe Render (D-044) |
| Pornirea producției | firma și clienții S1–S5, seriile `Aa` (factură, chitanță) și `Bolt` (EXTERN), S1–S5, încasările și chitanțele Aa 0020 (S2) și Aa 0021 (S1), contoarele 68 și 21, conturile din variabile secrete | `db/prod/R__prod_start.sql` (repetabilă, idempotentă) | D-051, D-046; doar pe Render; rulează ca proprietar, fără superuser (trigger-ele oprite doar în tranzacția ei); PATTERN-008 |
| Sesiunile | memoria backend-ului (Tomcat), 30 de minute de inactivitate | Spring Security | D-039: o repornire a backend-ului închide toate sesiunile |
| Încercările greșite de login | `app_user.failed_login_count`, `app_user.locked_until` | `V8__login_lockout.sql`, `LoginService` | D-036–D-038: pe cont; la a 5-a, blocare 15 minute și numărătoarea la 0 |
| Istoricul migrărilor | `flyway_schema_history` | Flyway | — |

Banii și cantitățile sunt `numeric` fără scale fix, cu `CHECK (scale(x) <= n)` (D-031).
Toate funcțiile au `search_path = pg_catalog, public, pg_temp`; TRUNCATE e refuzat pe tabelele cu documente și pe contor. Utilizatorul Postgres din producție: cel dat de Render, proprietarul bazei (Q-038, investigating).

## Configuration
| Name | Where set | Used by | Notes |
|---|---|---|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | `.env` (din `.env.example`, nu intră în git) | `db`, `db-test`, `backend`, `backend-test` | obligatorii: fără ele Compose se oprește |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | `docker-compose.yml`, din variabilele de mai sus | backend | — |
| `SPRING_FLYWAY_LOCATIONS` | `docker-compose.yml` (`x-seed-env`); `render.yaml` | backend, backend-test | local `db/migration` + `db/seed`; pe Render `db/migration` + `db/prod` |
| `P21_COOKIE_SECURE` | `docker-compose.yml` (`backend`: `false`) | backend (`server.servlet.session.cookie.secure`) | D-039: implicit `true`; `false` doar local, pe http://localhost |
| `P21_SEED_PASSWORD_HASH` | `.env` (opțional) | seed-ul, ca placeholder Flyway `seed_password_hash` | hash BCrypt, între ghilimele simple; gol = conturi de test fără login |
| `P21_ADMIN_USERNAME`, `P21_ADMIN_PASSWORD_HASH`; opționale `P21_OPERATOR_USERNAME`/`_PASSWORD_HASH`, `P21_CONTABIL_USERNAME`/`_PASSWORD_HASH` | Render, variabile secrete (`sync: false`) | `db/prod`, ca placeholder-e Flyway | D-046: doar hash BCrypt; Admin obligatoriu |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | `render.yaml` (`fromDatabase`) | `SPRING_DATASOURCE_URL` pe Render (`jdbc:postgresql://${DB_HOST}:${DB_PORT}/${DB_NAME}`, rezolvat de Spring) | D-044 |
| `JAVA_TOOL_OPTIONS`, `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE`, `SERVER_TOMCAT_THREADS_MAX` | `render.yaml` | backend | D-044: 512 MB pe planul gratuit; local nesetate |
| `P21_BACKEND_URL` | `frontend/Dockerfile` (implicit `http://backend:8080`); Render, `sync: false` | `frontend/nginx.conf.template` | D-044: adresa publică HTTPS a backend-ului pe Render |
<!-- names only, never values -->

## Build, deploy, runtime
Comenzile: AGENTS.md §2 (D-040). Imaginile: `backend/Dockerfile` (Maven → JRE 21),
`frontend/Dockerfile` (Node → nginx, cu șablonul `nginx.conf.template`). Deploy: Render, planul gratuit, din `render.yaml` (D-044); pașii, verificările și riscurile: `docs/deploy.md`.

## Boundaries
- API-ul de autentificare și `GET /api/health`: C-001. Publice doar `/api/health`, `GET /api/csrf`, `POST /api/login`; restul cer sesiune, iar fiecare rută are `@PreAuthorize` cu un nivel din `Access` (D-012, PATTERN-004).
