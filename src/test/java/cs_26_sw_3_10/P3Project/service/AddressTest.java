package cs_26_sw_3_10.P3Project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Adressen på én linje, som den vises i journalen og i Word-eksporten. */
class AddressTest {

    @Test
    void fullAddressOnOneLine() {
        Address address = new Address("Prøvegade", "12A", "2. th.", "9000", "Aalborg");

        assertEquals("Prøvegade 12A, 2. th., 9000 Aalborg", address.oneLine());
        assertFalse(address.isEmpty());
    }

    @Test
    void missingPartsAreLeftOut() {
        assertEquals("Testvej 1, 9000 Aalborg", new Address("Testvej", "1", null, "9000", "Aalborg").oneLine());
        assertEquals("9000 Aalborg", new Address(null, null, null, "9000", "Aalborg").oneLine());
        assertEquals("Testvej", new Address("Testvej", "", " ", null, null).oneLine());
    }

    @Test
    void blankPartsBecomeNullAndAreTrimmed() {
        Address address = new Address("  Testvej ", " ", "", null, " Aalborg");

        assertEquals("Testvej", address.street());
        assertNull(address.houseNumber());
        assertNull(address.floorDoor());
        assertEquals("Aalborg", address.city());
    }

    @Test
    void emptyAddress() {
        Address address = new Address(" ", "", null, null, null);

        assertTrue(address.isEmpty());
        assertEquals("", address.oneLine());
    }
}
