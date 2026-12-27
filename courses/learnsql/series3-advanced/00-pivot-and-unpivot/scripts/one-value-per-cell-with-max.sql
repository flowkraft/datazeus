SELECT "CustomerID",
       MAX(CASE WHEN "Attribute" = 'City' THEN "NewValue" END) AS "City",
       MAX(CASE WHEN "Attribute" = 'ContactName' THEN "NewValue" END) AS "Contact"
FROM "CustomerChanges"
WHERE "CustomerID" IN ('KEST3', 'KEST4')
GROUP BY "CustomerID"
ORDER BY "CustomerID";
