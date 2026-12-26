-- Stock never goes below zero.
SELECT count(*) FROM {bench}."WarehouseStock" WHERE "UnitsInStock" < 0
