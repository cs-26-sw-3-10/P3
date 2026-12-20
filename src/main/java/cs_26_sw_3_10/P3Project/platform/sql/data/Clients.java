package cs_26_sw_3_10.P3Project.platform.sql.data;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Java container for the "Clients" table (patienterne) in the SQL database.
 * Feltnavnene skal være de samme som kolonnernes navne.
 */
public class Clients extends TableData {
    public UUID id;
    /** Den behandler (Users), patienten hører til. Valgfri, indtil brugerne ligger i databasen. */
    public UUID userId;
    public String name;
    public LocalDate birthDate;
    /** Kun de sidste 4 cifre. Krypteret i databasen. */
    @Encrypted
    public String cpr;
    public String phone;
    public String email;
    /** Husnummer, fx "12A" */
    public String houseNum;
    /** Etage og dør, fx "2. th." */
    public String roomNum;
    /** Postnummer, fx "9000" */
    public String postalCode;
    public String street;
    public String city;
    /** Kun Afsluttet har betydning her. Aktiv og Inaktiv udregnes fra den næste aftale (se PatientService). */
    public String status;
    /** Samtykke til SMS-påmindelser */
    public Boolean notify;
    /** Hvornår patienten gav samtykke til behandling af oplysningerne; null = ikke registreret */
    public Timestamp consentAt;

    /** Bruges af SqlHandler.Select, som udfylder felterne bagefter */
    public Clients() {
    }

    public Clients(UUID id, UUID userId, String name, String cpr, String phone, String email, String houseNum,
            String roomNum, String postalCode, String street, String city, Boolean notify) {
        this.id = id;
        this.userId = userId;
        this.name = name;
        this.cpr = cpr;
        this.phone = phone;
        this.email = email;
        this.houseNum = houseNum;
        this.roomNum = roomNum;
        this.postalCode = postalCode;
        this.street = street;
        this.city = city;
        this.notify = notify;
    }
    public Clients(String id, String userId, String name, String cpr, String phone, String email, String houseNum,
            String roomNum, String postalCode, String street, String city, Boolean notify) {
        this(UUID.fromString(id), UUID.fromString(userId), name, cpr, phone, email, houseNum, roomNum, postalCode,
            street, city, notify);
    }
    public Clients(UUID id, String userId, String name, String cpr, String phone, String email, String houseNum,
            String roomNum, String postalCode, String street, String city, Boolean notify) {
        this(id, UUID.fromString(userId), name, cpr, phone, email, houseNum, roomNum, postalCode,
            street, city, notify);
    }
    public Clients(String id, UUID userId, String name, String cpr, String phone, String email, String houseNum,
            String roomNum, String postalCode, String street, String city, Boolean notify) {
        this(UUID.fromString(id), userId, name, cpr, phone, email, houseNum, roomNum, postalCode,
            street, city, notify);
    }
}
