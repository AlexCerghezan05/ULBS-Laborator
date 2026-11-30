# Open questions · Facturare: proforme, rotunjire, numerotare, curs, storno, linii

> Topic file. The index is in `../OPEN-QUESTIONS.md`.

## Q-006 · Proforme
- **Status:** answered
- **Answer:** Clientul nu folosește proforme (confirmat telefonic, 25.11.2026). Proformele rămân în scope pentru că le cere fișa (D-014, D-017) și se testează cu date de test, ca la D-006 și D-008 (Alexandru Cerghezan, 25.11.2026).
- **Context:** Clientul a spus atât „nu folosesc proforme”, cât și că proforma devine factură după plată. Le folosește sau nu?
- **Blocks:** Fluxul proformă → factură.
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)

## Q-007 · Regula de rotunjire
- **Status:** answered
- **Answer:** Implicit GROSS, pe fiecare linie (D-050): netul = valoarea cu TVA a liniei / (1 + cotă), rotunjit la 2 zecimale, half-up, departe de zero; TVA = valoarea cu TVA − netul; pe cote se însumează. Reproduce S1–S5, inclusiv reducerea de pe S5 (−1,70 → −1,40 / −0,30). BR-CO-17 e fatală în EN 16931, dar acceptă o abatere strict sub ±1 RON față de bază × cotă (Alexandru Cerghezan, 30.11.2026). Decizia: D-052 (în locul lui D-050).
- **Context:** Răspunsul a fost „nu rotunjesc TVA-ul”. Pe S1 netul pare calculat din prețul cu TVA (360 / 1.21). Se calculează TVA-ul pe fiecare linie sau pe total, și pornind de la prețul cu TVA sau fără?
- **Blocks:** Calculul TVA și testele de rotunjire.
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md); facturile S2–S5, 30.11.2026

## Q-008 · Formatul numărului
- **Status:** open
- **Context:** Ce se întâmplă după 9999 (5 cifre? altă serie?). Resetarea anuală e stabilită (D-005, 25.11.2026): numărul pornește de la 1 în fiecare an, pe serie, iar anul din data emiterii deosebește `Aa0001` din 2025 de `Aa0001` din 2026. Rămâne deschis doar formatul după 9999.
- **Blocks:** Formatul numărului după 9999 (`series.number_width`, afișarea).
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)

## Q-009 · Cursul BNR
- **Status:** open
- **Context:** Clientul facturează doar în RON, dar a spus că folosește cursul BNR din ziua emiterii. La ce îl folosește?
- **Blocks:** Importul cursului BNR (cum îl folosește clientul).
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)
- **Confirmed:** 2026-11-30

## Q-010 · Storno parțial
- **Status:** answered
- **Answer:** Storno total sau parțial pe o factură emisă: se aleg liniile și cantitățile, cu cantități negative, în aceeași serie, legat de originală, fără să depășească ce a rămas nestornat (Alexandru Cerghezan, 30.11.2026, planul „Storno, încasări și sold”). Decizia: D-059.
- **Context:** Clientul a făcut doar storno total. Cum ar arăta un storno parțial pentru el (fișa îl cere)?
- **Blocks:** Storno parțial.
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)
- **Confirmed:** 2026-11-30

## Q-011 · Ce înseamnă o „bucată”
- **Status:** open
- **Context:** La închiriere / transport, ce reprezintă cantitatea 1 (o cursă, o închiriere de N zile)? Cum arată o linie tipică?
- **Blocks:** Liniile de factură și U.M. implicită.
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)
- **Confirmed:** 2026-11-25

## Q-015 · U.M. „1” vs „buc”
- **Status:** answered
- **Answer:** U.M. implicită pentru o linie scrisă liber e „buc”, modificabilă la „Mai multe” (Alexandru Cerghezan, 30.11.2026, planul „Emiterea facturilor, cap-coadă (RON)”). Facturile reale S1–S4 rămân cu „1”, ca în SmartBill.
- **Context:** Pe factura Aa0060 coloana U.M. conține „1”, iar la interviu clientul a spus „bucăți”. E o setare greșită în SmartBill?
- **Blocks:** U.M. implicită.
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)

