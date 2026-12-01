# Decisions · e-Factura și clienți: export XML, clienți din România, identificare, email

> Topic file. The index is in `../DECISIONS.md`.

## D-009 · e-Factura: doar export XML, fără trimitere în SPV
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** e-Factura înseamnă export XML UBL 2.1 conform RO_CIUS, per factură și în lot, generat cu o bibliotecă XML (nu prin concatenare de stringuri). Aplicația nu trimite direct în SPV.
- **Why:** Fișa cere doar exportul; trimiterea în SPV ar cere un certificat digital calificat.
- **Rejected:** Trimitere directă în SPV prin API-ul ANAF.
- **Evidence:** interviul de scope, 19.11.2026 (întrebarea 13); docs/brief.md.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-010 · Doar clienți din România
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Clienții sunt din România: persoane juridice, PFA și persoane fizice. Codul de țară este mereu RO.
- **Why:** Clientul real nu are clienți din străinătate.
- **Rejected:** Clienți din alte țări.
- **Evidence:** interviul de scope, 19.11.2026 (întrebarea 11); INTERVIEW.md.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-019 · Persoana fizică se identifică prin CNP, opțional
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Clientul persoană fizică (D-010) se identifică prin CNP. CNP-ul e opțional; fără el, identificatorul din XML-ul e-Factura este `0000000000000` (13 zerouri). Persoana fizică e un tip de client distinct de PFA (CONTEXT.md).
- **Why:** RO_CIUS cere un identificator pentru cumpărător; CONTEXT.md contrazicea D-010 (Q-027).
- **Rejected:** CNP obligatoriu; scoaterea persoanelor fizice din scope.
- **Evidence:** răspunsul la Q-027, 19.11.2026; CONTEXT.md; D-010.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-022 · Email opțional la client; fără email, fără reminder
- **Status:** approved
- **Date:** 2026-11-19
- **Rule:** Clientul are un câmp email, opțional. Fără email, reminder-ul automat nu se trimite pentru facturile acelui client, iar „Trimite reminder” e dezactivat, cu un mesaj care explică de ce. Textul mesajului se stabilește la macheta DS-p21-invoice-view.
- **Why:** Reminder-ele de plată se trimit pe email, dar datele clientului nu aveau email (Q-032).
- **Rejected:** Email obligatoriu; mai multe adrese de email pe client.
- **Evidence:** răspunsul la Q-032, 19.11.2026; docs/scope.md; Q-019.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-19

## D-032 · Adresa are județul obligatoriu, în cod ISO
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Firma, clientul și copiile lor de pe factură au adresă, oraș și județ obligatorii. Județul e codul ISO 3166-2:RO (de ex. `RO-SB`).
- **Why:** RO_CIUS cere subdiviziunea țării pentru adresele din România (D-009, D-010).
- **Rejected:** Județ opțional; județul ca text liber.
- **Evidence:** planul „Schema bazei de date”, aprobat 25.11.2026 (A6); `V2__company_users.sql`, `V3__clients_products.sql`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-057 · XML-ul e-Factura: DOM din JDK, validat în CI cu UBL 2.1, CIUS-RO 1.0.9 și EN 16931 1.3.17
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:**
  - XML-ul (UBL 2.1 Invoice, `CustomizationID` CIUS-RO 1.0.1) se construiește cu DOM din JDK (`DocumentBuilderFactory`/`TransformerFactory.newDefaultInstance()`), din copia de la emitere (D-027); fără dependență nouă în producție și fără validare la runtime.
  - Se validează în testele backend, deci în CI: schema OASIS UBL 2.1, schematron-ul ANAF CIUS-RO 1.0.9 (cu regulile EN 16931 pe care se bazează) și schematron-ul EN 16931 UBL 1.3.17, rulate cu Saxon-HE doar în test. Orice eroare `fatal` pe S1–S5 pică build-ul; avertismentele apar în rapoarte.
  - Fișierele de validare stau în `backend/src/test/resources/efactura/`, cu sursa, versiunea și SHA-256 în `SOURCES.md`. O versiune nouă intră ca director nou.
  - Rapoartele S1–S5 și răspunsul validatorului oficial ANAF stau în `docs/validation/`.
  - Numărul din XML (BT-1) e cel tipărit pe factură: seria CONTOR cu numele seriei (`Aa0060`), seria EXTERN doar cu numărul platformei (`88772`). U.M. „1”/„buc”/„bucată” → H87, orice altă U.M. → C62.
