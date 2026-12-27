WITH latest AS (
  SELECT "CustomerID", "Attribute", "NewValue",
         ROW_NUMBER() OVER (PARTITION BY "CustomerID", "Attribute"
                            ORDER BY "ChangedDate" DESC) AS rn
  FROM "CustomerChanges"
)
SELECT "CustomerID",
       MAX(CASE WHEN "Attribute" = 'City' THEN "NewValue" END) AS "City",
       MAX(CASE WHEN "Attribute" = 'ContactName' THEN "NewValue" END) AS "Contact"
FROM latest
WHERE rn = 1 AND "CustomerID" IN ('KEST3', 'KEST4')
GROUP BY "CustomerID"
ORDER BY "CustomerID";
