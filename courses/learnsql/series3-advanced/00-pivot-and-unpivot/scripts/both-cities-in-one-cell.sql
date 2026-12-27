SELECT "CustomerID",
       STRING_AGG("NewValue", ', ' ORDER BY "ChangedDate") AS "Cities"
FROM "CustomerChanges"
WHERE "CustomerID" = 'KEST3' AND "Attribute" = 'City'
GROUP BY "CustomerID";
