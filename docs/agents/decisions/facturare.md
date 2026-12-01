# Decisions · Facturare: serii, TVA, rotunjire, valută, linii, proforme

> Topic file. The index is in `../DECISIONS.md`.

## D-005 · Serii multiple configurabile, numerotare fără goluri
- **Status:** superseded-by D-048
- **Date:** 2026-11-19
- **Rule:** Admin-ul configurează serii; fiecare are tipul de document (factură, proformă, chitanță) și formatul de număr. Seed: seria `Aa`. Storno-ul nu are serie proprie: ia mereu următorul număr din seria facturii originale. Numărul este secvențial, fără goluri și fără duplicate sub emiteri simultane. Proforma nu consumă număr din seria de facturi. Numărul se resetează la 1 la începutul fiecărui an, pe fiecare serie; anul vine din data emiterii, iar unicitatea e pe (serie, an, număr). Formatul după 9999 așteaptă Q-008.
- **Why:** Fișa (twist) cere numerotare sigură sub concurență și proforme fără număr de factură; clientul folosește seria `Aa` și stornează pe aceeași serie, deci un tip de serie „storno” nu ar fi folosit (Q-028). Clientul resetează numerele anual (INTERVIEW.md); userul a confirmat resetarea la planul schemei, 25.11.2026.
- **Rejected:** Doar seria `Aa` fixă, cu o serie de proforme separată și fixă; tipul de serie „storno”, obligatoriu sau opțional; un singur contor per serie, fără an.
- **Evidence:** interviul de scope, 19.11.2026 (întrebarea 2); INTERVIEW.md; docs/brief.md; răspunsul la Q-028, 19.11.2026; planul „Schema bazei de date”, aprobat 25.11.2026; `backend/src/main/resources/db/migration/V4__series_numbering.sql`.
- **Source:** user · confidence high

## D-006 · Toate regimurile de TVA, configurabile; facturi de test separate
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Aplicația suportă toate regimurile de TVA din fișă, configurabile: plătitor/neplătitor, TVA la încasare, taxare inversă, scutire, cote multiple pe aceeași factură, cu mențiunile legale. Cazurile pe care clientul nu le folosește se testează cu facturi de test, ținute separat de facturile reale din SAMPLES.md.
- **Why:** Fișa le cere, iar clientul folosește doar 21%, fără TVA la încasare, taxare inversă sau scutire.
- **Rejected:** Doar cazul clientului (plătitor, 21%, o singură cotă).
- **Evidence:** interviul de scope, 19.11.2026 (întrebarea 1); INTERVIEW.md; docs/brief.md.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-007 · Aritmetică decimală, rotunjire în trei variante configurabile
- **Status:** superseded-by D-050
- **Date:** 2026-11-19
- **Rule:** Toată aritmetica financiară se face în decimal/întregi (bani). Regula de rotunjire are trei variante, configurabile în setările firmei: TVA pe linie, TVA pe total, calcul pornind de la prețul cu TVA. Fiecare variantă e testată, inclusiv pe S1. Varianta implicită așteaptă Q-007.
- **Why:** Regula clientului nu e cunoscută (Q-007); pe S1 ambele calcule dau același rezultat.
- **Rejected:** O singură variantă fixă (TVA pe linie din net); amânarea rotunjirii până la Q-007.
- **Evidence:** interviul de scope, 19.11.2026 (întrebarea 4); SAMPLES.md (S1).
- **Source:** user · confidence high

## D-008 · Facturi în RON, EUR și USD cu ultimul curs BNR comunicat înaintea datei emiterii
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Facturile pot fi în RON, EUR sau USD. La EUR/USD se folosește ultimul curs comunicat de BNR anterior datei emiterii (în practică, cursul publicat în ziua bancară precedentă), conform art. 290 din Codul fiscal. Cursurile vin dintr-un import zilnic al XML-ului oficial BNR. „Curs de rezervă” și mențiunea pe factură apar doar dacă lipsește cursul din ziua bancară precedentă și se folosește unul mai vechi. Factura afișează echivalentul în RON. Clientul real facturează doar în RON, deci facturile în EUR/USD sunt facturi de test, ca la D-006. Confirmarea regulii de contabil: Q-033.
- **Why:** Fișa și Definition of Done cer facturi în EUR/USD cu echivalent corect în RON. BNR publică cursul zilei în jurul orei 13:00, iar art. 290 cere ultimul curs comunicat, deci cursul din ziua bancară precedentă e cazul normal, nu unul de rezervă (Q-031).
- **Rejected:** Doar RON, cu importul BNR păstrat fără folosire pe facturi (propunerea inițială, schimbată de user); cursul publicat chiar în ziua emiterii, cu orice alt curs marcat ca rezervă; ultimul curs publicat în momentul emiterii, inclusiv cel din aceeași zi.
- **Evidence:** decizia userului, 19.11.2026; docs/brief.md; INTERVIEW.md (valută); Q-009; răspunsul la Q-031, 19.11.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-013 · Discount ca procent pe linie
- **Status:** superseded-by D-049
- **Date:** 2026-11-19
- **Rule:** Fiecare linie are un discount procentual (implicit 0%), aplicat la valoarea liniei: cantitate × preț unitar fără TVA × (1 − discount/100). TVA-ul se calculează din valoarea după discount. Nu există discount pe total.
- **Why:** Fișa cere linii cu discount; forma a fost stabilită de user (Q-023).
- **Rejected:** Discount ca valoare; discount pe total; discount ca linie separată.
- **Evidence:** răspunsul la Q-023, 19.11.2026; `docs/design/mocks/DS-p21-invoice-form.html` (U.M. și discount la „Mai multe”).
- **Source:** user · confidence high

