# P3 – journal- og kalendersystem til Tinas Kranio Sakral Terapi

En webapp til en lille klinik med kalender, patienter og journalnotater. Den er lavet som
P3-projekt på software, Aalborg Universitet (gruppe cs-26-sw-3-10).

**Funktioner:**
- **Kalender:** Mandag–lørdag. Klik på et tidspunkt, eller træk over et tidsrum, for at booke. Aftaler kan være Planlagt, Færdig eller Aflyst, og databasen forhindrer dobbeltbookinger.
- **Patienter:** Kontaktoplysninger, adresse, samtykke og status. En patient er Aktiv, når der er en næste aftale, ellers Inaktiv, medmindre patienten er Afsluttet. Oplysningerne kan rettes, og en patient uden kommende aftaler kan afsluttes og genoptages.
- **Journalnotater:** Kladder kan signeres og låses. Rettelser gemmes som versioner med begrundelse, og journalen kan eksporteres som Word-fil.
- **Login:** Brugernavn, kodeord og 2FA-kode (TOTP) fra fx Google Authenticator. Gentagne forkerte forsøg spærrer kontoen midlertidigt.
- **SMS-påmindelser:** Sendes 24 timer før en aftale via GatewayAPI. Flyttes en aftale, får patienten også en SMS om den nye tid: kl. 18 samme dag, eller med det samme, hvis klokken er over 18, eller den gamle eller nye tid er i dag.
- **Kryptering:** CPR, journaltekst og 2FA-hemmeligheder krypteres i databasen med AES-256-GCM.

## Teknik

| Del | Valg |
|---|---|
| Sprog | Java 25 |
| Framework | Spring Boot 4 (Web MVC, Security, Validation) |
| Sider | Thymeleaf + CSS, FullCalendar 6 til kalenderen |
| Database | PostgreSQL 18, migreringer med Flyway |
| Databaseadgang | Gruppens egen `SqlHandler` (JDBC + reflection) |
| Word-eksport | Apache POI |
| 2FA | java-otp + ZXing (QR-kode) |

## Kom i gang

1. Installér Java 25. Maven følger med i projektet som `mvnw`.
2. Kopiér `.env.example` til `.env`, og udfyld værdierne. Den fælles database og krypteringsnøglen får du fra gruppen. `.env` må aldrig committes.
3. Start appen:

   ```powershell
   .\mvnw spring-boot:run
   ```

4. Åbn http://localhost:8080. Log ind med `ADMIN_USERNAME` og `ADMIN_PASSWORD` fra `.env`, og sæt 2FA op med en authenticator-app.

**Lokal database i stedet for den fælles:** Med Docker kan du starte en lokal database med `docker compose up -d`. Se `compose.yaml` for, hvad der så skal stå i `.env`. Demodata kan indlæses med `scripts/demo-data.sql`.

## Indstillinger (.env)

| Navn | Bruges til |
|---|---|
| `SPRING_DATASOURCE_URL`, `_USERNAME`, `_PASSWORD` | Databasen |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD` | Første bruger. Oprettes ved opstart, hvis den ikke findes |
| `DATA_ENCRYPTION_KEY` | Nøglen til krypterede felter (32 bytes som base64). Hele gruppen skal bruge den samme. Mistes den, kan de krypterede data aldrig læses igen |
| `SMS_REMINDERS_ENABLED` | `true` slår SMS'er til (påmindelser og beskeder om flytning). Det er slået fra som standard |
| `SMS_PROVIDER` | `gatewayapi` sender rigtige SMS'er; `log` skriver dem kun i loggen |
| `GATEWAYAPI_TOKEN`, `GATEWAYAPI_URL`, `SMS_SENDER` | GatewayAPI-konto og afsendernavn |
| `CLINIC_PRACTITIONER_NAME`, `_CVR`, `_PHONE`, `_ADDRESS` | Behandlerens oplysninger i Word-eksporten. Telefonnummeret står også i SMS-påmindelserne (valgfri) |

## Mappestruktur

```
src/main/java/cs_26_sw_3_10/P3Project/
├── ui/                    Controllers: én pr. del af siden (kalender, patienter, journal, login, 2FA)
│   └── form/              Formularernes felter og valideringsregler
├── service/               Forretningsregler: booking, patienter, journal, SMS-påmindelser
└── platform/              Teknik, som resten bygger på
    ├── security/          Login, 2FA, brugere og spærring efter forkerte forsøg
    ├── sql/               SqlHandler og kryptering af felter
    │   └── data/          Én klasse pr. tabel (klassens navn = tabellens navn)
    ├── sms/               Afsendelse af SMS (GatewayAPI eller kun log)
    └── export/            Journal som Word-fil