## Q-023 · Forma discountului
- **Status:** answered
- **Answer:** Discount ca procent pe linie (Alexandru Cerghezan, 19.11.2026). Decizia: D-013.
- **Context:** Fișa cere „linii cu discount”. Discountul e procent sau valoare? Se aplică pe linie, pe total sau ca linie separată (cum face SmartBill)? Macheta DS-p21-invoice-form îl desenează ca procent pe linie.
- **Blocks:** Coloana „Discount” din formularul de factură, calculul valorii pe linie, XML-ul (AllowanceCharge).
- **Who answers:** Alexandru Cerghezan
- **Source:** macheta DS-p21-invoice-form, 19.11.2026; docs/scope.md

## Q-024 · Seria proformei
- **Status:** answered
- **Answer:** La „Salvează ca proformă” Operatorul alege seria dintr-o listă cu seriile de tip proformă; prima e preselectată (Alexandru Cerghezan, 19.11.2026). Decizia: D-014.
- **Context:** La „Salvează ca proformă”, ce serie primește proforma? Una implicită pe tipul „proformă”, sau Operatorul o alege în formular când există mai multe (D-005)?
- **Blocks:** Butonul „Salvează ca proformă” din formularul de factură.
- **Who answers:** Alexandru Cerghezan
- **Source:** macheta DS-p21-invoice-form, 19.11.2026; D-005

## Q-025 · Nicio serie de proformă
- **Status:** answered
- **Answer:** Butonul „Salvează ca proformă” e dezactivat și lângă el apare mesajul „Nu există nicio serie de proformă. Adaugă una în Serii.”; linkul spre Serii apare doar pentru Admin. Nu se adaugă serie de proformă în seed (Alexandru Cerghezan, 19.11.2026). Decizia: D-017 (mesajul la forma de politețe, D-011).
- **Context:** D-014: la „Salvează ca proformă” Operatorul alege dintr-o listă cu seriile de tip proformă. Ce se întâmplă când Admin-ul nu a configurat nicio serie de proformă (seed-ul are doar `Aa`)? Butonul e dezactivat, apare un mesaj cu link spre serii, sau seed-ul primește și o serie de proformă?
- **Blocks:** Butonul „Salvează ca proformă” fără serii de proformă; seed-ul seriilor.
- **Who answers:** Alexandru Cerghezan
- **Source:** macheta DS-p21-invoice-form, 19.11.2026; D-005, D-014

## Q-026 · Ciorne de factură
- **Status:** answered
- **Answer:** Ciornele nu intră în scope. Butonul „Salvează ciornă” dispare din macheta DS-p21-invoice-form; formularul are doar „Salvează ca proformă” și „Emite factura” (Alexandru Cerghezan, 19.11.2026). Decizia: D-018.
- **Context:** Macheta aprobată DS-p21-invoice-form are butonul „Salvează ciornă”, dar nicio decizie și nici docs/scope.md nu descriu ciornele (factură salvată fără număr, editabilă până la emitere, cu status propriu în listă).
- **Blocks:** Butoanele formularului de factură; statusurile din lista de facturi.
- **Who answers:** Alexandru Cerghezan
- **Source:** macheta DS-p21-invoice-form, 19.11.2026; docs/scope.md

## Q-028 · Seria de tip storno
- **Status:** answered
- **Answer:** Tipul de document „storno” dispare din serii; tipurile rămân factură, proformă și chitanță. Storno-ul ia mereu următorul număr din seria facturii originale (Alexandru Cerghezan, 19.11.2026). Decizia: D-005 (schimbată).
- **Context:** D-005 dă fiecărei serii un tip de document (factură, proformă, storno, chitanță), dar spune și că storno-ul folosește seria facturii, deci o serie de tip storno nu ar fi folosită.
- **Blocks:** Tipurile de document ale seriilor (DS-p21-series); numerotarea storno-ului.
- **Who answers:** Alexandru Cerghezan
- **Source:** D-005; docs/scope.md; INTERVIEW.md

