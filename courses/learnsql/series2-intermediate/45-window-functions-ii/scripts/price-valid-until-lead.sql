SELECT "ProductID", "ChangedDate", "NewPrice",
       LEAD("ChangedDate") OVER (
         PARTITION BY "ProductID"
         ORDER BY "ChangedDate"
       ) AS "Valid until"
FROM "PriceChanges"
ORDER BY "ProductID", "ChangedDate";