src/main/resources/
├── application.yaml       Spring-indstillinger (læser .env)
├── db/migration/          Flyway-migreringer: V1__schema.sql, V2__... (nye ændringer i V4__...)
├── templates/             Thymeleaf-sider; fragments/layout.html er menuen og <head>, error.html er fejlsiden
└── static/                css/style.css, js/calendar.js, images/

src/test/java/...          JUnit-tests (se nedenfor)
scripts/demo-data.sql      Opdigtede patienter, aftaler og notater til udvikling
```

Lagene kalder kun nedad: `ui` → `service` → `platform`.

## Database og migreringer

- Flyway kører de nye filer i `src/main/resources/db/migration`, når appen starter.
- En fil, der er kørt, må aldrig ændres. Ellers stopper appen ved opstart med en kontrolsum-fejl. Ændringer lægges i en ny fil med næste nummer, fx `V4__beskrivelse.sql`.
- `V1__schema.sql` opretter hele databasen. `V2__move_notice.sql` holder styr på SMS'er om flyttede aftaler, og `V3__appointments_without_patient.sql` tillader aftaler uden patient.
- `SqlHandler` bygger SQL ud fra klasserne i `platform/sql/data`. Værdier gives altid som `?`-parametre, aldrig direkte i SQL-teksten:

  ```java
  SqlHandler.Select(Clients.class, "id = ?", id);
  ```

- `Update` ændrer kun de felter, der har en værdi; `null` betyder "uændret". Brug `SetNull` til at tømme en kolonne:

  ```java
  SqlHandler.SetNull(Clients.class, List.of("email"), "id = ?", id);
  ```

- Felter med `@Encrypted` krypteres automatisk ved Insert og Update og dekrypteres ved Select. De kan ikke bruges i en `WHERE`.
- **Transaktioner:** Kaldes `SqlHandler` i en metode med `@Transactional`, deler alle kaldene én forbindelse, og fejler ét, rulles det hele tilbage. Det bruges, hvor to skrivninger skal lykkes sammen:
  - et notat signeres, og version 1 gemmes;
  - en rettelse gemmes som version og i notatet;
  - en aftale flyttes (den gamle række slettes, og den nye indsættes);
  - en patients oplysninger rettes, og tømte felter slettes.

  Uden for en transaktion gemmes hvert kald med det samme, som før. SMS-påmindelserne bruger bevidst ikke en transaktion: status sættes til "Sender", før SMS'en sendes, så den aldrig sendes to gange.

## Tests

```powershell
.\mvnw test
```

- **Unit-tests** (kryptering, login-spærring, SMS-tekst og -afsendelse, adresse, tidspunkter) kræver ingen database.
- **Databasetests** (SqlHandler, booking og dobbeltbookinger, patienter, SMS-påmindelser og hele appen med login, CSRF og fejlsiden) bruger databasen fra `.env`. Hver testklasse opretter sit eget midlertidige schema (`p3_test_…`) med migreringerne og sletter det bagefter. De rigtige tabeller røres aldrig.
- Uden en database i `.env` springes databasetestene over.
- Der sendes aldrig rigtige SMS'er i testene.

## Sikkerhed

- **Login:** Alle sider kræver login og 2FA, undtagen login-siden, CSS og JS.
- **Spærring:**
  - 5 forkerte kodeord på et brugernavn spærrer det i 15 minutter.
  - 20 forkerte forsøg fra én IP-adresse spærrer adressen.
  - 5 forkerte 2FA-koder spærrer 2FA.
- **Formularer:** Alle formularer og POST-kald bruger CSRF-token. Mangler tokenet eller er det forkert (typisk fordi siden har stået åben, til sessionen udløb), svarer appen 403:
  - **Kalenderens kald** beder om JSON og får `{"error": "Siden er udløbet. Genindlæs siden og prøv igen."}`, som vises til brugeren.
  - **Almindelige formularer** får fejlsiden `error.html`.
- **Fejlside:** `templates/error.html` vises ved alle fejl (fx 403, 404 og 500) med en dansk forklaring, fejlkoden og en knap til kalenderen. Den har ingen menu, da brugeren ikke nødvendigvis er logget ind.
- **Kryptering:** Krypterede data kan kun læses med `DATA_ENCRYPTION_KEY`. Nøglen ligger kun i `.env`, aldrig i git.
- **SMS:** SMS'er indeholder kun fornavn, klinik og tidspunkt, aldrig helbredsoplysninger.