## D-014 · Seria proformei aleasă la salvare
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** La „Salvează ca proformă”, Operatorul alege seria dintr-o listă cu seriile de tip proformă (D-005); prima din listă e preselectată. Cazul fără nicio serie de proformă: D-017.
- **Why:** D-005 permite mai multe serii pe tip de document; răspunsul la Q-024.
- **Rejected:** O singură serie de proformă implicită, fără alegere.
- **Evidence:** răspunsul la Q-024, 19.11.2026; `docs/design/mocks/DS-p21-invoice-form.html` (starea „Salvează ca proformă”).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-015 · Mențiunile legale sunt automate și needitabile
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Mențiunile legale se adaugă automat din setările firmei (de exemplu art. 319 alin. 29, TVA la încasare), din cotele de pe linii (taxare inversă, scutire) și din cursul de rezervă (D-008). În formular apar doar ca text, sub totaluri, și numai când există; nu se editează.
- **Why:** D-006 cere mențiunile legale pentru fiecare regim; generarea automată evită o mențiune uitată sau greșită.
- **Rejected:** Mențiuni scrise sau editate de Operator în formular.
- **Evidence:** acceptat de user cu macheta DS-p21-invoice-form, 19.11.2026; SAMPLES.md (S1, mențiunea art. 319 alin. 29).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-016 · Termenul de plată implicit egal cu data emiterii
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Termenul de plată e implicit egal cu data emiterii și poate fi modificat. Nu poate fi înaintea datei emiterii (eroare lângă câmp).
- **Why:** La client, termenul de plată este aceeași zi cu emiterea (CONTEXT.md „Termen de plată”; S1).
- **Rejected:** Termen implicit la un număr fix de zile după emitere.
- **Evidence:** acceptat de user cu macheta DS-p21-invoice-form, 19.11.2026; SAMPLES.md (S1, observația 5).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-017 · Fără serie de proformă, butonul de proformă e dezactivat
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Dacă nu există nicio serie de tip proformă, butonul „Salvează ca proformă” e dezactivat și lângă el apare mesajul „Nu există nicio serie de proformă. Adăugați una în Serii.”. „Serii” e link spre DS-p21-series doar pentru Admin; Operatorul vede același text, fără link. Seed-ul nu conține o serie de proformă (doar `Aa`, D-005).
- **Why:** D-014 cere alegerea dintr-o listă de serii de proformă; răspunsul la Q-025 acoperă lista goală. Doar Admin-ul configurează seriile (D-012).
- **Rejected:** O serie de proformă în seed; butonul ascuns.
- **Evidence:** răspunsul la Q-025, 19.11.2026; `docs/design/mocks/DS-p21-invoice-form.html` (stările „Fără serie de proformă”).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-018 · Fără ciorne de factură
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Nu există ciorne. Formularul de factură are doar „Salvează ca proformă” și „Emite factura”; lista de facturi nu are statusul „Ciornă”.
- **Why:** Macheta aprobată avea „Salvează ciornă” fără nicio decizie sau cerință în spate; răspunsul la Q-026.
- **Rejected:** Ciorne editabile, fără număr, cu status propriu în listă.
- **Evidence:** răspunsul la Q-026, 19.11.2026; `docs/design/mocks/DS-p21-invoice-form.html`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-020 · Cotele de TVA într-un tabel populat prin migrare
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Cotele de TVA stau într-un singur loc: un tabel în baza de date, populat printr-o migrare Flyway: 21%, 11%, scutit (0%), taxare inversă (0%), fiecare cu codul de clasificare TVA pentru XML. Nu există ecran sau setare pentru cote. O cotă nouă înseamnă o migrare nouă.
- **Why:** Macheta oferea pe linie cote fără o sursă stabilită; o schimbare de lege (ca 19% → 21%) se face printr-o versiune nouă (Q-029).
- **Rejected:** Cote configurabile de Admin în setările firmei; ecran separat de cote; listă fixă scrisă direct în cod.
- **Evidence:** răspunsul la Q-029, 19.11.2026; `docs/design/mocks/DS-p21-invoice-form.html`; D-006.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-021 · Linia de factură din catalog, cu text liber permis
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Câmpul „Produs / serviciu” al liniei caută în catalogul de produse/servicii; la alegere completează denumirea, U.M., prețul și cota, toate modificabile pe linie. Se poate scrie și o denumire care nu e în catalog, cu U.M., preț și cotă completate de mână.
- **Why:** Scope-ul are catalog (DS-p21-products), iar pe S1 denumirea e scrisă pentru factura respectivă; răspunsul la Q-030.
- **Rejected:** Linie obligatoriu din catalog (editabilă sau nu).
- **Evidence:** răspunsul la Q-030, 19.11.2026; `docs/design/registry.yaml`; SAMPLES.md (S1).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-026 · O singură factură reală (S1); restul cazurilor cu facturi de test
- **Status:** superseded-by D-047
- **Date:** 2026-11-25
- **Rule:** S1 (Aa0060) este singura factură reală și trebuie să producă XML RO_CIUS valid (raportul validatorului în repo). Storno-ul, facturile în EUR/USD, cotele de TVA multiple, clientul persoană fizică și proforma se testează cu facturi de test, marcate clar ca test și ținute separat de S1. D-006 și D-008 rămân.
- **Why:** Clientul a refuzat să dea alte facturi în afară de S1 și nu folosește proforme; profesorul a confirmat pe 25.11.2026 că o singură factură reală e suficientă (Q-018, Q-006).
- **Rejected:** Cinci facturi reale, cum cere fișa.
- **Evidence:** răspunsurile la Q-018 și Q-006, 25.11.2026; INTERVIEW.md (follow-up 25.11.2026); SAMPLES.md.
- **Source:** user · confidence high

