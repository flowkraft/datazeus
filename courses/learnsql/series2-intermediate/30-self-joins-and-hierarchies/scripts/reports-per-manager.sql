SELECT m."FirstName" || ' ' || m."LastName" AS "Manager",
       COUNT(*) AS "Reports"
FROM "Employees" e
JOIN "Employees" m ON m."EmployeeID" = e."ReportsTo"
GROUP BY m."EmployeeID", m."FirstName", m."LastName"
ORDER BY "Reports" DESC, m."EmployeeID";
