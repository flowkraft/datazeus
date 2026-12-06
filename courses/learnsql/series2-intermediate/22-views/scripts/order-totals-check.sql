SELECT COUNT(*) AS "Rows",
       ROUND(SUM("Sales"), 2) AS "Sales",
       ROUND(SUM("Freight"), 2) AS "Freight"
FROM order_totals;
