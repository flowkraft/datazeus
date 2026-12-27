SELECT json_agg(json_build_object('ProductID', "ProductID",
                                  'Quantity', "Quantity")
                ORDER BY "ProductID") AS "Lines"
FROM "Order Details"
WHERE "OrderID" = 5001;
