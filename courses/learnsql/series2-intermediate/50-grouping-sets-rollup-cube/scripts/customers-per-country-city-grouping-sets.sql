SELECT "Country", "City", COUNT(*) AS "Customers"
FROM "Customers"
GROUP BY GROUPING SETS (("Country", "City"),
                        ("Country"), ())
ORDER BY 1, 2;
