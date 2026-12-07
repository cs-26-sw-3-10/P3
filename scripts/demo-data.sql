-- Demodata til udvikling: opdigtede patienter, aftaler og journalnotater.
-- Alle navne, telefonnumre og CPR-cifre er opdigtede.
--
-- Filen er IKKE en Flyway-migration og køres ikke automatisk. Kør den i hånden mod
-- databasen, efter Flyway har kørt V1__schema.sql.
--
-- Den kan køres flere gange: alle rækker har faste id'er, og ON CONFLICT DO NOTHING
-- springer rækker over, der allerede findes.
--
-- Id'er:  patienter  00000000-0000-0000-0000-00000000000n
--         notater    00000000-0000-0001-0000-00000000000n
--         versioner  00000000-0000-0002-0000-00000000000n
--         aftaler    00000000-0000-0003-0000-00000000000n

BEGIN;

-- Tidspunkterne nedenfor er dansk tid, uanset hvilken tidszone serveren bruger
SET LOCAL TIME ZONE 'Europe/Copenhagen';

-- ---------------------------------------------------------------- patienter

INSERT INTO "Clients" (id, name, birthDate, cpr, phone, email, street, houseNum, postalCode, city, status, notify) VALUES
('00000000-0000-0000-0000-000000000001', 'Patient A', '1985-03-12', '1111', '20 11 22 33', 'patient.a@example.com', 'Testvej',     1, 9000, 'Aalborg',  'Aktiv',     true),
('00000000-0000-0000-0000-000000000002', 'Patient B', '1972-07-04', '1112', '30 44 55 66', 'patient.b@example.com', 'Prøvegade',  12, 9000, 'Aalborg',  'Aktiv',     true),
('00000000-0000-0000-0000-000000000003', 'Patient C', '1990-11-23', '2221', '40 77 88 99', NULL,                    'Eksempelvej', 7, 9200, 'Aalborg SV','Aktiv',    false),
('00000000-0000-0000-0000-000000000004', 'Patient D', '1968-01-15', '2222', '50 12 34 56', NULL,                    NULL,       NULL, NULL, NULL,       'Inaktiv',   false),
('00000000-0000-0000-0000-000000000005', 'Patient E', '2001-09-30', '3331', '60 98 76 54', 'patient.e@example.com', 'Demovej',    3, 9400, 'Nørresundby','Aktiv',   true),
('00000000-0000-0000-0000-000000000006', 'Patient F', '1979-05-08', '3332', '70 24 68 10', NULL,                    NULL,       NULL, NULL, NULL,       'Afsluttet', false)
ON CONFLICT (id) DO NOTHING;

-- ---------------------------------------------------------------- aftaler
-- Tidligere aftaler (som journalnotaterne hører til) og kommende aftaler i december 2026

INSERT INTO "Appointments" (id, clientId, startTime, endTime, notify) VALUES
-- tidligere
('00000000-0000-0003-0000-000000000001', '00000000-0000-0000-0000-000000000001', '2026-11-13 09:00', '2026-11-13 10:15', true),
('00000000-0000-0003-0000-000000000002', '00000000-0000-0000-0000-000000000001', '2026-11-20 09:00', '2026-11-20 10:00', true),
('00000000-0000-0003-0000-000000000003', '00000000-0000-0000-0000-000000000001', '2026-11-27 09:00', '2026-11-27 10:00', true),
('00000000-0000-0003-0000-000000000004', '00000000-0000-0000-0000-000000000002', '2026-11-24 13:00', '2026-11-24 14:00', true),
('00000000-0000-0003-0000-000000000005', '00000000-0000-0000-0000-000000000003', '2026-11-26 10:00', '2026-11-26 11:00', false),
-- kommende
('00000000-0000-0003-0000-000000000006', '00000000-0000-0000-0000-000000000001', '2026-12-07 09:00', '2026-12-07 10:00', true),
('00000000-0000-0003-0000-000000000007', '00000000-0000-0000-0000-000000000002', '2026-12-07 13:00', '2026-12-07 14:00', true),
('00000000-0000-0003-0000-000000000008', '00000000-0000-0000-0000-000000000003', '2026-12-08 10:00', '2026-12-08 11:00', false),
('00000000-0000-0003-0000-000000000009', '00000000-0000-0000-0000-000000000005', '2026-12-11 11:00', '2026-12-11 12:00', true)
ON CONFLICT (id) DO NOTHING;

-- ---------------------------------------------------------------- journalnotater
-- Patient A: et signeret notat, et signeret og rettet notat og en kladde
-- Patient B og C: hver et signeret notat

INSERT INTO "JournalEntries" (id, clientId, entryDate, appointment, status, symptoms, observations, treatment, plan, created, modified, signedAt, correctedAt) VALUES
('00000000-0000-0001-0000-000000000001', '00000000-0000-0000-0000-000000000001', '2026-11-13', 'Fre. 13. nov. · 09:00', 'Signeret',
 'Første besøg. Hovedpine og dårlig søvn.',
 'Generel spænding i overkroppen.',
 'Introduktion til behandlingen og første behandling, 75 min.',
 'Behandling en gang om ugen i fire uger.',
 '2026-11-13 10:20', '2026-11-13 15:40', '2026-11-13 15:40', NULL),

