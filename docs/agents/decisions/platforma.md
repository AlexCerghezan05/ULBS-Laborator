# Decisions · Platformă: Docker, stack, firmă, roluri

> Topic file. The index is in `../DECISIONS.md`.

## D-001 · Servers and databases run in Docker
- **Status:** approved
- **Date:** 2026-11-05
- **Rule:** Every server, database or backend service runs in a Docker container (Dockerfile or docker-compose.yml). Never install one natively on the host.
- **Why:** The owner installed Docker for this purpose and asked for all server work to go through it.
- **Rejected:** Native installs on Windows.
- **Evidence:** owner instruction, 2026-11-05; Docker 29.9.2 present on the host.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## D-002 · Stack: Java 21 + Spring Boot, PostgreSQL, React + TypeScript
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Backend Java 21 + Spring Boot; PostgreSQL cu migrări Flyway; API REST documentat cu OpenAPI; frontend React + TypeScript. Schematron-ul RO_CIUS rulează în Java (ph-schematron sau Saxon), în CI. Totul în Docker (D-001).
- **Why:** Schematron-ul RO_CIUS este XSLT 2.0 și rulează nativ în Java; `BigDecimal` și job-urile programate sunt incluse în platformă.
- **Rejected:** Node.js + NestJS, Python + Django (ambele ar cere un pas Saxon separat în CI).
- **Evidence:** interviul de scope, 19.11.2026 (întrebarea 10); Q-001.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-003 · O singură firmă furnizor pe instalare
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Aplicația servește o singură firmă furnizor. Datele firmei sunt o singură înregistrare, editată de Admin. Fără multi-tenant.
- **Why:** Clientul real este o singură firmă (Aura Logistic SRL).
- **Rejected:** Multi-tenant (mai multe firme furnizor, date separate pe firmă).
- **Evidence:** interviul de scope, 19.11.2026 (întrebarea 7); INTERVIEW.md.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-012 · Roluri: Admin, Operator, Contabil, cu drepturile pe ecrane
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Trei roluri, verificate pe server. Clientul are cont de Admin.
  - Admin: tot (setări firmă, serii, utilizatori, șablonul și regula reminder-elor, rapoarte, cursuri BNR și tot ce poate Operatorul).
  - Operator: clienți, produse/servicii, facturi, proforme, storno, încasări, chitanțe, export XML; trimite manual un reminder pe o factură restantă; citește istoricul reminder-elor și cursurile BNR. Nu vede rapoartele.
  - Contabil: doar citire (clienți, produse, facturi, încasări, sold per client, cursuri BNR, istoricul reminder-elor), rapoarte și export (CSV/XLSX, PDF, XML).
  - Detaliul pe fiecare ecran: `docs/design/registry.yaml` → `roles`.
- **Why:** Fișa cere emitent / contabil / admin; „emitent” este termen de evitat în CONTEXT.md, deci rolul se numește Operator. Lista ecranelor din 19.11.2026 a stabilit ce vede fiecare rol.
- **Rejected:** Păstrarea numelui „emitent” pentru rol; Operator cu acces la rapoarte; reminder-e configurabile de Operator.
- **Evidence:** interviul de scope, 19.11.2026 (întrebarea 6); aprobarea listei de ecrane, 19.11.2026; `docs/design/registry.yaml`; INTERVIEW.md; CONTEXT.md.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-023 · Build și rulare: Maven, testele în profilul `test` din Compose, frontend în nginx
- **Status:** superseded-by D-040
- **Date:** 2026-11-19
- **Rule:** Backend-ul se construiește cu Maven. Testele rulează în profilul `test` din `docker-compose.yml`: un container Maven rulează `mvn -B verify` pe un Postgres separat (`db-test`, date în tmpfs); aceeași comandă local și în CI. Frontend-ul se construiește cu Vite și e servit de nginx, care trimite `/api` spre backend.
- **Why:** Pe host nu se instalează Java sau Node (D-001); o comandă identică local și în CI, fără acces la socket-ul Docker; nginx seamănă cu ce va rula la deploy.
- **Rejected:** Gradle; Testcontainers; serverul de dezvoltare Vite în Compose (singur sau ca profil `dev`).
- **Evidence:** planul „Scheletul proiectului”, aprobat 19.11.2026 (întrebările Build Java, DB în teste, Frontend).
- **Source:** user · confidence high

## D-024 · Securitate de bază: nginx, Docker, CI, fără indexare
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:**
  - nginx: `server_tokens off`; pe toate răspunsurile `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`.
  - Aplicația nu se indexează: `<meta name="robots" content="noindex, nofollow">` în `index.html`, `X-Robots-Tag: noindex, nofollow` din nginx și `robots.txt` cu `Disallow: /`.
  - Backend-ul rulează în container ca utilizator non-root.
  - Local, porturile publicate de Compose sunt legate doar la `127.0.0.1`.
  - CI: `permissions: contents: read`; acțiunile GitHub sunt fixate pe SHA de commit, cu tagul în comentariu.
