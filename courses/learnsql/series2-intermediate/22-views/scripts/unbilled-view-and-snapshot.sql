CREATE VIEW unbilled_orders AS
SELECT o."OrderID", o."CustomerID", o."ShippedDate"
FROM "Orders" o
LEFT JOIN "Invoices" i
  ON i."OrderID" = o."OrderID"
WHERE i."InvoiceID" IS NULL;

CREATE TABLE unbilled_snapshot AS
SELECT * FROM unbilled_orders;
