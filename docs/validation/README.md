# Validarea XML e-Factura pentru S1–S5 (D-047, D-057)

| Fișier | Factură | Local (XSD + CIUS-RO 1.0.9 + EN 16931 1.3.17) | ANAF (30.11.2026) |
|---|---|---|---|
| `S1.txt`, `S1.xml` | Aa0060 | VALID, 0 erori, 0 avertismente | `{"stare":"ok"}` |
| `S2.txt`, `S2.xml` | Aa0056 | VALID, 0 erori, 0 avertismente | `{"stare":"ok"}` |
| `S3.txt`, `S3.xml` | Aa0067 | VALID, 0 erori, 0 avertismente | `{"stare":"ok"}` |
| `S4.txt`, `S4.xml` | Aa0068 | VALID, 0 erori, 0 avertismente | `{"stare":"ok"}` |
| `S5.txt`, `S5.xml` | Bolt 88772 | VALID, 0 erori, 0 avertismente | `{"stare":"ok"}` |
| `STORNO-S1.txt`, `STORNO-S1.xml` | storno total al Aa0060 (D-059) | VALID, 0 erori, 0 avertismente | `{"stare":"ok"}` |
| `STORNO-TEST.txt`, `STORNO-TEST.xml` | storno parțial al unei facturi de test (discount, două cote, reducere) | VALID, 0 erori, 0 avertismente | `{"stare":"ok"}` |
| `EUR-TEST.txt`, `EUR-TEST.xml` | factură de test în EUR, curs BNR 5.3434, TVA și în RON (D-008, D-062; `CurrencyInvoiceIT`) | VALID, 0 erori, 0 avertismente | `{"stare":"ok"}` |

`S*.xml` sunt XML-urile generate de aplicație pentru facturile anonimizate din SAMPLES.md
(aceleași date ca pe „Descarcă XML”). Artefactele locale, cu sursa și versiunea:
`backend/src/test/resources/efactura/SOURCES.md`.

## Validarea locală (CI)
Rulează la fiecare push, în testele backend. `EFacturaSamplesIT` pică dacă oricare din S1–S5 are o
eroare `fatal` și scrie rapoartele în `backend/target/validation/` (S1.txt … S5.txt și XML-urile):

```bash
docker compose --profile test run --rm backend-test
```

## Validatorul oficial ANAF
Serviciul public de validare ANAF (fără autentificare, fără certificat) primește XML-ul ca text.
Răspunsul `{"stare":"ok"}` înseamnă valid; altfel, `Messages` are erorile.

Din Git Bash (fișierul din acest director sau unul descărcat din aplicație cu „Descarcă XML”):

```bash
curl -s -X POST -H "Content-Type: text/plain" --data-binary @docs/validation/S1.xml \
  https://webservicesp.anaf.ro/prod/FCTEL/rest/validare/FACT1
```

Din PowerShell:

```powershell
Invoke-RestMethod -Method Post -ContentType "text/plain" -InFile docs\validation\S1.xml `
  -Uri https://webservicesp.anaf.ro/prod/FCTEL/rest/validare/FACT1
```

Trimiteți doar XML-uri cu date anonimizate sau pe care clientul a acceptat să le trimită: serviciul
este extern.