- **Why:** D-009 cere generarea cu o bibliotecă XML și validarea; versiunile trebuie fixate ca un test să însemne același lucru peste timp. Site-ul MF cu artefactele nu răspunde, iar validatorul live ANAF rămâne arbitrul.
- **Rejected:** Concatenare de stringuri; ph-ubl/JAXB (dependență mare pentru un document); validare la runtime în producție (ar aduce Saxon în imagine).
- **Evidence:** planul „Export e-Factura”, aprobat de Alexandru Cerghezan, 30.11.2026 (A1 cu `88772`, A2, A7); `EFacturaXml.java`, `EFacturaSamplesIT`, `EFacturaValidator`; `docs/validation/`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-060 · Validările CIUS-RO la intrare: sectorul în București și denumirea liniei de cel mult 100 de caractere
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:**
  - La crearea clientului cu județul `RO-B`, localitatea e unul din `SECTOR1` … `SECTOR6` (BR-RO-100): formularul arată o listă cu sectoarele, iar serverul normalizează („sector 3” → `SECTOR3`) și refuză altceva cu 422 `VALIDATION` `field` `city`.
  - Denumirea unei linii are cel mult 100 de caractere la emitere și la previzualizare (BR-RO-L100): 422 `VALIDATION` `field` `lines[i].name`, cu mesaj în formular. Coloana `invoice_line.name` rămâne de 300.
- **Why:** Răspunsurile la Q-052 și Q-053: ambele reguli sunt fatale la ANAF; e mai simplu să nu intre date pe care XML-ul nu le poate purta.
- **Rejected:** Transformarea la export; mutarea restului denumirii în descrierea articolului (BT-154).
- **Evidence:** planul „Storno, încasări și sold”, aprobat de Alexandru Cerghezan, 30.11.2026; `ClientController.java`, `InvoiceService.java`, `NewClientDialog.tsx`, `invoiceForm.ts`; `ClientProductApiIT`, `InvoiceIssueIT`, `storno.test.ts`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-30

## D-069 · CIF-ul și CNP-ul clientului au cifra de control verificată
- **Status:** approved
- **Date:** 2026-12-01
- **Rule:** La crearea și la editarea unui client, pe server și în formular: CIF-ul (2–10 cifre, cu sau fără `RO`) are ultima cifră egală cu cifra de control calculată cu cheia `753217532` (cifrele fără cea de control, completate cu zerouri la stânga până la 9; suma × 10 mod 11, iar 10 devine 0); CNP-ul (13 cifre, opțional la persoana fizică, D-019) are ultima cifră egală cu suma primelor 12 cifre ponderate cu `279146358279`, mod 11, iar 10 devine 1. Altfel 422 `VALIDATION` cu `field` `cif` sau `cnp`; formularul spune că cifra de control nu se potrivește. Clienții deja salvați nu se verifică retroactiv; la editare, un CIF vechi greșit trebuie corectat. **Excepție explicită:** CNP-ul `0000000000000`, convenția ANAF pentru persoana fizică fără CNP (D-019, ca la clientul S5), e acceptat ca atare (`RoIds.NO_CNP`, `NO_CNP` în `clients.ts`) și nu e niciodată o dublură (D-070), la fel ca un CNP gol. Clientul S5 e salvat cu CNP gol; zerourile le pune XML-ul.
- **Why:** Cerut de Alexandru Cerghezan în planul „Ecranele Clienți și Produse”: un CIF greșit ajunge în XML-ul e-Factura; până atunci se verifica doar forma.
- **Rejected:** Doar forma (2–10 cifre / 13 cifre); cifra de control doar la CIF.
- **Evidence:** planul „Ecranele Clienți și Produse”, aprobat de Alexandru Cerghezan, 01.12.2026; `backend/src/main/java/ro/ulbs/p21/web/RoIds.java`, `frontend/src/clients.ts`; `RoIdsTest`, `ClientProductManageIT`, `clients.test.ts`; excepția pentru 13 zerouri, cerută de Alexandru Cerghezan pe 01.12.2026 (`ClientProductManageIT.thirteenZerosIsAcceptedAsNoCnpAndIsNeverADuplicate`, `RoIdsTest.thirteenZerosIsTheNoCnpConvention`).
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01
