-- D-048: o serie are un mod de numerotare.
-- - CONTOR (implicit): numărul îl alocă baza de date, fără goluri și fără duplicate (D-005, V4).
-- - EXTERN, doar pentru facturi: numărul vine de pe factura emisă de platformă (de ex. Bolt),
--   e obligatoriu, e unic în serie indiferent de an și nu atinge contorul; golurile sunt permise.
--   Fără storno în seria EXTERN: storno-ul unei facturi de platformă îl emite platforma.
alter table series
    add column numbering varchar(8) not null default 'CONTOR' check (numbering in ('CONTOR', 'EXTERN')),
    add constraint series_external_only_invoices check (numbering = 'CONTOR' or doc_type = 'FACTURA'),
    add constraint series_id_type_numbering_unique unique (id, doc_type, numbering);

-- Factura poartă modul seriei, ca pe series_type: FK-ul compus îl ține egal cu al seriei, iar
-- regulile de mai jos (unicitatea fără an, fără storno) se pot scrie pe tabel.
alter table invoice
    add column series_numbering varchar(8) not null default 'CONTOR',
    add constraint invoice_series_numbering_fk foreign key (series_id, series_type, series_numbering)
        references series (id, doc_type, numbering),
    add constraint invoice_no_storno_in_external_series check (doc_type <> 'STORNO' or series_numbering = 'CONTOR');

create unique index invoice_external_number_unique on invoice (series_id, number) where series_numbering = 'EXTERN';

-- Ca în V4, plus seria EXTERN: numărul dat de apelant se păstrează și contorul nu se atinge.
-- La CONTOR nu se schimbă nimic: numărul dat de apelant se ignoră.
create or replace function assign_document_number() returns trigger
language plpgsql
set search_path = pg_catalog, public, pg_temp
as $$
begin
    if (select numbering from series where id = new.series_id) = 'EXTERN' then
        if new.number is null then
            raise exception 'Seria % e externă: numărul de pe factura platformei e obligatoriu.', new.series_id
                using errcode = 'not_null_violation';
        end if;
        return new;
    end if;
    new.number := allocate_number(new.series_id, extract(year from new.issue_date)::integer);
    return new;
end;
$$;

-- Ca în V4, plus modul de numerotare. O serie EXTERN nu are contor, deci „folosită” înseamnă
-- și „are facturi”.
create or replace function forbid_used_series_change() returns trigger
language plpgsql
set search_path = pg_catalog, public, pg_temp
as $$
begin
    if (new.name, new.doc_type, new.number_width, new.numbering)
           is distinct from (old.name, old.doc_type, old.number_width, old.numbering)
       and (exists (select 1 from series_counter where series_id = old.id)
            or exists (select 1 from invoice where series_id = old.id)) then
        raise exception 'Seria % are documente emise: numele, tipul, formatul și numerotarea nu se mai schimbă.', old.id
            using errcode = 'restrict_violation';
    end if;
    return new;
end;
$$;
