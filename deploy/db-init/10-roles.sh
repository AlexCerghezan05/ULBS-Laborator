#!/bin/sh
# D-054: rolurile din producție. Imaginea postgres rulează scriptul o singură dată, la prima
# inițializare a volumului db-data, ca superuser. Parolele vin din .env (make-env.sh).
# - p21_owner: proprietarul bazei p21, rulează migrările Flyway; fără superuser.
# - p21_app: aplicația; drepturile (doar SELECT/INSERT/UPDATE/DELETE) i le dă
#   db/prod/afterMigrate.sql după fiecare migrare.
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    --set owner_pw="$P21_OWNER_PASSWORD" --set app_pw="$P21_APP_PASSWORD" <<'SQL'
create role p21_owner login nosuperuser nocreaterole nocreatedb password :'owner_pw';
create role p21_app login nosuperuser nocreaterole nocreatedb password :'app_pw';
alter database p21 owner to p21_owner;
SQL
