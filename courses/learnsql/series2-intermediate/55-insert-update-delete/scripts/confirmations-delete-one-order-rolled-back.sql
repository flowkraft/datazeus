BEGIN;
DELETE FROM "CourierConfirmations" WHERE "OrderID" = 8000;
SELECT COUNT(*) AS "Rows" FROM "CourierConfirmations";
ROLLBACK;
SELECT COUNT(*) AS "Rows" FROM "CourierConfirmations";
