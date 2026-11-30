-- D-059: storno total sau parțial. Fiecare linie de storno e legată de linia facturii originale
-- și nu depășește ce a rămas nestornat din ea; suma storno-urilor nu depășește totalul facturii.
-- D-058 (Q-036): o încasare nu depășește restul de plată (total + storno − încasări).
-- Verificările țin și la SQL scris direct (PATTERN-002) și la emiteri simultane: fiecare ia lock
-- pe rândul facturii originale (SELECT ... FOR UPDATE nu modifică rândul, deci nu atinge
-- trigger-ele de imutabilitate din V5). Codurile P0P22 și P0P23 le recunoaște aplicația (C-002).

alter table invoice_line
    add column original_line_id bigint references invoice_line (id);

create index invoice_line_original_idx on invoice_line (original_line_id) where original_line_id is not null;

-- Storno-ul nu trece de totalul facturii: total + Σ storno (negative) ≥ 0. Rulează înaintea
-- numerotării (numele trigger-ului e alfabetic înaintea lui invoice_number), deci lock-ul pe
-- factură se ia înaintea celui pe contor, în aceeași ordine ca în aplicație. Un original care nu
-- e FACTURA îl refuză FK-ul din V5.
create function check_storno_total() returns trigger
language plpgsql
set search_path = pg_catalog, public, pg_temp
as $$
declare
    v_total numeric;
begin
    if new.doc_type <> 'STORNO' or new.original_doc_type is distinct from 'FACTURA' then
        return new;
    end if;
    select total into v_total from invoice where id = new.original_invoice_id and doc_type = 'FACTURA' for update;
    if v_total is null then
        return new;
    end if;
    if v_total + coalesce((select sum(total) from invoice where original_invoice_id = new.original_invoice_id), 0)
       + new.total < 0 then
        raise exception 'Storno-ul depășește ce a rămas nestornat din factura %.', new.original_invoice_id
            using errcode = 'P0P23';
    end if;
    return new;
end;
$$;

create trigger invoice_lock_original before insert on invoice
    for each row execute function check_storno_total();

-- Linia de storno: legată de o linie a facturii originale, cu semn opus, și cel mult cantitatea
-- rămasă nestornată din ea. Liniile unei facturi nu au legătură.
create function check_storno_line() returns trigger
language plpgsql
set search_path = pg_catalog, public, pg_temp
as $$
declare
    v_doc_type varchar(8);
    v_original bigint;
    v_quantity numeric;
    v_done     numeric;
begin
    select doc_type, original_invoice_id into v_doc_type, v_original from invoice where id = new.invoice_id;
    if v_doc_type is distinct from 'STORNO' then
        if new.original_line_id is not null then
            raise exception 'Doar o linie de storno are o linie originală.' using errcode = 'restrict_violation';
        end if;
        return new;
    end if;
    if new.original_line_id is null then
        raise exception 'Linia de storno trebuie legată de o linie a facturii originale.' using errcode = 'restrict_violation';
    end if;
    perform 1 from invoice where id = v_original for update;
    select quantity into v_quantity from invoice_line where id = new.original_line_id and invoice_id = v_original;
    if v_quantity is null then
        raise exception 'Linia % nu e pe factura stornată %.', new.original_line_id, v_original using errcode = 'restrict_violation';
    end if;
    if sign(new.quantity) = sign(v_quantity) then
        raise exception 'Linia de storno are semnul opus liniei originale.' using errcode = 'restrict_violation';
    end if;
    select coalesce(sum(quantity), 0) into v_done from invoice_line
    where original_line_id = new.original_line_id and id is distinct from new.id;
    if abs(v_done + new.quantity) > abs(v_quantity) then
        raise exception 'Linia % are rămas nestornat %; storno cerut %.', new.original_line_id, v_quantity + v_done, new.quantity
            using errcode = 'P0P23';
    end if;
    return new;
end;
$$;

create trigger invoice_line_storno before insert or update on invoice_line
    for each row execute function check_storno_line();

-- D-058: Σ încasări ≤ total + Σ storno, pe factură; la UPDATE (încasarea fără chitanță se poate
-- corecta) se numără fără rândul vechi.
create function check_payment_balance() returns trigger
language plpgsql
set search_path = pg_catalog, public, pg_temp
as $$
declare
    v_total numeric;
begin
    select total into v_total from invoice where id = new.invoice_id and doc_type = 'FACTURA' for update;
    if v_total is null then
        return new;
    end if;
    if new.amount > v_total
           + coalesce((select sum(total) from invoice where original_invoice_id = new.invoice_id), 0)
           - coalesce((select sum(amount) from payment where invoice_id = new.invoice_id and id <> new.id), 0) then
        raise exception 'Încasarea depășește restul de plată al facturii %.', new.invoice_id
            using errcode = 'P0P22';
    end if;
    return new;
end;
$$;

create trigger payment_balance before insert or update on payment
    for each row execute function check_payment_balance();
