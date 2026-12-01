# Decisions · Autentificare: login, sesiune, blocare

> Topic file. The index is in `../DECISIONS.md`.

## D-034 · După login, revenire la pagina internă de unde a plecat utilizatorul
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** După autentificare, aplicația deschide pagina de unde a plecat utilizatorul (de exemplu după o sesiune expirată), doar dacă este o cale internă a aplicației: începe cu „/”, nu începe cu „//” și nu este un URL extern. Altfel, deschide lista de facturi (DS-p21-invoice-list).
- **Why:** Utilizatorul nu pierde locul unde lucra; verificarea căii împiedică redirectul spre alt site (open redirect).
- **Rejected:** Mereu lista de facturi; redirect spre orice URL primit.
- **Evidence:** răspunsul la Q-040 (Alexandru Cerghezan, 25.11.2026); macheta DS-p21-login.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-035 · Mesajul „Cont dezactivat” doar după date corecte
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** La login, mesajul „Contul este dezactivat” apare doar când numele de utilizator și parola sunt corecte și contul are `app_user.active = false`. În orice alt caz de eșec apare mesajul generic „Numele de utilizator sau parola nu sunt corecte.”, fără să spună care e greșit.
- **Why:** Mesajul nu dezvăluie ce nume de utilizator există.
- **Rejected:** Mesajul de cont dezactivat la orice parolă.
- **Evidence:** răspunsul la Q-041 (Alexandru Cerghezan, 25.11.2026); macheta DS-p21-login.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-036 · Blocarea autentificării după 5 încercări greșite, 15 minute
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** După 5 încercări de login greșite, autentificarea e blocată 15 minute. În perioada blocării, orice încercare (chiar cu parola corectă) primește mesajul „Prea multe încercări greșite. Autentificarea este blocată 15 minute.” Cum se numără încercările și cum expiră blocarea: D-037.
- **Why:** Limitează ghicirea parolelor; conturile nu au „am uitat parola” (D-012), deci blocarea trebuie să expire singură (D-037).
- **Rejected:** none recorded.
- **Evidence:** cererea lui Alexandru Cerghezan, 25.11.2026 („de ex. după 5 încercări greșite, blocare 15 minute”); valorile confirmate de Alexandru Cerghezan, 25.11.2026; macheta DS-p21-login.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-037 · Încercările greșite se numără pe cont; blocarea expiră singură
- **Status:** superseded-by D-065
- **Date:** 2026-11-25
- **Rule:** Încercările greșite de login (D-036) se numără pe numele de utilizator (`app_user.username`). Un login reușit resetează numărătoarea. Blocarea de 15 minute expiră singură; Admin-ul nu poate debloca manual un cont.
- **Why:** Răspunsul la Q-042: o regulă simplă, fără ecran sau acțiune nouă pentru Admin.
- **Risc acceptat:** Blocarea pe cont arată că un nume de utilizator există: pentru un nume inexistent răspunsul rămâne 401 `BAD_CREDENTIALS`, iar pentru un cont real, după 5 încercări greșite, vine 429 `LOGIN_LOCKED`. Excepție acceptată de la principiul din D-035 (mesajul nu dezvăluie ce nume există).
- **Rejected:** Numărarea pe adresa IP sau pe cont și IP; deblocarea manuală de către Admin.
- **Evidence:** răspunsul la Q-042 (Alexandru Cerghezan, 25.11.2026); riscul semnalat de review-ul de securitate la PR #3 și acceptat de Alexandru Cerghezan, 25.11.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-038 · După blocare, numărătoarea începe de la zero; blocarea nu se prelungește
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Când începe blocarea de 15 minute (D-036), numărătoarea încercărilor greșite a contului revine la 0: după expirare, utilizatorul are din nou 5 încercări. O încercare făcută în timpul blocării (cu orice parolă) nu prelungește blocarea și nu se numără.
- **Why:** Blocarea expiră singură (D-037); prelungirea ar permite ținerea contului blocat la nesfârșit cu o încercare la 15 minute.
- **Rejected:** Numărătoarea continuă după expirare; prelungirea blocării la fiecare încercare.
- **Evidence:** planul „Autentificare și autorizare”, răspunsul lui Alexandru Cerghezan, 25.11.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-039 · Sesiune pe server, în memorie, 30 de minute; cookie HttpOnly, SameSite=Lax; CSRF cu cookie
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Autentificarea folosește sesiunea servlet, ținută în memoria backend-ului (o singură instanță). Sesiunea expiră după 30 de minute de inactivitate. Cookie-ul de sesiune e `HttpOnly`, `SameSite=Lax` și `Secure` după `P21_COOKIE_SECURE` (implicit `true`; `false` doar local, în Compose). CSRF: cookie-ul `XSRF-TOKEN` citit de frontend și trimis în header-ul `X-XSRF-TOKEN` la fiecare cerere care modifică ceva. Frontend-ul și API-ul sunt pe aceeași origine, prin nginx.
- **Why:** Cea mai mică variantă pentru o singură instanță; la repornirea backend-ului utilizatorii se loghează din nou (acceptat).
- **Rejected:** Spring Session JDBC; token JWT în browser; SameSite=Strict (un link din afara aplicației ar arăta login deși sesiunea e validă).
- **Evidence:** planul „Autentificare și autorizare”, aprobat de Alexandru Cerghezan, 25.11.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-26

