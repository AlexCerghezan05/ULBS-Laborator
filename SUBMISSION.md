# SUBMISSION · P21 Facturare + e-Factura

Predare: 01.12.2026. Student: Alexandru Cerghezan. Proiectul P21 din catalogul Web Avansat
([`docs/brief.md`](docs/brief.md)).

| | |
|---|---|
| Producție (HTTPS) | https://p21-facturare.spaincentral.cloudapp.azure.com |
| Repo | https://github.com/AlexCerghezan05/ULBS-Laborator |
| Pornire locală și teste | [`README.md`](README.md) |
| Deploy, verificări, backup | [`docs/deploy.md`](docs/deploy.md) (D-053) |

## Ce face aplicația
Aplicație de facturare cu export e-Factura (XML UBL 2.1, CIUS-RO) pentru un client real, o firmă mică
din Sibiu (transport alternativ de persoane), care azi facturează în SmartBill.

- **Facturi** în RON: client din catalog sau nou, linii din catalog sau text liber, discount procentual
  pe linie, linie de reducere, TVA calculat de la prețul cu TVA (D-052), mențiunile legale automate,
  număr din serie fără goluri, chiar și la emiteri simultane. Factura emisă nu se mai modifică.
- **Storno** total sau parțial, pe linii și cantități, legat de factura originală (D-059).
- **Încasări** parțiale și multiple, numerar (cu chitanță) sau transfer, fără să depășească restul de
  plată (D-058); **soldul pe client** și statusurile facturilor (plătită, parțial, restantă, stornată).
- **Curs BNR** importat automat în fiecare zi lucrătoare; **facturi în EUR/USD** cu ultimul curs
  comunicat înaintea datei emiterii, „curs de rezervă” marcat și echivalentul în RON (D-008, D-061, D-062).
- **Export e-Factura**: XML pe factură și ZIP pe perioadă, validat în CI (XSD UBL 2.1, CIUS-RO 1.0.9,
  EN 16931 1.3.17) și la validatorul ANAF (D-057).
- **PDF-ul facturii** după aspectul facturii SmartBill a clientului (D-063).
- **Rapoarte CSV** pentru Excel românesc: jurnal de vânzări și încasări (D-064, PATTERN-012); amândouă și într-un singur **fișier Excel (XLSX)**, cu câte o foaie, sumele ca numere și totalurile ca formule (D-073).
- **Clienți și produse**: liste cu căutare (clienți după denumire, CIF sau CNP) și paginare; adăugare și
  editare, cu cifra de control a CIF-ului și a CNP-ului (D-069) și fără dubluri (D-070); pagina clientului
  cu facturile și soldul lui. Editarea nu schimbă facturile emise (D-027); nimic nu se șterge, doar se
  dezactivează și dispare din căutarea din factură (D-071). Contabilul doar citește (D-012).
- **Reminder-e de plată pe email**: „Trimite reminder” pe pagina facturii (Admin, Operator), cu confirmarea
  textului; emailul are seria și numărul, data, termenul, restul de plată în moneda facturii și PDF-ul
  atașat. Jurnalul reminder-elor (manual sau automat, reușit sau eroare) e pe pagina facturii, pentru toate
  rolurile; cel mult un reminder reușit pe zi. Trimiterea e prin SMTP (Gmail, 587, STARTTLS), configurat doar
  în `.env` pe server. Job-ul zilnic (3 zile după termen, apoi la 7 zile, cel mult 3) e oprit implicit (D-072).
- **Utilizatori**: Admin creează conturi, schimbă rolul, dezactivează, deblochează; mereu rămâne un
  Admin activ (D-066); „Parola mea” pentru orice rol (D-067).
- **Comutatorul de temă**: Luminos / Întunecat / Ca sistemul, aplicat înainte de prima afișare (D-068).
- **Roluri** verificate pe server: Admin, Operator, Contabil (D-012); login cu blocare după 5 încercări
  greșite (D-036, D-065); documentația API (OpenAPI) la `/api/docs/ui`, doar pentru Admin (D-043).

## Stack (D-002)
Java 21 + Spring Boot · PostgreSQL + Flyway (15 migrări) · REST + OpenAPI · React + TypeScript (Vite,
servit de nginx) · Docker Compose (D-001) · GitHub Actions (teste, ledger-lint, imagini în ghcr.io) ·
producție pe o mașină virtuală Azure, cu Caddy pentru HTTPS (D-053).

