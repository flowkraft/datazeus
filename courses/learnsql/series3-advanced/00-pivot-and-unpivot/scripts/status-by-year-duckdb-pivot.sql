PIVOT (SELECT EXTRACT(YEAR FROM "OrderDate")
                AS "Year",
              "Status"
       FROM "Orders")
ON "Status"
USING COUNT(*)
GROUP BY "Year"
ORDER BY "Year";
