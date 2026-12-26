WITH outage AS (
  SELECT o."OrderID" FROM "Orders" o
  WHERE o."Status" = 'Shipped'
    AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31'
    AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
), confirmed AS (
  SELECT "OrderID" FROM outage
  INTERSECT
  SELECT "OrderID" FROM "CourierConfirmations"
)
SELECT (SELECT COUNT(*) FROM outage) AS "Outage",
       (SELECT COUNT(*) FROM confirmed) AS "Confirmed";
