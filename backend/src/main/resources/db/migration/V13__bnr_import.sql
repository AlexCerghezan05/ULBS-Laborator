-- D-008: fiecare încercare de import al cursurilor BNR (job-ul automat sau „Importă acum” al
-- Admin-ului), pentru ecranul DS-p21-exchange-rates. O rulare fără cursuri noi (weekend,
-- sărbătoare, curs deja importat) e OK cu imported = 0. error: codul erorii (PATTERN-005);
-- textul îl pune frontend-ul.
create table bnr_import (
    id          bigint      generated always as identity primary key,
    at          timestamptz not null default now(),
    trigger     varchar(6)  not null check (trigger in ('AUTO', 'MANUAL')),
    status      varchar(5)  not null check (status in ('OK', 'ERROR')),
    imported    integer     not null default 0 check (imported >= 0),
    latest_date date,
    error       varchar(32),
    constraint bnr_import_error check ((status = 'ERROR') = (error is not null))
);
