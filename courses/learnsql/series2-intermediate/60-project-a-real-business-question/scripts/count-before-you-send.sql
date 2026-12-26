WITH outage AS (
  SELECT o."OrderID" FROM "Orders" o
  WHERE o."Status" = 'Shipped'
    AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31'
    AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
), confirmed AS (
  SELECT "OrderID" FROM outage
  INTERSECT
  SELECT "OrderID" FROM "CourierConfirmations"
), invoices_to_send AS (
  SELECT c."OrderID", cu."CustomerID", cu."CompanyName", cu."Email" FROM confirmed c
  JOIN "Orders" o ON o."OrderID" = c."OrderID"
  JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
)
SELECT (SELECT COUNT(*) FROM confirmed) AS "Before the joins",
       COUNT(*) AS "After the joins", COUNT(DISTINCT "CustomerID") AS "Customers"
FROM invoices_to_send;