## D-027 · Factura copiază la emitere datele clientului, ale furnizorului, totalurile și mențiunile
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** La emitere, factura (și storno-ul, proforma) primește o copie a datelor clientului (tip, denumire, CIF, Reg. com., CNP, adresă, oraș, județ) și ale furnizorului (denumire, CIF, Reg. com., adresă, oraș, județ, IBAN, bancă), totalurile în monedă și în RON, TVA-ul pe cote (`invoice_vat_summary`) și mențiunile legale (`invoice_legal_note`). Liniile copiază denumirea, U.M., prețul și cota. O editare ulterioară a clientului, a firmei sau a catalogului nu schimbă factura.
- **Why:** Factura emisă nu se mai modifică (CONTEXT.md „Factură emisă”); PDF-ul și XML-ul trebuie să arate datele de la emitere.
- **Rejected:** Factura citește datele curente ale clientului și ale firmei prin FK.
- **Evidence:** planul „Schema bazei de date”, aprobat 25.11.2026 (A1); `V5__invoices.sql`.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## D-028 · Încasarea e în moneda facturii
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Suma unei încasări (`payment.amount`) e în moneda facturii pe care o încasează. Nu există curs pe încasare.
- **Why:** Clientul real facturează doar în RON (Q-009); facturile în EUR/USD sunt facturi de test (D-008).
- **Rejected:** Încasare într-o altă monedă decât factura, cu curs propriu.
- **Evidence:** planul „Schema bazei de date”, aprobat 25.11.2026 (A2); `V6__payments_receipts.sql`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-030 · Factura reține utilizatorul care a emis-o
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Fiecare factură, storno sau proformă are `issued_by`, utilizatorul care a emis-o (obligatoriu). Pe S1 (seed) este Operatorul de test „Ion Ionescu”, numele anonimizat de la „Întocmit de”.
- **Why:** PDF-ul SmartBill al clientului (S1) are „Întocmit de”.
- **Rejected:** none recorded.
- **Evidence:** planul „Schema bazei de date”, aprobat 25.11.2026 (A4); `samples/factura_Aa0060_anonimizata.pdf`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-031 · Precizia valorilor, fără rotunjire tăcută în baza de date
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Valorile zecimale sunt `numeric` fără scale fix, cu `CHECK (scale(x) <= n)`: sumele de bani cel mult 2 zecimale, cantitatea și prețul unitar cel mult 4, cursul BNR cel mult 4, discountul cel mult 2. Baza respinge o valoare cu mai multe zecimale în loc s-o rotunjească; rotunjirea se face explicit în cod (D-007). Nicio coloană `real` sau `double precision`. Excepție: `vat_rate.percent` (V1, `numeric(5,2)`).
- **Why:** `numeric(15,2)` ar rotunji în tăcere o valoare cu 3 zecimale și ar ascunde o rotunjire uitată în cod.
- **Rejected:** `numeric(p,s)` cu scale fix.
- **Evidence:** planul „Schema bazei de date”, aprobat 25.11.2026 (A5 și ajustarea 2); `MoneyColumnsIT`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-033 · Chitanța emisă și încasarea ei nu se modifică și nu se șterg
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Ca factura emisă, chitanța nu se mai modifică și nu se șterge (trigger pe `receipt`), ca numerotarea ei să rămână fără goluri (D-005). Încasarea care are chitanță nu se mai modifică și nu se șterge (trigger pe `payment`): chitanța nu are suma, factura și data ei, ci le ia de la încasare.
- **Why:** Chitanța are numerotare proprie, cu aceleași reguli ca facturile. Review-ul de securitate al PR #2 (25.11.2026) a arătat că un UPDATE pe încasare schimba retroactiv suma, factura și data chitanței.
- **Rejected:** Chitanță editabilă sau ștearsă după emitere; încasare cu chitanță editabilă.
- **Evidence:** planul „Schema bazei de date”, aprobat 25.11.2026 (A7); review-ul de securitate al PR #2, punctul 3, aprobat 25.11.2026; `V6__payments_receipts.sql`; `ReceiptImmutableIT`, `PaymentReceiptIT`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-045 · Datele de pornire ale producției: S1, chitanța ei și contoarele 60 și 21
- **Status:** superseded-by D-051
- **Date:** 2026-11-26
- **Rule:** Migrarea repetabilă `db/prod/R__prod_start.sql` rulează doar în producție, prin `SPRING_FLYWAY_LOCATIONS` (D-044), niciodată cu `db/seed`. Ea creează:
  - firma și clientul din S1, anonimizate ca în SAMPLES.md;
  - seriile `Aa` (factură și chitanță);
  - factura S1 (Aa0060, 10.11.2026, 297.52 + 62.48 = 360.00 RON, emisă de Admin), cu încasarea ei în numerar și chitanța Aa 0021 din aceeași zi;
  - contoarele Aa/2026: 60 la facturi și 21 la chitanțe.

  Numerele sunt alese, deci migrarea rulează ca proprietar al tabelelor și oprește cu `ALTER TABLE … DISABLE TRIGGER` doar `invoice_number`, `receipt_number` și `series_counter_guard`, în tranzacția ei, apoi le repornește. Nu folosește `session_replication_role`. Dacă una din seriile Aa are deja un contor, nu importă nimic și nu schimbă contorul.