## D-041 · Contul dezactivat își pierde sesiunea la următoarea cerere
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** La fiecare cerere autentificată, serverul citește `app_user.active`. Dacă e `false` (sau utilizatorul nu mai există), sesiunea se invalidează și răspunsul e 401.
- **Why:** Răspunsul la Q-043: dezactivarea unui cont trebuie să-l scoată imediat din aplicație, nu după expirarea sesiunii.
- **Rejected:** Sesiunea rămâne validă până expiră.
- **Evidence:** răspunsul la Q-043 (Alexandru Cerghezan, 25.11.2026).
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-042 · O schimbare de rol se aplică la următorul login
- **Status:** approved
- **Date:** 2026-11-25
- **Rule:** Rolul utilizatorului (`app_user.role`) se citește la login și rămâne în sesiune (D-039). Dacă Admin-ul schimbă rolul unui cont, sesiunile deschise păstrează rolul vechi până la logout sau expirare; rolul nou se aplică la următorul login. Dezactivarea contului e diferită: scoate imediat utilizatorul (D-041).
- **Why:** Cea mai mică variantă: sesiunea ține rolul de la login; recitirea rolului la fiecare cerere nu a fost cerută.
- **Rejected:** Rolul recitit din baza de date la fiecare cerere.
- **Evidence:** acceptat de Alexandru Cerghezan, 25.11.2026; `LoginService.java` (rolul pus în `AppPrincipal` la login), `LoginController.java`.
- **Source:** user · confidence high
- **Confirmed:** 2026-11-25

## D-046 · Conturile din producție vin din variabile secrete, doar ca hash BCrypt
- **Status:** approved
- **Date:** 2026-11-26
- **Rule:** `db/prod/R__prod_start.sql` (D-045) creează conturile din variabilele din `/opt/p21/.env` de pe server (600, scris de `deploy/make-env.sh`, rulat de owner; D-053), prin placeholder-ele Flyway din `application.properties`:
  - Admin (`P21_ADMIN_USERNAME`, `P21_ADMIN_PASSWORD_HASH`, nume complet „Administrator”), obligatoriu;
  - Operator (`P21_OPERATOR_…`, „Operator”) și Contabil (`P21_CONTABIL_…`, „Contabil”), opționale: fără ambele variabile, contul nu se creează.

  Migrarea pică dacă:
  - lipsește o variabilă a Admin-ului;
  - un cont opțional are doar una din cele două variabile;
  - numele nu e de forma `[A-Za-z0-9._-]{1,64}`;
  - valoarea nu e un hash BCrypt (de ex. parola în clar).

  Un cont existent nu se schimbă. Conturile de test din seed nu există în producție. Parola nu stă nicăieri, nici în repo, nici pe server; `make-env.sh` o citește fără ecou și scrie doar hash-ul (BCrypt, cost 10).