- **Why:** Aplicația e internă, cu autentificare (D-012). Review-ul de securitate și SEO/GEO al PR #1 a găsit aceste lipsuri.
- **Rejected:** none recorded.
- **Evidence:** review-ul PR #1 cu trei sub-agenți (Performance, Security, SEO & GEO), 19.11.2026; aprobarea owner-ului, 19.11.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-26

## D-029 · Un utilizator are un singur rol
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Fiecare utilizator are exact unul din rolurile Admin, Operator, Contabil (D-012), în coloana `app_user.role`.
- **Why:** Admin-ul include deja tot ce poate Operatorul; nu e nevoie de roluri combinate.
- **Rejected:** Mai multe roluri pe utilizator.
- **Evidence:** planul „Schema bazei de date”, aprobat 25.11.2026 (A3); `V2__company_users.sql`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-040 · Build și rulare: Maven și Vitest în profilul `test` din Compose, frontend în nginx
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Backend-ul se construiește cu Maven. Testele rulează în profilul `test` din `docker-compose.yml`: `backend-test` (container Maven) rulează `mvn -B verify` pe un Postgres separat (`db-test`, date în tmpfs); `frontend-test` (container Node) rulează `npm ci` și `vitest run`. Aceleași comenzi local și în CI. Frontend-ul se construiește cu Vite și e servit de nginx, care trimite `/api` spre backend.
- **Why:** Ca D-023, plus testele de frontend cerute de planul de autentificare (redirectul sigur, D-034), fără Node pe host (D-001).
- **Rejected:** Gradle; Testcontainers; serverul de dezvoltare Vite în Compose; verificarea frontend-ului doar de mână.
- **Evidence:** planul „Autentificare și autorizare”, aprobat de Alexandru Cerghezan, 25.11.2026 (D-023 → superseded-by D-040).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-043 · Documentația API e la /api/docs, doar pentru Admin
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Specificația OpenAPI (springdoc) e la `GET /api/docs` și Swagger UI la `/api/docs/ui`, sub `/api/`, unde nginx trimite deja cererile la backend. Accesul e doar pentru rolul Admin, în toate mediile, inclusiv în producție: fără sesiune 401 `UNAUTHENTICATED`, alt rol 403 `FORBIDDEN` (C-001). Regula stă în `SecurityConfig`, pentru că rutele springdoc nu sunt controllerele aplicației. „Try it out” trimite `X-XSRF-TOKEN` din cookie-ul `XSRF-TOKEN` (`springdoc.swagger-ui.csrf.enabled=true`, D-039).
- **Why:** D-002 cere API documentat cu OpenAPI, dar API-ul nu trebuie expus public: aplicația e internă (D-024).
- **Rejected:** documentație publică; documentația dezactivată în producție; un `API.md` scris de mână (nu mai e nevoie: springdoc 3.2.0 e compatibil cu Boot 4.1).
- **Evidence:** planul „Documentația API cu OpenAPI (Q-044)”, aprobat de Alexandru Cerghezan, 25.11.2026; `backend/src/main/java/ro/ulbs/p21/auth/SecurityConfig.java`; `backend/src/test/java/ro/ulbs/p21/docs/ApiDocsIT.java`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-044 · Deploy pe Render, planul gratuit, din render.yaml
- **Status:** superseded-by D-053
- **Date:** 2026-11-26
- **Rule:**
  - `render.yaml` (Blueprint, `frankfurt`): `p21-db` (Postgres 18 Free), `p21-backend` și `p21-frontend` (Docker web services Free, din `backend/Dockerfile` și `frontend/Dockerfile`).
  - Browserul vede doar adresa frontend-ului. nginx trimite `/api/` la adresa publică HTTPS a backend-ului, din `P21_BACKEND_URL` (șablon `frontend/nginx.conf.template`, implicit `http://backend:8080` pentru Compose). Trimite `Host` al backend-ului, `X-Forwarded-Host` al frontend-ului și `X-Forwarded-Proto` primit de la Render. Certificatul backend-ului se verifică.
  - Backend-ul citește `X-Forwarded-*` (`server.forward-headers-strategy=framework`), deci cookie-urile `JSESSIONID` și `XSRF-TOKEN` sunt `Secure`, fără `Domain` (D-039).
  - Setările doar pentru Render stau în `render.yaml`: URL-ul JDBC compus din `fromDatabase`, `SPRING_FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/prod` (fără `db/seed`), limitele JVM (`-Xmx200m`, SerialGC, C1), pool-ul Hikari de 5 conexiuni, 20 de fire Tomcat. Health check-ul backend-ului e `/api/health`, al frontend-ului `/`.
  - Deploy-ul se face doar la go-ul owner-ului; pașii sunt în `docs/deploy.md`.
- **Why:** Răspunsul la Q-021: HTTPS gratuit, fără card, cu Docker (D-001). Serviciile gratuite nu primesc trafic pe rețeaua privată, deci nginx folosește adresa publică a backend-ului.
- **Rejected:** Adresa backend-ului scrisă în cod; două origini (CORS și cookie-uri cross-site); rețeaua privată Render (nu e disponibilă pe planul gratuit); seed-ul de test în producție.
- **Evidence:** planul „Deploy pe Render, plan gratuit”, aprobat de Alexandru Cerghezan, 26.11.2026; documentația Render (free, blueprint-spec, postgresql), citită 26.11.2026; `render.yaml`; `ForwardedHeadersIT.java`; memoria măsurată: `docs/deploy.md`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-26