## Definition of Done
Fișa e ajustată într-un singur punct: clientul a dat facturile reale S1–S5, iar cazurile pe care nu le
folosește (storno, EUR, cote multiple) se acoperă cu facturi de test (Q-018, D-047; [`README.md`](README.md)).

### Din fișă
| Punct | Stare | Dovada |
|---|---|---|
| Facturile reale produc XML valid (raportul validatorului în repo) | ✅ | S1–S5: `docs/validation/S1.txt` … `S5.txt` și XML-urile; toate VALID local și `{"stare":"ok"}` la ANAF ([`docs/validation/README.md`](docs/validation/README.md)); în CI: `EFacturaSamplesIT` |
| Numerotarea rezistă la emiteri simultane (test) | ✅ | `NumberingConcurrencyIT`, `InvoiceCommitIT`, `StornoPaymentConcurrencyIT` |
| Facturile emise sunt imutabile (test) | ✅ | `IssuedInvoiceImmutableIT`, `ReceiptImmutableIT`; API-ul nu are PUT/PATCH/DELETE pe facturi (405, C-002) |
| Cursul BNR se importă automat; o factură în EUR are echivalentul corect | ✅ | `BnrImportIT`, `ExchangeRateIT`, `CurrencyInvoiceIT`; `docs/validation/EUR-TEST.txt` (VALID, ANAF ok); ecranul DS-p21-exchange-rates |
| Storno-ul parțial funcționează și se vede în soldul clientului | ✅ | `StornoApiIT`, `StornoLimitIT`, `InvoiceStatusIT`; `docs/validation/STORNO-TEST.txt`, `STORNO-S1.txt`; ecranele DS-p21-storno-form și DS-p21-client-balance |
| Contabilul a văzut PDF-ul și rapoartele; feedback-ul în INTERVIEW.md | ❌ | Nu s-a făcut: contabilul nu a participat și nu avem contactul lui (Q-005). Vezi „Ce lipsește” |

