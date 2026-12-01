# Contracts — ULBS-Laborator

<!-- graffino-agentic:begin v1 -->
> Promises across a boundary. **Provided:** this repo owns the contract; the text
> lives here only. **Consumed:** a link to the provider's entry plus the fields this
> repo relies on. **External:** what we rely on from a third-party service.
> Changing a provided contract is a PROPOSAL (AGENTS.md → The gate) and the plan
> lists the consumers' files too. Status: `approved` · `proposed` · `superseded-by`.
<!-- graffino-agentic:end -->

## Index
- C-001 · API-ul de autentificare (backend → frontend) · provided
- C-002 · API-ul de facturare (backend → frontend) · provided

---

## Provided

### C-001 · API-ul de autentificare (backend → frontend)
- **Status:** approved
- **Date:** 2026-12-01
- **Interface:** Aceeași origine, prin nginx (`/api/`). Erorile au corpul `{"error":"<COD>"}`; textul pentru utilizator îl alege frontend-ul după cod (PATTERN-005).
  - `GET /api/csrf` (public) → 204 și cookie-ul `XSRF-TOKEN` (citibil din JS).
  - `POST /api/login` (public, cere CSRF) cu `{"username","password"}` → 200 `{"username","fullName","role","companyName"}` (`role`: `ADMIN` | `OPERATOR` | `CONTABIL`; `companyName`: `company.name`, `null` dacă firma nu e completată), cookie `JSESSIONID` nou și `XSRF-TOKEN` nou · 401 `BAD_CREDENTIALS` · 403 `ACCOUNT_DISABLED` (doar cu parola corectă, D-035) · 429 `LOGIN_LOCKED` (D-036–D-038).
  - `GET /api/me` → 200, aceeași formă ca răspunsul la login (antetul DS-p21-app-shell).
  - `POST /api/logout` (cere CSRF) → 204; sesiunea invalidată, `JSESSIONID` șters.
  - `GET /api/health` (public) → 200 `{"status":"UP"}`.
  - `POST /api/me/password` (orice rol, cere CSRF) cu `{"currentPassword","newPassword"}` → 204 · 422 `WRONG_PASSWORD` cu `"field":"currentPassword"` · 422 `VALIDATION` cu `"field":"newPassword"` (D-067).
  - `GET /api/users` (doar Admin) → 200 `[{"id","username","fullName","role","active","lastLoginAt","lockedUntil"}]` (`lastLoginAt`, `lockedUntil`: moment ISO-8601 sau `null`; `lockedUntil` doar cât blocarea e în vigoare), ordonate după numele de utilizator. Parola sau hash-ul nu apar niciodată (D-067).
  - `POST /api/users` (doar Admin) cu `{"username","fullName","role","password"}` → 201 utilizatorul (forma din listă) și `Location: /api/users/{id}` · 409 `USERNAME_TAKEN` (fără să conteze literele mari sau mici) · 422 `VALIDATION` cu `field` `username` (`[A-Za-z0-9._-]{1,64}`), `fullName` (obligatoriu, cel mult 200), `role`, `password` (D-066, D-067).
  - `POST /api/users/{id}/deactivate`, `POST /api/users/{id}/activate`, `POST /api/users/{id}/unlock` (D-065), `PUT /api/users/{id}/role` cu `{"role"}` (doar Admin) → 200 utilizatorul · 404 `NOT_FOUND` · 409 `SELF_CHANGE` (propriul cont, la dezactivare și rol) · 409 `LAST_ADMIN` (ar rămâne fără Admin activ) · 422 `VALIDATION` cu `field` `role` (D-066).
  - Orice rută protejată: 401 `SESSION_EXPIRED` (cookie de sesiune care nu mai e valid) sau 401 `UNAUTHENTICATED` (fără sesiune, după logout, cont dezactivat: D-041) · 403 `FORBIDDEN` (rol greșit, D-012) · 403 `CSRF` (token CSRF lipsă sau greșit).
  - CSRF: orice POST/PUT/PATCH/DELETE trimite header-ul `X-XSRF-TOKEN` cu valoarea cookie-ului `XSRF-TOKEN` (D-039).
