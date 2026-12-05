package cs_26_sw_3_10.P3Project.service;

import java.util.ArrayList;
import java.util.List;

/**
 * En patients adresse, som den gemmes i "Clients" (street, housenum, roomnum, postalcode, city).
 * Alle dele er valgfri; tomme dele er null.
 *
 * @param street      vejnavn, fx "Testvej"
 * @param houseNumber husnummer, fx "12A"
 * @param floorDoor   etage og dør, fx "2. th."
 * @param postalCode  postnummer, fx "9000"
 * @param city        by, fx "Aalborg"
 */
public record Address(String street, String houseNumber, String floorDoor, String postalCode, String city) {

    public Address {
        street = blankToNull(street);
        houseNumber = blankToNull(houseNumber);
        floorDoor = blankToNull(floorDoor);
        postalCode = blankToNull(postalCode);
        city = blankToNull(city);
    }

    /** Om ingen dele er udfyldt. */
    public boolean isEmpty() {
        return street == null && houseNumber == null && floorDoor == null && postalCode == null && city == null;
    }

    /** På én linje, fx "Testvej 12A, 2. th., 9000 Aalborg". Tom tekst, hvis intet er udfyldt. */
    public String oneLine() {
        List<String> parts = new ArrayList<>();
        String streetPart = join(" ", street, houseNumber);
        if (!streetPart.isEmpty()) parts.add(streetPart);
        if (floorDoor != null) parts.add(floorDoor);
        String cityPart = join(" ", postalCode, city);
        if (!cityPart.isEmpty()) parts.add(cityPart);
        return String.join(", ", parts);
    }

    private static String join(String separator, String... parts) {
        List<String> present = new ArrayList<>();
        for (String part : parts) {
            if (part != null) present.add(part);
        }
        return String.join(separator, present);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
