-- tuned: run on as many threads as the engine has CPUs (DuckDB may count the host's), and let results come back in
-- any order where the query does not ask for one. {cpus} is filled in from bench.sh up --cpus.
SET threads = {cpus};
SET preserve_insertion_order = false;