## Q-029 · Lista cotelor de TVA
- **Status:** answered
- **Answer:** Cotele 21%, 11%, scutit (0%), taxare inversă (0%), fiecare cu codul de clasificare TVA pentru XML, stau într-un singur loc: un tabel în baza de date populat printr-o migrare, fără ecran sau setare. O cotă nouă înseamnă o migrare nouă (Alexandru Cerghezan, 19.11.2026; răspunsul inițial „fixă în cod” a fost precizat la aprobare). Decizia: D-020.
- **Context:** Macheta DS-p21-invoice-form oferă pe linie cotele 21%, 11%, Scutit, Taxare inversă, dar nicio decizie nu spunea de unde vine lista și nu există un ecran pentru cote.
- **Blocks:** Câmpul „Cotă TVA” din formularul de factură și de produs; codurile de clasificare TVA din XML.
- **Who answers:** Alexandru Cerghezan
- **Source:** macheta DS-p21-invoice-form, 19.11.2026; D-006

## Q-030 · Linia de factură: catalog sau text liber
- **Status:** answered
- **Answer:** Câmpul liniei caută în catalogul de produse/servicii; la alegere completează denumirea, U.M., prețul și cota, toate modificabile pe linie. Se poate scrie și o denumire care nu e în catalog, cu U.M., preț și cotă completate de mână (Alexandru Cerghezan, 19.11.2026). Decizia: D-021.
- **Context:** Registry-ul spune „linii (produs, …)” și scope-ul are catalog (DS-p21-products), dar macheta DS-p21-invoice-form arată doar o denumire; pe S1 denumirea pare scrisă pentru factură.
- **Blocks:** Câmpul „Produs / serviciu” din formularul de factură.
- **Who answers:** Alexandru Cerghezan
- **Source:** macheta DS-p21-invoice-form, 19.11.2026; docs/design/registry.yaml; SAMPLES.md (S1)

## Q-031 · Ce curs BNR folosește factura
- **Status:** answered
- **Answer:** Factura în EUR/USD folosește ultimul curs comunicat de BNR anterior datei emiterii (în practică, cursul din ziua bancară precedentă), conform art. 290 din Codul fiscal. „Curs de rezervă” și mențiunea apar doar dacă lipsește cursul din ziua bancară precedentă și se folosește unul mai vechi (Alexandru Cerghezan, 19.11.2026; formularea inițială „ultimul curs publicat în momentul emiterii” a fost schimbată la aprobare). Decizia: D-008 (schimbată). Confirmarea contabilului: Q-033.
- **Context:** BNR publică cursul zilei în jurul orei 13:00. D-008 spunea „cursul BNR din ziua emiterii”, iar macheta DS-p21-invoice-form trata cursul din ziua precedentă ca rezervă.
- **Blocks:** Alegerea cursului la emitere; marcajul „curs de rezervă” (D-008, D-015); starea EUR din macheta DS-p21-invoice-form.
- **Who answers:** Alexandru Cerghezan
- **Source:** D-008; macheta DS-p21-invoice-form, 19.11.2026; docs/brief.md

## Q-033 · Contabilul confirmă regula cursului BNR
- **Status:** open
- **Context:** D-008 folosește la facturile în EUR/USD ultimul curs comunicat de BNR anterior datei emiterii (în practică, cursul din ziua bancară precedentă), conform art. 290 din Codul fiscal, iar „curs de rezervă” doar când lipsește și cursul din ziua bancară precedentă. Contabilul confirmă că asta e regula pe care o aplică și că mențiunea pentru cursul de rezervă e potrivită?
- **Blocks:** Confirmarea regulii din D-008 (construcția merge înainte pe D-008 aprobat).
- **Who answers:** contabilul clientului, prin Alexandru Cerghezan (contactul: Q-005)
- **Source:** răspunsul la Q-031, 19.11.2026; D-008
- **Confirmed:** 2026-11-30

## Q-034 · Motivul de scutire pentru XML
- **Status:** open
- **Context:** RO_CIUS cere, pentru categoriile TVA `E` (scutit) și `AE` (taxare inversă), un motiv de scutire: cod VATEX (BT-121) sau text (BT-120). Pentru `AE` codul e cunoscut (`VATEX-EU-AE`); pentru `E` depinde de articolul de lege aplicat, pe care nu-l cunoaștem. Tabelul cotelor (D-020) nu are încă motivul.
- **Blocks:** Exportul XML (D-009) pentru liniile scutite și cu taxare inversă; o eventuală coloană nouă în tabelul cotelor (migrare nouă, D-020).
- **Who answers:** Alexandru Cerghezan (din legislație; ideal confirmat de contabil, Q-005)
- **Source:** planul „Scheletul proiectului”, 19.11.2026; D-020
- **Confirmed:** 2026-11-25

