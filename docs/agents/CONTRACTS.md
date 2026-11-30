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
- **Date:** 2026-11-25
- **Interface:** Aceeași origine, prin nginx (`/api/`). Erorile au corpul `{"error":"<COD>"}`; textul pentru utilizator îl alege frontend-ul după cod (PATTERN-005).
  - `GET /api/csrf` (public) → 204 și cookie-ul `XSRF-TOKEN` (citibil din JS).
  - `POST /api/login` (public, cere CSRF) cu `{"username","password"}` → 200 `{"username","fullName","role","companyName"}` (`role`: `ADMIN` | `OPERATOR` | `CONTABIL`; `companyName`: `company.name`, `null` dacă firma nu e completată), cookie `JSESSIONID` nou și `XSRF-TOKEN` nou · 401 `BAD_CREDENTIALS` · 403 `ACCOUNT_DISABLED` (doar cu parola corectă, D-035) · 429 `LOGIN_LOCKED` (D-036–D-038).
  - `GET /api/me` → 200, aceeași formă ca răspunsul la login (antetul DS-p21-app-shell).
  - `POST /api/logout` (cere CSRF) → 204; sesiunea invalidată, `JSESSIONID` șters.
  - `GET /api/health` (public) → 200 `{"status":"UP"}`.
  - Orice rută protejată: 401 `SESSION_EXPIRED` (cookie de sesiune care nu mai e valid) sau 401 `UNAUTHENTICATED` (fără sesiune, după logout, cont dezactivat: D-041) · 403 `FORBIDDEN` (rol greșit, D-012) · 403 `CSRF` (token CSRF lipsă sau greșit).
  - CSRF: orice POST/PUT/PATCH/DELETE trimite header-ul `X-XSRF-TOKEN` cu valoarea cookie-ului `XSRF-TOKEN` (D-039).
- **Documentation:** specificația OpenAPI la `GET /api/docs` și Swagger UI la `/api/docs/ui`, cu exemple pentru fiecare rută de mai sus. Doar Admin: fără sesiune 401 `UNAUTHENTICATED`, alt rol 403 `FORBIDDEN` (D-043).
- **Consumers:** `frontend/src/api.ts`, `frontend/src/pages/LoginPage.tsx`, `frontend/src/auth.tsx`.
- **Evidence:** planul „Autentificare și autorizare”, aprobat 25.11.2026; `companyName` cerut de Alexandru Cerghezan pentru antet, 25.11.2026; trimiterea la documentație, planul „Documentația API cu OpenAPI (Q-044)”, aprobat 25.11.2026 (`backend/src/main/java/ro/ulbs/p21/docs/OpenApiConfig.java`); `backend/src/main/java/ro/ulbs/p21/auth/LoginController.java`, `SecurityConfig.java`; testele din `backend/src/test/java/ro/ulbs/p21/auth/`.
- **Source:** agent · confidence high
- **Confirmed:** 2026-11-25

