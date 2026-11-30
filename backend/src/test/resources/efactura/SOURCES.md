# Artefactele de validare e-Factura (D-057)

Folosite doar în teste (`EFacturaValidator`), descărcate pe 30.11.2026. Doar erorile `fatal` fac
un XML invalid; avertismentele apar în rapoartele din `docs/validation/`.

| Director | Ce e | Versiune | Sursă | SHA-256 |
|---|---|---|---|---|
| `ubl-2.1/xsd/` | Schema OASIS UBL 2.1 (`maindoc/UBL-Invoice-2.1.xsd` și `common/`) | UBL 2.1 OS (04.11.2013) | https://docs.oasis-open.org/ubl/os-UBL-2.1/UBL-2.1.zip | zip: `60b80d76394a8a2add90723ecb8e0e2e9d826775de9749df37a72d60703f86ed` |
| `ciusro-1.0.9/schematron/` | Schematron-ul oficial ANAF **CIUS-RO 1.0.9** (05.06.2024), cu regulile EN 16931 pe care se bazează (`ro16931-ubl-1.0.9`) | 1.0.9 | ANAF / Ministerul Finanțelor, https://mfinante.gov.ro/web/efactura/informatii-tehnice (site-ul nu a răspuns pe 19.11 și 30.11.2026); copie identică din https://github.com/phax/phive-rules/tree/master/phive-rules-cius-ro/docs/1.0.9 | zip: `818e7dd77e429f5dbde7c60b43dddbdf1a9a82a1773c359caa80a36ef89ea7f2` |
| `ciusro-1.0.9/EN16931-CIUS_RO-UBL-validation.xslt` | XSLT-ul generat din `EN16931-CIUS_RO-UBL-validation.sch` de mai sus (EN 16931 + CIUS-RO) | 1.0.9 | https://github.com/phax/phive-rules/blob/master/phive-rules-cius-ro/src/main/resources/external/schematron/1.0.9/EN16931-CIUS_RO-UBL-validation.xslt | `d8db0af7f8cff15971f60bb95936c0fcfe623b821cb09e729d8bd1dd6b40a184` |
| `en16931-1.3.17/` | Schematron-ul și XSLT-ul **EN 16931 UBL 1.3.17** (CEN/TC 434) | 1.3.17 | https://github.com/ConnectingEurope/eInvoicing-EN16931/releases/tag/validation-1.3.17 (`en16931-ubl-1.3.17.zip`) | zip: `bf02a0e3f6cbe692a4a28e70be7bdcaded5612b4169b543e13d6cb4f33c29e92`; xslt: `fc4e6cfa8596bba0c2abd19038a98960c6ee9fc1f44566787c115efd4f4aca7c` |

SHA-256 e calculat pe fișierele așa cum au fost descărcate (cu LF; un checkout cu CRLF dă alt hash).

Licențe: UBL — OASIS; CIUS-RO — EUPL-1.2 (antetul fișierelor .sch ANAF); EN 16931 — EUPL-1.2.

O versiune nouă (de ex. CIUS-RO 1.0.10) intră ca director nou, cu rândul ei aici, și schimbă
căile din `EFacturaValidator`; validatorul live ANAF (`docs/validation/README.md`) rămâne arbitrul.
