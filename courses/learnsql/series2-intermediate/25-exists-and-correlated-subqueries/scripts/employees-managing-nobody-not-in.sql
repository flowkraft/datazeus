SELECT COUNT(*) AS "Employees"
FROM "Employees"
WHERE "EmployeeID" NOT IN (
  SELECT "ReportsTo" FROM "Employees");
