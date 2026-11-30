-- Seed: datele de pornire, doar local și în teste (locația db/seed; la deploy se poate scoate
-- din SPRING_FLYWAY_LOCATIONS). Datele reale sunt anonimizate ca în SAMPLES.md.
-- Migrare repetabilă (R__): rulează după toate migrările V și din nou doar când se schimbă,
-- deci fiecare insert e idempotent. Un V100 ar fi blocat migrările V8+ care vin după.
--
-- Parola utilizatorilor de test nu e în repo: hash-ul BCrypt vine din .env
-- (P21_SEED_PASSWORD_HASH, placeholder Flyway). Gol = conturile nu se pot loga.

-- Firma furnizor (D-003), din S1. Regula de rotunjire: GROSS, implicit din V10 (D-052).
insert into company (id, name, cif, reg_com, address, city, county_code, vat_payer, vat_on_collection)
values (1, 'FURNIZOR EXEMPLU S.R.L.', 'RO12345674', 'J2023000123456',
        'Str. Exemplului, Nr.1, Ap.1', 'Sibiu', 'RO-SB', true, false)
on conflict (id) do nothing;

-- Câte un utilizator de test pe rol (D-012). „Ion Ionescu” e numele anonimizat de pe S1–S4.
insert into app_user (username, full_name, password_hash, role) values
    ('admin',    'Admin Test',    nullif('${seed_password_hash}', ''), 'ADMIN'),
    ('operator', 'Ion Ionescu',   nullif('${seed_password_hash}', ''), 'OPERATOR'),
    ('contabil', 'Contabil Test', nullif('${seed_password_hash}', ''), 'CONTABIL')
on conflict (username) do nothing;

-- Clienții S1–S4: PFA, CIF fără RO, Reg. com. cu F. Clientul S5: persoană fizică fără CNP
-- (D-019); în București localitatea e sectorul, cum cere RO_CIUS.
insert into client (client_type, name, cif, reg_com, address, city, county_code)
select v.client_type, v.name, v.cif, v.reg_com, v.address, v.city, v.county_code from (values
    ('PFA', 'CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA',       '76543210', 'F2022000654321', 'Str. Fictiva, Nr.2, Sc.1, Et.P, Ap.2', 'Sibiu', 'RO-SB'),
    ('PFA', 'CLIENT EXEMPLU DOI PERSOANA FIZICA AUTORIZATA',   '23456783', 'F2025000111111', 'Str. Fictiva, Nr.3',                   'Sibiu', 'RO-SB'),
    ('PFA', 'CLIENT EXEMPLU TREI PERSOANA FIZICA AUTORIZATA',  '34567892', 'F2026000222222', 'Str. Fictiva, Nr.4, Et.1, Ap.4',       'Sibiu', 'RO-SB'),
    ('PFA', 'CLIENT EXEMPLU PATRU PERSOANA FIZICA AUTORIZATA', '45678900', 'F2026000333333', 'Str. Fictiva, Nr.4, Et.1, Ap.4',       'Sibiu', 'RO-SB'))
    as v (client_type, name, cif, reg_com, address, city, county_code)
where not exists (select 1 from client c where c.cif = v.cif);

insert into client (client_type, name, address, city, county_code)
select 'PF', 'Pasager Exemplu', 'Bucuresti', 'SECTOR1', 'RO-B'
where not exists (select 1 from client where client_type = 'PF' and name = 'Pasager Exemplu');

-- Seria Aa (D-005), seria de chitanțe Aa (ca în producție, D-051; chitanța la numerar, D-033) și
-- seria externă Bolt (D-048). Fără serie de proformă (D-017).
insert into series (name, doc_type, number_width, numbering) values
    ('Aa', 'FACTURA', 4, 'CONTOR'),
    ('Aa', 'CHITANTA', 4, 'CONTOR'),
    ('Bolt', 'FACTURA', 5, 'EXTERN')
on conflict (name, doc_type) do nothing;

-- Facturile reale S1–S4 (D-047, D-051), câte o linie „Inchiriere masina 7 zile”, cu sumele de pe
-- PDF-uri. SmartBill a ajuns la Aa0068, deci contorul Aa/2026 e 68 și următoarea factură e Aa0069.
do $$
declare
    v_series  bigint := (select id from series where name = 'Aa' and doc_type = 'FACTURA');
    v_user    bigint := (select id from app_user where username = 'operator');
    v_invoice bigint;
    v_client  client%rowtype;
    r record;
