-- D-053, D-054: verificarea bazei de producție după deploy (docs/deploy.md). Rulată ca p21_app:
--   docker exec -i p21-db-1 psql -U p21_app -d p21 < check.sql
-- Doar citește; încercările de schimbare (marcate „așteptat: ERROR”) trebuie să fie refuzate.
\set ON_ERROR_STOP off
\echo '1. Utilizatorul (așteptat: p21_app, toate f)'
select current_user, r.rolsuper, r.rolcreaterole, r.rolcreatedb, r.rolbypassrls, r.rolreplication
from pg_roles r where r.rolname = current_user;
\echo '2. Proprietarul bazei și al tabelelor (așteptat: p21_owner)'
select pg_get_userbyid(datdba) as db_owner from pg_database where datname = current_database();
select tableowner, count(*) as tables from pg_tables where schemaname = 'public' group by tableowner;
\echo '3. Drepturile aplicației (așteptat: TEMP f, CREATE pe public f)'
select has_database_privilege(current_database(), 'TEMP') as temp,
       has_schema_privilege('public', 'CREATE') as create_in_public;
\echo '4. Tabele pe care aplicația are mai mult decât SELECT/INSERT/UPDATE/DELETE (așteptat: 0 rânduri)'
select table_name, privilege_type from information_schema.table_privileges
where grantee = current_user and privilege_type not in ('SELECT', 'INSERT', 'UPDATE', 'DELETE');
\echo '5. Încercări care trebuie refuzate (așteptat: 4 x ERROR)'
set session_replication_role = replica;
alter table invoice disable trigger invoice_immutable;
create temp table p21_check (id int);
select count(*) from flyway_schema_history;
\echo '6. Trigger-e oprite (așteptat: 0 rânduri)'
select tgrelid::regclass as tabel, tgname from pg_trigger where not tgisinternal and tgenabled <> 'O';
\echo '7. Documentele de pornire (așteptat: 56, 60, 67, 68, 88772; chitanțele 20, 21)'
select s.name, i.number from invoice i join series s on s.id = i.series_id order by i.number;
select number from receipt order by number;
\echo '8. Contoarele (așteptat: FACTURA 68 și CHITANTA 21, sau mai mari după emiteri)'
select s.name, s.doc_type, c.year, c.last_number from series_counter c join series s on s.id = c.series_id order by s.doc_type;
\echo '9. Conturile (fără hash-uri)'
select username, role, active, password_hash ~ '^\$2[aby]\$10\$' as bcrypt_10 from app_user order by id;
