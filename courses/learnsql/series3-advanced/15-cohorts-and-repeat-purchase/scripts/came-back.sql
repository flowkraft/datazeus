WITH ranked AS (
  SELECT ROW_NUMBER() OVER (PARTITION BY o."CustomerID"
                            ORDER BY o."OrderDate", o."OrderID") AS k,
         LEAD(o."OrderDate") OVER (PARTITION BY o."CustomerID"
                            ORDER BY o."OrderDate", o."OrderID")
           - o."OrderDate" AS "Days"
  FROM "Orders" o JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
  WHERE c."CreatedAt" >= DATE '2020-01-01' AND o."Status" <> 'Cancelled'
)
SELECT COUNT(*) AS "Buyers",
       COUNT(*) FILTER (WHERE "Days" <= INTERVAL '30 days') AS "30 days",
       COUNT(*) FILTER (WHERE "Days" <= INTERVAL '90 days') AS "90 days",
       COUNT(*) FILTER (WHERE "Days" <= INTERVAL '365 days') AS "365 days",
       COUNT(*) FILTER (WHERE "Days" IS NULL) AS "Never"
FROM ranked
WHERE k = 1;
