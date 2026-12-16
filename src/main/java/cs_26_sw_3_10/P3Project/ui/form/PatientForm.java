package cs_26_sw_3_10.P3Project.ui.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * De felter, formularen "Ny patient" og "Rediger patient" sender. Reglerne her tjekkes af @Valid i controlleren,
 * og fejlbeskederne vises ved det felt, der er galt.
 */
public class PatientForm {

    @NotBlank(message = "Navn skal udfyldes")
    @Size(max = 100, message = "Navnet må højst være 100 tegn")
    private String name;

    @Past(message = "Fødselsdatoen skal ligge i fortiden")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate birthDate;

    //8-15 cifre, mellemrum eller +
    @NotBlank(message ="Telfonnummer skal udfyldes")
    @Pattern(regexp = "^$|^[0-9 +]{8,15}$", message = "Ugyldigt telefonnummer")
    private String phone;
    
    @Pattern(regexp ="^$|^[0-9]{4}$", message="Ugyldigt CPR nummer - Indtast udelukkende de sidste 4 tal")
    private String cpr;

    @Email(message = "Ugyldig e-mail")
    private String email;

    // Adressen; alle dele er valgfri
    @Size(max = 100, message = "Vejnavnet må højst være 100 tegn")
    private String street;

    @Pattern(regexp = "^$|^[0-9]{1,4} ?[A-Za-zÆØÅæøå]?$", message = "Ugyldigt husnummer, fx 12 eller 12A")
    private String houseNumber;

    @Size(max = 20, message = "Etage og dør må højst være 20 tegn")
    private String floorDoor;

    @Pattern(regexp = "^$|^[0-9]{4}$", message = "Postnummeret skal være 4 cifre")
    private String postalCode;

    @Size(max = 100, message = "Bynavnet må højst være 100 tegn")
    private String city;

    // Om patienten har givet samtykke til behandling af sine oplysninger (GDPR)
    private boolean consent;

    // Om patienten vil have en SMS-påmindelse dagen før sine aftaler. Gemmes i "Clients".notify.
    private boolean smsReminders;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate birthDate) { this.birthDate = birthDate; }
    public String getCpr() { return cpr;}
    public void setCpr(String cpr) {this.cpr = cpr;}
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getStreet() { return street; }
    public void setStreet(String street) { this.street = street; }
    public String getHouseNumber() { return houseNumber; }
    public void setHouseNumber(String houseNumber) { this.houseNumber = houseNumber; }
    public String getFloorDoor() { return floorDoor; }
    public void setFloorDoor(String floorDoor) { this.floorDoor = floorDoor; }
    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String postalCode) { this.postalCode = postalCode; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public boolean isConsent() { return consent; }
    public void setConsent(boolean consent) { this.consent = consent; }
    public boolean isSmsReminders() { return smsReminders; }
    public void setSmsReminders(boolean smsReminders) { this.smsReminders = smsReminders; }
}