- **Why:** Răspunsul la Q-039, fără superuser (Q-038). Catalogul cere date reale în seed, iar URL-ul live trebuie să arate date, consistente cu contoarele.
- **Rejected:** Ecran sau funcție „Ultimul număr emis” pentru Admin; doar contoarele, fără S1; `session_replication_role`, care cere superuser.
- **Evidence:** planul „Deploy pe Render, plan gratuit”, aprobat cu ajustarea S1 de Alexandru Cerghezan, 26.11.2026; `backend/src/test/java/ro/ulbs/p21/db/ProdStartIT.java`.
- **Source:** user · confidence high

## D-047 · Cinci facturi reale (S1–S5); restul cazurilor cu facturi de test
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** S1–S5 sunt facturile reale: Aa0060 (S1), Aa0056 (S2), Aa0067 (S3), Aa0068 (S4) și factura Bolt 88772 (S5), anonimizate în SAMPLES.md. Fiecare se reproduce în aplicație și produce XML RO_CIUS valid (raportul validatorului în repo). Storno-ul, facturile în EUR/USD, cotele de TVA multiple și proforma se testează cu facturi de test, marcate clar ca test și ținute separat de S1–S5. D-006 și D-008 rămân.
- **Why:** Pe 30.11.2026 clientul a dat, cu acordul lui, încă 4 facturi (Q-018); D-026 pornea de la refuzul lui.
- **Rejected:** S2–S4 în Definition of Done, cu factura Bolt doar ca referință.
- **Evidence:** cererea lui Alexandru Cerghezan, 30.11.2026; SAMPLES.md; `samples/`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-048 · Serii cu contor și serii externe
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Admin-ul configurează serii; fiecare are tipul de document (factură, proformă, chitanță), formatul de număr și modul de numerotare: `CONTOR` (implicit) sau `EXTERN`.
  - **CONTOR** (regula din D-005, neschimbată): numărul îl alocă baza de date la emitere, secvențial, fără goluri și fără duplicate sub emiteri simultane; un număr dat de apelant se ignoră. Numărul se resetează la 1 în fiecare an, pe fiecare serie; anul vine din data emiterii, iar unicitatea e pe (serie, an, număr). Storno-ul ia următorul număr din seria facturii originale. Proforma nu consumă număr din seria de facturi. Seed: seria `Aa`. Formatul după 9999 așteaptă Q-008.
  - **EXTERN**, doar pentru tipul factură: numărul se preia de pe factura emisă de platformă (ex. Bolt), e obligatoriu, e unic în serie indiferent de an și nu atinge contorul; golurile sunt permise. În seria EXTERN nu se emite storno. Seed: seria `Bolt`.
  - O serie folosită (are contor sau documente) nu-și mai schimbă numele, tipul, formatul sau modul.
- **Why:** S5 (Bolt 88772) e factură reală (D-047), dar numărul ei vine de la platformă, nu din contor.
- **Rejected:** Un tip de document nou pentru facturile de platformă; numere externe în seria `Aa`.
- **Evidence:** propunerea 1 aprobată de Alexandru Cerghezan, 30.11.2026; SAMPLES.md (S5); `backend/src/main/resources/db/migration/V9__external_series.sql`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-049 · Discount procentual pe linie și linie de reducere cu sumă fixă
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Fiecare linie are un discount procentual (implicit 0%), aplicat la valoarea liniei: cantitate × preț unitar × (1 − discount/100). În plus, o factură poate avea linii de reducere cu sumă fixă: cantitate negativă × preț pozitiv (S5: −1 × 1,40 = −1,40), discount 0%, cu aceeași cotă și aceeași regulă de rotunjire ca liniile normale (D-050). Prețul unitar nu e niciodată negativ (BR-27, fatal în EN 16931). Totalul facturii rămâne ≥ 0. Pe storno, semnele se inversează ca la orice linie. Nu există discount pe total.
- **Why:** S5 are linia „Reducere −1,40 / TVA −0,30” (D-047); un preț negativ ar pica validarea BR-27.
- **Rejected:** Preț unitar negativ; discount pe total.
- **Evidence:** propunerea 2 aprobată de Alexandru Cerghezan, 30.11.2026; răspunsul la Q-023; SAMPLES.md (S5); schematron-ul EN 16931 (BR-27, `flag="fatal"`).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-050 · Aritmetică decimală; rotunjirea implicită pornind de la prețul cu TVA, pe linie
- **Status:** superseded-by D-052
- **Date:** 2026-11-30
- **Rule:** Toată aritmetica financiară se face în decimal/întregi (bani). Regula de rotunjire are trei variante, configurabile în setările firmei: TVA pe linie, TVA pe total, calcul pornind de la prețul cu TVA. Implicit: **GROSS, pe fiecare linie**: valoarea cu TVA a liniei = cantitate × preț cu TVA × (1 − discount/100), rotunjită la 2 zecimale; netul = valoarea cu TVA / (1 + cotă), rotunjit la 2 zecimale, half-up, departe de zero; TVA-ul = valoarea cu TVA − netul. Pe cote: baza = Σ neturi, TVA = Σ TVA pe linii. Fiecare variantă e testată, inclusiv pe S1–S5.
- **Why:** Răspunsul la Q-007: singura metodă care reproduce S1–S5, inclusiv reducerea de pe S5 (−1,70 → −1,40 / −0,30).
- **Rejected:** O singură variantă fixă; TVA-ul liniilor calculat din net.
- **Evidence:** propunerea 3 aprobată de Alexandru Cerghezan, 30.11.2026, cu condiția verificării BR-CO-17 înainte de build; SAMPLES.md (S1–S5).
- **Source:** user · confidence high

