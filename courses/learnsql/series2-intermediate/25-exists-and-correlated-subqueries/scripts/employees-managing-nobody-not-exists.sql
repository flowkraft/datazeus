SELECT e."Title", COUNT(*) AS "Employees"
FROM "Employees" e
WHERE NOT EXISTS (
  SELECT 1 FROM "Employees" x
  WHERE x."ReportsTo" = e."EmployeeID")
GROUP BY e."Title"
ORDER BY "Employees" DESC, e."Title";
