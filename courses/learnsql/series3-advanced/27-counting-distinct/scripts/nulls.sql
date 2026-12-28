SELECT COUNT(DISTINCT "ShipRegion") AS "Counted",
       (SELECT COUNT(*)
        FROM (SELECT DISTINCT "ShipRegion" FROM "Orders") AS "R")
         AS "Rows of SELECT DISTINCT"
FROM "Orders";
