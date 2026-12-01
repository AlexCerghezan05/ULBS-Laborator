# Patterns · API: acces pe rute, erori

> Topic file. The index is in `../PATTERNS.md`.

## PATTERN-004 · Fiecare rută își declară accesul cu @PreAuthorize, verificat de un test
- **Status:** candidate
- **Date:** 2026-11-25
- **How:** Fiecare metodă de controller din `ro.ulbs.p21` are `@PreAuthorize` cu unul din nivelurile din `Access` (`ADMIN`, `WRITE`, `REPORTS`, `READ`, după D-012). `SecurityConfig` lasă publice doar rutele din lista lui; restul cer login. `RouteSecurityCoverageIT` parcurge toate rutele: pică dacă una n-are `@PreAuthorize`, dacă o rută care modifică date (POST, PUT, PATCH, DELETE) are doar `permitAll()` sau `isAuthenticated()`, sau dacă rutele lăsate publice de regulile din `SecurityConfig` (întrebate direct pentru un vizitator fără login) diferă de lista lui. O rută publică nouă se adaugă în ambele locuri, cu motiv. Testele de roluri folosesc rute de test într-un `@RestController` imbricat în test, cu `@Import`.
- **Why:** Rolurile se verifică pe server pe fiecare rută, nu doar în UI (D-012); o rută uitată fără regulă e prinsă de test, nu în producție.
- **Example:** `backend/src/main/java/ro/ulbs/p21/auth/Access.java`; `SecurityConfig.java`; `backend/src/test/java/ro/ulbs/p21/auth/RouteSecurityCoverageIT.java`; `AuthorizationIT.java`.
- **Source:** agent · confidence medium
- **Confirmed:** 2026-12-01

## PATTERN-005 · Erorile API au forma {"error":"COD"}; textul îl pune frontend-ul
- **Status:** candidate
- **Date:** 2026-11-25
- **How:** O eroare pe care frontend-ul o tratează are un status HTTP și un cod stabil în majuscule (`BAD_CREDENTIALS`, `SESSION_EXPIRED`), scris cu `ApiError.response` în controller sau cu `ApiError.write` în filtrele Spring Security. Mesajul pentru utilizator (din machetă, în română) îl alege frontend-ul după cod. Codurile sunt în contract (C-001).
- **Why:** Textele stau într-un singur loc, lângă machetă; backend-ul nu trimite texte care se pot schimba fără să rupă testele.
- **Example:** `backend/src/main/java/ro/ulbs/p21/auth/ApiError.java`; `SecurityConfig.java` (entry point, access denied).
- **Source:** agent · confidence medium
- **Confirmed:** 2026-12-01

## PATTERN-006 · Contor pe un rând: citire FOR UPDATE și actualizare în aceeași tranzacție
- **Status:** candidate
- **Date:** 2026-11-25
- **How:** Când o regulă depinde de o stare dintr-un rând care se schimbă la fiecare cerere (de ex. încercările greșite și blocarea contului, D-036–D-038), serviciul e `@Transactional` și citește rândul cu `SELECT ... FOR UPDATE`; verificarea și UPDATE-ul se fac sub același lock, ca cererile simultane pe același rând să se facă una după alta. Un test `*ConcurrencyIT`, fără `@Transactional`, pornește cererile deodată și verifică rezultatul final.
- **Why:** Review-ul de securitate PR #3: o citire fără lock urmată de UPDATE lăsa 20 de cereri simultane să verifice parola de 20 de ori în loc de 5.
- **Example:** `backend/src/main/java/ro/ulbs/p21/auth/LoginService.java` (login); `AppUserRepository.java` (findForLogin); `backend/src/test/java/ro/ulbs/p21/auth/LoginConcurrencyIT.java`.
- **Source:** agent · confidence medium
- **Confirmed:** 2026-11-30

## PATTERN-007 · Rutele se documentează pe controller; erorile comune și rutele din filtre în OpenApiConfig
- **Status:** candidate
- **Date:** 2026-11-25
- **How:** Fiecare rută nouă primește `@Operation` și câte un `@ApiResponse` pentru fiecare status pe care îl întoarce ea însăși, cu `@ExampleObject` cu nume (pentru erori: numele e codul, iar schema e `#/components/schemas/ApiError`). Erorile comune din C-001 (401 `UNAUTHENTICATED` / `SESSION_EXPIRED`, 403 `FORBIDDEN` pe rutele cu sesiune, 403 `CSRF` pe POST/PUT/PATCH/DELETE) nu se scriu pe controller: le adaugă `OpenApiCustomizer`-ul din `ro.ulbs.p21.docs.OpenApiConfig`, unde se descriu și rutele făcute de filtre (logout). Parametrii injectați de Spring (de ex. `CsrfToken`) se ascund cu `@Parameter(hidden = true)`. `ApiDocsIT` verifică rutele și codurile.
- **Why:** Erorile comune se scriu într-un singur loc și nu se uită pe rutele noi; specificația rămâne aliniată cu C-001.
- **Example:** `backend/src/main/java/ro/ulbs/p21/auth/LoginController.java`; `backend/src/main/java/ro/ulbs/p21/docs/OpenApiConfig.java`; `backend/src/test/java/ro/ulbs/p21/docs/ApiDocsIT.java`.
- **Source:** agent · confidence medium
- **Confirmed:** 2026-12-01

