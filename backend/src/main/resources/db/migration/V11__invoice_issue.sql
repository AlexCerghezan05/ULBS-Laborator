-- D-055: prețul din catalog e cu TVA, ca prețul liniei de factură (D-052). Tabelul e gol
-- peste tot (seed-ul și pornirea producției nu au produse), deci redenumirea nu schimbă date.
alter table product rename column unit_price to gross_unit_price;

-- D-056 (Q-037): într-o serie CONTOR, data emiterii nu e înaintea ultimei facturi din aceeași
-- serie și același an, ca numerele să rămână în ordinea cronologică. Verificarea se face după
-- allocate_number, deci sub lock-ul contorului: o emitere simultană pe aceeași serie așteaptă și
-- vede factura precedentă. Codul P0P21 îl recunoaște aplicația (ISSUE_DATE_BEFORE_LAST, C-002).
-- „Nu în viitor” se verifică în aplicație: data de azi e cea a firmei, nu a serverului bazei.
-- Ca în V9, plus verificarea; seria EXTERN și chitanțele nu se schimbă.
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
    if tg_table_name = 'invoice' and exists (
        select 1 from invoice
        where series_id = new.series_id
          and fiscal_year = extract(year from new.issue_date)::smallint
          and issue_date > new.issue_date) then
        raise exception 'Data emiterii % e înaintea ultimei facturi din seria % în același an.', new.issue_date, new.series_id
            using errcode = 'P0P21';
    end if;
    return new;
end;
$$;