- **Documentation:** specificația OpenAPI la `GET /api/docs` și Swagger UI la `/api/docs/ui`, cu exemple pentru fiecare rută de mai sus. Doar Admin: fără sesiune 401 `UNAUTHENTICATED`, alt rol 403 `FORBIDDEN` (D-043).
- **Consumers:** `frontend/src/api.ts`, `frontend/src/pages/LoginPage.tsx`, `frontend/src/auth.tsx`, `frontend/src/pages/UsersPage.tsx`, `frontend/src/components/NewUserDialog.tsx`, `frontend/src/components/ChangePasswordDialog.tsx`.
- **Evidence:** planul „Autentificare și autorizare”, aprobat 25.11.2026; `companyName` cerut de Alexandru Cerghezan pentru antet, 25.11.2026; rutele de utilizatori și parola proprie din planul „Gestionarea utilizatorilor (Admin) și comutatorul de temă”, aprobat 01.12.2026 (`backend/src/main/java/ro/ulbs/p21/auth/UserController.java`, `UserAdminIT`, `PasswordChangeIT`); trimiterea la documentație, planul „Documentația API cu OpenAPI (Q-044)”, aprobat 25.11.2026 (`backend/src/main/java/ro/ulbs/p21/docs/OpenApiConfig.java`); `backend/src/main/java/ro/ulbs/p21/auth/LoginController.java`, `SecurityConfig.java`; testele din `backend/src/test/java/ro/ulbs/p21/auth/`.
- **Source:** agent · confidence high
- **Confirmed:** 2026-12-01

