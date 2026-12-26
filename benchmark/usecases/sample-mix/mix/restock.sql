-- A delivery into the central warehouse: add units to one product's stock, then read the new level.
-- param product = key(bench.WarehouseStock.ProductID)
-- param units = int(1,20)
UPDATE {bench}."WarehouseStock" SET "UnitsInStock" = "UnitsInStock" + :units WHERE "ProductID" = :product AND "WarehouseID" = 1;
SELECT "UnitsInStock" FROM {bench}."WarehouseStock" WHERE "ProductID" = :product AND "WarehouseID" = 1;
