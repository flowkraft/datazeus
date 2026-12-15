SELECT "CustomerID" AS "ID", "CompanyName", 'Customer' AS "Kind"
FROM "Customers"
UNION ALL
SELECT CAST("SupplierID" AS VARCHAR), "CompanyName", 'Supplier'
FROM "Suppliers"
ORDER BY "Kind" DESC, "ID";
