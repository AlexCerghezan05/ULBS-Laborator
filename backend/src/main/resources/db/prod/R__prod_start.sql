-- Pornirea în producție (D-053, D-046, D-051): rulează doar cu locația db/prod (deploy/docker-compose.prod.yml),
-- niciodată împreună cu db/seed. Ca R__seed.sql: migrare repetabilă, fiecare pas idempotent.
--
-- Datele reale anonimizate din S1–S5 (SAMPLES.md, D-047): firma, clienții, facturile Aa0056,
-- Aa0060, Aa0067, Aa0068 cu chitanțele Aa 0020 și Aa 0021, și factura Bolt 88772 pe seria
-- externă Bolt (D-048). SmartBill a ajuns la Aa0068, deci contoarele Aa/2026 sunt 68 (facturi)
-- și 21 (chitanțe), iar următoarele numere sunt Aa0069 și Aa 0022 (Q-047).
--
-- Migrările rulează ca proprietarul tabelelor, fără superuser (D-054). Numerele din seria Aa și
-- contoarele sunt alese, nu alocate, deci trigger-ele care le-ar refuza (numerotarea și garda
-- contorului) se opresc cu ALTER TABLE ... DISABLE TRIGGER doar în acest bloc. Flyway rulează
-- migrarea într-o tranzacție: la orice eroare, oprirea trigger-elor se anulează odată cu restul.
-- S5 intră după ce trigger-ele sunt repornite: seria EXTERN păstrează numărul de pe factură.
--
-- Conturile vin din .env de pe server (placeholder-ele Flyway din application.properties),
-- doar ca hash BCrypt, niciodată parola. Admin e obligatoriu; Operator și Contabil sunt opționale
-- (amândouă variabilele lipsă = contul nu se creează). Un cont existent nu se schimbă.
do $prod$
declare
    v_accounts text[][] := array[
        ['ADMIN',    'Administrator', 'P21_ADMIN',    '${admin_username}',    '${admin_password_hash}'],
        ['OPERATOR', 'Operator',      'P21_OPERATOR', '${operator_username}', '${operator_password_hash}'],
        ['CONTABIL', 'Contabil',      'P21_CONTABIL', '${contabil_username}', '${contabil_password_hash}']];
    v_admin   bigint;
    v_invoice bigint;
    v_payment bigint;
    v_series  bigint;
    v_receipt_series bigint;
    v_bolt_series bigint;
    v_client  client%rowtype;
    r record;
    i int;
