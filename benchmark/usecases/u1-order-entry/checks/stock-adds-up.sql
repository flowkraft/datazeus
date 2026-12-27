-- Each product's stock is the sum of its stock in the warehouses (the count of products where it is not).
SELECT COUNT(*) FROM {company}."Products" p
WHERE p."UnitsInStock" <> COALESCE((SELECT SUM(w."UnitsInStock") FROM {bench}."WarehouseStock" w WHERE w."ProductID" = p."ProductID"), 0);
