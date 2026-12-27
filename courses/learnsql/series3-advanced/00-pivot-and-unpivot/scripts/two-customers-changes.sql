SELECT "CustomerID", "Attribute", "ChangedDate", "NewValue"
FROM "CustomerChanges"
WHERE "CustomerID" IN ('KEST3', 'KEST4')
ORDER BY "CustomerID", "ChangedDate";
