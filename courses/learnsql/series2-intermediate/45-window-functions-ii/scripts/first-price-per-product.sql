SELECT "ProductID", "ChangedDate", "NewPrice",
       FIRST_VALUE("OldPrice") OVER (
         PARTITION BY "ProductID"
         ORDER BY "ChangedDate"
       ) AS "First price"
FROM "PriceChanges"
ORDER BY "ProductID", "ChangedDate";