## PATTERN-009 · Validarea de intrare dă câmpul greșit: 422 {"error":"VALIDATION","field":"…"}
- **Status:** candidate
- **Date:** 2026-11-30
- **How:** Controllerele și serviciile verifică intrarea înainte de SQL, cu `ro.ulbs.p21.web.Check` (text obligatoriu sau opțional cu lungimea coloanei, zecimale cu scale-ul din D-031) și aruncă `ApiException.invalid("<câmp>")`; câmpul are calea din JSON (`dueDate`, `lines[0].quantity`). Erorile cu sens propriu au cod propriu (`ApiException(status, "COD")`, opțional cu o cheie în plus, ca `vatRateCode`). `ApiExceptionHandler` le scrie ca `{"error":"COD"}` (PATTERN-005). O regulă verificată într-un trigger care trebuie să ajungă la utilizator ridică un SQLSTATE propriu (ex. `P0P21`), pe care serviciul îl traduce în cod. Frontend-ul pune textul lângă câmp, după `field`, și în sumarul erorilor.
- **Why:** Constrângerile din baza de date (PATTERN-002) rămân plasa de siguranță, dar eroarea lor nu spune ce câmp a greșit utilizatorul; formularul (DS-p21-invoice-form) arată eroarea lângă câmp.
- **Example:** `backend/src/main/java/ro/ulbs/p21/web/Check.java`, `ApiException.java`, `ApiExceptionHandler.java`; `invoices/InvoiceService.java`; `frontend/src/invoiceForm.ts` (`errorField`, `fieldMessage`).
- **Source:** agent · confidence medium
- **Confirmed:** 2026-12-01

## PATTERN-010 · Fișierele se descarcă ca atașament: ResponseEntity<byte[]> + Content-Disposition; frontend-ul cu downloadFile
- **Status:** candidate
- **Date:** 2026-11-30
- **How:** Ruta de descărcare e un GET cu `@PreAuthorize` (PATTERN-004), întoarce `ResponseEntity<byte[]>` cu tipul fișierului (`application/xml`, `application/zip`) și `Content-Disposition: attachment; filename="…"` construit cu `ContentDisposition.attachment()`; erorile rămân JSON `{"error":"COD"}` (PATTERN-005). Frontend-ul descarcă prin `downloadFile(path, numeDeRezervă)` din `api.ts`: `fetch` cu `Accept: */*` (altfel Spring răspunde 406 la un tip fix), blob, numele din header, apoi un `<a download>`; o eroare devine `ApiError`, iar pagina arată un banner sub titlu.
- **Why:** Cookie-ul de sesiune merge singur pe GET, dar un link simplu nu poate arăta eroarea în pagină; un singur helper ține la fel XML-ul, ZIP-ul și viitoarele PDF/CSV/XLSX.
- **Example:** `backend/src/main/java/ro/ulbs/p21/invoices/XmlExportController.java`; `frontend/src/api.ts` (`downloadFile`), `frontend/src/xmlExport.ts`, `pages/InvoiceViewPage.tsx`, `pages/InvoiceListPage.tsx`.
- **Source:** agent · confidence medium
- **Confirmed:** 2026-11-30

## PATTERN-011 · Plafon pe un document: lock FOR UPDATE pe documentul părinte în aplicație, trigger cu SQLSTATE propriu ca plasă
- **Status:** candidate
- **Date:** 2026-11-30
- **How:** Când o scriere nu are voie să treacă de o limită calculată din alte rânduri ale aceluiași document (încasări ≤ rest de plată, storno ≤ ce a rămas nestornat), serviciul citește documentul părinte cu `SELECT … FOR UPDATE` înaintea oricărei sume și înaintea contorului seriei (aceeași ordine a lock-urilor peste tot), verifică limita și răspunde 422 cu un cod clar. În baza de date, un trigger `before insert or update` ia același lock și ridică un SQLSTATE propriu (`P0P22`, `P0P23`); serviciul îl traduce în același cod, dacă ajunge acolo. Testele: unul pe SQL direct (*IT în `db`), unul prin API și unul cu cereri simultane, cu commit real.
- **Why:** Verificarea doar în aplicație nu ține la SQL direct; doar în trigger, ar da erori fără câmp și ar lua lock-urile în altă ordine decât emiterea. D-058, D-059.
- **Example:** `backend/src/main/resources/db/migration/V12__storno_payments.sql`; `backend/src/main/java/ro/ulbs/p21/invoices/PaymentService.java` (`pay`), `InvoiceService.java` (`storno`); `PaymentLimitIT`, `StornoLimitIT`, `StornoPaymentConcurrencyIT`.
- **Source:** agent · confidence medium

