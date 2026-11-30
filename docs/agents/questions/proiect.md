# Open questions · Proiect: stack, comenzi, livrare, deploy, screenshot

> Topic file. The index is in `../OPEN-QUESTIONS.md`.

## Q-001 · What will this repo hold, and in which stack?
- **Status:** answered
- **Answer:** Proiectul P21 din catalogul Web Avansat (docs/brief.md): facturare + export e-Factura (UBL 2.1, RO_CIUS) pentru clientul real Aura Logistic SRL. Stack: Java 21 + Spring Boot, PostgreSQL, Flyway, OpenAPI, React + TypeScript (Alexandru Cerghezan, 19.11.2026; D-002).
- **Blocks:** AGENTS.md sections 1–3, CONTEXT.md terms, ARCHITECTURE.md.
- **Who answers:** Alexandru Cerghezan

## Q-002 · Which build, run and test commands does the project use?
- **Status:** answered
- **Answer:** `cp .env.example .env` (o dată, cu parola completată); rulare: `docker compose up --build` (frontend http://localhost:8090, backend http://localhost:8081); build: `docker compose build`; teste: `docker compose --profile test run --rm backend-test` (`mvn -B verify` pe `db-test`); frontend-ul nu are încă teste (Alexandru Cerghezan, 19.11.2026, planul „Scheletul proiectului”; D-023).
- **Blocks:** AGENTS.md sections 2 and 6 (definition of done).
- **Who answers:** Alexandru Cerghezan (after Q-001)

## Q-003 · How is work released or handed in?
- **Status:** open
- **Blocks:** AGENTS.md section 5 (branches, tags, delivery).
- **Who answers:** Alexandru Cerghezan
- **Confirmed:** 2026-11-26

## Q-021 · Unde rulează deploy-ul live HTTPS
- **Status:** answered
- **Answer:** Pe o mașină virtuală Azure (Ubuntu 24.04, Standard B2ts_v2, Spain Central), la adresa `https://p21-facturare.spaincentral.cloudapp.azure.com`: Caddy în fața nginx, cu certificat automat Let's Encrypt; imaginile construite în CI și publicate în ghcr.io; deploy manual (Alexandru Cerghezan, 30.11.2026, planul „Deploy pe mașina virtuală Azure”). Decizia: D-053. Răspunsul anterior (Render, planul gratuit, 26.11.2026, D-044) e înlocuit.
- **Context:** Cerințele comune cer deploy live cu HTTPS. Nu s-a stabilit pe ce server sau serviciu, cu ce domeniu și cum se obține certificatul HTTPS.
- **Blocks:** Deploy-ul live; AGENTS.md §5.
- **Who answers:** Alexandru Cerghezan
- **Source:** docs/brief.md (cerințe comune); interviul cu Alexandru Cerghezan, 19.11.2026
- **Confirmed:** 2026-11-30

## Q-022 · Cum facem screenshot-urile aplicației
- **Status:** investigating
- **Context:** Procedura de design cere screenshot-uri light și dark pentru fiecare ecran schimbat (DESIGN.md → Procedure). Încă nu există cod de UI și nici o comandă de screenshot. Pe host nu se instalează unelte native (D-001), deci comanda va rula probabil într-un container (de ex. Playwright în Docker), dar nu e stabilită.
- **Proposed answer:** Playwright în Docker (`mcr.microsoft.com/playwright:v1.58.0-noble`, cu `playwright@1.58.0` instalat în container), pe aplicația pornită cu `docker compose up`, cu un cont de test local; contextele `colorScheme` light/dark și lățimile 1280 și 360 px. Așa s-au făcut capturile DS-p21-invoice-* pe 30.11.2026 (scriptul a stat în afara repo-ului). Rămâne de stabilit: scriptul în repo, contul folosit și comanda din AGENTS.md §2.
- **Blocks:** AGENTS.md §2 (comanda de screenshot) și §6 (Definition of Done pentru UI).
- **Who answers:** Alexandru Cerghezan
- **Source:** setup-ul de design, 19.11.2026
- **Confirmed:** 2026-11-30

## Q-035 · CSP complet pentru aplicație
- **Status:** open
- **Context:** D-024 pune în nginx doar `X-Content-Type-Options`, `X-Frame-Options` și `Referrer-Policy`. Un `Content-Security-Policy` complet (surse permise pentru scripturi, stiluri, imagini, `connect-src`, `form-action`) lipsește. Contează odată cu formularele de facturare (DS-p21-invoice-form), care trimit date spre `/api`.
- **Blocks:** Headerele de securitate pentru formularele de facturare; o eventuală extindere a D-024.
- **Who answers:** Alexandru Cerghezan
- **Source:** review-ul PR #1 (Security), 19.11.2026; owner-ul a amânat CSP-ul
- **Confirmed:** 2026-11-25

## Q-038 · Utilizatorul Postgres al aplicației în producție
- **Status:** answered
- **Answer:** Pe serverul propriu (D-053), Flyway rulează cu rolul proprietar `p21_owner` (fără superuser), iar aplicația se conectează cu un rol separat, `p21_app`, doar cu SELECT/INSERT/UPDATE/DELETE, plus `REVOKE TEMP` (Alexandru Cerghezan, 30.11.2026, planul „Deploy pe mașina virtuală Azure”). Rolurile le creează `deploy/db-init/10-roles.sh` la prima inițializare a bazei; drepturile le dă `db/prod/afterMigrate.sql` după fiecare migrare; `ProdRolesIT` verifică că `p21_app` nu poate opri trigger-ele, înlocui funcțiile, crea tabele (nici temporare), goli tabele sau atinge istoricul Flyway. Ambele condiții de deploy sunt îndeplinite. Decizia: D-054.
- **Context:** Trigger-ele de immutabilitate (facturile emise, chitanțele, D-033) și de numerotare pot fi ocolite de un superuser cu `set session_replication_role = replica`, iar proprietarul tabelelor le poate dezactiva (`ALTER TABLE ... DISABLE TRIGGER`) sau înlocui (`CREATE OR REPLACE FUNCTION`). Local și în teste, aplicația se conectează cu `POSTGRES_USER`, care în imaginea Docker este superuser. În producție, aplicația trebuie să folosească un utilizator Postgres fără superuser și fără drept de proprietar pe tabele. Ce utilizator, cu ce drepturi (SELECT/INSERT/UPDATE/DELETE pe tabele, fără TRUNCATE), cine rulează migrările Flyway (un utilizator separat, proprietar al schemei?) și unde se creează (script de inițializare, migrare)?
- **Condiții de deploy** (review-ul de securitate al PR #2, 25.11.2026; cerute de Alexandru Cerghezan):
  1. `REVOKE TEMP ON DATABASE <baza> FROM PUBLIC`: utilizatorul aplicației nu poate crea tabele temporare. Funcțiile au deja `search_path` fixat cu `pg_temp` ultimul, deci un tabel temporar numit `invoice` nu mai ocolește blocarea; revocarea e a doua barieră.
  2. Seed-ul nu rulează în producție: `SPRING_FLYWAY_LOCATIONS` doar `classpath:db/migration`, fără `db/seed`. Compose-ul de acum încarcă seed-ul și pe serviciul `backend`; la deploy, seed-ul ar crea conturile de test `admin`/`operator`/`contabil` și factura S1 (Aa0060), care nu se mai poate șterge și ocupă numerotarea reală a clientului.
- **Blocks:** Deploy-ul live (Q-021); garanția că factura emisă nu se modifică nici prin SQL direct în producție.
- **Who answers:** Alexandru Cerghezan
- **Source:** raportul de build „Schema bazei de date”, 25.11.2026 (observație); review-ul de securitate al PR #2, 25.11.2026 (punctele 1 și 8)
- **Confirmed:** 2026-11-30

## Q-044 · Documentarea OpenAPI a API-ului
- **Status:** answered
- **Answer:** springdoc-openapi 3.2.0 (construit pe Spring Boot 4.1.2): specificația la `/api/docs`, Swagger UI la `/api/docs/ui`, doar pentru Admin, în toate mediile; „Try it out” trimite tokenul CSRF (Alexandru Cerghezan, 25.11.2026). Decizia: D-043.
- **Context:** D-002 cere API REST documentat cu OpenAPI, dar niciun endpoint nu e documentat încă (`/api/health` și rutele de autentificare, C-001). Varianta aleasă: springdoc, într-un plan separat, imediat după planul de autentificare; de verificat compatibilitatea cu Spring Boot 4.1 și dacă documentația e publică sau cere login.
- **Blocks:** D-002 (partea de OpenAPI).
- **Who answers:** Alexandru Cerghezan
- **Source:** planul „Autentificare și autorizare”, 25.11.2026

## Q-049 · Copia backup-ului bazei în afara serverului
- **Status:** open
- **Context:** D-053 face backup zilnic cu `pg_dump` pe server (`/var/backups/p21`, ultimele 7). Backup-urile stau pe același disc ca baza: dacă se pierde disc-ul sau VM-ul, se pierd și ele, cu tot cu facturile emise. Unde se copiază (de ex. Azure Blob Storage, PC-ul owner-ului, alt furnizor), cât de des, cât timp se păstrează și dacă se criptează?
- **Blocks:** Recuperarea datelor după pierderea serverului.
- **Who answers:** Alexandru Cerghezan
- **Source:** planul „Deploy pe mașina virtuală Azure”, 30.11.2026 (cerut de Alexandru Cerghezan)