begin
    for i in 1 .. array_length(v_accounts, 1) loop
        if v_accounts[i][4] = '' and v_accounts[i][5] = '' and v_accounts[i][1] <> 'ADMIN' then
            continue;
        end if;
        if v_accounts[i][4] = '' then
            raise exception 'Lipsește %_USERNAME.', v_accounts[i][3];
        end if;
        if v_accounts[i][5] = '' then
            raise exception 'Lipsește %_PASSWORD_HASH.', v_accounts[i][3];
        end if;
        if v_accounts[i][4] !~ '^[A-Za-z0-9._-]{1,64}$' then
            raise exception '%_USERNAME: doar litere, cifre, punct, cratimă și underscore (cel mult 64).', v_accounts[i][3];
        end if;
        if v_accounts[i][5] !~ '^\$2[aby]\$[0-9]{2}\$[./A-Za-z0-9]{53}$' then
            raise exception '%_PASSWORD_HASH nu e un hash BCrypt (puneți hash-ul, nu parola).', v_accounts[i][3];
        end if;
        insert into app_user (username, full_name, password_hash, role)
        values (v_accounts[i][4], v_accounts[i][2], v_accounts[i][5], v_accounts[i][1])
        on conflict (username) do nothing;
    end loop;
    v_admin := (select id from app_user where username = v_accounts[1][4]);

    -- Firma furnizor (D-003) și clienții din S1–S5, ca în R__seed.sql. Regula de rotunjire: GROSS, implicit din V10 (D-052).
    insert into company (id, name, cif, reg_com, address, city, county_code, vat_payer, vat_on_collection)
    values (1, 'FURNIZOR EXEMPLU S.R.L.', 'RO12345674', 'J2023000123456',
            'Str. Exemplului, Nr.1, Ap.1', 'Sibiu', 'RO-SB', true, false)
    on conflict (id) do nothing;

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

    -- Seria Aa pentru facturi și pentru chitanțe (D-005) și seria externă Bolt (D-048).
    insert into series (name, doc_type, number_width, numbering)
    values ('Aa', 'FACTURA', 4, 'CONTOR'), ('Aa', 'CHITANTA', 4, 'CONTOR'), ('Bolt', 'FACTURA', 5, 'EXTERN')
    on conflict (name, doc_type) do nothing;
    v_series := (select id from series where name = 'Aa' and doc_type = 'FACTURA');
    v_receipt_series := (select id from series where name = 'Aa' and doc_type = 'CHITANTA');
    v_bolt_series := (select id from series where name = 'Bolt' and doc_type = 'FACTURA');

    -- Facturile reale intră o singură dată și doar cât seriile Aa n-au emis nimic în aplicație:
    -- un contor existent (o factură sau chitanță emisă deja) nu se suprascrie.
    if exists (select 1 from series_counter where series_id in (v_series, v_receipt_series)) then
        return;
    end if;

    alter table series_counter disable trigger series_counter_guard;
    alter table invoice disable trigger invoice_number;
    alter table receipt disable trigger receipt_number;

    insert into series_counter (series_id, year, last_number) values (v_series, 2026, 68), (v_receipt_series, 2026, 21);

    -- Facturile reale S1–S4 (D-047): câte o linie „Inchiriere masina 7 zile”, cu sumele de pe PDF-uri.
    -- Emitentul e Admin-ul (D-030): în producție nu există Operatorul de test. S1 și S2 au fost
    -- încasate în numerar în ziua emiterii (termenul de plată, D-016), cu chitanțele Aa 0021 și
    -- Aa 0020; S3 și S4 nu erau încasate la emitere.
    for r in select * from (values
        (56, date '2026-11-09', '23456783', 495.87, 104.13, 600.00, 20),
        (60, date '2026-11-10', '76543210', 297.52,  62.48, 360.00, 21),
        (67, date '2026-11-23', '34567892', 495.87, 104.13, 600.00, null),
        (68, date '2026-11-23', '45678900', 495.87, 104.13, 600.00, null))
        as t (number, issue_date, cif, net, vat, total, receipt_number)
    loop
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
                r.net, r.vat, r.total, r.net, r.vat, r.total, v_admin)
        returning id into v_invoice;

        -- U.M. „1”, ca pe facturile reale (Q-015). Procentul și categoria TVA le pune trigger-ul (D-027). Prețul cu TVA e totalul, TVA-ul liniei e cel de pe cotă (D-052).
        insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, discount_percent,
                                  vat_rate_code, net_amount, gross_unit_price, vat_amount)
        values (v_invoice, 1, 'Inchiriere masina 7 zile', '1', 1, r.net, 0, 'S21', r.net, r.total, r.vat);

        insert into invoice_vat_summary (invoice_id, vat_rate_code, taxable_amount, vat_amount)
        values (v_invoice, 'S21', r.net, r.vat);

        insert into invoice_legal_note (invoice_id, position, text)
        values (v_invoice, 1,
                'Factura este valabila fara semnatura si stampila, conform art. 319 alin. 29 din legea 227/2015.');

        if r.receipt_number is not null then
            insert into payment (invoice_id, paid_on, amount, method)
            values (v_invoice, r.issue_date, r.total, 'NUMERAR')
            returning id into v_payment;

            insert into receipt (payment_id, series_id, issue_date, number)
            values (v_payment, v_receipt_series, r.issue_date, r.receipt_number);
        end if;
    end loop;

    alter table receipt enable trigger receipt_number;
    alter table invoice enable trigger invoice_number;
    alter table series_counter enable trigger series_counter_guard;

    -- Factura reală S5 (D-047): Bolt 88772, 28.11.2026, 10.58 + 2.22 = 12.80 RON. Numărul de pe
    -- factură trece prin trigger-ul normal (seria EXTERN, fără contor). Reducerea e cantitate
    -- negativă × preț pozitiv (D-049). Prețurile cu TVA (14,50 și 1,70) sunt deduse din sume (SAMPLES.md). U.M. nu apare pe PDF: „buc” până la Q-048.
    select * into v_client from client where client_type = 'PF' and name = 'Pasager Exemplu' order by id limit 1;

    insert into invoice (doc_type, series_id, series_type, series_numbering, issue_date, number, due_date,
                         client_id, client_type, client_name, client_address, client_city, client_county_code,
                         supplier_name, supplier_cif, supplier_reg_com, supplier_address, supplier_city,
                         supplier_county_code, currency,
                         net_total, vat_total, total, net_total_ron, vat_total_ron, total_ron, issued_by)
    values ('FACTURA', v_bolt_series, 'FACTURA', 'EXTERN', date '2026-11-28', 88772, date '2026-11-28',
            v_client.id, 'PF', v_client.name, v_client.address, v_client.city, v_client.county_code,
            'FURNIZOR EXEMPLU S.R.L.', 'RO12345674', 'J2023000123456', 'Str. Exemplului, Nr.1, Ap.1', 'Sibiu',
            'RO-SB', 'RON',
            10.58, 2.22, 12.80, 10.58, 2.22, 12.80, v_admin)
    returning id into v_invoice;

    insert into invoice_line (invoice_id, position, name, unit, quantity, unit_price, discount_percent, vat_rate_code, net_amount,
                              gross_unit_price, vat_amount)
    values (v_invoice, 1, 'Tarif de călătorie', 'buc', 1, 11.98, 0, 'S21', 11.98, 14.50, 2.52),
           (v_invoice, 2, 'Reducere', 'buc', -1, 1.40, 0, 'S21', -1.40, 1.70, -0.30);

    insert into invoice_vat_summary (invoice_id, vat_rate_code, taxable_amount, vat_amount)
    values (v_invoice, 'S21', 10.58, 2.22);
end;
$prod$;
