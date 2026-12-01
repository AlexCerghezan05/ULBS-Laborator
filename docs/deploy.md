# Deploy pe mașina virtuală Azure

Decizia: D-053, cu rolurile Postgres din D-054, conturile din D-046 și datele de pornire din D-051. Deploy-ul se face doar la go-ul owner-ului.

| | |
|---|---|
| Server | Ubuntu 24.04, Standard B2ts_v2 (2 vCPU, 1 GB RAM) + 2 GB swap, Spain Central |
| Adresa | `https://p21-facturare.spaincentral.cloudapp.azure.com` (IP `158.158.120.113`) |
| SSH | `azureuser`, cheia `%USERPROFILE%\.ssh\p21-rg_key.pem` (doar pe PC-ul owner-ului) |
| Fișiere | `/opt/p21`: `docker-compose.prod.yml`, `Caddyfile`, `db-init/`, `make-env.sh`, `deploy.sh`, `check.sql`, `.env` (600), `tag.env` |
| Backup | `/var/backups/p21`, zilnic la 03:00 ora României, ultimele 7 |

```text
internet ──80/443──▶ caddy (HTTPS, HSTS) ──▶ frontend (nginx, D-024) ──/api/──▶ backend ──▶ db
                     singurul cu porturi publice        rețeaua Compose, fără porturi publicate
```

Local nu se schimbă nimic: `docker compose up --build` merge ca înainte (AGENTS.md §2). `deploy/docker-compose.prod.yml` e doar pentru server.

## Imaginile
Serverul nu construiește nimic (1 GB RAM nu ajunge pentru Maven). La fiecare push pe `main`, după ce trec testele și ledger-lint, job-ul `publish` din `.github/workflows/ci.yml` construiește și publică:
- `ghcr.io/alexcerghezan05/ulbs-laborator-backend:<sha>`
- `ghcr.io/alexcerghezan05/ulbs-laborator-frontend:<sha>`

Tagul e SHA-ul complet al commit-ului; nu există `latest`. Pachetele sunt publice, deci serverul le descarcă fără token. Job-ul se poate porni și de mână (**Actions → CI → Run workflow**), de pe orice ramură.

## Ce face owner-ul (o singură dată)

### 1. Portalul Azure
VM-ul → **Networking** → **Network settings** → regulile de intrare (Inbound port rules) ale NSG-ului:
1. Regula pentru **SSH (22)**: **Source** = *My IP address*. Când vi se schimbă IP-ul (alt Wi-Fi, IP dinamic), o actualizați la fel, altfel SSH-ul nu mai merge.
2. **Add inbound port rule**: *Service* HTTP (TCP 80), *Source* Any, *Action* Allow.
3. La fel pentru HTTPS (TCP 443).
4. Ștergeți orice altă regulă de intrare *Allow* (de ex. RDP 3389, sau 22 deschis pentru Any). Rămân doar cele implicite `AllowVnetInBound`, `AllowAzureLoadBalancerInBound` și `DenyAllInBound`.
5. Pe **Overview**, *DNS name* trebuie să fie `p21-facturare.spaincentral.cloudapp.azure.com`.

Portul 80 rămâne deschis: Let's Encrypt verifică adresa pe el, iar Caddy redirecționează tot restul spre HTTPS.

### 2. GitHub
Pachetele publicate de job-ul `publish` moștenesc vizibilitatea repo-ului, care e public. Verificat pe 30.11.2026: ambele imagini se descarcă anonim. Ca să verificați:
1. Profilul vostru → **Packages** → `ulbs-laborator-backend`: lângă nume scrie *Public*.
2. Dacă scrie *Private*: **Package settings** → **Danger Zone** → **Change visibility** → **Public**.
3. La fel pentru `ulbs-laborator-frontend`.

Nu e nevoie de alte setări: job-ul își cere singur `packages: write`, iar pachetele sunt legate de repo prin eticheta `org.opencontainers.image.source`. Imaginile nu conțin secrete: contextul de build e `backend/` și `frontend/`, iar `.env` e în rădăcina repo-ului.

