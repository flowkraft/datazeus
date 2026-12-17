SELECT "Country", "Region",
       GROUPING("Region") AS "IsTotal",
       COUNT(*) AS "Customers"
FROM "Customers" WHERE "Country" = 'Germany'
GROUP BY GROUPING SETS (("Country", "Region"),
                        ("Country"))
ORDER BY 3;
