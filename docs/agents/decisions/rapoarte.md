# Decisions · Rapoarte: jurnal de vânzări, încasări, format CSV

> Topic file. The index is in `../DECISIONS.md`.

## D-064 · Rapoartele CSV pentru Excel românesc: UTF-8 cu BOM, „;”, zecimale cu virgulă
- **Status:** approved
- **Date:** 2026-11-30
- **Rule:** Rapoartele CSV (jurnalul de vânzări, încasările) sunt doar pentru Admin și Contabil (D-012) și au: UTF-8 cu BOM, separator `;`, sfârșit de rând CRLF, zecimale cu virgulă fără separator de mii (`360,00`, `-360,00`), date `ZZ.LL.AAAA`. Câmpurile care conțin `;`, `"` sau rând nou merg între ghilimele, cu `"` dublat. Apărarea contra formulelor: în **coloanele de text** (client, CUI/CNP, serie, număr, chitanță, factură, status, monedă), o valoare care începe cu `=`, `+`, `-` sau `@` primește un apostrof în față; **coloanele numerice nu se ating niciodată**, ca sumele negative din storno să rămână numere în Excel. O perioadă fără documente dă antetul și totalurile zero.
- **Why:** Cerința lui Alexandru Cerghezan: fișierul se deschide direct și corect în Excel cu setări românești; corectura despre apostrof doar pe text, 30.11.2026.
- **Rejected:** Separator `,` și zecimale cu punct (Excel românesc nu le desparte); XLSX (nu e cerut acum); apostroful pe toate celulele (ar transforma -360,00 în text).
- **Evidence:** planul „PDF-ul facturii și rapoartele CSV”, aprobat de Alexandru Cerghezan, 30.11.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## D-073 · Raportul XLSX: un fișier cu jurnalul și încasările, fastexcel, totaluri ca formule
- **Status:** approved
- **Date:** 2026-12-01
- **Rule:** `GET /api/reports/xlsx?from=&to=` (Admin și Contabil, aceeași perioadă obligatorie ca CSV-urile) dă `rapoarte_<from>_<to>.xlsx`, cu foile „Jurnal de vânzări” și „Încasări”, în ordinea asta, cu aceleași date și coloane ca CSV-urile (D-064, PATTERN-012), din aceleași tabele (`ReportTable`). Antetul e îngroșat și înghețat; lățimea coloanelor urmează cel mai lung text (cu o limită). Datele sunt celule de tip dată, formatate `dd.mm.yyyy`; sumele sunt numere `#,##0.00`, inclusiv cele negative din storno. Textul (client, CUI/CNP, serie, număr, chitanță, status, monedă) e mereu șir, niciodată formulă și fără apostrof. Totalurile sunt formule: `SUMIF` pe coloana monedei pentru fiecare `TOTAL <monedă>` (rândurile au monede amestecate) și `SUM` pe „Total în Lei” pentru `TOTAL GENERAL în Lei`; o perioadă goală dă 0 ca număr. Biblioteca: fastexcel (`org.dhatim:fastexcel`, Apache 2.0, scrie în stream, cu memorie puțină); Apache POI doar în teste, ca să citească fișierul și să calculeze formulele.
- **Why:** Cerința lui Alexandru Cerghezan din 01.12.2026: un fișier Excel pe care contabilul îl deschide direct, cu numerele ca numere și totalurile verificabile; serverul are memorie puțină (D-053).
- **Rejected:** Apache POI în producție (mult mai mare și ține tot fișierul în memorie); câte un XLSX pe raport (s-a cerut un singur fișier cu două foi); totaluri ca valori fixe (s-au cerut formule).
- **Evidence:** planul „Export XLSX pentru rapoarte”, aprobat de Alexandru Cerghezan, 01.12.2026; `backend/src/main/java/ro/ulbs/p21/invoices/Xlsx.java`, `ReportTable.java`, `ReportController.java`; `ReportXlsxIT`.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01
