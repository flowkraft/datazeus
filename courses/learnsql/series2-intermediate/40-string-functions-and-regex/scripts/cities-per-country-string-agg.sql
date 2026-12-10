SELECT "Country",
       STRING_AGG(DISTINCT lower(trim("City")), ', '
                  ORDER BY lower(trim("City"))) AS "Cities"
FROM "Customers"
WHERE "Country" IN ('Finland', 'Germany', 'Sweden')
GROUP BY "Country"
ORDER BY "Country";
