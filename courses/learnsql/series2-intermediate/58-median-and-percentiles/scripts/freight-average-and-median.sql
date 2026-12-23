SELECT ROUND(AVG("Freight"), 2) AS "Average",
       ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "Freight")
                  AS NUMERIC), 2) AS "Median"
FROM "Orders";
