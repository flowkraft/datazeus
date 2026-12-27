SELECT MIN("OrderID") AS "First",
       MAX("OrderID") AS "Last",
       COUNT(*) AS "Orders"
FROM "Orders";
