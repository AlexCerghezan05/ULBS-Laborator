# SAMPLES · Facturi reale (anonimizate)

Fișa cere minim 5 facturi reale. Pe 25.11.2026 clientul dăduse doar S1; pe 30.11.2026 a dat,
cu acordul lui, încă patru (Q-018). **S1–S5 sunt facturile reale** (D-047): fiecare se
reproduce în aplicație și produce un XML RO_CIUS valid. S1–S4 sunt emise de client în
SmartBill; S5 este emisă prin platforma Bolt, în numele firmei, către un pasager.

## Cum am anonimizat
Am înlocuit doar datele care identifică persoane și firme:
- furnizorul: denumire, CIF, Reg. com., adresă → „FURNIZOR EXEMPLU S.R.L.”, CIF RO12345674
- clienții: denumire, CIF, Reg. com., adresă → „CLIENT EXEMPLU PFA” (CIF 76543210), „CLIENT EXEMPLU DOI/TREI/PATRU PERSOANA FIZICA AUTORIZATA” (CIF 23456783, 34567892, 45678900), „Pasager Exemplu”
- persoana care a întocmit factura, indexul de încărcare SPV, codul documentului (DEMO2–DEMO4 pe S2–S4)

CIF-urile fictive au cifra de control validă (algoritmul cu cheia 753217532), ca să treacă validarea.

**Păstrate exact ca în original:** seria și numărul, datele, cantitățile, prețurile, cota de TVA, totalurile, descrierea, U.M., mențiunile legale.
Originalele nu sunt în repo.

## Lista facturilor

| # | Factură | Data | Tip | Linii | Cote TVA | Monedă | Total | Fișier | XML valid |
|---|---|---|---|---|---|---|---|---|---|
| S1 | Aa0060 | 10.11.2026 | Factură + chitanță (numerar) | 1 | 21% | RON | 360.00 | `samples/factura_Aa0060_anonimizata.pdf` | ☑ [S1.txt](docs/validation/S1.txt) |
| S2 | Aa0056 | 09.11.2026 | Factură + chitanță Aa 0020 (numerar) | 1 | 21% | RON | 600.00 | `samples/factura_Aa0056_anonimizata.pdf` | ☑ [S2.txt](docs/validation/S2.txt) |
| S3 | Aa0067 | 23.11.2026 | Factură, neîncasată la emitere | 1 | 21% | RON | 600.00 | `samples/factura_Aa0067_anonimizata.pdf` | ☑ [S3.txt](docs/validation/S3.txt) |
| S4 | Aa0068 | 23.11.2026 | Factură, neîncasată la emitere | 1 | 21% | RON | 600.00 | `samples/factura_Aa0068_anonimizata.pdf` | ☑ [S4.txt](docs/validation/S4.txt) |
| S5 | Bolt 88772 | 28.11.2026 | Factură emisă prin platformă, persoană fizică, cu reducere | 2 | 21% | RON | 12.80 | `samples/factura_flota_88772_anonimizata.pdf` | ☑ [S5.txt](docs/validation/S5.txt) |

## Facturi de test
Cazurile pe care S1–S5 nu le acoperă se testează cu **facturi de test construite de noi**,
marcate clar ca test și ținute separat de facturile reale (D-006, D-008): storno, factură
în EUR, cote de TVA multiple pe aceeași factură și proformă (clientul nu folosește
proforme, Q-006). Nu sunt facturi reale și nu apar în tabelul de mai sus.

## S1 · Aa0060

| Câmp | Valoare |
|---|---|
| Client | PFA (CIF fără RO, Reg. com. cu F) |
| Linie | „Inchiriere masina 7 zile”, U.M. „1”, cant. 1 |
| Preț unitar fără TVA | 297.52 |
| Valoare | 297.52 |
| TVA 21% | 62.48 |
| Total plată | 360.00 RON |
| Data emiterii = termen de plată | 10.11.2026 |
| Încărcat în SPV | 11.11.2026 |
| Încasare | Chitanță seria Aa nr. 0021, 10.11.2026, 360.00 RON |
| Mențiune legală | „Factura este valabila fara semnatura si stampila, conform art. 319 alin. 29 din legea 227/2015.” |

### Ce am observat
1. **Rotunjirea pornește de la prețul cu TVA.** 360.00 / 1.21 = 297.5206 → 297.52. TVA = 360.00 − 297.52 = 62.48. Dacă TVA-ul s-ar fi calculat din net, 297.52 × 0.21 = 62.4792 → 62.48, deci pe factura asta ambele metode dau același rezultat. Trebuie verificat pe celelalte facturi (Q-007).
2. **U.M. este „1”, nu „buc”** cum a spus clientul la interviu (Q-015).
3. **Serviciul este închiriere de mașină**, nu transport de persoane.
4. **Chitanța are numerotare proprie** (Aa 0021), separată de facturi, deși are aceeași literă de serie (Q-016).
5. **Termenul de plată este aceeași zi cu emiterea**, deci „o zi” înseamnă scadență = data emiterii.