### 3. Parolele și `.env`, fără agent
Agentul nu vede nicio parolă și nu citește `.env`.
1. Alegeți parolele pentru **Admin**, **Operator** și **Contabil** în managerul vostru de parole (generate, cel puțin 16 caractere; recomandat 24+). Numele conturilor le alegeți tot voi: litere, cifre, `.`, `-`, `_`.
2. Conectați-vă la server **din terminalul vostru**, nu prin `!` în Claude Code (acolo ieșirea ajunge în conversație):
   ```powershell
   ssh -i $env:USERPROFILE\.ssh\p21-rg_key.pem azureuser@p21-facturare.spaincentral.cloudapp.azure.com
   ```
3. Pe server:
   ```bash
   /opt/p21/make-env.sh
   ```
   - Scriptul generează parolele bazei (superuser, `p21_owner`, `p21_app`) și nu le afișează.
   - Vă cere numele și parola fiecărui cont, de două ori, fără ecou.
   - Scrie `/opt/p21/.env` cu permisiunile `600`, doar cu hash-urile BCrypt (cost 10).
   - Nu suprascrie un `.env` existent.
4. Ieșiți (`exit`). Parolele conturilor rămân doar în managerul vostru de parole.

**Schimbarea unei parole de cont mai târziu:** `R__prod_start.sql` nu schimbă un cont existent (D-046), deci un hash nou în `.env` nu are efect. Schimbarea se face din aplicație, când va exista ecranul de utilizatori.

