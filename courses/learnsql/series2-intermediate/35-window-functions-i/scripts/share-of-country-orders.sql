WITH per_customer AS (
  SELECT c."Country", c."CompanyName", COUNT(*) AS "Orders"
  FROM "Customers" c JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
  GROUP BY c."Country", c."CustomerID", c."CompanyName"
)
SELECT "CompanyName", "Orders",
       SUM("Orders") OVER (PARTITION BY "Country") AS "Country orders",
       ROUND(100.0 * "Orders" / SUM("Orders") OVER (PARTITION BY "Country"), 1) AS "Share %"
FROM per_customer WHERE "Country" = 'Switzerland'
ORDER BY "Orders" DESC, "CompanyName";
