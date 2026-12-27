-- No stock is negative, in a warehouse bin or in a product's total (the count that are).
SELECT COUNT(*) FROM {bench}."WarehouseStock" w WHERE w."UnitsInStock" < 0;
SELECT COUNT(*) FROM {company}."Products" p WHERE p."UnitsInStock" < 0;
