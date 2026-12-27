SELECT CAST(SUM("UnitPrice" * "Quantity")
            AS DECIMAL(10,2)) AS "Amount"
FROM "Order Details"
WHERE "OrderID" = 17;
