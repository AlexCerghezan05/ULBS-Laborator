-- D-054 (Q-038): drepturile rolului aplicației în producție. Callback Flyway: rulează după fiecare
-- migrare, doar cu locația db/prod, ca proprietarul bazei (spring.flyway.user). Fiecare pas e
-- idempotent, deci tabelele din migrările noi primesc drepturile la următorul deploy.
--
-- Aplicația (spring.datasource.username, placeholder-ul app_role) are doar SELECT/INSERT/UPDATE/
-- DELETE pe tabele și USAGE/SELECT pe secvențe. Nu e proprietarul tabelelor, deci nu poate opri
-- trigger-ele (ALTER TABLE ... DISABLE TRIGGER) și nu poate înlocui funcțiile; nu are TRUNCATE,
-- nu creează tabele (nici temporare) și nu vede istoricul Flyway.
do $grants$
declare
    v_app text := '${app_role}';
begin
    if v_app = '' then
        raise exception 'Lipsește rolul aplicației (SPRING_DATASOURCE_USERNAME, placeholder-ul app_role).';
    end if;
    if not exists (select 1 from pg_roles where rolname = v_app) then
        raise exception 'Rolul aplicației % nu există (îl creează deploy/db-init).', v_app;
    end if;
    if v_app = current_user
       or exists (select 1 from pg_roles where rolname = v_app and (rolsuper or rolcreaterole or rolcreatedb)) then
        raise exception 'Rolul aplicației % trebuie să fie altul decât proprietarul migrărilor, fără superuser, CREATEROLE sau CREATEDB.', v_app;
    end if;

    execute format('revoke temporary on database %I from public', current_database());
    execute format('revoke all on database %I from %I', current_database(), v_app);
    execute format('grant connect on database %I to %I', current_database(), v_app);
    revoke create on schema public from public;
    execute format('grant usage on schema public to %I', v_app);

    execute format('revoke all on all tables in schema public from %I', v_app);
    execute format('grant select, insert, update, delete on all tables in schema public to %I', v_app);
    execute format('revoke all on table flyway_schema_history from %I', v_app);
    execute format('grant usage, select on all sequences in schema public to %I', v_app);
end
$grants$;
