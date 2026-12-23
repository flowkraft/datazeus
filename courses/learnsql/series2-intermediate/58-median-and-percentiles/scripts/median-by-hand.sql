WITH ranked AS (
  SELECT "UnitPrice",
         ROW_NUMBER() OVER (ORDER BY "UnitPrice", "ProductID") AS rn,
         COUNT(*) OVER () AS n
  FROM "Products"
  WHERE "CategoryID" = 4
)
SELECT COUNT(*) AS "Rows", ROUND(AVG("UnitPrice"), 2) AS "Median"
FROM ranked
WHERE rn BETWEEN n / 2.0 AND n / 2.0 + 1;