### C-002 · API-ul de facturare (backend → frontend)
- **Status:** approved
- **Date:** 2026-11-30
- **Interface:** Aceeași origine, sesiunea și CSRF ca în C-001; erorile comune din C-001 (401, 403 `FORBIDDEN`, 403 `CSRF`) valorează și aici. Sumele sunt numere JSON; în cereri, valorile zecimale se pot trimite ca text („360.00”). Datele sunt `AAAA-LL-ZZ`. Rolurile după D-012: citire = Admin, Operator, Contabil; scriere = Admin, Operator.
  - `GET /api/clients?q=` (citire) → 200 `[{"id","type","name","cif","regCom","cnp","address","city","countyCode","email","active"}]`: clienții activi după denumire sau CIF, cel mult 20 (căutarea din formularul de factură).
  - `GET /api/clients/list?q=&inactive=&page=` (citire) → 200 `{"items":[<client>],"total","page","pageSize":50}`, după denumire; `q`: denumirea, CIF-ul (cu sau fără RO) sau CNP-ul; `inactive=true` arată și clienții dezactivați · 422 `VALIDATION` `field` `page`.
  - `GET /api/clients/{id}` (citire) → 200 clientul · 404 `NOT_FOUND`.
  - `POST /api/clients` (scriere) cu `{"clientType":"PJ|PFA|PF","name","cif","regCom","cnp","address","city","countyCode","email"}` → 201 clientul · 422 `VALIDATION` cu `field`. Cu `countyCode` `RO-B`, `city` e `SECTOR1`…`SECTOR6` (normalizat, D-060), altfel `field` `city`. CIF-ul și CNP-ul au cifra de control (D-069), altfel `field` `cif` / `cnp` · 409 `CLIENT_DUPLICATE` cu `"clientId"` (text) = clientul care are deja CIF-ul (fără RO) sau CNP-ul, activ sau nu (D-070).
  - `PUT /api/clients/{id}` (scriere) cu același corp → 200 clientul · 404 `NOT_FOUND` · 422 `VALIDATION` (aceleași reguli) · 409 `CLIENT_DUPLICATE` (doar pentru un CIF/CNP schimbat). Facturile emise nu se schimbă (D-027).
  - `POST /api/clients/{id}/deactivate`, `POST /api/clients/{id}/activate` (scriere) → 200 clientul · 404 `NOT_FOUND`. Clientul inactiv nu apare în `GET /api/clients` și nu se poate factura (D-071).
  - `GET /api/clients/balances?q=&clientId=` (citire) → 200 `[{"clientId","name","cif","currency","invoiced","storno","paid","balance","overdue"}]`: pe client și monedă, balance = invoiced + storno − paid (negativ = de restituit), overdue = restul facturilor restante; cel mai mare sold primul; `clientId` = doar acel client.
  - `GET /api/products?q=` (citire) → 200 `[{"id","name","unit","grossUnitPrice","vatRateCode","active"}]`: produsele active, cel mult 20; prețul e cu TVA (D-055).
  - `GET /api/products/list?q=&inactive=&page=` (citire) → 200 `{"items":[{"id","name","unit","grossUnitPrice","vatRateCode","vatPercent","active"}],"total","page","pageSize":50}`, după denumire · 422 `VALIDATION` `field` `page`.
  - `POST /api/products` (scriere) cu `{"name","unit","grossUnitPrice","vatRateCode"}` → 201 produsul · 422 `VALIDATION` cu `field` · 409 `PRODUCT_DUPLICATE` (aceeași denumire, fără majuscule, la alt produs, D-070).
  - `PUT /api/products/{id}` (scriere) cu `{"name","unit","grossUnitPrice","vatRateCode","active"}` (`active` obligatoriu; `false` = dezactivat, D-071) → 200 produsul · 404 `NOT_FOUND` · 422 `VALIDATION` cu `field` · 409 `PRODUCT_DUPLICATE`.
  - `GET /api/invoice-form` (scriere) → 200 `{"series":[{"id","name"}],"vatRates":[{"code","label","percent"}],"today","defaultUnit"}`: doar seriile de facturi CONTOR.
  - `POST /api/invoices/preview` (scriere) cu corpul de emitere → 200 `{"lines":[{"grossAmount","netAmount","vatAmount","unitPrice"}],"vat":[{"vatRateCode","label","percent","taxableAmount","vatAmount"}],"netTotal","vatTotal","total","legalNotes"}`; plus `"exchangeRate":{"currency","rate","rateDate","fallback","expectedDate"}|null` și `"netTotalRon","vatTotalRon","totalRon"`; verifică doar liniile și setările firmei; `issueDate` e opțională (implicit azi) și alege doar cursul (D-008, D-061) · 409 `EXCHANGE_RATE_MISSING` (EUR/USD fără niciun curs anterior).
  - `POST /api/invoices` (scriere) cu `{"seriesId","clientId","issueDate","dueDate"(opțional),"lines":[{"productId"(opțional),"name","unit","quantity","grossUnitPrice","discountPercent","vatRateCode"}]}` → 201 `{"id","number"}` și `Location: /api/invoices/{id}`. `"currency"`: `RON` | `EUR` | `USD`, implicit `RON` (altfel 422 `VALIDATION`, `field` `currency`); la EUR/USD cursul e ultimul curs BNR anterior datei emiterii (D-008, D-061), echivalentul în RON după D-062, cu „curs de rezervă” și mențiune când lipsește cel din ziua bancară precedentă · 409 `EXCHANGE_RATE_MISSING`. `name` are cel mult 100 de caractere (D-060), și la previzualizare.
  - `GET /api/invoices?q=&from=&to=&clientId=&page=` (citire) → 200 `{"items":[{"id","docType","number","issueDate","dueDate","clientName","total","currency","status","remaining"}],"total","page","pageSize":50}`, cele mai noi primele; `clientId` = doar facturile și storno-urile acelui client. `status`: `PLATITA` | `PARTIAL` | `RESTANTA` | `STORNATA` | `NEINCASATA` | `STORNO` (pe un storno); `remaining` = total + storno − încasări, `null` pe un storno.
  - `GET /api/invoices/{id}` (citire) → 200 `{"id","docType","number","issueDate","dueDate","currency","client":{…},"supplier":{…},"lines":[…],"vatSummary":[…],"netTotal","vatTotal","total","exchangeRate":{"currency","rate","rateDate","fallback"}|null,"netTotalRon","vatTotalRon","totalRon","legalNotes","issuedBy","status","remaining","stornoAllowed","originalInvoice":{"id","number"}|null,"stornos":[{"id","number","issueDate","total"}],"payments":[{"id","paidOn","method","receiptNumber","amount"}]}` · 404 `NOT_FOUND`. `stornoAllowed`: FACTURA în RON dintr-o serie CONTOR, nestornată integral.
  - `GET /api/invoices/{id}/storno-form` (scriere) → 200 `{"invoiceId","number","clientName","seriesName","today","lines":[{"lineId","position","name","unit","quantity","stornoed","remaining","grossUnitPrice","discountPercent","vatRateCode","vatPercent","remainingNet","remainingVat"}],"stornos":[…]}` · 404 `NOT_FOUND` · 422 `STORNO_NOT_ALLOWED`.
  - `POST /api/invoices/{id}/storno` (scriere) cu `{"issueDate","lines":[{"lineId","quantity"}]}` (cantitatea de stornat, pozitivă; 0 = linia rămâne) → 201 `{"id","number"}` și `Location` · 404 `NOT_FOUND` · 422 `VALIDATION` (`lines`, `lines[i].lineId`, `lines[i].quantity`, `issueDate`), `STORNO_EXCEEDS_REMAINING` (cu `field` când e o linie), `STORNO_TOTAL_POSITIVE`, `STORNO_NOT_ALLOWED`, `ISSUE_DATE_IN_FUTURE`, `ISSUE_DATE_BEFORE_LAST` (D-059).
  - `POST /api/invoices/{id}/payments` (scriere) cu `{"paidOn","amount","method":"NUMERAR|TRANSFER"}` → 201 `{"id","receiptNumber"}` (`receiptNumber`, de ex. `Aa 0022`, doar la numerar) · 404 `NOT_FOUND` · 409 `RECEIPT_SERIES_MISSING` · 422 `VALIDATION` (`paidOn`, `amount`, `method`), `PAYMENT_EXCEEDS_BALANCE`, `NOT_PAYABLE` (storno) (D-058).
  - `GET /api/payments?q=&from=&to=` (citire) → 200 `[{"id","paidOn","invoiceId","invoiceNumber","clientName","method","receiptNumber","amount","currency"}]`, cele mai noi primele; `from`/`to` după data încasării.
  - `GET /api/invoices/{id}/xml` (citire) → 200 `application/xml`, `Content-Disposition: attachment; filename="<număr>.xml"` (numărul din aplicație, de ex. `Aa0060.xml`, `Bolt88772.xml`): XML-ul e-Factura UBL 2.1 CIUS-RO (D-009, D-057); pe un storno, cu `BillingReference` spre factura originală (D-059) · 404 `NOT_FOUND` (inclusiv pentru o proformă).
  - `GET /api/invoices/xml?q=&from=&to=` (citire) → 200 `application/zip`, `attachment; filename="facturi_<from>_<to>.zip"`, cu câte un `<număr>.xml` pentru fiecare factură și storno care respectă filtrele listei · 422 `VALIDATION` cu `field` `from` sau `to` (perioada e obligatorie) · 404 `NOT_FOUND` (nicio factură).
  - `GET /api/exchange-rates?days=30` (citire) → 200 `{"rates":[{"date","EUR","USD"}],"lastImport":{"at","trigger":"AUTO|MANUAL","status":"OK|ERROR","imported","latestDate","message"}|null}`: cursurile BNR, cele mai noi primele (`days` între 1 și 366); o rulare fără cursuri noi e `OK` cu `imported` 0.
  - `POST /api/exchange-rates/import` (doar Admin) → 200 `{"imported","latestDate"}` · 502 `BNR_UNAVAILABLE`.
  - `GET /api/invoices/{id}/pdf` (citire) → 200 `application/pdf`, `Content-Disposition: attachment; filename="<număr>.pdf"` (de ex. `Aa0060.pdf`): PDF-ul facturii sau al storno-ului, din datele copiate la emitere (D-063) · 404 `NOT_FOUND` (inclusiv pentru o proformă).
  - `GET /api/invoices/{id}/reminders` (citire) → 200 `{"emailConfigured","clientId","recipient","canSend","reason","log":[{"id","sentAt","recipient","kind":"MANUAL|AUTO","sentBy","status":"OK|ERROR","error"}]}`: dacă se poate trimite acum un reminder (D-072); `recipient` = emailul curent al clientului sau `null`; `reason`: `EMAIL_NOT_CONFIGURED` | `NO_CLIENT_EMAIL` | `NOT_PAYABLE` (plătită, storno, proformă) | `ALREADY_SENT_TODAY` | `null`; jurnalul, cele mai vechi primele (`sentAt` moment ISO-8601, `sentBy` numele utilizatorului sau `null` la AUTO, `error` mesajul scurt la ERROR) · 404 `NOT_FOUND`.
  - `POST /api/invoices/{id}/reminders` (scriere, cere CSRF) → 201 rândul din jurnal (forma de mai sus) și `Location`: emailul către client, cu PDF-ul atașat (D-022, D-072) · 404 `NOT_FOUND` · 409 `EMAIL_NOT_CONFIGURED`, `NO_CLIENT_EMAIL`, `NOT_PAYABLE`, `ALREADY_SENT_TODAY` · 502 `EMAIL_SEND_FAILED` (încercarea rămâne în jurnal ca ERROR).
  - `GET /api/reports/sales-journal?from=&to=` (Admin, Contabil) → 200 `text/csv;charset=UTF-8`, `attachment; filename="jurnal_vanzari_<from>_<to>.csv"`: jurnalul de vânzări (Q-020, D-064), facturile și storno-urile emise în perioadă (data emiterii), inclusiv seriile EXTERN · 422 `VALIDATION` cu `field` `from` sau `to` (lipsă, sau `from` după `to`: `field` `from`) · 403 `FORBIDDEN` pentru Operator.
  - `GET /api/reports/payments?from=&to=` (Admin, Contabil) → 200 `text/csv;charset=UTF-8`, `attachment; filename="incasari_<from>_<to>.csv"`: încasările din perioadă (data încasării) (Q-014, D-064) · aceleași erori.
  - `GET /api/reports/xlsx?from=&to=` (Admin, Contabil) → 200 `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`, `attachment; filename="rapoarte_<from>_<to>.xlsx"`: un fișier cu foile „Jurnal de vânzări” și „Încasări”, aceleași date și coloane ca cele două CSV-uri, totalurile ca formule (D-073) · aceleași erori.
  - Fără PUT, PATCH sau DELETE pe facturi: 405 (factura emisă nu se modifică).
  - Erori: 400 `BAD_REQUEST` (JSON stricat) · 422 `VALIDATION` cu `"field"` (de ex. `dueDate`, `lines[0].quantity`) · 422 `VAT_ROUNDING_TOLERANCE` cu `"vatRateCode"` (BR-CO-17, D-052) · 422 `TOTAL_NEGATIVE` (D-049) · 422 `ISSUE_DATE_IN_FUTURE`, `ISSUE_DATE_BEFORE_LAST` (D-056) · 422 `VAT_EXEMPT_UNSUPPORTED` (Q-034) · 409 `ROUNDING_RULE_UNSUPPORTED` (Q-050), `COMPANY_NOT_VAT_PAYER` (Q-051), `COMPANY_MISSING`.
