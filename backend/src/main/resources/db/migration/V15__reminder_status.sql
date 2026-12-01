-- D-072: jurnalul reminder-elor ține și încercările eșuate. OK = emailul a plecat; ERROR = serverul
-- de email l-a refuzat sau nu a răspuns, cu un mesaj scurt (fără date de autentificare).
-- Dublurile (cel mult un reminder OK pe zi pe factură) le oprește aplicația, cu lock pe factură
-- (PATTERN-014): rândurile vechi de test (V7) au voie la mai multe în aceeași zi.
alter table reminder_log
    add column status        varchar(5)   not null default 'OK' check (status in ('OK', 'ERROR')),
    add column error_message varchar(300),
    add constraint reminder_log_error check ((status = 'ERROR') = (error_message is not null));