## Q-037 · Numerele de factură în ordinea cronologică a datei emiterii
- **Status:** answered
- **Answer:** Data emiterii se poate modifica, dar nu e după ziua de azi și nu e înaintea ultimei facturi din aceeași serie CONTOR și același an; verificarea e în trigger-ul de numerotare, sub lock-ul contorului (Alexandru Cerghezan, 30.11.2026, planul „Emiterea facturilor, cap-coadă (RON)”). Decizia: D-056.
- **Context:** Numerotarea (D-005) garantează numere fără goluri și fără duplicate, dar schema nu împiedică o factură cu număr mai mare și dată de emitere mai veche decât precedenta din aceeași serie (de ex. Aa0061 din 09.11 după Aa0060 din 10.11). Trebuie ca data emiterii să nu scadă odată cu numărul? Se verifică în baza de date sau în aplicație, și ce se întâmplă cu o factură emisă cu dată în trecut?
- **Blocks:** Validarea datei emiterii în formularul de factură; o eventuală constrângere pe `invoice`.
- **Who answers:** Alexandru Cerghezan (ideal confirmat de contabil, Q-005)
- **Source:** planul „Schema bazei de date”, 25.11.2026 (sugestie)

## Q-039 · Contorul inițial al unei serii la deploy (continuarea din SmartBill)
- **Status:** answered
- **Answer:** O migrare repetabilă care rulează doar în producție (`db/prod/R__prod_start.sql`) importă factura S1 (Aa0060) și chitanța ei (Aa 0021) cu numerele lor și pune contoarele Aa/2026 la 60 și 21. Rulează ca proprietar al tabelelor și oprește trigger-ele de numerotare și garda contorului doar în tranzacția ei, fără `session_replication_role`. Nu suprascrie un contor existent. Următoarele numere sunt Aa0061 și Aa 0022; din 2027 numerotarea pornește de la 1 (D-005). O singură dată, la primul deploy; fără ecran (Alexandru Cerghezan, 26.11.2026, planul „Deploy pe Render”). Decizia: D-045.
- **Context:** Clientul a emis în SmartBill facturi până la Aa0060 (S1) în 2026, deci în aplicație prima factură trebuie să fie Aa0061 (la fel pentru chitanțele `Aa`, ultima cunoscută 0021). Contorul `series_counter` se schimbă acum doar din trigger-ul de numerotare (V4); seed-ul local îl setează cu trigger-ele oprite (`session_replication_role`), ceea ce cere superuser, iar în producție aplicația nu va fi superuser (Q-038). Cum se setează contorul inițial la deploy: o migrare per instalare, o funcție permisă doar Admin-ului și doar cât seria nu are documente în anul respectiv, un ecran „Ultimul număr emis” la DS-p21-series? Cine o face, o singură dată sau și la începutul unui an?
- **Blocks:** Deploy-ul live (Q-021, Q-038): prima factură emisă în aplicație pentru client; seria de chitanțe.
- **Who answers:** Alexandru Cerghezan
- **Source:** cererea lui Alexandru Cerghezan, 25.11.2026, după review-ul de securitate al PR #2
- **Confirmed:** 2026-11-26

## Q-047 · Ultimele numere emise în SmartBill la trecerea pe aplicație
- **Status:** answered
- **Answer:** Pe Render nu a rulat nimic. Contoarele de pornire Aa/2026 sunt 68 la facturi și 21 la chitanțe, deci primele numere din aplicație sunt Aa0069 și Aa 0022 (Alexandru Cerghezan, 30.11.2026). Schimbă D-045: propunere în așteptare.
- **Context:** D-045 pune contoarele Aa/2026 la 60 (facturi) și 21 (chitanțe), după S1. Facturile primite pe 30.11.2026 arată că în SmartBill s-au emis deja cel puțin Aa0067 și Aa0068 (23.11.2026), deci prima factură din aplicație (Aa0061) ar dubla un număr existent. Ultima chitanță cunoscută rămâne Aa 0021, dar nu știm dacă au urmat altele (Aa0067 și Aa0068 nu erau încasate la emitere). Care sunt ultimul număr de factură și ultimul număr de chitanță din seria Aa în SmartBill în ziua în care clientul trece pe aplicație? A rulat deja `R__prod_start.sql` pe Render, cu contoarele 60 și 21?
- **Blocks:** Contoarele din D-045 (`db/prod/R__prod_start.sql`); prima factură și prima chitanță reală emise în aplicație.
- **Who answers:** Alexandru Cerghezan (numerele vin de la client, Aura Logistic SRL)
- **Source:** facturile Aa0056, Aa0067, Aa0068 primite pe 30.11.2026 (SAMPLES.md)