### Cerințe comune din catalog
| Cerință | Stare | Dovada |
|---|---|---|
| API REST documentat | ✅ | OpenAPI la `/api/docs`, Swagger UI la `/api/docs/ui` (Admin); contractele C-001 și C-002 în [`docs/agents/CONTRACTS.md`](docs/agents/CONTRACTS.md); test `ApiDocsIT` |
| PostgreSQL cu migrări și seed real (min. 6 tabele) | ✅ | `backend/src/main/resources/db/migration/` (V1–V15); seed-ul cu S1–S5 și contoarele reale (D-051); `SeedIT` |
| Docker Compose | ✅ | `docker-compose.yml`; producție: `deploy/docker-compose.prod.yml` |
| Min. 2 roluri, auth pe server | ✅ | Admin, Operator, Contabil (D-012); `AuthorizationIT`, `RouteSecurityCoverageIT` (fiecare rută își declară rolurile) |
| Validare pe server | ✅ | 422 `VALIDATION` cu câmpul greșit (PATTERN-009); reguli și în baza de date (PATTERN-002), de ex. `PaymentLimitIT`, `StornoLimitIT` |
| Min. 10 teste (4 pe twist) | ✅ | Backend: 454 de teste (28 unitare, 426 de integrare), frontend: 96 (12 fișiere), la PR-ul cu exportul XLSX. Pe twist (e-Factura, BNR, storno): `EFactura*IT`, `BnrImportIT`, `CurrencyInvoiceIT`, `StornoApiIT` și altele |
| CI pe GitHub Actions cu teste + ledger-lint | ✅ | `.github/workflows/ci.yml`; ultimele rulări pe `main` verzi (merge-ul PR #15, 01.12.2026) |
| Deploy live HTTPS | ✅ | https://p21-facturare.spaincentral.cloudapp.azure.com (`/api/health` → `{"status":"UP"}`, verificat 01.12.2026) |
| README, SUBMISSION.md, AI_LOG.md | ✅ | [`README.md`](README.md), acest fișier, [`AI_LOG.md`](AI_LOG.md) |

### Capturi de ecran
Light și dark, în [`docs/design/screens/`](docs/design/screens/), pentru cele 12 ecrane cu captură:
login, lista facturilor, formularul de factură, pagina facturii, storno, încasări, sold clienți,
rapoarte, cursuri BNR, utilizatori, clienți (lista și pagina clientului), produse. Machetele HTML sunt în [`docs/design/mocks/`](docs/design/mocks/),
registrul ecranelor în [`docs/design/registry.yaml`](docs/design/registry.yaml), regulile în
[`docs/design/DESIGN.md`](docs/design/DESIGN.md). Capturile s-au făcut cu Playwright în Docker; comanda
nu e încă fixată în repo (Q-022).

### Pull request-uri (toate unite în `main`)
| PR | Ce | Unit |
|---|---|---|
| #1 | Scheletul: backend, frontend, Postgres, Flyway, CI | 19.11.2026 |
| #2 | Schema bazei de date, migrările V2–V7, seed-ul S1 | 25.11.2026 |
| #3 | Autentificare și roluri, DS-p21-login, DS-p21-app-shell | 25.11.2026 |
| #4 | Documentația API OpenAPI, doar Admin | 25.11.2026 |
| #5 | Deploy pe Render (înlocuit de #7) | 25.11.2026 |
| #6 | S1–S5, seria externă, linia de reducere | 30.11.2026 |
| #7 | Deploy pe Azure, rolurile Postgres separate | 30.11.2026 |
| #8 | Memoria măsurată pe server | 30.11.2026 |
| #9 | Emiterea facturilor în RON, cap-coadă | 30.11.2026 |
| #10 | Export e-Factura XML și ZIP, validat în CI și la ANAF | 30.11.2026 |
| #11 | Storno, încasări și sold pe client | 30.11.2026 |
| #12 | Curs BNR și facturi în EUR/USD | 30.11.2026 |
| #13 | PDF-ul facturii și rapoartele CSV | 30.11.2026 |
| #14 | PATTERN-012 aprobat | 30.11.2026 |
| #15 | Utilizatori, „Parola mea”, comutatorul de temă | 01.12.2026 |
| #18 | Ecranele Clienți și Produse | 01.12.2026 |
| #19 | CNP-ul 0000000000000 (persoană fizică fără CNP) acceptat, fără dublură | 01.12.2026 |
| #20 | Reminder-e de plată pe email (manual, jurnal, job automat oprit implicit) | 01.12.2026 |
| #22 | PATTERN-015 aprobat | 01.12.2026 |
| #23 | Export XLSX pentru rapoarte (D-073) | 01.12.2026 |

## Conturile de demo
Există câte un cont **Admin**, **Operator** și **Contabil** în producție. Admin poate crea conturi noi
din aplicație (ecranul Utilizatori). Numele conturilor și parolele **nu sunt în repo**: le dau
profesorului separat. În repo stau doar hash-uri BCrypt, ca variabile secrete pe server (D-046, D-067).

### Facturile demo din producție
Instanța din producție este o instanță demo: furnizorul și clienții sunt fictivi și nimic nu se încarcă
în SPV (D-009). Pe lângă S1–S5 (D-051), am emis eu, pe 30.11.2026, facturile de test **Aa0069**, **Aa0070** și
**Aa0071** (storno-ul lui Aa0070), pe clienți fictivi. Sunt facturi demo, **nu facturi reale ale clientului**.
De aceea, jurnalul de vânzări din producție pe 01–30.11.2026 are totalul **2.332,80**, nu 2.172,80 (totalul
doar pentru S1–S5, verificat în teste).

## Zilele de commit
Numărate cu `git log --all --format=%ad --date=short | sort | uniq -c`, pe data autorului, exact cum
sunt în istoric (nicio dată nu a fost modificată):

| Zi | Commit-uri |
|---|---|
| 05.11.2026 | 1 |
| 16.11.2026 | 2 |
| 19.11.2026 | 29 |
| 25.11.2026 | 45 |
| 26.11.2026 | 3 |
| 30.11.2026 | 41 |
| 01.12.2026 | 3, plus commit-urile acestei predări |

7 zile distincte, 124 de commit-uri înainte de predare. Primul commit are data autorului 05.11.2026 și
data de commit 10.11.2026. Termenul a fost mutat de pe 6 pe 1 decembrie, de aceea ultimele zile sunt
cele mai încărcate.

## Ce lipsește sau e parțial
Scris sincer; fiecare punct are o întrebare deschisă sau o notă în registru.

### Funcții
- **Video-ul demo**: nu a fost făcut.
- **Reminder-e de plată pe email**: gata (D-072), verificat în producție pe 01.12.2026 (emailul a sosit cu PDF-ul atașat). Ecranul Admin pentru șablon și regulă (DS-p21-reminders)
  nu există; regula și serverul de email vin din `.env`. Job-ul automat e oprit până îl pornește owner-ul.
- **Export XLSX**: gata (D-073, 01.12.2026): „Descarcă Excel (XLSX)” pe ecranul Rapoarte dă un fișier cu foile „Jurnal de vânzări” și „Încasări”, cu totalurile ca formule (`ReportXlsxIT`). Verificat în producție pe 01.12.2026: fișierul pe 01–30.11.2026 se deschide corect în Excel, cu ambele foi, datele și sumele formatate și formulele de total corecte.
- **Proforme în UI**: nu există ecran; schema le prevede (D-014, D-017), dar emiterea lor nu e în
  aplicație.
- **Ecranele de setări firmă și de serii** nu există (DS-p21-company-settings, DS-p21-series: `planned`
  în registru). Ecranele de clienți și produse sunt gata (01.12.2026, DS-p21-clients, DS-p21-products).
- **Feedback-ul contabilului**: nedat (Q-005); punctul din Definition of Done rămâne neîndeplinit.
- **Resetarea parolei altui utilizator de către Admin**: nu există; Admin poate doar crea, dezactiva,
  debloca și schimba rolul. Fiecare își schimbă singur parola („Parola mea”).
- **Regulile de rotunjire LINE și TOTAL**: emiterea le refuză; merge doar regula implicită (Q-050).

### Întrebări deschise din registru
O frază pe fiecare; textul complet în [`docs/agents/OPEN-QUESTIONS.md`](docs/agents/OPEN-QUESTIONS.md).

| Q | Ce rămâne deschis |
|---|---|
| Q-003 | Fluxul de release și predare (ramuri, tag-uri) nu e stabilit. |
| Q-005 | Nu avem contactul contabilului, deci nici feedback-ul lui pe PDF și rapoarte. |
| Q-008 | Nu știm ce format are numărul după 9999. |
| Q-009 | Nu știm la ce folosește clientul cursul BNR, deși facturează doar în RON. |
| Q-011 | Nu e clar ce înseamnă cantitatea 1 („o bucată”) la închiriere și transport. |
| Q-013 | Nu știm dacă clientul poate exporta XML-urile facturilor din SmartBill. |
| Q-020 | Coloanele jurnalului de vânzări sunt stabilite parțial; raportul de TVA colectat nu. |
| Q-022 | Comanda de capturi de ecran (Playwright în Docker) nu e fixată în repo. |
| Q-033 | Contabilul nu a confirmat regula cursului BNR (ultimul curs anterior emiterii). |
| Q-034 | Motivul de scutire pentru XML la cota „scutit” nu e cunoscut; emiterea o refuză. |
| Q-035 | Un Content-Security-Policy complet lipsește din nginx. |
| Q-045 | Nu e stabilit cât așteaptă un login după lock-ul pe rândul contului. |
| Q-046 | Nu e confirmat dacă facturile emise de Bolt intră în jurnalul de vânzări și TVA. |
| Q-049 | Backup-ul bazei stă doar pe server; copia în altă parte lipsește. |
| Q-050 | Regulile de rotunjire LINE și TOTAL nu sunt implementate la emitere. |
| Q-051 | Factura unei firme neplătitoare de TVA nu e definită; emiterea o refuză. |
| Q-054 | Storno-ul pe facturi în EUR/USD nu e permis până se alege cursul folosit. |
| Q-055 | Zilele libere ad-hoc nu sunt în calendarul bancar, deci pot da un „curs de rezervă” greșit. |
| Q-056 | Prețul din catalog (în lei) intră nemodificat pe o factură în EUR/USD. |
| Q-057 | Chitanța nu apare pe PDF-ul facturii, cum apare pe facturile SmartBill. |
| Q-058 | Capitalul social nu e în setările firmei, deci nici pe PDF. |

## Documente
[`INTERVIEW.md`](INTERVIEW.md) (interviul cu clientul) · [`SAMPLES.md`](SAMPLES.md) (facturile reale,
anonimizate, și facturile de test) · [`CONTEXT.md`](CONTEXT.md) (vocabular) · [`AI_LOG.md`](AI_LOG.md)
(jurnalul de lucru cu AI) · registrul: [`DECISIONS.md`](docs/agents/DECISIONS.md),
[`PATTERNS.md`](docs/agents/PATTERNS.md), [`CONTRACTS.md`](docs/agents/CONTRACTS.md),
[`OPEN-QUESTIONS.md`](docs/agents/OPEN-QUESTIONS.md).