## D-053 · Deploy pe mașina virtuală Azure: Caddy, imagini din ghcr.io, deploy manual
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:**
  - Serverul: VM Azure, Ubuntu 24.04, Standard B2ts_v2 (2 vCPU, 1 GB RAM) + 2 GB swap, Spain Central; adresa `p21-facturare.spaincentral.cloudapp.azure.com`. Pe server: Docker Engine și pluginul compose (D-001), log-urile containerelor rotite (10 MB × 3), actualizări automate de securitate fără repornire automată.
  - `deploy/docker-compose.prod.yml`: `caddy` → `frontend` (nginx, D-024) → `backend` → `db`. Doar Caddy publică porturi (80 și 443); baza și backend-ul nu sunt accesibile din internet. Caddy termină HTTPS-ul cu certificat automat pentru adresa DNS, trimite `X-Forwarded-*`, pune HSTS (un an) și scoate headerul `Server`.
  - Imaginile nu se construiesc pe server. Job-ul `publish` din `ci.yml` le construiește după ce trec testele și ledger-lint, pe `main` sau pornit de mână, și le publică în ghcr.io (`ulbs-laborator-backend`, `ulbs-laborator-frontend`), cu tag doar pe SHA-ul commit-ului. Pachetele sunt publice; doar acest job are `packages: write`.
  - Deploy-ul e manual, doar la go-ul owner-ului: `deploy/deploy.sh <sha>`. Rollback: același script, cu SHA-ul vechi.
  - Secretele stau doar în `/opt/p21/.env` (600), scris de `deploy/make-env.sh`, rulat de owner: parolele bazei generate, conturile doar ca hash (D-046). Nu intră în repo și agentul nu le vede.
  - Limitele de memorie și ale JVM-ului sunt măsurate (`docs/deploy.md`). Compose-ul local nu se schimbă.
  - Backup zilnic cu `pg_dump`, la 03:00 ora României (`p21-backup.timer`), în `/var/backups/p21`; se păstrează ultimele 7.
- **Why:** Cererea owner-ului: Render (planul gratuit) avea baza care expiră la 30 de zile, fără backup, servicii care adorm și 0,1 CPU. Pe 1 GB RAM Maven nu încape, deci imaginile vin gata construite.
- **Rejected:** Build pe server; Render; acțiunile `docker/*` în CI (docker din runner ajunge, fără acțiuni de fixat pe SHA); tagul `latest`; pachete private cu token pe server; repornirea automată după actualizări.
- **Evidence:** planul „Deploy pe mașina virtuală Azure”, aprobat de Alexandru Cerghezan, 30.11.2026, cu HSTS și rotirea log-urilor; `deploy/`; `docs/deploy.md` (memoria măsurată, 30.11.2026).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-054 · În producție migrările rulează ca proprietar, aplicația ca rol doar cu DML
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:**
  - Rolurile le creează `deploy/db-init/10-roles.sh` la prima inițializare a bazei, ambele fără superuser, CREATEROLE sau CREATEDB:
    - `p21_owner` e proprietarul bazei `p21` și rulează migrările Flyway (`SPRING_FLYWAY_USER`/`PASSWORD`);
    - aplicația se conectează ca `p21_app` (`SPRING_DATASOURCE_*`).
  - Drepturile lui `p21_app` le dă `db/prod/afterMigrate.sql` (callback Flyway, după fiecare migrare, ca proprietar; placeholder-ul `app_role` = `spring.datasource.username`):
    - SELECT/INSERT/UPDATE/DELETE pe tabele și USAGE/SELECT pe secvențe;
    - nimic pe `flyway_schema_history`;
    - `REVOKE TEMP ON DATABASE` și `REVOKE CREATE ON SCHEMA public` de la PUBLIC.
  - Callback-ul pică dacă rolul aplicației lipsește, nu există sau e proprietarul ori are drepturi de administrare.
  - `p21_app` nu poate opri trigger-ele, înlocui funcțiile, crea tabele (nici temporare), goli tabele (TRUNCATE) sau seta `session_replication_role` (`ProdRolesIT`).
- **Why:** Răspunsul owner-ului la Q-038: trigger-ele de imutabilitate și numerotare (D-033, D-005) trebuie să reziste și cu parola aplicației sau cu controlul aplicației (de ex. SQL injection). Proprietarul tabelelor le-ar putea opri.
- **Rejected:** Aplicația ca proprietar al bazei (regula de pe Render, D-044); drepturile date doar din scriptul de inițializare (nu se testează în CI și nu acoperă tabelele din migrările noi).
- **Evidence:** planul „Deploy pe mașina virtuală Azure”, aprobat de Alexandru Cerghezan, 30.11.2026; `backend/src/test/java/ro/ulbs/p21/db/ProdRolesIT.java`; `deploy/check.sql`, rulat pe stiva de producție locală, 30.11.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30
