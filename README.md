# ULBS-Laborator · P21 Facturare + e-Factura

Aplicație de facturare cu export e-Factura (UBL 2.1, RO_CIUS) pentru un client real,
o firmă mică din Sibiu (Aura Logistic SRL, transport alternativ de persoane).
Proiectul P21 din catalogul Web Avansat. Fișa completă: [`docs/brief.md`](docs/brief.md).

> **Predare (01.12.2026):** ce face aplicația, Definition of Done cu dovezile, conturile de demo și
> ce lipsește sunt în [`SUBMISSION.md`](SUBMISSION.md).
> Producție: https://p21-facturare.spaincentral.cloudapp.azure.com

## Documente
| Ce | Unde |
|---|---|
| Predarea | [`SUBMISSION.md`](SUBMISSION.md) |
| Fișa proiectului | [`docs/brief.md`](docs/brief.md) |
| Scope-ul detaliat | [`docs/scope.md`](docs/scope.md) |
| Interviul cu clientul | [`INTERVIEW.md`](INTERVIEW.md) |
| Facturile reale (anonimizate) și de test | [`SAMPLES.md`](SAMPLES.md) |
| Vocabular | [`CONTEXT.md`](CONTEXT.md) |
| Jurnal de lucru cu AI | [`AI_LOG.md`](AI_LOG.md) |
| Registrul (ledger): decizii, pattern-uri, contracte, întrebări | [`DECISIONS.md`](docs/agents/DECISIONS.md), [`PATTERNS.md`](docs/agents/PATTERNS.md), [`CONTRACTS.md`](docs/agents/CONTRACTS.md), [`OPEN-QUESTIONS.md`](docs/agents/OPEN-QUESTIONS.md); ghidul în [`docs/agents/README.md`](docs/agents/README.md) |
| Machete și capturi de ecran | [`docs/design/mocks/`](docs/design/mocks/), [`docs/design/screens/`](docs/design/screens/), registrul ecranelor [`docs/design/registry.yaml`](docs/design/registry.yaml), regulile [`docs/design/DESIGN.md`](docs/design/DESIGN.md) |
| Validarea XML e-Factura (rapoarte locale și ANAF) | [`docs/validation/`](docs/validation/README.md) |
| Deploy în producție | [`docs/deploy.md`](docs/deploy.md) |
| Documentația API (OpenAPI) | cu aplicația pornită și login ca Admin: Swagger UI la http://localhost:8090/api/docs/ui, specificația JSON la http://localhost:8090/api/docs (D-043) |

## Pornire locală
Cer doar Docker Desktop (cu Docker Compose); serverele și baza rulează în containere (D-001).

```bash
# O dată: fișierul de mediu, apoi completați POSTGRES_PASSWORD în .env
cp .env.example .env
# Opțional, ca să vă puteți loga cu conturile de test din seed (admin, operator, contabil):
# puneți în .env hash-ul BCrypt al unei parole alese de voi (comanda e în .env.example)
#   P21_SEED_PASSWORD_HASH='<hash>'
docker compose up --build
```
Frontend: http://localhost:8090 · backend: http://localhost:8081 · `GET /api/health` → `{"status":"UP"}`.
`.env` nu intră în git; în repo nu există nicio parolă.

## Teste
```bash
# Backend: mvn -B verify pe Postgres-ul db-test (unit + *IT, inclusiv validarea XML e-Factura)
docker compose --profile test run --rm backend-test
# Frontend: npm ci + vitest run
docker compose --profile test run --rm frontend-test
# Ledger lint (Python rulează în Docker; din Git Bash):
MSYS_NO_PATHCONV=1 docker run --rm -v "$(pwd -W):/repo" -w /repo python:3.12-slim python3 docs/agents/tools/ledger-lint.py --fix
```
Rapoartele de validare XML se scriu în `backend/target/validation/` (D-057). CI-ul
(`.github/workflows/ci.yml`) rulează testele și ledger-lint la fiecare push; pe `main` publică și
imaginile în ghcr.io.

## Structura repo-ului
| Cale | Ce conține |
|---|---|
| `backend/` | Spring Boot (Maven, Java 21). Codul pe domenii în `src/main/java/ro/ulbs/p21/` (`auth`, `clients`, `products`, `invoices`, `rates`, `docs`, `health`, `web`); migrările Flyway în `src/main/resources/db/migration/` (V1–V14), seed-ul în `db/seed/`, datele de producție în `db/prod/`; testele în `src/test/` |
| `frontend/` | React + TypeScript (Vite): pagini în `src/pages/`, dialoguri în `src/components/`, clientul API în `src/api.ts`; servit de nginx (`nginx.conf.template`) |
| `deploy/` | Producția pe VM-ul Azure (D-053): Compose cu Caddy, scripturile de instalare, deploy și backup |
| `docker-compose.yml` | `db`, `backend`, `frontend`; profilul `test`: `db-test`, `backend-test`, `frontend-test` |
| `docs/` | fișa, scope-ul, interviul, validarea XML, deploy-ul, registrul (`docs/agents/`) și design-ul (`docs/design/`) |
| `samples/` | PDF-urile facturilor reale, anonimizate (S1–S5) |
| `.github/workflows/` | CI |
| `.claude/` | skill-urile `/plan`, `/build` și agenții folosiți la dezvoltare (vezi `AGENTS.md`) |

