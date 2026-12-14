SELECT "ProductID", "ChangedDate", "NewPrice",
       "NewPrice" - LAG("NewPrice") OVER (
         PARTITION BY "ProductID"
         ORDER BY "ChangedDate"
       ) AS "Change"
FROM "PriceChanges"
ORDER BY "ProductID", "ChangedDate";