begin
    -- Facturile au fost numerotate în SmartBill: numerele și contorul se importă așa cum sunt.
    -- Trigger-ele de numerotare și de contor ar refuza un număr ales, deci se opresc doar pentru
    -- acest bloc (session_replication_role, permis doar unui superuser), apoi se repornesc. Cu
    -- trigger-ele oprite, procentul și categoria TVA se scriu explicit.
    perform set_config('session_replication_role', 'replica', true);

    insert into series_counter (series_id, year, last_number) values (v_series, 2026, 68)
    on conflict (series_id, year) do update set last_number = greatest(series_counter.last_number, 68);

    for r in select * from (values
        (56, date '2026-11-09', '23456783', 495.87, 104.13, 600.00),
        (60, date '2026-11-10', '76543210', 297.52,  62.48, 360.00),
        (67, date '2026-11-23', '34567892', 495.87, 104.13, 600.00),
        (68, date '2026-11-23', '45678900', 495.87, 104.13, 600.00))
        as t (number, issue_date, cif, net, vat, total)
    loop
        continue when exists (select 1 from invoice where series_id = v_series and fiscal_year = 2026 and number = r.number);
        select * into v_client from client where cif = r.cif order by id limit 1;

        insert into invoice (doc_type, series_id, series_type, issue_date, number, due_date,
                             client_id, client_type, client_name, client_cif, client_reg_com,
                             client_address, client_city, client_county_code,
                             supplier_name, supplier_cif, supplier_reg_com, supplier_address, supplier_city,
                             supplier_county_code, currency,
                             net_total, vat_total, total, net_total_ron, vat_total_ron, total_ron, issued_by)
        values ('FACTURA', v_series, 'FACTURA', r.issue_date, r.number, r.issue_date,
                v_client.id, 'PFA', v_client.name, v_client.cif, v_client.reg_com,
                v_client.address, v_client.city, v_client.county_code,
                'FURNIZOR EXEMPLU S.R.L.', 'RO12345674', 'J2023000123456', 'Str. Exemplului, Nr.1, Ap.1', 'Sibiu',
                'RO-SB', 'RON',
                r.net, r.vat, r.total, r.net, r.vat, r.total, v_user)
        returning id into v_invoice;

        -- U.M. „1”, ca pe facturile reale (Q-015). Prețul cu TVA e totalul, TVA-ul liniei e cel de pe cotă (D-052).
        insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, discount_percent,
                                  vat_rate_code, vat_percent, vat_category_code, net_amount, gross_unit_price, vat_amount)
        values (v_invoice, 1, 'Inchiriere masina 7 zile', '1', 1, r.net, 0, 'S21', 21.00, 'S', r.net, r.total, r.vat);

        insert into invoice_vat_summary (invoice_id, vat_rate_code, vat_percent, vat_category_code, taxable_amount, vat_amount)
        values (v_invoice, 'S21', 21.00, 'S', r.net, r.vat);

        insert into invoice_legal_note (invoice_id, position, text)
        values (v_invoice, 1,
                'Factura este valabila fara semnatura si stampila, conform art. 319 alin. 29 din legea 227/2015.');
    end loop;

    perform set_config('session_replication_role', 'origin', true);
end;
$$;

-- Factura reală S5 (D-047): Bolt 88772, 28.11.2026, 10.58 + 2.22 = 12.80 RON, pe seria externă
-- Bolt (D-048): numărul de pe factură trece prin trigger-ul normal, fără contor. Reducerea e
-- cantitate negativă × preț pozitiv (D-049). Prețurile cu TVA (14,50 și 1,70) sunt deduse din sume (SAMPLES.md). U.M. nu apare pe PDF: „buc” până la Q-048.
do $$
declare
    v_series  bigint := (select id from series where name = 'Bolt' and doc_type = 'FACTURA');
    v_client  bigint := (select id from client where client_type = 'PF' and name = 'Pasager Exemplu' order by id limit 1);
    v_user    bigint := (select id from app_user where username = 'operator');
    v_invoice bigint;
begin
    if exists (select 1 from invoice where series_id = v_series and number = 88772) then
        return;
    end if;

    insert into invoice (doc_type, series_id, series_type, series_numbering, issue_date, number, due_date,
                         client_id, client_type, client_name, client_address, client_city, client_county_code,
                         supplier_name, supplier_cif, supplier_reg_com, supplier_address, supplier_city,
                         supplier_county_code, currency,
                         net_total, vat_total, total, net_total_ron, vat_total_ron, total_ron, issued_by)
    values ('FACTURA', v_series, 'FACTURA', 'EXTERN', date '2026-11-28', 88772, date '2026-11-28',
            v_client, 'PF', 'Pasager Exemplu', 'Bucuresti', 'SECTOR1', 'RO-B',
            'FURNIZOR EXEMPLU S.R.L.', 'RO12345674', 'J2023000123456', 'Str. Exemplului, Nr.1, Ap.1', 'Sibiu',
            'RO-SB', 'RON',
            10.58, 2.22, 12.80, 10.58, 2.22, 12.80, v_user)
    returning id into v_invoice;

    insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, discount_percent, vat_rate_code, net_amount,
                              gross_unit_price, vat_amount)
    values (v_invoice, 1, 'Tarif de călătorie', 'buc', 1, 11.98, 0, 'S21', 11.98, 14.50, 2.52),
           (v_invoice, 2, 'Reducere', 'buc', -1, 1.40, 0, 'S21', -1.40, 1.70, -0.30);

    insert into invoice_vat_summary (invoice_id, vat_rate_code, taxable_amount, vat_amount)
    values (v_invoice, 'S21', 10.58, 2.22);
end;
$$;