## Q-048 · U.M. pe factura Bolt (S5)
- **Status:** answered
- **Answer:** S5 rămâne cu „buc” pe ambele linii; în XML, „buc” (ca și „1”) devine codul UN/ECE H87 (Alexandru Cerghezan, 30.11.2026, planul „Export e-Factura”). Decizia: D-057.
- **Context:** PDF-ul S5 (Bolt 88772) nu are coloana U.M., dar `invoice_line.unit` e obligatorie și apare în XML (BT-130). Seed-ul și pornirea producției pun provizoriu „buc” pe ambele linii (cursa și reducerea). Ce U.M. folosește platforma în XML-ul ei (de ex. bucată, C62, sau cursă)?
- **Blocks:** XML-ul S5 (D-047); U.M. din seed și din `R__prod_start.sql` pentru S5.
- **Who answers:** Alexandru Cerghezan (din XML-ul Bolt al facturii sau de la client)
- **Source:** build-ul D-051, 30.11.2026; SAMPLES.md (S5)

## Q-050 · Regulile de rotunjire LINE și TOTAL la emitere
- **Status:** open
- **Context:** D-052 cere trei variante configurabile (TVA pe linie, TVA pe total, de la prețul cu TVA), fiecare testată. Emiterea din 30.11.2026 implementează doar GROSS, implicită: cu `company.rounding_rule` LINE sau TOTAL, API-ul refuză emiterea (409 `ROUNDING_RULE_UNSUPPORTED`). LINE și TOTAL pornesc de la prețul fără TVA, deci formularul ar avea alt câmp de preț. Când se fac, cu ce intrare în formular și cine poate schimba regula (DS-p21-company-settings nu există încă)?
- **Blocks:** Partea din D-052 cu variantele LINE și TOTAL.
- **Who answers:** Alexandru Cerghezan
- **Source:** planul „Emiterea facturilor, cap-coadă (RON)”, 30.11.2026

## Q-051 · Factura unei firme neplătitoare de TVA
- **Status:** open
- **Context:** D-006 cere și regimul „neplătitor de TVA”. Emiterea din 30.11.2026 refuză emiterea dacă `company.vat_payer` e fals (409 `COMPANY_NOT_VAT_PAYER`): nu e stabilit ce cotă au liniile, ce mențiune apare pe factură și ce categorie primește XML-ul (de ex. O, „nu face obiectul TVA”).
- **Blocks:** Emiterea pentru o firmă neplătitoare de TVA (D-006).
- **Who answers:** Alexandru Cerghezan (ideal confirmat de contabil, Q-005)
- **Source:** planul „Emiterea facturilor, cap-coadă (RON)”, 30.11.2026

## Q-052 · Localitatea clienților din București (SECTOR1–SECTOR6)
- **Status:** answered
- **Answer:** Se validează la crearea clientului: cu județul RO-B, localitatea e SECTOR1–SECTOR6, aleasă dintr-o listă (Alexandru Cerghezan, 30.11.2026, planul „Storno, încasări și sold”). Decizia: D-060.
- **Context:** CIUS-RO (BR-RO-100, fatală) cere ca, pentru județul `RO-B`, localitatea din XML să fie `SECTOR1` … `SECTOR6`. Clientul S5 are deja `SECTOR1`, dar formularul „Client nou” (și firma) acceptă orice text la localitate, de ex. „București”, iar XML-ul acelei facturi ar fi respins de ANAF. Se validează localitatea la crearea clientului (listă cu sectoarele când județul e `RO-B`), se transformă la export sau rămâne responsabilitatea utilizatorului?
- **Blocks:** XML valid pentru clienții noi din București.
- **Who answers:** Alexandru Cerghezan
- **Source:** planul „Export e-Factura”, 30.11.2026 (A9)
- **Confirmed:** 2026-11-30