### Diferențe între PDF-ul clientului și PDF-ul aplicației
PDF-ul aplicației (`GET /api/invoices/{id}/pdf`, D-063) urmează aspectul de mai sus. Diferențe față de PDF-ul SmartBill:
1. **Etichetele au diacritice** („FACTURĂ”, „TOTAL PLATĂ”, „Preț unitar (fără TVA)”, „Termen plată”, „Întocmit de”), cu fontul încorporat. Datele copiate de pe factură rămân cum au fost scrise (fără diacritice pe S1).
2. **Fără chitanța de sub factură** (Q-057), **fără capitalul social** (Q-058), fără indexul de încărcare SPV (D-009: fără trimitere în SPV) și fără linia de reclamă SmartBill sau codul documentului.
3. „Cota TVA” arată toate cotele de pe factură; la mai multe cote, totalurile au câte un rând pe cotă.
4. La EUR/USD: moneda în antet și în capul coloanelor, cursul BNR cu data lui și echivalentul în Lei (D-008, D-062). Pe un storno: „Stornează factura … din …” (D-059).
5. Tabelul continuă pe pagina următoare, cu capul repetat, și are „Pagina i din n” în subsol.

### XML
Clientul nu poate descărca XML-ul din SPV. Dovada validării: `docs/validation/S1.txt` (validarea locală și răspunsul validatorului ANAF din 30.11.2026: valid).

## S2–S4 · Aa0056, Aa0067, Aa0068

| Câmp | Valoare |
|---|---|
| Client | PFA (CIF fără RO, Reg. com. cu F), câte unul pe factură |
| Linie | „Inchiriere masina 7 zile”, U.M. „1”, cant. 1 |
| Preț unitar fără TVA | 495.87 |
| Valoare | 495.87 |
| TVA 21% | 104.13 |
| Total plată | 600.00 RON |
| Data emiterii = termen de plată | 09.11.2026 (S2), 23.11.2026 (S3, S4) |
| Încasare | S2: chitanță seria Aa nr. 0020, 09.11.2026, 600.00 RON, numerar. S3, S4: neîncasate la emitere |
| Mențiune legală | aceeași ca S1 |

### Ce am observat
1. **Rotunjirea tot nu se poate deosebi.** 600.00 / 1.21 = 495.8678 → 495.87, TVA = 104.13; 495.87 × 0.21 = 104.1327 → 104.13. Ca la S1, ambele metode dau același rezultat (Q-007).
2. **U.M. este din nou „1”** pe toate trei (Q-015).
3. **Chitanțele au contor propriu, în ordine:** Aa 0020 (09.11, pentru Aa0056), apoi Aa 0021 (10.11, pentru Aa0060). Facturile: Aa0056 (09.11) → Aa0060 (10.11) → Aa0067, Aa0068 (23.11), deci numerele cresc odată cu data (Q-037).
4. **Aa0067 și Aa0068 nu erau încasate la emitere** (fără chitanță), deși termenul de plată este aceeași zi. Încasarea lor ulterioară nu o cunoaștem.
5. **SmartBill a emis până la Aa0068**, deci contoarele de pornire sunt 68 la facturi și 21 la chitanțe (Q-047), nu 60 și 21 ca în D-045.
6. Aa0067 și Aa0068 au, după anonimizare, aceeași adresă a clientului (Str. Fictiva, Nr.4, Et.1, Ap.4). Nu contează pentru teste.

## S5 · Bolt 88772
Emisă prin platforma Bolt (PDF generat de Fonoa), în numele firmei, către un pasager, cu
numerotarea platformei, nu cu o serie a clientului. Intră în jurnalul de vânzări, cu seria „Bolt” în coloana Serie, ca să poată fi filtrată; tratamentul ei în rapoarte rămâne de confirmat cu contabilul (Q-046).

| Câmp | Valoare |
|---|---|
| Cumpărător | Persoană fizică („Pasager Exemplu”, București, Sector 1), CIF `0000000000000` |
| Linia 1 | „Tarif de călătorie”, cant. 1,0, 11,98 fără TVA, TVA 21% 2,52 |
| Linia 2 | „Reducere”, cant. 1,0, −1,40 fără TVA, TVA 21% −0,30 |
| Total fără TVA / reducere / bază | 11,98 / 1,40 / 10,58 |
| TVA 21% | 2,22 |
| Sumă de plată | 12,80 RON |
| Data facturii = data livrării | 28.11.2026 |
| Metoda de plată | „Tranzacție” |

### Ce am observat
1. **Persoana fizică fără CNP are 13 zerouri**, exact ca D-019.
2. **Reducerea este o linie negativă cu sumă fixă**, nu un procent pe linie (D-013).
3. **TVA-ul reducerii pornește de la prețul cu TVA:** −1,40 × 0,21 = −0,294 → −0,29, dar pe factură este −0,30. Se potrivește cu un preț cu TVA de 1,70 (1,70 / 1,21 = 1,405 → 1,40; TVA 0,30), iar cursa cu 14,50 (→ 11,98 + 2,52). Prețurile cu TVA sunt deduse, nu tipărite. E singura factură care deosebește metodele de rotunjire (Q-007).
4. **Clientul face și transport de persoane prin platformă**, pe lângă închirierea din S1–S4 (INTERVIEW.md: „Transport alternativ de persoane”).
