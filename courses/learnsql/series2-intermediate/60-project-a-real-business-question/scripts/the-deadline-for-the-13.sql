WITH outage AS (
  SELECT o."OrderID", o."OrderDate" FROM "Orders" o
  WHERE o."Status" = 'Shipped'
    AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31'
    AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
)
SELECT COUNT(*) AS "Never confirmed",
       CAST(MIN(x."OrderDate") AS DATE) AS "Earliest order",
       CAST(MIN(x."OrderDate") + INTERVAL '12 months' AS DATE) AS "Claim by"
FROM outage x
WHERE NOT EXISTS (SELECT 1 FROM "CourierConfirmations" c
                  WHERE c."OrderID" = x."OrderID");