### C-002 · API-ul de facturare (backend → frontend)
- **Status:** approved
- **Date:** 2026-11-30
- **Interface:** Aceeași origine, sesiunea și CSRF ca în C-001; erorile comune din C-001 (401, 403 `FORBIDDEN`, 403 `CSRF`) valorează și aici. Sumele sunt numere JSON; în cereri, valorile zecimale se pot trimite ca text („360.00”). Datele sunt `AAAA-LL-ZZ`. Rolurile după D-012: citire = Admin, Operator, Contabil; scriere = Admin, Operator.
  - `GET /api/clients?q=` (citire) → 200 `[{"id","type","name","cif","regCom","cnp","address","city","countyCode","email"}]`: clienții activi după denumire sau CIF, cel mult 20.
  - `POST /api/clients` (scriere) cu `{"clientType":"PJ|PFA|PF","name","cif","regCom","cnp","address","city","countyCode","email"}` → 201 clientul · 422 `VALIDATION` cu `field`.
  - `GET /api/products?q=` (citire) → 200 `[{"id","name","unit","grossUnitPrice","vatRateCode"}]`, cel mult 20; prețul e cu TVA (D-055).
  - `POST /api/products` (scriere) cu `{"name","unit","grossUnitPrice","vatRateCode"}` → 201 produsul · 422 `VALIDATION` cu `field`.
  - `GET /api/invoice-form` (scriere) → 200 `{"series":[{"id","name"}],"vatRates":[{"code","label","percent"}],"today","defaultUnit"}`: doar seriile de facturi CONTOR.
  - `POST /api/invoices/preview` (scriere) cu corpul de emitere → 200 `{"lines":[{"grossAmount","netAmount","vatAmount","unitPrice"}],"vat":[{"vatRateCode","label","percent","taxableAmount","vatAmount"}],"netTotal","vatTotal","total","legalNotes"}`; verifică doar liniile și setările firmei.
  - `POST /api/invoices` (scriere) cu `{"seriesId","clientId","issueDate","dueDate"(opțional),"lines":[{"productId"(opțional),"name","unit","quantity","grossUnitPrice","discountPercent","vatRateCode"}]}` → 201 `{"id","number"}` și `Location: /api/invoices/{id}`. Moneda e RON.
  - `GET /api/invoices?q=&from=&to=&page=` (citire) → 200 `{"items":[{"id","docType","number","issueDate","dueDate","clientName","total","currency"}],"total","page","pageSize":50}`, cele mai noi primele.
  - `GET /api/invoices/{id}` (citire) → 200 `{"id","docType","number","issueDate","dueDate","currency","client":{…},"supplier":{…},"lines":[…],"vatSummary":[…],"netTotal","vatTotal","total","legalNotes","issuedBy"}` · 404 `NOT_FOUND`.
  - `GET /api/invoices/{id}/xml` (citire) → 200 `application/xml`, `Content-Disposition: attachment; filename="<număr>.xml"` (numărul din aplicație, de ex. `Aa0060.xml`, `Bolt88772.xml`): XML-ul e-Factura UBL 2.1 CIUS-RO (D-009, D-057) · 404 `NOT_FOUND` (inclusiv pentru alt tip decât FACTURA).
  - `GET /api/invoices/xml?q=&from=&to=` (citire) → 200 `application/zip`, `attachment; filename="facturi_<from>_<to>.zip"`, cu câte un `<număr>.xml` pentru fiecare factură care respectă filtrele listei · 422 `VALIDATION` cu `field` `from` sau `to` (perioada e obligatorie) · 404 `NOT_FOUND` (nicio factură).
  - Fără PUT, PATCH sau DELETE pe facturi: 405 (factura emisă nu se modifică).
  - Erori: 400 `BAD_REQUEST` (JSON stricat) · 422 `VALIDATION` cu `"field"` (de ex. `dueDate`, `lines[0].quantity`) · 422 `VAT_ROUNDING_TOLERANCE` cu `"vatRateCode"` (BR-CO-17, D-052) · 422 `TOTAL_NEGATIVE` (D-049) · 422 `ISSUE_DATE_IN_FUTURE`, `ISSUE_DATE_BEFORE_LAST` (D-056) · 422 `VAT_EXEMPT_UNSUPPORTED` (Q-034) · 409 `ROUNDING_RULE_UNSUPPORTED` (Q-050), `COMPANY_NOT_VAT_PAYER` (Q-051), `COMPANY_MISSING`.
- **Documentation:** specificația OpenAPI la `GET /api/docs` (D-043), cu exemple pentru fiecare rută și cod de eroare.
- **Consumers:** `frontend/src/api.ts`, `frontend/src/invoiceForm.ts`, `frontend/src/pages/InvoiceListPage.tsx`, `InvoiceFormPage.tsx`, `InvoiceViewPage.tsx`, `frontend/src/components/NewClientDialog.tsx`, `frontend/src/xmlExport.ts`.
- **Evidence:** planul „Emiterea facturilor, cap-coadă (RON)”, aprobat de Alexandru Cerghezan, 30.11.2026; rutele de export din planul „Export e-Factura”, aprobat 30.11.2026 (`invoices/XmlExportController.java`, `XmlExportApiIT`); `backend/src/main/java/ro/ulbs/p21/invoices/InvoiceController.java`, `clients/ClientController.java`, `products/ProductController.java`; testele din `backend/src/test/java/ro/ulbs/p21/invoices/`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## Consumed

_None yet._

## External

_None yet._
