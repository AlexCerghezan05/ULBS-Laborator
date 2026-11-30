#!/usr/bin/env bash
# D-053, D-046: scrie /opt/p21/.env. Îl rulează owner-ul, în sesiunea lui SSH, nu agentul.
# - Parolele bazei (superuser, p21_owner, p21_app) se generează aici și nu se afișează.
# - Parolele conturilor Admin, Operator și Contabil le alegeți voi (din managerul de parole);
#   se citesc fără ecou și pe disc ajunge doar hash-ul BCrypt (cost 10).
# Nu suprascrie un .env existent: parolele bazei sunt deja în volumul db-data.
set -euo pipefail
umask 077

ENV_FILE="$(cd "$(dirname "$0")" && pwd)/.env"
DOMAIN=p21-facturare.spaincentral.cloudapp.azure.com

if [ -e "$ENV_FILE" ]; then
    echo "$ENV_FILE există deja; nu îl suprascriu." >&2
    exit 1
fi

random_password() {
    openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c 32
}

bcrypt_hash() {
    # Parola intră prin stdin (-i), nu ca argument, deci nu apare în lista de procese.
    printf '%s' "$1" | docker run --rm -i httpd:2.4-alpine htpasswd -niBC 10 p21 | cut -d: -f2- | tr -d '\r\n'
}

ask_account() {
    local label=$1 var=$2 username password again
    while true; do
        read -r -p "Numele contului $label (litere, cifre, . - _): " username
        [[ $username =~ ^[A-Za-z0-9._-]{1,64}$ ]] && break
        echo "Nume invalid." >&2
    done
    while true; do
        read -r -s -p "Parola contului $label (cel puțin 16 caractere): " password; echo
        read -r -s -p "Aceeași parolă, încă o dată: " again; echo
        if [ "$password" != "$again" ]; then echo "Parolele diferă." >&2; continue; fi
        if [ ${#password} -lt 16 ]; then echo "Prea scurtă." >&2; continue; fi
        break
    done
    printf "%s_USERNAME=%s\n%s_PASSWORD_HASH='%s'\n" "$var" "$username" "$var" "$(bcrypt_hash "$password")" >> "$ENV_FILE.tmp"
    unset password again
}

rm -f "$ENV_FILE.tmp"
{
    echo "P21_DOMAIN=$DOMAIN"
    echo "POSTGRES_PASSWORD=$(random_password)"
    echo "P21_OWNER_PASSWORD=$(random_password)"
    echo "P21_APP_PASSWORD=$(random_password)"
} > "$ENV_FILE.tmp"
ask_account Admin P21_ADMIN
ask_account Operator P21_OPERATOR
ask_account Contabil P21_CONTABIL
mv "$ENV_FILE.tmp" "$ENV_FILE"
chmod 600 "$ENV_FILE"
echo "Scris $ENV_FILE (600). Parolele conturilor nu sunt în el, doar hash-urile."
