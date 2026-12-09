WITH per_customer AS (
  SELECT c."Country", c."CompanyName", COUNT(*) AS "Orders"
  FROM "Customers" c JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
  GROUP BY c."Country", c."CustomerID", c."CompanyName"
), ranked AS (
  SELECT ROW_NUMBER() OVER (PARTITION BY "Country" ORDER BY "Orders" DESC, "CompanyName") AS rn,
         RANK() OVER (PARTITION BY "Country" ORDER BY "Orders" DESC) AS rk
  FROM per_customer
)
SELECT SUM(CASE WHEN rn <= 3 THEN 1 ELSE 0 END) AS "By row number",
       SUM(CASE WHEN rk <= 3 THEN 1 ELSE 0 END) AS "By rank"
FROM ranked;
