SELECT i."InvoiceID", i."OrderID", i."InvoiceDate", i."Amount", i."Freight",
       s."CompanyName" AS "Shipper", cu."CompanyName", cu."ContactName", cu."Email",
       cu."Address", cu."PostalCode", cu."City", cu."Country"
FROM "Invoices" i
JOIN "Orders" o ON o."OrderID" = i."OrderID"
JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
WHERE i."InvoiceID" BETWEEN 9533 AND 9696
ORDER BY i."InvoiceID";
