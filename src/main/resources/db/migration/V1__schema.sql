-- V1: hele databasens schema. Samler de tidligere migreringer (V1-V6 og
-- V2__patient_address_consent) i én fil (december 2026).
--
-- Tabellerne:
--   "Users"           behandlerne, der kan logge ind (kodeord som bcrypt, 2FA-hemmelighed krypteret)
--   "Clients"         patienterne
--   "Appointments"    aftalerne i kalenderen, med status og SMS-påmindelser
--   "JournalEntries"  journalnotaterne
--   "JournalVersions" versionerne af signerede notater
--
-- Kolonnenavne har små bogstaver, fordi SqlHandler skriver dem uden anførselstegn.
-- Felterne i Java-klasserne kan stadig hedde fx clientId; Postgres-driveren skelner ikke.
--
-- Felter markeret med @Encrypted i Java (CPR, journaltekst, 2FA-hemmelighed) gemmes
-- krypteret som tekst ("enc:v1:..."), se FieldCipher.
--
-- VIGTIGT: Når filen er kørt mod en database, må den ikke ændres; så fejler Flyway.
-- Nye ændringer lægges i en ny fil: V2__beskrivelse.sql osv.

-- ---------------------------------------------------------------- behandlere

CREATE TABLE "Users" (
    id          uuid PRIMARY KEY,
    name        text NOT NULL UNIQUE,
    password    text NOT NULL,      -- {bcrypt}... (se UserService)
    totpsecret  text                -- tom, indtil 2FA er sat op
);

-- ---------------------------------------------------------------- patienter

CREATE TABLE "Clients" (
    id          uuid PRIMARY KEY,
    userid      uuid,               -- behandleren; valgfri
    name        text NOT NULL,
    cpr         text,               -- kun de sidste 4 cifre
    phone       text,
    email       text,
    housenum    text,               -- tekst, fx "12A"
    roomnum     text,               -- etage/dør, fx "2. th."
    postalcode  text,               -- tekst, så "0800" bevarer sit 0
    street      text,
    city        text,
    notify      boolean NOT NULL DEFAULT true,          -- samtykke til SMS-påmindelser
    birthdate   date,
    status      text NOT NULL DEFAULT 'Inaktiv',        -- Aktiv, Inaktiv eller Afsluttet
    consentat   timestamp with time zone,               -- samtykke til behandling af oplysninger; NULL = intet
    CONSTRAINT "FK_userId" FOREIGN KEY (userid) REFERENCES "Users"(id) ON UPDATE RESTRICT ON DELETE RESTRICT
);

-- ---------------------------------------------------------------- aftaler

CREATE TABLE "Appointments" (
    id                uuid PRIMARY KEY,
    clientid          uuid NULL default NULL,
    starttime         timestamp with time zone NOT NULL,
    endtime           timestamp with time zone NOT NULL,
    notify            boolean NOT NULL DEFAULT true,    -- send SMS-påmindelse for denne aftale

    -- SMS-påmindelser (se AppointmentReminderService). Status sættes til 'Sender', før SMS'en
    -- sendes, og kun hvis den ikke allerede er taget, så den samme påmindelse aldrig sendes to gange.
    reminderstatus    text,                             -- NULL (ikke sendt), Sender, Sendt eller Fejlet
    remindersentat    timestamp with time zone,
    reminderattempts  integer NOT NULL DEFAULT 0,       -- en fejlet påmindelse prøves op til 3 gange

    -- En aflyst aftale slettes ikke, så man kan se, hvor mange gange en patient har aflyst
    status            text NOT NULL DEFAULT 'Planlagt',

    CONSTRAINT "CC_start_before_end" CHECK (starttime < endtime),
    CONSTRAINT "CC_appointment_status" CHECK (status IN ('Planlagt', 'Færdig', 'Aflyst')),
    CONSTRAINT "FK_clientId" FOREIGN KEY (clientid) REFERENCES "Clients"(id),

    -- Ingen dobbeltbookinger: aftaler, der ikke er aflyste, må ikke overlappe.
    -- '[)' betyder, at sluttidspunktet ikke er med, så 09-10 og 10-11 gerne må ligge op ad
    -- hinanden. Brydes reglen, giver Postgres fejlkode 23P01 (se AppointmentService).
    CONSTRAINT "EX_Appointments_no_overlap"
        EXCLUDE USING gist (tstzrange(starttime, endtime, '[)') WITH &&)
        WHERE (status <> 'Aflyst')
);

-- ---------------------------------------------------------------- journalnotater

CREATE TABLE "JournalEntries" (
    id            uuid PRIMARY KEY,
    clientid      uuid NOT NULL,
    created       timestamp with time zone NOT NULL DEFAULT now(),
    modified      timestamp with time zone NOT NULL DEFAULT now(),
    entrydate     date NOT NULL,                        -- behandlingsdagen
    appointment   text,
    status        text NOT NULL DEFAULT 'Åbent',        -- Åbent eller Signeret
    symptoms      text,
    observations  text,
    treatment     text,
    plan          text,
    signedat      timestamp with time zone,             -- tom, indtil notatet signeres
    correctedat   timestamp with time zone,             -- tom, hvis notatet aldrig er rettet
    CONSTRAINT "FK_clientId" FOREIGN KEY (clientid) REFERENCES "Clients"(id)
);

-- Versioner af signerede notater. Nummer 1 er den oprindelige tekst; hver rettelse giver et
-- nyt nummer. Versioner ændres aldrig.
CREATE TABLE "JournalVersions" (
    id              uuid PRIMARY KEY,
    journalentryid  uuid NOT NULL REFERENCES "JournalEntries"(id),
    number          integer NOT NULL,
    kind            text NOT NULL,                      -- Oprindelig eller Rettelse
    symptoms        text,
    observations    text,
    treatment       text,
    plan            text,
    savedat         timestamp with time zone NOT NULL DEFAULT now(),
    reason          text,                               -- begrundelse for rettelsen
    UNIQUE (journalentryid, number)
);

-- ---------------------------------------------------------------- indeks

CREATE INDEX "JournalEntries_clientid_idx" ON "JournalEntries" (clientid);
CREATE INDEX "Appointments_clientid_starttime_idx" ON "Appointments" (clientid, starttime);
CREATE INDEX "IX_Appointments_starttime" ON "Appointments" (starttime);   -- kalenderen henter en uge ad gangen
