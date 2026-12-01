# Patterns — ULBS-Laborator

<!-- graffino-agentic:begin v1 -->
> How we build things here. Copy only `approved` entries. `candidate` = seen once or
> not yet confirmed; agents add these freely. Promotion needs the user's OK.
<!-- graffino-agentic:end -->

## Index
### [Api](patterns/api.md)
- PATTERN-004 · Fiecare rută își declară accesul cu @PreAuthorize, verificat de un test · candidate
- PATTERN-005 · Erorile API au forma {"error":"COD"}; textul îl pune frontend-ul · candidate
- PATTERN-006 · Contor pe un rând: citire FOR UPDATE și actualizare în aceeași tranzacție · candidate
- PATTERN-007 · Rutele se documentează pe controller; erorile comune și rutele din filtre în OpenApiConfig · candidate
- PATTERN-009 · Validarea de intrare dă câmpul greșit: 422 {"error":"VALIDATION","field":"…"} · candidate
- PATTERN-010 · Fișierele se descarcă ca atașament: ResponseEntity<byte[]> + Content-Disposition; frontend-ul cu downloadFile · candidate
- PATTERN-011 · Plafon pe un document: lock FOR UPDATE pe documentul părinte în aplicație, trigger cu SQLSTATE propriu ca plasă · candidate
- PATTERN-014 · Unicitate fără index unic: lock de tranzacție pe o cheie fixă, apoi căutarea dublurii · candidate
- PATTERN-013 · Regulă peste mai multe rânduri (ultimul Admin activ): lock FOR UPDATE pe toate rândurile regulii, apoi verificarea · candidate
- PATTERN-012 · Rapoartele CSV: clasa Csv (D-064), perioada obligatorie, totaluri pe monedă la final · approved

### [Migrari](patterns/migrari.md)
- PATTERN-008 · Datele care există doar într-un mediu stau într-o locație Flyway proprie, ca migrare repetabilă idempotentă · candidate

### [Teste](patterns/teste.md)
- PATTERN-001 · Testele de integrare se numesc *IT și rulează pe db-test · approved
- PATTERN-002 · Regulile de integritate stau în baza de date și se testează direct cu SQL · candidate
- PATTERN-003 · Tranzacția de emitere: documentul inserat la final, fără I/O, fără savepoint-uri · candidate
- PATTERN-015 · Trimiterile externe (email): server fals în teste, eroarea salvată ca rând de jurnal, nu ca excepție · candidate

---
