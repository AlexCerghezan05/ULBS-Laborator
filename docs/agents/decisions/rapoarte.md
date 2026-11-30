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
- **Confirmed:** 2026-11-30