- **Why:** Cererea userului: primul Admin cu o parolă puternică, dată printr-o variabilă secretă, nu în repo. Hash-ul refolosește mecanismul seed-ului (`P21_SEED_PASSWORD_HASH`).
- **Rejected:** Parola în clar în variabila de mediu, hash-uită la pornire; conturile de test în producție.
- **Evidence:** planul „Deploy pe Render, plan gratuit”, aprobat cu ajustarea conturilor opționale de Alexandru Cerghezan, 26.11.2026; sursa mutată din Render în `.env`, planul „Deploy pe mașina virtuală Azure”, aprobat 30.11.2026; `ProdStartIT.java`.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## D-065 · Încercările greșite se numără pe cont; blocarea expiră singură sau o ridică Admin-ul
- **Status:** approved
- **Date:** 2026-12-01
- **Rule:** Încercările greșite de login (D-036) se numără pe numele de utilizator (`app_user.username`). Un login reușit resetează numărătoarea. Blocarea de 15 minute expiră singură; în plus, Admin-ul poate debloca un cont blocat din ecranul Utilizatori (DS-p21-users): `locked_until` devine null și numărătoarea 0.
- **Why:** Cererea userului din 01.12.2026: odată cu ecranul Utilizatori, Admin-ul poate scoate din blocare un coleg fără să aștepte 15 minute.
- **Risc acceptat:** ca în D-037: blocarea pe cont arată că un nume de utilizator există (429 `LOGIN_LOCKED` doar pentru un cont real).
- **Rejected:** Numărarea pe adresa IP sau pe cont și IP.
- **Evidence:** planul „Gestionarea utilizatorilor (Admin) și comutatorul de temă”, aprobat de Alexandru Cerghezan, 01.12.2026 (D-037 → superseded-by D-065).
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## D-066 · Admin-ul gestionează conturile; nu se șterg; rămâne mereu un Admin activ
- **Status:** approved
- **Date:** 2026-12-01
- **Rule:** Doar Admin-ul (ecranul Utilizatori, DS-p21-users) creează conturi (nume afișat, nume de utilizator `[A-Za-z0-9._-]{1,64}`, unic fără să conteze literele mari sau mici, rol, parola inițială), le dezactivează și reactivează și le schimbă rolul (D-042: rolul nou se aplică la următorul login). Conturile nu se șterg (factura reține cine a emis-o, D-030). Admin-ul nu își dezactivează și nu își schimbă rolul propriului cont (409 `SELF_CHANGE`); nicio operație nu lasă aplicația fără un Admin activ (409 `LAST_ADMIN`), verificat sub lock `FOR UPDATE` pe rândurile Admin-ilor activi. Un cont dezactivat nu se mai loghează (D-035) și își pierde sesiunea la următoarea cerere (D-041). Orice utilizator își schimbă propria parolă cu parola veche.
- **Why:** Cererea userului din 01.12.2026: la susținere, Admin-ul creează pe loc un cont nou.
- **Rejected:** Ștergerea conturilor; resetarea de către Admin a parolei altui utilizator (în afara planului).
- **Evidence:** planul „Gestionarea utilizatorilor (Admin) și comutatorul de temă”, aprobat de Alexandru Cerghezan, 01.12.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01

## D-067 · Parola: între 12 caractere și 72 de octeți, doar ca hash BCrypt
- **Status:** approved
- **Date:** 2026-12-01
- **Rule:** O parolă setată din aplicație (cont nou, schimbarea propriei parole) are cel puțin 12 caractere și cel mult 72 de octeți în UTF-8 (limita BCrypt). Aceeași regulă pe server (422 `VALIDATION`, `field` = câmpul parolei) și în formular. Se salvează doar hash-ul BCrypt; parola nu apare în niciun răspuns, log sau ecran. Confirmarea (parola de două ori) se verifică în formular.
- **Why:** Cererea userului: o regulă minimă de lungime, aceeași pe server și în formular; 12 ales de Alexandru Cerghezan, 01.12.2026.
- **Rejected:** 16 caractere (ca `deploy/make-env.sh`); 10 caractere.
- **Evidence:** planul „Gestionarea utilizatorilor (Admin) și comutatorul de temă”, aprobat 01.12.2026.
- **Source:** user · confidence high
- **Confirmed:** 2026-12-01
