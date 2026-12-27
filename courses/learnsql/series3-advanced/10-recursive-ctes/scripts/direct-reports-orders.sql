SELECT e."FirstName" || ' ' || e."LastName" AS "Reports to Maya",
       e."Title", COUNT(o."OrderID") AS "Orders in 2024"
FROM "Employees" e
LEFT JOIN "Orders" o ON o."EmployeeID" = e."EmployeeID"
 AND o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
WHERE e."ReportsTo" = 1
GROUP BY e."EmployeeID", e."FirstName", e."LastName", e."Title"
ORDER BY e."EmployeeID";
