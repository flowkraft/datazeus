SELECT COUNT(*) AS "Orders",
       ROUND(SUM("Sales"), 2) AS "Sales",
       ROUND(SUM("Freight"), 2) AS "Freight"
FROM germany_orders;
