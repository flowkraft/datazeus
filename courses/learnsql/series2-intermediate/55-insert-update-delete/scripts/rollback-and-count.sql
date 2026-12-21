ROLLBACK;
SELECT (SELECT COUNT(*) FROM "Invoices") AS "Invoices",
       (SELECT COUNT(*) FROM "Orders"
        WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
          AND "OrderDate" >= DATE '2024-03-04'
          AND "OrderDate" < DATE '2024-08-31') AS "Still undated",
       (SELECT COUNT(*) FROM unbilled_orders) AS "View";
