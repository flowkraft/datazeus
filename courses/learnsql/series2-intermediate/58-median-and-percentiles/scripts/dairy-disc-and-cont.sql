SELECT PERCENTILE_DISC(0.5) WITHIN GROUP (ORDER BY "UnitPrice") AS "DISC",
       ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "UnitPrice")
                  AS NUMERIC), 2) AS "CONT"
FROM "Products"  -- category 4 is Dairy Products: 10 products
WHERE "CategoryID" = 4;
