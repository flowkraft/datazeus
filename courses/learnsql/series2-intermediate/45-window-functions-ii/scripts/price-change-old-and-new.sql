SELECT "ProductID", "ChangedDate",
       "OldPrice", "NewPrice",
       "NewPrice" - "OldPrice" AS "Change"
FROM "PriceChanges"
ORDER BY "ProductID", "ChangedDate";
