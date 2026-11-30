#!/usr/bin/env bash
# D-053: deploy manual, doar la go-ul owner-ului. Pe server, din /opt/p21:
#   ./deploy.sh <sha>     # SHA-ul complet al commit-ului de pe main, publicat de CI în ghcr.io
# Rollback: același script, cu SHA-ul vechi (o migrare V deja aplicată nu se anulează; atunci
# restaurare din backup, docs/deploy.md).
set -euo pipefail
cd "$(dirname "$0")"

tag=${1:-}
if ! [[ $tag =~ ^[0-9a-f]{40}$ ]]; then
    echo "Folosire: ./deploy.sh <sha complet de 40 de caractere>" >&2
    exit 1
fi
[ -f .env ] || { echo "Lipsește .env (rulați întâi ./make-env.sh)." >&2; exit 1; }

compose() { docker compose --env-file .env --env-file tag.env -f docker-compose.prod.yml "$@"; }

printf 'P21_TAG=%s\n' "$tag" > tag.env.new
mv tag.env.new tag.env
compose pull
compose up -d --remove-orphans

# Backend-ul e gata când /api/health răspunde (migrările rulează la pornire).
for _ in $(seq 1 60); do
    if compose exec -T backend wget -qO- http://localhost:8080/api/health 2>/dev/null | grep -q UP; then
        compose ps
        echo "Deploy $tag: backend UP."
        exit 0
    fi
    sleep 5
done
echo "Backend-ul nu a răspuns în 5 minute. Log: docker compose ... logs backend" >&2
compose ps
exit 1
