SELECT (SELECT COUNT(*) FROM unbilled_orders) AS "View",
       (SELECT COUNT(*) FROM unbilled_snapshot) AS "Snapshot";