## D-051 · Datele de pornire: S1–S5, chitanțele lor și contoarele 68 și 21
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Migrarea repetabilă `db/prod/R__prod_start.sql` rulează doar în producție, prin `SPRING_FLYWAY_LOCATIONS` (D-044), niciodată cu `db/seed`. Ea creează:
  - firma și clienții din S1–S5, anonimizați ca în SAMPLES.md;
  - seriile `Aa` (factură și chitanță, CONTOR) și `Bolt` (factură, EXTERN, D-048);
  - facturile S1–S4 pe seria `Aa`, emise de Admin, cu sumele exacte; S1 și S2 cu încasarea în numerar și chitanțele Aa 0021 și Aa 0020; S3 și S4 fără încasare;
  - S5 (Bolt 88772) pe seria `Bolt`, cu numărul preluat de pe factură;
  - contoarele Aa/2026: 68 la facturi și 21 la chitanțe, deci primele numere din aplicație sunt Aa0069 și Aa 0022.

  Numerele din seria `Aa` sunt alese, deci migrarea rulează ca proprietar al tabelelor și oprește cu `ALTER TABLE … DISABLE TRIGGER` doar `invoice_number`, `receipt_number` și `series_counter_guard`, în tranzacția ei, apoi le repornește. S5 trece prin trigger-ul normal (seria EXTERN). Nu folosește `session_replication_role`. Dacă una din seriile Aa are deja un contor, nu importă nimic și nu schimbă contorul. Seed-ul local (`db/seed`) are aceleași facturi.
- **Why:** Răspunsul la Q-047 (pe Render nu a rulat nimic; SmartBill a ajuns la Aa0068) și D-047; fără superuser (Q-038).
- **Rejected:** Ecran sau funcție „Ultimul număr emis” pentru Admin; doar contoarele, fără facturi; `session_replication_role`, care cere superuser; contoarele 60 și 21.
- **Evidence:** propunerea 4 aprobată de Alexandru Cerghezan, 30.11.2026; `backend/src/test/java/ro/ulbs/p21/db/ProdStartIT.java`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-052 · Rotunjirea implicită de la prețul cu TVA, pe linie; TVA pe cotă = Σ TVA pe linii, verificat contra BR-CO-17
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Toată aritmetica financiară se face în decimal/întregi (bani). Regula de rotunjire are trei variante, configurabile în setările firmei: TVA pe linie, TVA pe total, calcul pornind de la prețul cu TVA. Implicit (`company.rounding_rule = 'GROSS'`): **GROSS, pe fiecare linie**:
  - valoarea cu TVA a liniei = cantitate × preț cu TVA × (1 − discount/100), rotunjită la 2 zecimale;
  - netul = valoarea cu TVA / (1 + cotă), rotunjit la 2 zecimale, half-up, departe de zero;
  - TVA-ul = valoarea cu TVA − netul.

  Linia păstrează prețul cu TVA (`invoice_line.gross_unit_price`, niciodată negativ) și TVA-ul ei (`invoice_line.vat_amount`). Pe cote: baza = Σ neturi, TVA = Σ TVA pe linii. La emitere, pentru fiecare cotă, aplicația verifică |Σ TVA − rotunjit(bază × cotă, 2)| < 1,00 (BR-CO-17) și refuză emiterea cu un mesaj clar altfel; nicio linie nu se ajustează. Fiecare variantă e testată, inclusiv pe S1–S5; testele cu 2 și 200 de linii de 1,70 vin cu codul de emitere.
