SELECT "ReportsTo", COUNT(*) AS "Team size"
FROM "Employees"
GROUP BY "ReportsTo"
ORDER BY "ReportsTo";
