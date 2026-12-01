# Open questions · Încasări: tranșe, chitanțe, reminder-e

> Topic file. The index is in `../OPEN-QUESTIONS.md`.

## Q-012 · Încasări în tranșe
- **Status:** answered
- **Answer:** Încasări parțiale și multiple pe o factură, numerar sau transfer; câte o chitanță din seria de chitanțe pentru fiecare încasare în numerar (Alexandru Cerghezan, 30.11.2026, planul „Storno, încasări și sold”). Decizia: D-058.
- **Context:** Cum înregistrează în SmartBill o factură plătită în mai multe tranșe? Emite câte o chitanță pentru fiecare tranșă în numerar?
- **Blocks:** Încasările parțiale și chitanțele.
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)
- **Confirmed:** 2026-11-30

## Q-016 · Chitanțele în aplicație
- **Status:** answered
- **Answer:** Chitanțele intră în scope, ca în D-005 (tipul de serie „chitanță”) și D-012 (Operatorul emite chitanțe), pentru încasările în numerar. Câte o chitanță pe fiecare tranșă rămâne la Q-012 (Alexandru Cerghezan, 19.11.2026).
- **Context:** Chitanțele au numerotare proprie (`Aa 0021`). Vrea ca aplicația să emită și chitanțe? (Nu e cerință din fișă.)
- **Blocks:** Emiterea de chitanțe în aplicație.
- **Who answers:** Alexandru Cerghezan (răspunsul vine de la client, Aura Logistic SRL)
- **Source:** interviul din 16.11.2026 și factura Aa0060 (INTERVIEW.md, SAMPLES.md)

## Q-019 · Reminder-e de plată
- **Status:** answered
- **Answer:** Reminder-ul pleacă prin SMTP Gmail (587, STARTTLS, parolă de aplicație), cu setările doar în `.env` pe server, către emailul curent al clientului, cu textul din macheta DS-p21-invoice-view și PDF-ul atașat. Manual pe orice factură neplătită; automat la 3 zile după termen, apoi la 7 zile, cel mult 3, cu job-ul oprit implicit (Alexandru Cerghezan, 01.12.2026). Decizia: D-072. Ecranul Admin pentru șablon și regulă (DS-p21-reminders) rămâne planificat.
- **Context:** Fișa cere reminder-e de plată pe email și intră în scope, dar clientul nu trimite reminder-e și n-a dat exemplu de email. Când se trimit (câte zile după scadență, de câte ori), către ce adresă, cu ce text, și prin ce server de email?
- **Blocks:** Valorile implicite ale reminder-elor: după câte zile de la scadență, la câte zile se repetă, textul șablonului, adresa destinatarului, serverul de email. Ecranul și funcția intră în scope (DS-p21-reminders, docs/scope.md).
- **Who answers:** Alexandru Cerghezan (cu clientul, Aura Logistic SRL)
- **Source:** interviul cu Alexandru Cerghezan, 19.11.2026; INTERVIEW.md
- **Confirmed:** 2026-11-30

## Q-032 · Emailul clientului pentru reminder-e
- **Status:** answered
- **Answer:** Clientul are un câmp email, opțional. Fără email, reminder-ul automat nu se trimite pentru facturile acelui client, iar „Trimite reminder” e dezactivat, cu un mesaj care explică de ce (Alexandru Cerghezan, 19.11.2026). Decizia: D-022. Textul mesajului se stabilește la macheta DS-p21-invoice-view.
- **Context:** Reminder-ele de plată se trimit pe email (DS-p21-reminders), dar datele de client din docs/scope.md nu aveau email.
- **Blocks:** Formularul de client (DS-p21-clients); trimiterea reminder-elor; butonul „Trimite reminder” (DS-p21-invoice-view).
- **Who answers:** Alexandru Cerghezan
- **Source:** docs/scope.md; docs/design/registry.yaml; Q-019

## Q-036 · Încasări peste totalul facturii
- **Status:** answered
- **Answer:** Se respinge: o încasare nu depășește restul de plată (total + storno − încasări), verificat în aplicație și în baza de date; storno-ul pe o factură plătită e permis, iar soldul negativ e suma de restituit (Alexandru Cerghezan, 30.11.2026). Decizia: D-058.
- **Context:** Schema acceptă mai multe încasări pe o factură (V6), dar nu verifică dacă suma lor depășește totalul facturii, nici sub încasări simultane. Se respinge o încasare care trece de sold, se acceptă ca avans sau plată în plus, sau doar se avertizează? Cine verifică: aplicația sau un trigger în baza de date?
- **Blocks:** Validarea încasărilor (ecranul de încasări, DS-p21-payments); soldul clientului cu plăți în plus.
- **Who answers:** Alexandru Cerghezan
- **Source:** planul „Schema bazei de date”, 25.11.2026 (sugestie)
- **Confirmed:** 2026-11-30

