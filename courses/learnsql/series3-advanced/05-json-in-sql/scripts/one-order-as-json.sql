SELECT to_json(list(json_object('ProductID', "ProductID",
                                'Quantity', "Quantity")
                    ORDER BY "ProductID")) AS "Lines"
FROM "Order Details"
WHERE "OrderID" = 5001;