- **Documentation:** specificația OpenAPI la `GET /api/docs` (D-043), cu exemple pentru fiecare rută și cod de eroare.
- **Consumers:** `frontend/src/api.ts`, `frontend/src/invoiceForm.ts`, `frontend/src/stornoForm.ts`, `frontend/src/paymentForm.ts`, `frontend/src/pages/InvoiceListPage.tsx`, `InvoiceFormPage.tsx`, `InvoiceViewPage.tsx`, `StornoFormPage.tsx`, `PaymentsPage.tsx`, `ClientBalancePage.tsx`, `frontend/src/components/NewClientDialog.tsx`, `PaymentDialog.tsx`, `ProductDialog.tsx`, `frontend/src/pages/ClientListPage.tsx`, `ClientPage.tsx`, `ProductListPage.tsx`, `frontend/src/clients.ts`, `frontend/src/xmlExport.ts`, `frontend/src/pages/ExchangeRatesPage.tsx`, `frontend/src/exchangeRates.ts`, `frontend/src/reports.ts`, `frontend/src/pages/ReportsPage.tsx`, `frontend/src/reminders.ts`, `frontend/src/components/ReminderDialog.tsx`.
- **Evidence:** planul „Emiterea facturilor, cap-coadă (RON)”, aprobat de Alexandru Cerghezan, 30.11.2026; rutele de export din planul „Export e-Factura”, aprobat 30.11.2026 (`invoices/XmlExportController.java`, `XmlExportApiIT`); storno, încasări, statusuri și sold din planul „Storno, încasări și sold”, aprobat 30.11.2026 (`InvoiceController.java`, `PaymentController.java`; `StornoApiIT`, `PaymentApiIT`, `InvoiceStatusIT`); moneda, cursul și rutele de cursuri din planul „Curs BNR și facturi în EUR/USD”, aprobat 30.11.2026 (`rates/ExchangeRateController.java`); PDF-ul și rapoartele CSV din planul „PDF-ul facturii și rapoartele CSV”, aprobat 30.11.2026 (`invoices/PdfExportController.java`, `invoices/ReportController.java`); ecranele Clienți și Produse din planul „Ecranele Clienți și Produse”, aprobat 01.12.2026 (`ClientProductManageIT`); `backend/src/main/java/ro/ulbs/p21/invoices/InvoiceController.java`, `clients/ClientController.java`, `products/ProductController.java`; testele din `backend/src/test/java/ro/ulbs/p21/invoices/`; reminder-ele din planul „Remindere de plată pe email”, aprobat 01.12.2026 (`invoices/ReminderController.java`, `ReminderApiIT`, `ReminderDefaultsIT`, `ReminderSmtpDownIT`); raportul XLSX din planul „Export XLSX pentru rapoarte”, aprobat 01.12.2026 (`invoices/ReportController.java`, `ReportXlsxIT`).
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## Consumed

_None yet._

## External

_None yet._
