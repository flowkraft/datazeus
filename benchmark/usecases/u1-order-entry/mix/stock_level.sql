-- A warehouse checks which products of the last 20 orders run low there (under 10 units); read only.
-- param warehouse = key(bench.Warehouses.WarehouseID)
SELECT COUNT(*) AS low_products
FROM {bench}."WarehouseStock" w
WHERE w."WarehouseID" = :warehouse AND w."UnitsInStock" < 10
  AND w."ProductID" IN (SELECT d."ProductID" FROM {company}."Order Details" d
                        WHERE d."OrderID" > (SELECT MAX(o."OrderID") - 20 FROM {company}."Orders" o));
