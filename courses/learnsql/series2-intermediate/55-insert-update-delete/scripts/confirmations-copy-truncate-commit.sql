CREATE TABLE confirmations_copy AS
SELECT * FROM "CourierConfirmations";
BEGIN;
TRUNCATE confirmations_copy;
COMMIT;
SELECT COUNT(*) AS "Rows" FROM confirmations_copy;
DROP TABLE confirmations_copy;
