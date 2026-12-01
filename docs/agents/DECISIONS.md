# Decisions — ULBS-Laborator

<!-- graffino-agentic:begin v1 -->
> Constraints the code must obey. Status: `approved` (obey) · `proposed` (do not
> build on it) · `superseded-by <ID>` (kept to explain old code).
> Adding or changing an entry needs the user's OK (AGENTS.md → The gate).
<!-- graffino-agentic:end -->

## Index
### [Autentificare](decisions/autentificare.md)
- D-034 · După login, revenire la pagina internă de unde a plecat utilizatorul
- D-035 · Mesajul „Cont dezactivat” doar după date corecte
- D-036 · Blocarea autentificării după 5 încercări greșite, 15 minute
- D-038 · După blocare, numărătoarea începe de la zero; blocarea nu se prelungește
- D-039 · Sesiune pe server, în memorie, 30 de minute; cookie HttpOnly, SameSite=Lax; CSRF cu cookie
- D-041 · Contul dezactivat își pierde sesiunea la următoarea cerere
- D-042 · O schimbare de rol se aplică la următorul login
- D-046 · Conturile din producție vin din variabile secrete, doar ca hash BCrypt
- D-065 · Încercările greșite se numără pe cont; blocarea expiră singură sau o ridică Admin-ul
- D-066 · Admin-ul gestionează conturile; nu se șterg; rămâne mereu un Admin activ
- D-067 · Parola: între 12 caractere și 72 de octeți, doar ca hash BCrypt

### [Design](decisions/design.md)
- D-025 · Design tokens și stil UI din DESIGN.md, paletă caldă
- D-068 · Comutatorul de temă: Luminos / Întunecat / Ca sistemul, salvat în browser

### [E factura](decisions/e-factura.md)
- D-009 · e-Factura: doar export XML, fără trimitere în SPV
- D-010 · Doar clienți din România
- D-019 · Persoana fizică se identifică prin CNP, opțional
- D-022 · Email opțional la client; fără email, fără reminder
- D-032 · Adresa are județul obligatoriu, în cod ISO
- D-057 · XML-ul e-Factura: DOM din JDK, validat în CI cu UBL 2.1, CIUS-RO 1.0.9 și EN 16931 1.3.17
- D-060 · Validările CIUS-RO la intrare: sectorul în București și denumirea liniei de cel mult 100 de caractere
- D-069 · CIF-ul și CNP-ul clientului au cifra de control verificată

### [Facturare](decisions/facturare.md)
- D-006 · Toate regimurile de TVA, configurabile; facturi de test separate
- D-008 · Facturi în RON, EUR și USD cu ultimul curs BNR comunicat înaintea datei emiterii
- D-014 · Seria proformei aleasă la salvare
- D-015 · Mențiunile legale sunt automate și needitabile
- D-016 · Termenul de plată implicit egal cu data emiterii
- D-017 · Fără serie de proformă, butonul de proformă e dezactivat
- D-018 · Fără ciorne de factură
- D-020 · Cotele de TVA într-un tabel populat prin migrare
- D-021 · Linia de factură din catalog, cu text liber permis
- D-027 · Factura copiază la emitere datele clientului, ale furnizorului, totalurile și mențiunile
- D-028 · Încasarea e în moneda facturii
- D-030 · Factura reține utilizatorul care a emis-o
- D-031 · Precizia valorilor, fără rotunjire tăcută în baza de date
- D-033 · Chitanța emisă și încasarea ei nu se modifică și nu se șterg
- D-047 · Cinci facturi reale (S1–S5); restul cazurilor cu facturi de test
- D-048 · Serii cu contor și serii externe
- D-049 · Discount procentual pe linie și linie de reducere cu sumă fixă
- D-051 · Datele de pornire: S1–S5, chitanțele lor și contoarele 68 și 21
- D-052 · Rotunjirea implicită de la prețul cu TVA, pe linie; TVA pe cotă = Σ TVA pe linii, verificat contra BR-CO-17
- D-055 · Prețul din catalog e cu TVA
- D-056 · Data emiterii nu e înaintea ultimei facturi din serie și nici în viitor
- D-058 · O încasare nu depășește restul de plată al facturii
- D-059 · Storno total sau parțial, pe linii și cantități, legat de factura originală
- D-061 · Ziua bancară: luni–vineri, fără sărbătorile legale din Codul muncii
- D-062 · Echivalentul în RON al facturii în valută și TVA-ul în RON în XML
- D-063 · PDF-ul facturii: Apache PDFBox 3 cu Liberation Sans încorporat, după aspectul S1
- D-070 · Clienți și produse fără dubluri: același CIF/CNP sau aceeași denumire de produs
- D-071 · Clienții și produsele nu se șterg, doar se dezactivează
- D-072 · Reminder-e de plată pe email, prin SMTP din .env; job-ul automat oprit implicit

### [Platforma](decisions/platforma.md)
- D-001 · Servers and databases run in Docker
- D-002 · Stack: Java 21 + Spring Boot, PostgreSQL, React + TypeScript
- D-003 · O singură firmă furnizor pe instalare
- D-012 · Roluri: Admin, Operator, Contabil, cu drepturile pe ecrane
- D-024 · Securitate de bază: nginx, Docker, CI, fără indexare
- D-029 · Un utilizator are un singur rol
- D-040 · Build și rulare: Maven și Vitest în profilul `test` din Compose, frontend în nginx
- D-043 · Documentația API e la /api/docs, doar pentru Admin
- D-053 · Deploy pe mașina virtuală Azure: Caddy, imagini din ghcr.io, deploy manual
- D-054 · În producție migrările rulează ca proprietar, aplicația ca rol doar cu DML

### [Rapoarte](decisions/rapoarte.md)
- D-064 · Rapoartele CSV pentru Excel românesc: UTF-8 cu BOM, „;”, zecimale cu virgulă
- D-073 · Raportul XLSX: un fișier cu jurnalul și încasările, fastexcel, totaluri ca formule