## Q-053 · Denumirea liniei mai lungă de 100 de caractere în XML
- **Status:** answered
- **Answer:** Denumirea liniei are cel mult 100 de caractere, validat la emitere și în formular (Alexandru Cerghezan, 30.11.2026, planul „Storno, încasări și sold”). Decizia: D-060.
- **Context:** CIUS-RO (BR-RO-L100, fatală) acceptă cel mult 100 de caractere la numele articolului (BT-153), dar `invoice_line.name` are până la 300 și formularul nu limitează textul. O factură cu o linie mai lungă (de ex. starea „text lung” din DS-p21-invoice-form) se emite, dar XML-ul ei e respins de ANAF. Se limitează denumirea la 100 de caractere la emitere, se mută restul în descrierea articolului (BT-154) la export, sau altceva?
- **Blocks:** XML valid pentru liniile cu denumire lungă.
- **Who answers:** Alexandru Cerghezan
- **Source:** build-ul „Export e-Factura”, 30.11.2026 (schematron-ul CIUS-RO 1.0.9)
- **Confirmed:** 2026-11-30


## Q-054 · Storno pe facturi în EUR/USD
- **Status:** open
- **Context:** Storno-ul (D-059) e permis doar pe facturi în RON. Pe o factură în valută: storno-ul folosește cursul facturii originale sau cursul de la data storno-ului (D-008)?
- **Blocks:** Storno pe facturi în EUR/USD (`stornoAllowed` rămâne doar RON).
- **Who answers:** Alexandru Cerghezan (ideal confirmat de contabil, Q-005)
- **Source:** planul „Curs BNR și facturi în EUR/USD”, 30.11.2026

## Q-055 · Zilele nelucrătoare ad-hoc în calendarul bancar
- **Status:** open
- **Context:** D-061 cunoaște doar sărbătorile legale. Când guvernul declară o zi liberă ad-hoc și BNR nu publică, o factură din ziua următoare ar fi marcată greșit „curs de rezervă”. Le adăugăm (de ex. într-un tabel editat de Admin) sau acceptăm marcajul?
- **Blocks:** Marcajul corect de „curs de rezervă” după o zi nelucrătoare ad-hoc.
- **Who answers:** Alexandru Cerghezan
- **Source:** planul „Curs BNR și facturi în EUR/USD”, 30.11.2026

## Q-056 · Prețul din catalog pe o factură în EUR/USD
- **Status:** open
- **Context:** Prețul produsului din catalog e în RON, cu TVA (D-055). Pe o factură în EUR sau USD, alegerea produsului pune acum în linie prețul lui în lei, ca preț în moneda facturii (de ex. 360.00 Lei devine 360.00 EUR). Îl convertim cu cursul facturii, lăsăm prețul gol, sau rămâne de corectat de mână?
- **Blocks:** Alegerea produsului din catalog pe o factură în valută (azi prețul trebuie corectat de mână).
- **Who answers:** Alexandru Cerghezan
- **Source:** build-ul „Curs BNR și facturi în EUR/USD”, 30.11.2026 (`frontend/src/pages/InvoiceFormPage.tsx`, `pickProduct`)

## Q-057 · Chitanța pe PDF-ul facturii
- **Status:** open
- **Context:** Pe facturile SmartBill încasate în numerar (S1, S2), chitanța e tipărită pe aceeași pagină, sub factură, cu suma în litere. PDF-ul aplicației (D-063) are doar factura. Vrem chitanța sub factură, un PDF separat pentru chitanță, sau deloc?
- **Blocks:** Tipărirea chitanței.
- **Who answers:** Alexandru Cerghezan
- **Source:** planul „PDF-ul facturii și rapoartele CSV”, 30.11.2026; `samples/factura_Aa0060_anonimizata.pdf`

## Q-058 · Capitalul social pe factură
- **Status:** open
- **Context:** Factura SmartBill a clientului arată „Capital social: 200” în subsolul furnizorului. Setările firmei din aplicație nu au capitalul social, deci PDF-ul (D-063) nu îl arată. Îl adăugăm în setările firmei și pe PDF?
- **Blocks:** Capitalul social pe PDF-ul facturii.
- **Who answers:** Alexandru Cerghezan
- **Source:** planul „PDF-ul facturii și rapoartele CSV”, 30.11.2026; `samples/factura_Aa0060_anonimizata.pdf`
