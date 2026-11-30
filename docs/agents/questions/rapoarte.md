# Open questions · Rapoarte: încasări, jurnal de vânzări, TVA colectat

> Topic file. The index is in `../OPEN-QUESTIONS.md`.

## Q-014 · Raportul de încasări
- **Status:** answered
- **Answer:** Raport CSV „Încasări” pe o perioadă aleasă (după data încasării), cu coloanele Data, Chitanța, Factura, Clientul, Suma și Moneda (moneda adăugată pentru că încasarea e în moneda facturii, D-028), în formatul D-064; doar Admin și Contabil (Alexandru Cerghezan, 30.11.2026).
- **Context:** Ce coloane, pe ce perioadă (lunar?) și în ce format vrea raportul de încasări?
- **Blocks:** Raportul de încasări.
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)

## Q-020 · Coloanele jurnalului de vânzări și ale raportului de TVA colectat
- **Status:** open
- **Note:** Răspuns parțial, 30.11.2026 (Alexandru Cerghezan): jurnalul de vânzări e un CSV pe o perioadă, cu Serie, Număr, Data, Client, CUI/CNP, baza și TVA-ul pe fiecare cotă din perioadă (în moneda facturii), Total, Moneda, Total în Lei și Status; toate facturile și storno-urile, inclusiv seria Bolt (Q-046); la final, totalurile pe monedă și totalul în Lei (D-064). Rămâne deschis raportul de TVA colectat.
- **Context:** Coloanele jurnalului de vânzări nu s-au discutat cu clientul, iar contabilul nu a fost contactat (Q-005). S-a ales formularul legal standard, dar coloanele exacte și actul normativ după care se fac nu sunt încă verificate. Ce coloane și ce totaluri are fiecare raport?
- **Blocks:** Rapoartele „jurnal de vânzări” și „TVA colectat”.
- **Who answers:** Alexandru Cerghezan (din legislație; ideal confirmat de contabil)
- **Source:** interviul cu Alexandru Cerghezan, 19.11.2026; INTERVIEW.md

## Q-046 · Facturile emise de platforme (Bolt) în rapoarte
- **Status:** open
- **Note:** Răspunsul din 30.11.2026 („nu intră în rapoartele lunare”) e retras de Alexandru Cerghezan în aceeași zi: Bolt emite factura în numele firmei, deci vânzarea și TVA-ul sunt probabil ale clientului și ar trebui să apară în jurnalul de vânzări și în TVA colectat. Se întreabă contabilul (Q-005), înainte de planul pentru rapoarte. Facturile de platformă stau într-o serie EXTERN (D-048), deci includerea sau excluderea lor ține doar de modul seriei.
- **Context:** Clientul are și curse prin Bolt. Pentru ele, factura către pasager o emite platforma în numele firmei (exemplu: factura 88772 din 28.11.2026, în SAMPLES.md, cu numerotarea și PDF-ul platformei). Aplicația nu emite aceste facturi și nu le reproduce. Trebuie să apară în jurnalul de vânzări și în raportul de TVA colectat (Q-020)? Dacă da, cum ajung în aplicație: import din exportul platformei, introducere manuală sau un total lunar? Cum le înregistrează acum contabilul?
- **Blocks:** Rapoartele „jurnal de vânzări” și „TVA colectat”: totalurile sunt complete doar cu răspunsul la această întrebare.
- **Who answers:** contabilul clientului (Q-005), prin Alexandru Cerghezan
- **Source:** factura Bolt 88772, primită pe 30.11.2026 (SAMPLES.md)
- **Confirmed:** 2026-11-30