### 4. Emailul pentru reminder-e (D-072), fără agent
Fără acești pași aplicația merge, dar „Trimite reminder” spune „Emailul nu este configurat”.
1. În contul Google care trimite emailurile: **Securitate** → **Verificare în doi pași** (trebuie să fie pornită) → **Parole pentru aplicații** (https://myaccount.google.com/apppasswords). Creați o parolă cu numele `p21-facturare` și copiați cele 16 litere în managerul de parole.
2. Conectați-vă la server din terminalul vostru (ca la pasul 3), apoi:
   ```bash
   cd /opt/p21
   cp .env .env.bak-$(date +%F)          # copie, pentru cazul unei greșeli
   nano .env
   ```
3. Adăugați la sfârșitul fișierului (cu adresa voastră Gmail și parola de aplicație, fără spații și fără ghilimele):
   ```bash
   P21_SMTP_HOST=smtp.gmail.com
   P21_SMTP_PORT=587
   P21_SMTP_USERNAME=adresa.voastra@gmail.com
   P21_SMTP_PASSWORD=parola-de-aplicatie-de-16-litere
   P21_MAIL_FROM=adresa.voastra@gmail.com
   ```
   Salvați (`Ctrl+O`, `Enter`, `Ctrl+X`). Verificați permisiunile: `ls -l .env` arată `-rw-------`; altfel `chmod 600 .env`.
4. Reporniți backend-ul cu tag-ul curent:
   ```bash
   ./deploy.sh $(sed -n 's/^P21_TAG=//p' tag.env)
   ```
5. Job-ul automat (3 zile după termen, apoi la 7 zile, cel mult 3 reminder-e) rămâne **oprit**. Îl porniți doar când vreți, cu `P21_REMINDERS_AUTO=true` în `.env` și pasul 4. Valorile se pot schimba în `.env` cu `P21_REMINDERS_FIRST_DAYS`, `P21_REMINDERS_REPEAT_DAYS` și `P21_REMINDERS_MAX`.

**Schimbarea parolei de aplicație:** revocați-o în Google, creați una nouă, înlocuiți `P21_SMTP_PASSWORD` în `.env` și repetați pasul 4.

## Pregătirea serverului (agentul, la go-ul owner-ului)
1. Permisiunile cheii pe Windows, cerute de OpenSSH (doar utilizatorul curent, citire):
   ```powershell
   icacls "$env:USERPROFILE\.ssh\p21-rg_key.pem" /inheritance:r /grant:r "${env:USERNAME}:R"
   ```
2. Fișierele din `deploy/` se copiază cu `scp` într-un folder temporar de pe server, apoi:
   ```bash
   sudo ./server-setup.sh
   ```
   Scriptul face următoarele și se poate rula din nou:
   - Docker Engine și pluginul compose, din repo-ul apt Docker; log-urile containerelor rotite (10 MB × 3);
   - swap de 2 GB (`/swapfile`, `vm.swappiness=10`);
   - `unattended-upgrades` pornit, fără repornire automată;
   - `/opt/p21`;
   - timer-ul `p21-backup.timer`.

## Deploy (agentul sau owner-ul, doar la go-ul owner-ului)
1. Merge pe `main`; în **Actions**, job-ul `publish` e verde. SHA-ul e cel al commit-ului de pe `main`.
2. Pe server:
   ```bash
   cd /opt/p21 && ./deploy.sh <sha complet>
   ```
   Scriptul:
   - scrie `tag.env`;
   - descarcă imaginile și pornește serviciile;
   - așteaptă `/api/health` (până la 5 minute).

   La primul deploy:
   - Postgres rulează `db-init/10-roles.sh` (rolurile `p21_owner` și `p21_app`);
   - Flyway rulează migrările ca `p21_owner`, apoi `R__prod_start.sql` (S1–S5, contoarele 68/21, conturile) și `afterMigrate.sql` (drepturile lui `p21_app`);
   - Caddy cere certificatul de la Let's Encrypt.
3. Verificați:
   - `https://p21-facturare.spaincentral.cloudapp.azure.com` se deschide cu certificat valid, iar login-ul ca Admin merge;
   - în DevTools → Application → Cookies: `JSESSIONID` are `HttpOnly`, `Secure` și `SameSite=Lax`; `XSRF-TOKEN` are `Secure`; niciunul nu are `Domain`;
   - `/api/docs/ui` se deschide pentru Admin;
   - de pe PC, porturile bazei și ale backend-ului sunt închise:
     ```powershell
     Test-NetConnection 158.158.120.113 -Port 5432   # TcpTestSucceeded: False
     Test-NetConnection 158.158.120.113 -Port 8080   # False
     ```
   - baza, ca `p21_app`:
     ```bash
     docker exec -i p21-db-1 psql -U p21_app -d p21 < /opt/p21/check.sql
     ```

**Rollback:** `./deploy.sh <sha-ul anterior>`. O migrare V deja aplicată nu se anulează. Dacă versiunea veche nu merge cu schema nouă, restaurați baza din backup-ul de dinainte de deploy.

## Backup și restaurare
- `p21-backup.timer` rulează zilnic, la 03:00 ora României, `/usr/local/sbin/p21-backup` (`deploy/backup.sh`):
  - face `pg_dump --format=custom` în `/var/backups/p21/p21-AAAA-LL-ZZ.dump`;
  - păstrează ultimele 7 fișiere.
- Dacă serverul era oprit la 03:00, backup-ul rulează la pornire.
- Comenzi:
  ```bash
  sudo systemctl start p21-backup.service          # un backup acum (de ex. înainte de deploy)
  systemctl list-timers p21-backup.timer           # următoarea rulare
  sudo ls -l /var/backups/p21                      # fișierele
  journalctl -u p21-backup.service -n 20           # rezultatul ultimelor rulări
  ```
- **Restaurarea** într-o bază de probă, ca să verificați un backup:
  ```bash
  f=/var/backups/p21/p21-AAAA-LL-ZZ.dump
  docker exec p21-db-1 createdb -U postgres -O p21_owner p21_restore
  sudo cat "$f" | docker exec -i p21-db-1 pg_restore -U postgres -d p21_restore
  docker exec p21-db-1 psql -U postgres -d p21_restore -c "select count(*) from invoice"
  docker exec p21-db-1 dropdb -U postgres p21_restore
  ```
- **Restaurarea peste producție:** oprire backend, `dropdb p21`, `createdb -O p21_owner p21`, `pg_restore -d p21`, apoi `./deploy.sh <sha>`. Drepturile lui `p21_app` le pune din nou `afterMigrate.sql`.
- **Backup-urile stau pe același server.** Dacă se pierde disc-ul sau VM-ul, se pierd și ele. Copia în afara serverului: Q-049.

## Memoria (măsurată 30.11.2026)
Stiva de producție a rulat local cu imaginile construite local și `P21_DOMAIN=localhost` (certificat intern Caddy), cu limitele din `docker-compose.prod.yml`. Baza era nouă, cu `db/migration`, `db/prod` și `afterMigrate`. Backend-ul a rulat cu `JAVA_TOOL_OPTIONS=-Xmx256m -Xss512k -XX:MaxMetaspaceSize=128m -XX:ReservedCodeCacheSize=48m -XX:MaxDirectMemorySize=32m -XX:+UseSerialGC -XX:TieredStopAtLevel=1`, Hikari 5, Tomcat 20.

| Serviciu | Limită | După pornire | După 50 de login-uri |
|---|---|---|---|
| backend | 512 MiB | 145 MiB | 150 MiB (RSS maxim, VmHWM: 164 MB) |
| db | 256 MiB | 47 MiB | 57 MiB |
| caddy | 64 MiB | 31 MiB | 32 MiB |
| frontend (nginx) | 64 MiB | 14 MiB | 15 MiB |
| **total** | 896 MiB | 237 MiB | 254 MiB |

- **Fără OOM și fără reporniri.** 50 de login-uri (CSRF + login, BCrypt cost 10): toate 200, în 17 s.
- **Pornirea:** Spring a pornit în 2,6 s.
- **Atenție:** măsurătoarea s-a făcut pe Docker Desktop, cu mai mult CPU decât are B2ts_v2. Pe server, pornirea și login-urile durează mai mult; memoria se verifică din nou după primul deploy (`docker stats --no-stream`).
- **Pe server, după primul deploy (30.11.2026, `27aa0a5`):**
  - backend 114 MiB (VmHWM 144 MB, 37 MB în swap), db 27 MiB, caddy 23 MiB, nginx 5 MiB;
  - pe VM: 442 MB RAM folosiți din 835, 179 MB în swap;
  - Spring a pornit în 6,9 s;
  - fără OOM și fără reporniri.
- **Limitele sunt plafoane, nu rezervări.** Suma lor (896 MiB) depășește ce rămâne după sistem, dar folosirea reală e ~250 MiB, iar swap-ul de 2 GB preia vârfurile.

## Riscuri
- **Primul deploy nu se poate anula:** S1–S5 și contoarele 68/21 intră în baza de producție. Numerele 69/22, odată emise, nu se mai refolosesc (D-033).
- **Un singur server, backup-uri locale:** fără copie externă (Q-049), pierderea VM-ului înseamnă pierderea datelor.
- **B2ts_v2 e „burstable”:** fără credite CPU, mașina încetinește (pornirea Spring, BCrypt). Creditele se văd în portal → VM → **Metrics** → *CPU Credits Remaining*.
- **Fără repornire automată:** actualizările de kernel se aplică doar după o repornire manuală (`sudo reboot`; serviciile pornesc singure, `restart: unless-stopped`). `/var/run/reboot-required` arată când e nevoie.
- **Let's Encrypt:** dacă 80 sau 443 e închis în NSG, certificatul nu se emite. Caddy reîncearcă singur, cu pauze din ce în ce mai lungi; după ce deschideți portul, `docker compose ... restart caddy`.
- **HSTS (un an):** după prima vizită, browserul nu mai acceptă HTTP pentru această adresă. Dacă renunțați la HTTPS, browserele vechi nu se mai pot conecta un an.
- **Accesul la Docker pe server = acces la toate datele:** `docker exec` intră în baza de date ca superuser, prin socket-ul local. SSH-ul e limitat la IP-ul owner-ului.
- **Cheia SSH:** există doar pe PC-ul owner-ului. Dacă se pierde, accesul se recuperează din portal (VM → **Help** → **Reset password**, cu o cheie nouă).
