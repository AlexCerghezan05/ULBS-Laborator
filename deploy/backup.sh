#!/usr/bin/env bash
# D-053: backup zilnic al bazei (p21-backup.timer, 03:00 ora României), păstrează ultimele 7.
# pg_dump rulează în containerul bazei, ca superuser, prin socket-ul local (fără parolă).
# Restaurarea: docs/deploy.md. Fișierele conțin datele firmei: rămân pe server (700).
set -euo pipefail
umask 077

dir=/var/backups/p21
file="$dir/p21-$(date +%F).dump"

docker exec p21-db-1 pg_dump --username=postgres --format=custom p21 > "$file.tmp"
mv "$file.tmp" "$file"
ls -1t "$dir"/p21-*.dump | tail -n +8 | xargs -r rm --
echo "Backup: $file ($(du -h "$file" | cut -f1))"