## PATTERN-014 · Unicitate fără index unic: lock de tranzacție pe o cheie fixă, apoi căutarea dublurii
- **Status:** candidate
- **Date:** 2026-12-01
- **How:** Când o valoare trebuie să fie unică, dar baza poate avea deja dubluri (deci un index unic ar face migrarea să pice la deploy), scrierea rulează într-o tranzacție (`TransactionTemplate`) care ia întâi `select pg_advisory_xact_lock(<cheie fixă pe tabel>)`, caută valoarea normalizată (de ex. CIF-ul fără `RO`, denumirea cu `lower(btrim(...))`) la alte rânduri, active sau nu, și răspunde 409 cu un cod clar (`CLIENT_DUPLICATE` cu id-ul existent, `PRODUCT_DUPLICATE`), apoi face INSERT/UPDATE. La editare se verifică doar o valoare schimbată, ca rândurile vechi dublate să rămână editabile.
- **Why:** Două cereri simultane ar trece amândouă de o căutare fără lock; lock-ul de tranzacție nu cere drepturi DDL (D-054) și se eliberează singur la commit. D-070.
- **Example:** `backend/src/main/java/ro/ulbs/p21/clients/ClientController.java` (`checkDuplicate`), `products/ProductController.java`; `ClientProductManageIT`.
- **Source:** agent · confidence medium
- **Confirmed:** 2026-12-01

## PATTERN-013 · Regulă peste mai multe rânduri (ultimul Admin activ): lock FOR UPDATE pe toate rândurile regulii, apoi verificarea
- **Status:** candidate
- **Date:** 2026-12-01
- **How:** Când o schimbare nu are voie să încalce o regulă care depinde de mai multe rânduri din același tabel (cel puțin un Admin activ), serviciul, într-o tranzacție, citește întâi toate rândurile regulii cu `SELECT … ORDER BY id FOR UPDATE` (Admin-ii activi), apoi rândul țintă cu `FOR UPDATE`, verifică regula și răspunde 409 cu un cod clar (`LAST_ADMIN`). Ordinea lock-urilor e aceeași în toate operațiile.
- **Why:** Două schimbări simultane (doi Admini care se dezactivează unul pe altul) ar trece amândouă de o numărare fără lock. D-066.
- **Example:** `backend/src/main/java/ro/ulbs/p21/auth/UserService.java` (`deactivate`, `changeRole`, `lockActiveAdmins`); `UserAdminIT`.
- **Source:** agent · confidence medium

## PATTERN-012 · Rapoartele CSV: clasa Csv (D-064), perioada obligatorie, totaluri pe monedă la final
- **Status:** approved
- **Date:** 2026-11-30
- **How:** Un raport e un GET cu `@PreAuthorize(Access.REPORTS)` care întoarce un atașament (PATTERN-010) `text/csv;charset=UTF-8`, numit `<raport>_<from>_<to>.csv`. `from` și `to` sunt obligatorii, cu `from` ≤ `to` (422 `VALIDATION` cu `field`, PATTERN-009); frontend-ul verifică la fel înainte de descărcare (`reports.ts`). Rândurile se scriu cu `Csv.row(...)`: `BigDecimal` devine număr cu virgulă, `LocalDate` dată ZZ.LL.AAAA, `String` text (cu ghilimele când trebuie și apostrof contra formulelor doar aici), `null` celulă goală; nu se pun niciodată sume ca text. La final, câte un rând `TOTAL <monedă>` (RON, EUR, USD, apoi restul), iar unde sumele în Lei au sens, `TOTAL GENERAL în Lei`. O perioadă goală dă antetul și totalul zero, nu 404. Statusul și numărul vin din aceleași expresii SQL ca lista de facturi (`InvoiceRepository.STATUS`, `NUMBER`).
- **Why:** Excel-ul românesc citește corect numai cu BOM, „;” și zecimale cu virgulă; sumele trebuie să rămână numere (și cele negative din storno), iar totalurile nu se adună peste monede.
- **Example:** `backend/src/main/java/ro/ulbs/p21/invoices/Csv.java`, `ReportController.java`, `ReportRepository.java`; `ReportCsvIT`; `frontend/src/reports.ts`, `pages/ReportsPage.tsx`. Aprobat ca regulă de Alexandru Cerghezan, 30.11.2026, după verificarea în producție (PR #13).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30