## Scope

### Intră
- **O singură firmă furnizor** pe instalare; datele ei le editează Admin-ul.
- **Roluri** (auth pe server): Admin (tot), Operator (facturare, încasări, export), Contabil (doar citire, rapoarte, export).
- **Clienți** din România: persoane juridice, PFA, persoane fizice.
- **Serii multiple**, configurabile (tip document + format număr); seed: `Aa`. Număr secvențial fără goluri sau duplicate sub emiteri simultane; proforma nu consumă număr din seria de facturi.
- **Toate regimurile de TVA** din fișă, configurabile: plătitor/neplătitor, TVA la încasare, taxare inversă, scutire, cote multiple pe aceeași factură. Cazurile pe care clientul nu le folosește se testează cu facturi de test, separat de facturile reale.
- Facturi cu discount pe linie, proformă → factură, factură emisă imutabilă, **storno total și parțial** legat de originală.
- **Încasări** parțiale și multiple, sold client, facturi restante, chitanțe.
- **Reminder-e de plată pe email**: Admin-ul configurează șablonul și regula de trimitere (după câte zile de la scadență, la câte zile se repetă); istoric al reminder-elor trimise; buton „Trimite reminder” pe facturile restante. Valorile implicite: după Q-019.
- **Ecrane**: 16, cu ID-uri DS- și roluri, în [`docs/design/registry.yaml`](docs/design/registry.yaml). Machetă aprobată: DS-p21-invoice-form.
- **Facturi în RON, EUR și USD**: la EUR/USD, ultimul curs comunicat de BNR anterior datei emiterii (import zilnic automat; un curs mai vechi decât ziua bancară precedentă e marcat pe factură ca „curs de rezervă”) și echivalentul în RON. Clientul facturează doar în RON, deci facturile în EUR/USD sunt facturi de test (D-008).
- **PDF** după modelul SmartBill al clientului.
- **Export e-Factura** XML UBL 2.1 RO_CIUS, per factură și în lot, validat cu schematron în CI.
- **Rapoarte**: jurnal de vânzări, TVA colectat, raport de încasări; export CSV și XLSX.

### Nu intră
| Ce | De ce |
|---|---|
| Clienți din străinătate | Clientul nu are. |
| Trimiterea directă în SPV | Fișa cere doar export XML; ar cere certificat digital calificat. Rămâne sugestie. |

## Definition of Done (ajustat 25.11.2026)
Față de fișă, un singur punct se schimbă: clientul a dat o singură factură reală (S1), iar
profesorul a confirmat pe 25.11.2026 că e suficientă (Q-018).
- **Factura reală S1 produce XML valid** (raportul validatorului în repo), în locul celor 5 facturi reale.
- Storno-ul, EUR, cotele multiple și persoana fizică se acoperă cu **facturi de test**, marcate clar ca test ([`SAMPLES.md`](SAMPLES.md) → Facturi de test).
- Restul punctelor rămân ca în [`docs/brief.md`](docs/brief.md).

## Stack (D-002)
| Strat | Alegere |
|---|---|
| Backend | Java 21 + Spring Boot |
| Bază de date | PostgreSQL, migrări cu Flyway |
| API | REST, documentat cu OpenAPI |
| Frontend | React + TypeScript |
| Validare RO_CIUS | schematron în Java (ph-schematron sau Saxon), în CI |
| Rulare | Docker / Docker Compose (D-001) |
| CI | GitHub Actions: teste + ledger-lint |

## Variabilele mele
| Variabilă | Valoare | Sursă |
|---|---|---|
| Clientul real | Aura Logistic SRL, Sibiu; plătitor de TVA, fără TVA la încasare | INTERVIEW.md |
| Regim TVA | o singură cotă, 21%; fără taxare inversă, fără scutire | INTERVIEW.md |
| Serii | una singură, `Aa`; număr din 4 cifre (`Aa0060`), resetat anual | INTERVIEW.md; format după 9999: Q-008 |
| Model PDF | PDF-ul SmartBill: aceleași câmpuri, aceeași ordine și zone, fără logo | INTERVIEW.md, S1 |
| Regula de rotunjire | implicit de la prețul cu TVA, pe linie (D-052; Q-007 răspunsă). Variantele pe linie și pe total nu sunt încă implementate la emitere (Q-050) | SAMPLES.md (S1) |
| Rapoartele lunare | jurnal de vânzări și TVA colectat (formular legal standard, Q-020); raport de încasări (coloane: Q-014) | INTERVIEW.md |
