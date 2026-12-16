-- SMS til patienten, når en aftale er flyttet (se AppointmentReminderService).
-- movedfrom er det tidspunkt, patienten sidst har fået at vide, og movenoticeat er, hvornår
-- SMS'en tidligst sendes. Begge er NULL, når der ikke mangler en besked.
ALTER TABLE "Appointments"
    ADD COLUMN movedfrom          timestamp with time zone,
    ADD COLUMN movenoticeat       timestamp with time zone,
    ADD COLUMN movenoticeattempts integer NOT NULL DEFAULT 0;  -- prøves op til 3 gange
