-- D-052: regula implicită e GROSS, pe fiecare linie. Linia păstrează prețul cu TVA (niciodată
-- negativ: BR-27; cel mult 4 zecimale, D-031) și TVA-ul ei (cel mult 2 zecimale). Pe S5, TVA-ul
-- reducerii (−0,30) nu se poate reconstrui din net (−1,40 × 21% = −0,29), deci se păstrează.
alter table invoice_line
    add column gross_unit_price numeric check (gross_unit_price >= 0 and scale(gross_unit_price) <= 4),
    add column vat_amount       numeric check (scale(vat_amount) <= 2);

-- Liniile existente (doar în baze locale sau de test: pe Render nu a rulat nimic, Q-047) se
-- completează exact doar când linia e singura pe cota ei în factură: TVA-ul ei e cel de pe cotă.
-- Liniile sunt nemodificabile pe o factură emisă, deci trigger-ul se oprește doar aici.
alter table invoice_line disable trigger invoice_line_immutable;

update invoice_line l
set vat_amount = s.vat_amount, gross_unit_price = s.price
from (
    select x.id, v.vat_amount,
           case when g.price = round(g.price, 2) then round(g.price, 2)
                when g.price = round(g.price, 4) then round(g.price, 4) end as price
    from invoice_line x
    join invoice_vat_summary v on v.invoice_id = x.invoice_id and v.vat_rate_code = x.vat_rate_code
    cross join lateral (select (x.net_amount + v.vat_amount) / (x.quantity * (1 - x.discount_percent / 100)) as price) g
    where x.discount_percent < 100
      and (select count(*) from invoice_line y where y.invoice_id = x.invoice_id and y.vat_rate_code = x.vat_rate_code) = 1
) s
where s.id = l.id;

alter table invoice_line enable trigger invoice_line_immutable;

do $$
begin
    if exists (select 1 from invoice_line where gross_unit_price is null or vat_amount is null) then
        raise exception 'Liniile existente nu au un preț cu TVA exact (D-052). Baza e locală: recreați-o (docker compose down -v).';
    end if;
end;
$$;

alter table invoice_line
    alter column gross_unit_price set not null,
    alter column vat_amount set not null;

alter table company alter column rounding_rule set default 'GROSS';
update company set rounding_rule = 'GROSS' where rounding_rule is null;
