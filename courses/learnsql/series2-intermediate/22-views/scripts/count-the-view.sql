SELECT (SELECT COUNT(*) FROM order_lines) AS "View rows",
       (SELECT COUNT(*) FROM "Orders") AS "Orders",
       (SELECT ROUND(SUM("Freight"), 2)
          FROM "Orders") AS "Real freight";
