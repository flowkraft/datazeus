BEGIN;
CREATE INDEX "Customers_lower_Email" ON "Customers" (LOWER("Email"));
EXPLAIN ANALYZE
SELECT "CustomerID", "CompanyName"
FROM "Customers"
WHERE LOWER("Email") = LOWER('Buying@WillowKitchenMercadoSul.example');
ROLLBACK;
