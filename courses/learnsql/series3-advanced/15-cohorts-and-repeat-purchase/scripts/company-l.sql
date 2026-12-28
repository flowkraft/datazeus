SELECT COUNT(*) AS "Customers",
       COUNT(*) FILTER (WHERE "CreatedAt" >= DATE '2020-01-01')
         AS "Joined since 2020",
       (SELECT COUNT(*) FROM "Orders") AS "Orders"
FROM "Customers";
