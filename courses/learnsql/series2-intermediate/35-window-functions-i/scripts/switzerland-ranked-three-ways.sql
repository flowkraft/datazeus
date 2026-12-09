WITH per_customer AS (
  SELECT c."Country", c."CompanyName", COUNT(*) AS "Orders"
  FROM "Customers" c JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
  GROUP BY c."Country", c."CustomerID", c."CompanyName"
)
SELECT "CompanyName", "Orders",
       ROW_NUMBER() OVER (ORDER BY "Orders" DESC, "CompanyName") AS "Row number",
       RANK() OVER (ORDER BY "Orders" DESC) AS "Rank",
       DENSE_RANK() OVER (ORDER BY "Orders" DESC) AS "Dense rank"
FROM per_customer WHERE "Country" = 'Switzerland'
ORDER BY "Orders" DESC, "CompanyName";