- **Why:** Răspunsul la Q-007: singura metodă care reproduce S1–S5 (S5: −1,70 → −1,40 / −0,30). BR-CO-17 e `flag="fatal"` în schematron-ul EN 16931, cu toleranță strict sub ±1 RON; abaterea crește cu numărul de linii (200 × 1,70: 1,20).
- **Rejected:** TVA pe cotă = rotunjit(bază × cotă), cu diferența pusă pe o linie; TVA-ul liniilor calculat din net.
- **Evidence:** propunerea aprobată de Alexandru Cerghezan, 30.11.2026; schematron-ul EN 16931 (ConnectingEurope, `EN16931-UBL-validation-preprocessed.sch`, BR-CO-17); artefactele RO_CIUS nu au putut fi citite (site-ul ANAF a închis conexiunea); SAMPLES.md (S1–S5).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-055 · Prețul din catalog e cu TVA
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Produsul din catalog are prețul unitar cu TVA (`product.gross_unit_price`, cel mult 4 zecimale, niciodată negativ), ca prețul liniei de factură (D-052). La alegerea produsului, linia primește prețul direct, fără conversie.
- **Why:** Factura primește prețul cu TVA ca intrare (D-052); un catalog cu preț fără TVA ar cere o conversie rotunjită la fiecare alegere, deci se putea pierde un ban.
- **Rejected:** Catalog cu prețul fără TVA, convertit în formular.
- **Evidence:** planul „Emiterea facturilor, cap-coadă (RON)”, aprobat de Alexandru Cerghezan, 30.11.2026; `backend/src/main/resources/db/migration/V11__invoice_issue.sql`; `ClientProductApiIT`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-056 · Data emiterii nu e înaintea ultimei facturi din serie și nici în viitor
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Data emiterii se poate modifica în formular, dar:
  - nu e după ziua de azi a firmei (Europe/Bucharest); verificat în aplicație (422 `ISSUE_DATE_IN_FUTURE`);
  - într-o serie CONTOR, nu e înaintea ultimei facturi din aceeași serie și același an; verificat în trigger-ul de numerotare, după alocarea numărului, deci sub lock-ul contorului (SQLSTATE `P0P21`, 422 `ISSUE_DATE_BEFORE_LAST`). Numărul refuzat nu se pierde.
  Seria EXTERN (D-048) și chitanțele nu au această verificare.
- **Why:** Numerele trebuie să rămână în ordinea cronologică a datelor (Q-037); verificarea sub lock ține și la emiteri simultane și la SQL direct.
- **Rejected:** Data emiterii mereu azi, needitabilă; fără verificare.
- **Evidence:** răspunsul la Q-037 în planul „Emiterea facturilor, cap-coadă (RON)”, Alexandru Cerghezan, 30.11.2026; `V11__invoice_issue.sql`; `IssueDateOrderIT`, `InvoiceCommitIT`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-058 · O încasare nu depășește restul de plată al facturii
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Pe o factură se pot înregistra mai multe încasări, parțiale, numerar sau transfer (D-028). Suma unei încasări nu depășește restul de plată = total + Σ storno-uri (negative) − Σ încasări; altfel 422 `PAYMENT_EXCEEDS_BALANCE`. Verificarea se face în aplicație, cu lock pe rândul facturii (PATTERN-006), și în trigger-ul `payment_balance` (V12, SQLSTATE `P0P22`), deci ține și la încasări simultane și la SQL direct. Data încasării nu e în viitor (ziua firmei, Europe/Bucharest) și nici înaintea emiterii facturii. La numerar se emite chitanța din seria de chitanțe, cu data încasării, în aceeași tranzacție (D-033); câte o chitanță pe încasare (Q-012). Storno-ul nu e limitat de încasări: un storno după plată face soldul negativ, adică suma de restituit clientului.
- **Why:** Răspunsul la Q-036: o plată peste total nu are sens pentru client și ar ascunde o greșeală de tastare.
- **Rejected:** Încasare peste total, ca avans sau plată în plus; doar avertisment; storno refuzat pe o factură plătită.
- **Evidence:** planul „Storno, încasări și sold”, aprobat de Alexandru Cerghezan, 30.11.2026 (întrebarea 1: storno pe factură plătită permis); `V12__storno_payments.sql`; `PaymentService.java`; `PaymentLimitIT`, `PaymentApiIT`, `StornoPaymentConcurrencyIT`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-059 · Storno total sau parțial, pe linii și cantități, legat de factura originală
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Un storno se emite pe o factură (FACTURA, în RON) dintr-o serie CONTOR; în seria EXTERN nu (D-048). Utilizatorul alege, pe fiecare linie, cantitatea de stornat (pozitivă; 0 = linia rămâne); implicit toată cantitatea rămasă.
  - Storno-ul ia următorul număr din seria facturii (D-048), cu data emiterii după D-056 și termenul de plată egal cu ea; clientul, furnizorul și mențiunile legale se copiază de pe factura originală.
  - Fiecare linie de storno are cantitatea cu semn opus liniei originale (linia de reducere, D-049, se stornează cu cantitate pozitivă) și e legată de ea (`invoice_line.original_line_id`). Σ cantităților stornate dintr-o linie nu trece de cantitatea ei; Σ totalurilor storno nu trece de totalul facturii; totalul unui storno e ≤ 0. Verificat în aplicație (lock pe factura originală) și în trigger-ele din V12 (SQLSTATE `P0P23`). Erori: 422 `STORNO_EXCEEDS_REMAINING`, `STORNO_TOTAL_POSITIVE`, `STORNO_NOT_ALLOWED`.
  - Valorile se calculează ca la emitere (D-052, BR-CO-17). O linie stornată pe tot restul ei ia exact ce a rămas nestornat din net și din TVA, deci mai multe storno-uri parțiale duc soldul exact la 0.
  - XML-ul e-Factura al storno-ului e o factură 380 cu cantitățile și sumele negative și `BillingReference` (BT-25, BT-26) spre factura originală; validat ca S1–S5 (D-057) și la validatorul ANAF (`docs/validation/STORNO-*`).
  - Factura cu Σ storno = −total are statusul „Stornată”.