('00000000-0000-0001-0000-000000000002', '00000000-0000-0000-0000-000000000001', '2026-11-20', 'Fre. 20. nov. · 09:00', 'Signeret',
 'Hovedpine 3-4 gange om ugen. Sover dårligt i perioder med hovedpine.',
 'Spænding i nakken, nedsat bevægelighed til venstre.',
 'Behandling af nakke og skuldre, 60 min.',
 'Følge op på hovedpinen og søvnen næste gang.',
 '2026-11-20 10:05', '2026-11-23 09:30', '2026-11-20 14:12', '2026-11-23 09:30'),

('00000000-0000-0001-0000-000000000003', '00000000-0000-0000-0000-000000000001', '2026-11-27', 'Fre. 27. nov. · 09:00', 'Åbent',
 'Hovedpine og spænding i nakken siden sidst.',
 'Øget spænding i nakke og skuldre.',
 'Behandling af nakke og kranie, 60 min.',
 'Ny tid om en uge.',
 '2026-11-27 10:10', '2026-11-27 10:10', NULL, NULL),

('00000000-0000-0001-0000-000000000004', '00000000-0000-0000-0000-000000000002', '2026-11-24', 'Tir. 24. nov. · 13:00', 'Signeret',
 'Smerter i lænden efter havearbejde.',
 'Spænding i lænd og bækken.',
 'Behandling af lænd og bækken, 60 min.',
 'Ny tid om to uger.',
 '2026-11-24 14:05', '2026-11-24 14:20', '2026-11-24 14:20', NULL),

('00000000-0000-0001-0000-000000000005', '00000000-0000-0000-0000-000000000003', '2026-11-26', 'Tor. 26. nov. · 10:00', 'Signeret',
 'Stress og uro i kroppen. Svært ved at slappe af om aftenen.',
 'Høj vejrtrækning og spændt mellemgulv.',
 'Rolig behandling med fokus på vejrtrækning, 60 min.',
 'Vejrtrækningsøvelser hjemme. Ny tid om en uge.',
 '2026-11-26 11:05', '2026-11-26 11:15', '2026-11-26 11:15', NULL)
ON CONFLICT (id) DO NOTHING;

-- ---------------------------------------------------------------- versioner
-- Hvert signeret notat har version 1 (teksten, da det blev signeret).
-- Patient A's notat fra 20. nov. er rettet og har derfor også version 2.

INSERT INTO "JournalVersions" (id, journalEntryId, number, kind, symptoms, observations, treatment, plan, savedAt, reason) VALUES
('00000000-0000-0002-0000-000000000001', '00000000-0000-0001-0000-000000000001', 1, 'Oprindelig',
 'Første besøg. Hovedpine og dårlig søvn.',
 'Generel spænding i overkroppen.',
 'Introduktion til behandlingen og første behandling, 75 min.',
 'Behandling en gang om ugen i fire uger.',
 '2026-11-13 15:40', NULL),

('00000000-0000-0002-0000-000000000002', '00000000-0000-0001-0000-000000000002', 1, 'Oprindelig',
 'Hovedpine 3-4 gange om ugen.',
 'Spænding i nakken, nedsat bevægelighed til venstre.',
 'Behandling af nakke og skuldre, 60 min.',
 'Følge op på hovedpinen næste gang.',
 '2026-11-20 14:12', NULL),

('00000000-0000-0002-0000-000000000003', '00000000-0000-0001-0000-000000000002', 2, 'Rettelse',
 'Hovedpine 3-4 gange om ugen. Sover dårligt i perioder med hovedpine.',
 'Spænding i nakken, nedsat bevægelighed til venstre.',
 'Behandling af nakke og skuldre, 60 min.',
 'Følge op på hovedpinen og søvnen næste gang.',
 '2026-11-23 09:30', 'Tilføjet oplysning om søvn efter opfølgende samtale.'),

('00000000-0000-0002-0000-000000000004', '00000000-0000-0001-0000-000000000004', 1, 'Oprindelig',
 'Smerter i lænden efter havearbejde.',
 'Spænding i lænd og bækken.',
 'Behandling af lænd og bækken, 60 min.',
 'Ny tid om to uger.',
 '2026-11-24 14:20', NULL),

('00000000-0000-0002-0000-000000000005', '00000000-0000-0001-0000-000000000005', 1, 'Oprindelig',
 'Stress og uro i kroppen. Svært ved at slappe af om aftenen.',
 'Høj vejrtrækning og spændt mellemgulv.',
 'Rolig behandling med fokus på vejrtrækning, 60 min.',
 'Vejrtrækningsøvelser hjemme. Ny tid om en uge.',
 '2026-11-26 11:15', NULL)
ON CONFLICT (id) DO NOTHING;

COMMIT;
