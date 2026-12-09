SELECT "FirstName" || ' ' || "LastName" AS "Employee", "ReportsTo",
       COUNT(*) OVER (PARTITION BY "ReportsTo") AS "Team size"
FROM "Employees"
ORDER BY "ReportsTo", "EmployeeID";