- **Why:** Răspunsul la Q-010 (fișa cere storno parțial); clientul făcea doar storno total.
- **Rejected:** Storno doar total; storno pe sumă, fără linii; CreditNote 381 (alt document UBL, al doilea generator); recalcularea fiecărui storno parțial fără restul exact (ar lăsa diferențe de 0,01).
- **Evidence:** planul „Storno, încasări și sold”, aprobat de Alexandru Cerghezan, 30.11.2026; macheta DS-p21-storno-form confirmată, 30.11.2026; `V12__storno_payments.sql`; `InvoiceService.storno`; `StornoLimitIT`, `StornoApiIT`, `EFacturaStornoIT`; răspunsul ANAF `{"stare":"ok"}` pentru STORNO-S1 și STORNO-TEST, 30.11.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-061 · Ziua bancară: luni–vineri, fără sărbătorile legale din Codul muncii
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Pentru cursul BNR (D-008), zi bancară = luni–vineri, fără sărbătorile legale din Codul muncii, art. 139: 1–2 ianuarie, 6–7 ianuarie, 24 ianuarie, Vinerea Mare, Paștele și a doua zi de Paști (ortodox), 1 mai, 1 iunie, Rusaliile (duminica și lunea), 15 august, 30 noiembrie, 1 decembrie, 25–26 decembrie. Paștele ortodox se calculează în cod (algoritmul Meeus, calendarul iulian convertit). Factura folosește cursul din ziua bancară precedentă datei emiterii; dacă lipsește, ultimul curs mai vechi, cu „curs de rezervă” și mențiune. Zilele nelucrătoare ad-hoc nu sunt în calendar (Q-055).
- **Why:** BNR nu publică în sărbătorile legale (30.11 și 1.12.2026: ultimul curs e din 27.11). Fără calendar, o factură din 2.12 ar căuta cursul din 1.12 și ar fi marcată greșit „curs de rezervă”.
- **Rejected:** Doar luni–vineri; o bibliotecă de sărbători (dependență pentru 15 date pe an).
- **Evidence:** planul „Curs BNR și facturi în EUR/USD”, aprobat de Alexandru Cerghezan, 30.11.2026; fluxul `curs.bnr.ro/nbrfxrates10days.xml` din 30.11.2026 (ultimul curs: 27.11.2026).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-062 · Echivalentul în RON al facturii în valută și TVA-ul în RON în XML
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** La o factură în EUR/USD, calculul (D-052, BR-CO-17) se face în moneda facturii. Echivalentul în RON: `net_total_ron = round(net_total × curs, 2)`, `vat_total_ron = round(vat_total × curs, 2)`, half-up, iar `total_ron = net_total_ron + vat_total_ron`. XML-ul e-Factura are `TaxCurrencyCode` = RON și un al doilea `TaxTotal` cu `TaxAmount currencyID="RON"` = `vat_total_ron` (BT-6, BT-111; BR-53, BR-DEC-15, regula CIUS-RO pentru moneda TVA).
- **Why:** CIUS-RO cere TVA-ul în RON la facturile în valută; factura afișează echivalentul în RON (D-008).
- **Rejected:** Conversia pe fiecare linie sau pe fiecare cotă.
- **Evidence:** planul „Curs BNR și facturi în EUR/USD”, aprobat de Alexandru Cerghezan, 30.11.2026; schematron-ul CIUS-RO 1.0.9 (`RO16931-rules.sch`) și EN 16931 (BR-53).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-063 · PDF-ul facturii: Apache PDFBox 3 cu Liberation Sans încorporat, după aspectul S1
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** PDF-ul oricărei facturi emise și al oricărui storno (proforma nu are PDF) se generează pe server cu Apache PDFBox 3.0.x (Apache 2.0), din datele copiate la emitere (D-027). Fontul e Liberation Sans Regular și Bold (SIL OFL 1.1), din resursele aplicației, încorporat ca subset, ca diacriticele (ă, â, î, ș, ț) să iasă corect. Aspectul urmează factura reală S1: antetul cu „FACTURĂ” și numărul, data emiterii, cota TVA, banda „TOTAL PLATĂ”, Furnizor și Client, tabelul de linii, totalurile pe cote, termenul de plată, „Întocmit de” (D-030) și mențiunile legale (D-015); la EUR/USD cursul BNR cu data lui și echivalentul în Lei (D-008, D-062); pe un storno, trimiterea la factura originală (D-059). Etichetele au diacritice; numerele cu punct și datele ZZ/LL/AAAA, ca în S1. Textul lung se rupe pe rânduri; tabelul continuă pe pagina următoare cu capul repetat.
- **Why:** Cerut de Alexandru Cerghezan pentru predarea din 1.12.2026. PDFBox are licență permisivă (repo public, client real), dependențe mici și extrage și textul pentru teste, fără altă bibliotecă; Liberation Sans are metricile Arial, deci aspectul rămâne apropiat de SmartBill.
- **Rejected:** iText 7 (AGPL); OpenPDF (LGPL/MPL, obligații mai mari); openhtmltopdf / Flying Saucer (motor HTML, greu); JasperReports (greu); fonturile standard PDF (fără ș și ț).
- **Evidence:** planul „PDF-ul facturii și rapoartele CSV”, aprobat de Alexandru Cerghezan, 30.11.2026; `samples/factura_Aa0060_anonimizata.pdf`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-070 · Clienți și produse fără dubluri: același CIF/CNP sau aceeași denumire de produs
- **Status:** approved
- **Date:** 2026-12-01
- **Rule:** Un client nou sau editat nu poate avea același CIF (comparat fără `RO`) sau același CNP ca alt client, activ sau inactiv: 409 `CLIENT_DUPLICATE` cu `clientId` = clientul existent. Persoanele fizice fără CNP nu sunt dubluri între ele. Un produs nou sau editat nu poate avea aceeași denumire ca alt produs, activ sau inactiv, fără să conteze literele mari și spațiile de la capete: 409 `PRODUCT_DUPLICATE`. La editare se verifică doar un identificator sau o denumire schimbată, ca dublurile mai vechi să rămână editabile. Verificarea e în aplicație, sub un lock de tranzacție (`pg_advisory_xact_lock`), fără index unic.
- **Why:** Cerut în planul „Ecranele Clienți și Produse”. Fără index unic, ca o migrare să nu pice la deploy dacă producția are deja dubluri.
- **Rejected:** Index unic în baza de date; fără verificare de dubluri la produse.
- **Evidence:** planul „Ecranele Clienți și Produse”, aprobat de Alexandru Cerghezan, 01.12.2026; `ClientController.java`, `ProductController.java`; `ClientProductManageIT`.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## D-071 · Clienții și produsele nu se șterg, doar se dezactivează
- **Status:** approved
- **Date:** 2026-12-01
- **Rule:** Nu există ștergere de client sau de produs, nici pentru cele fără facturi. Clientul se dezactivează (cu confirmare) și se reactivează de pe pagina lui; produsul se dezactivează debifând „Activ” la editare. Un client sau un produs inactiv nu apare la căutarea din formularul de factură, iar un client inactiv nu mai poate fi facturat (422 `VALIDATION` `field` `clientId`); facturile emise, încasările și soldul rămân neschimbate (D-027). Admin și Operator dezactivează; Contabilul doar citește (D-012).
- **Why:** Cerut în planul „Ecranele Clienți și Produse”: un singur comportament, reversibil, care păstrează istoria.
- **Rejected:** Ștergere definitivă pentru clienții și produsele fără facturi.
- **Evidence:** planul „Ecranele Clienți și Produse”, aprobat de Alexandru Cerghezan, 01.12.2026; `ClientController.java`, `ProductController.java`, `ClientPage.tsx`, `ProductDialog.tsx`; `ClientProductManageIT`.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## D-072 · Reminder-e de plată pe email, prin SMTP din .env; job-ul automat oprit implicit
- **Status:** approved
- **Date:** 2026-12-01
- **Rule:** Reminder-ul de plată e un email text către emailul **curent** al clientului (nu o copie de la emitere, D-027), cu seria și numărul, data emiterii, termenul de plată, restul de plată în moneda facturii și PDF-ul facturii atașat (D-063); textul e cel din macheta DS-p21-invoice-view.
  - Se trimite doar pe o factură (nu storno, nu proformă) cu rest de plată > 0, la un client cu email (D-022), cel mult un reminder **reușit** pe zi (ora României) pe factură, manual sau automat. O trimitere eșuată intră în jurnal ca eroare și nu blochează reîncercarea.
  - Manual: „Trimite reminder” pe pagina facturii, Admin și Operator, pe orice factură neplătită (nu doar restantă), cu confirmare. Jurnalul (când, cui, manual sau automat, reușit sau eroare) e pe pagina facturii, pentru toate rolurile (D-012).
  - SMTP: Gmail, `smtp.gmail.com:587`, STARTTLS obligatoriu, parolă de aplicație; setările vin doar din `.env` pe server (`P21_SMTP_HOST`, `P21_SMTP_PORT`, `P21_SMTP_USERNAME`, `P21_SMTP_PASSWORD`, `P21_MAIL_FROM`), niciodată din repo. Fără `P21_SMTP_HOST`, aplicația spune „Emailul nu este configurat”.
  - Automat: job zilnic la 09:00, **oprit implicit**, pornit doar cu `P21_REMINDERS_AUTO=true`. Primul reminder la 3 zile după termen, apoi la cel puțin 7 zile după ultimul reminder reușit (manual sau automat), cel mult 3 reminder-e automate pe factură (`P21_REMINDERS_FIRST_DAYS`, `_REPEAT_DAYS`, `_MAX`).
- **Why:** Cerința „must” din fișă (Q-019); clientul nu trimite azi reminder-e, deci pornirea automată rămâne decizia owner-ului.
- **Rejected:** Ecranul Admin pentru șablon și regulă (DS-p21-reminders) în acest pas; index unic pe zi în baza de date (rândurile vechi din V7 au voie la mai multe pe zi; dublurile le oprește aplicația, PATTERN-014); email HTML.
- **Evidence:** planul „Remindere de plată pe email”, aprobat de Alexandru Cerghezan, 01.12.2026 (valorile 3 / 7 / 3, presupunerile, macheta și textul emailului); `V15__reminder_status.sql`; `backend/src/main/java/ro/ulbs/p21/invoices/ReminderService.java`, `ReminderController.java`, `ReminderJob.java`, `MailConfig.java`; `ReminderApiIT`, `ReminderDefaultsIT`, `ReminderSmtpDownIT`, `ReminderEmailTest`.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01
