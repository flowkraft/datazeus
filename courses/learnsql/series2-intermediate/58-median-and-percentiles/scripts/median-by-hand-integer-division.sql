WITH ranked AS (
  SELECT "UnitPrice",
         ROW_NUMBER() OVER (ORDER BY "UnitPrice", "ProductID") AS rn,
         COUNT(*) OVER () AS n
  FROM "Products"
  WHERE "CategoryID" = 4
)
SELECT COUNT(*) AS "Rows", ROUND(AVG("UnitPrice"), 2) AS "Median"
FROM ranked
WHERE rn IN ((n + 1) / 2, (n + 2) / 2);
