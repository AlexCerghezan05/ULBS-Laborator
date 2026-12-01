-- D-066: ultima autentificare reușită, pentru ecranul Utilizatori (DS-p21-users); null = niciodată.
-- Numele de utilizator e unic fără să conteze literele mari sau mici („Ion” și „ion” nu pot exista amândouă).
alter table app_user add column last_login_at timestamptz;
create unique index app_user_username_lower_key on app_user (lower(username));
