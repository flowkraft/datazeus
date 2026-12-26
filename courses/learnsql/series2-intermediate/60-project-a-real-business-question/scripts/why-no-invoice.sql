WITH no_invoice AS (
  SELECT CASE WHEN o."Status" = 'Shipped' AND o."OrderDate" >= DATE '2024-03-04'
               AND o."OrderDate" < DATE '2024-08-31' THEN 'the outage'
              WHEN o."Status" = 'Shipped' THEN 'a lapse outside it'
              WHEN o."Status" = 'Open' AND o."OrderDate" >= DATE '2024-12-01'
                   THEN 'open: placed in December'
              WHEN o."Status" = 'Open' THEN 'open: placed before November'
              ELSE 'cancelled' END AS "Why"
  FROM "Orders" o
  WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
    AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
)
SELECT "Why", COUNT(*) AS "Orders" FROM no_invoice GROUP BY "Why" ORDER BY COUNT(*) DESC;
