-- tuned: let results come back in any order where the query does not ask for one (DuckDB then streams and
-- parallelises more freely).
SET preserve_insertion_order = false;
