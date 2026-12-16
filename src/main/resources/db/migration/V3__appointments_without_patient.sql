-- En aftale må oprettes uden patient: en reserveret tid.
-- Er kravet allerede fjernet i databasen, ændrer linjen ikke noget.
ALTER TABLE "Appointments" ALTER COLUMN clientid DROP NOT NULL;
