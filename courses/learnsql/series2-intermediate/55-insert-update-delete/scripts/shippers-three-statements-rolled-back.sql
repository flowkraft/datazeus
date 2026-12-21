BEGIN;
INSERT INTO "Shippers" ("ShipperID", "CompanyName", "Phone")
VALUES (5, 'Harbour Freight', '+44 20 7946 0175'),
       (6, 'Bay Parcel', '+1 206 555 0188');
UPDATE "Shippers" SET "Phone" = '+44 20 7946 0199'
WHERE "ShipperID" = 5;
SELECT "ShipperID", "CompanyName", "Phone" FROM "Shippers" ORDER BY "ShipperID";
DELETE FROM "Shippers"
WHERE "ShipperID" IN (5, 6);
ROLLBACK;
