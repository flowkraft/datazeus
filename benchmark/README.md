# bench.sh: our own database benchmark, on DataZeus's business data

`bench.sh` measures databases on the data of one believable company: Northwind Company, the same company the Learn SQL
lessons query, at four sizes, with its warehouse (`dw`), its change log (`changes`) and the bench schema (`bench`: stock
per warehouse, payments, a double-entry ledger, sensors, web events). In one command it:
- starts each engine in its own container, pinned with the same limits;
- loads a scale with the DataZeus generator scripts, or from the files `bench.sh export` makes once (for engines the
  scripts don't speak), and checks it;
- runs a use case over a matrix of settings, with cold and warm runs, answer checks and the engine's own query plans;
- keeps one record per run and prints a report that says which differences are bigger than the noise.

The first engines are PostgreSQL and DuckDB, loaded by the generator scripts, and MariaDB, loaded from files. Anything
long can run on in a tmux session (`--detach`).

## Quick start

```
cd benchmark
./bench.sh up   --engine postgres                                  # PostgreSQL in its container, 4 CPUs, 8g
./bench.sh load --engine postgres,duckdb --scale S --with dw,bench # Company + warehouse + bench schema, checked
./bench.sh run  --engine postgres,duckdb --usecase u3-order-history --scale S \
                --set indexes=none,pk,full --rounds 3 --study first-look
./bench.sh report --study first-look
./bench.sh down                                                    # containers go, data volumes stay
```

The first engine of `--engine` is the reference: every other engine must return the same answers. Add `--dry-run` to
any command to see what it would do, without doing it.

## Commands

| Command | What it does |
|---|---|
| `bench.sh help` | the commands in short |
| `bench.sh engines`, `bench.sh usecases` | list what exists (`engines/`, `usecases/`) |
| `bench.sh up --engine E [--cpus 4] [--mem 8g] [--numa auto\|none\|N] [--config vanilla\|tuned]` | starts each engine with these limits and keeps them for `load` and `run`. `--numa auto` puts the engine on the last NUMA node and the client on another; `N` picks the engine's node; `none` pins nothing and limits the CPUs by a quota. An in-process engine (DuckDB) has no container: its limits go to the runner, and every record says that the client shares them. |
| `bench.sh load --engine E --scale S\|M\|L\|XL [--with dw,changes,bench] [--fresh] [--from-files] [--heap 2g]` | installs Company at the scale, then the schemas asked for, with the generator scripts. It keeps a schema that is already installed (`--fresh` rebuilds every schema of that scale). Each installed schema is checked with academy-verify (row counts and checksums against its `_dataset_info`). One record per load: `<results>/loads/<id>/load.json` and a line in `loads.jsonl`, with time, peak heap, rows and size on disk. `--from-files` (always, for an engine whose `LOAD` is `files`) loads the export instead; see "Loading from files". |
| `bench.sh export --scale S\|M\|L\|XL [--with dw,changes,bench] [--heap 2g]` | writes DuckDB's schemas of that scale (load them into DuckDB first) to Parquet, with a manifest, one folder per schema in `BENCH_DATA`; see "Loading from files". |
| `bench.sh run --engine E1,E2 --usecase U --scale S [--study NAME] [--rounds N] [--set key=v1,v2 ...]` | runs the matrix: every combination of engine, scale and each `--set`, the whole matrix `--rounds` times, interleaved (A B A B, not A A B B). One record per run. |
| `bench.sh report --study NAME [--format ascii\|csv\|md]` | the study as tables (see "Reading the report") |
| `bench.sh status` | the engines with their limits, the detached jobs and their last log line, running runners, the `bench-*` volumes with their sizes |
| `bench.sh down [--engine E]` | stops and removes the engine containers; the volumes stay. Without `--engine`: all of them, and the network `bench-net`. |

Switches of `run`:

| Switch | Default | Meaning |
|---|---|---|
| `--set key=v1,v2` | | one matrix dimension; give it once per setting (the settings are below) |
| `--users 1,8,32`, `--rate 500`, `--keys uniform,zipfian,latest`, `--cache cold,warm,os-cold` | users 1, closed loop, uniform, cold | the same as `--set users=...` and so on |
| `--rounds N` | 1 | how many times the whole matrix runs. Use 3 or more to compare: each round restarts the engine, and the rounds' spread is the noise that counts. |
| `--repeat`, `--max-repeat`, `--cv`, `--max-seconds` | 5, 100, 2, 300 | the warm repeats of a query inside one run: at least `--repeat`, then until the coefficient of variation of the fastest 80% is at or under `--cv` percent, at most `--max-repeat` repeats or `--max-seconds` of them |
| `--duration`, `--warmup` | 60, 10 | seconds of a mix: measured, and before that not counted |
| `--seed` | 1 | the random seed of a mix (each user gets its own stream from it) |
| `--heap` | load: S 2g, M 4g, L 8g, XL 16g; run: 2g | the runner's Java heap |
| `--study` | `adhoc` | the folder the runs go to |
| `--detach [--session NAME]` | | for `up`, `load`, `export`, `run`, `down`: goes on in a tmux session, prints its name and log (`<results>/logs/<name>.log`, ending with `BENCH_END rc=N`) |
| `--dry-run` | | prints the matrix and every step, runs nothing |

Settings (`--set`):

| Setting | Values | Default | Meaning |
|---|---|---|---|
| `indexes` | `none`, `pk`, `full` or a named set | `pk` | the use case's `indexes/<set>.sql`. `pk` without a copy means the schemas as loaded. |
| `index_when` | `before`, `after` | `after` | indexes built before the rows are loaded into the copy, or after: what keeping an index costs on a load |
| `durability` | `strict`, `relaxed` | `strict` | relaxed: a commit returns before its log reaches the disk |
| `config` | `vanilla`, `tuned` | `vanilla` | the engine's `settings-<config>` file |
| `sql` | `portable`, `vendor` | `portable` | vendor: a query's `<engine>.sql` instead of its `portable.sql` |
| `cache` | `cold`, `warm`, `os-cold` | `cold` | cold: the engine restarts before the run (an in-process engine starts empty anyway). warm: nothing. os-cold: restart and drop the operating system's file cache; only on a machine nobody else uses, as it slows everyone (never on a shared server). |
| `keys` | `uniform`, `zipfian`, `latest` | `uniform` | how a mix picks its keys: evenly; a few hot keys (zipfian, theta 0.99, spread over the table); the newest keys hottest |
| `users` | a number | 1 | concurrent users of a mix, each with its own connection |
| `rate` | operations per second | none (closed loop) | an open loop: each user waits for the time its next operation is due, and latency counts from that time, so queueing shows (intended latency) |

A setting an engine cannot do (relaxed durability on DuckDB) is skipped for that engine and recorded: never faked. A use
case says which settings it understands (`SWITCHES` in its `usecase.conf`); `config` and `cache` work for all.

Environment (also in `benchmark/local.env`, which is not in git):

| Variable | Default | What |
|---|---|---|
| `BENCH_RESULTS` | `benchmark/results` | run and load records, logs |
| `BENCH_DATA` | `benchmark/exports` | exports |
| `BENCH_STATE` | `benchmark/.state` | the generated engine passwords (mounted into containers, never printed), engine limits, detached jobs |
| `BENCH_SCRIPTS` | `datasets/scripts` beside this folder | the DataZeus generator scripts |
| `BENCH_RUNNER_IMAGE` | `flowkraft/datapallas-server:16.8.0` | the image whose JVM, Groovy and JDBC drivers run every step |
| `BENCH_BUSY_LOAD` | half the host's threads | a 1-minute load average above which a run is flagged busy |

## Scales

| Scale | Orders | Customers | Products | Default load heap |
|---|---|---|---|---|
| S | 10,000 | 120 | 80 | 2g |
| M | 100,000 | 2,000 | 200 | 4g |
| L | 1,000,000 | 20,000 | 400 | 8g |
| XL | 10,000,000 | 200,000 | 1,280 | 16g |

S, M and L are the Learn SQL datasets; XL is the benchmark's own size. `datasets/README.md` has the details of every schema.

## The use cases

| Use case | Kind | Reads | What it measures | Lesson |
|---|---|---|---|---|
| `u3-order-history` | queries | Company | the look-ups of a web shop's pages: a customer's last 20 orders, an order's lines, a product's 20 most recent sales. Index sets none, pk and full, always on copies of the tables (the loaded schemas carry different indexes per engine: PostgreSQL's install adds the foreign-key indexes, DuckDB's keeps the keys only). With `index_when=before`, the load of each copy is timed with its indexes. | Series 3, lesson 20: what an index buys on a read, and what it costs on a load |
| `u4-reporting` | queries | Company, dw | monthly revenue, the top 10 customers, sales vs target per category and month, and pairs that ask one question two ways: the year hidden in a function vs a range on the bare column, and filtering late vs early; IN vs EXISTS vs a join, and a subquery per row vs a join; COUNT(DISTINCT) exact vs the engine's approximate function, with its error | Series 3, lessons 20 (don't hide the column), 25 (filter early, rewrites that return the same rows), 27 (approximate counts) |
| `weekly-report` | queries | Company | one week's report, a row a day, asked three ways that must return the same rows: as found (the week picked in HAVING, through a CAST of "OrderDate"), filtered early (WHERE), and as a range on the bare column. Index sets pk (the key) and date (the key and "OrderDate"), both on a copy of `Orders`, so the index is the only difference. A learner's own use case, written as "Adding a use case" says. | Series 3, lesson 30: the project, a slow query made fast and measured |
| `u1-order-entry` | mix | Company, bench | the company's own transactions, weighted: new order 40 (the order, its lines, the stock from a warehouse, the invoice and its ledger entry), payment 35, order look-up 15, courier delivery confirmation 5, low-stock check 5. On copies of the 13 tables it touches. After every run: the books balance, the warehouse stock adds up to each product's stock, no stock is negative. | transactions under concurrency: users, hot keys, durability |
| `sample`, `sample-mix` | queries, mix | Company, bench | one query and one write operation: proof that the runner works on an engine, before a real use case runs there | |

`u1-order-entry` is our own business, not TPC-C: not its tables, its weights or its rules (see "Licence and naming").

## How a run works, and what it keeps

1. The engine is up with the cell's config and limits (recreated if they changed). The host's load and its five
   busiest containers are noted.
2. Cache: cold restarts the engine (see `cache` above).
3. The runner (`lib/runner.groovy`, one JVM per run) makes the work copy when one is needed (an index set other than
   pk, `index_when=before`, or a use case that writes), builds the index set (each statement timed) and refreshes the
   statistics.
4. Queries: a client warm-up (200 x `SELECT 1`, no table read), the cold run, 2 uncounted warm-ups, then warm
   repeats until the CV stop; then an untimed answer run and the plan in the engine's own form. Mixes: N users for
   the duration after the warm-up, latencies kept per operation, exact percentiles, errors and retries counted apart
   (a retry is a transaction the engine refused on a conflict or a deadlock and that ran again; goodput counts only
   what succeeded).
5. The checks (`checks/*.sql`), then the work copy is dropped: the loaded data always matches its checksums.
6. The record: `<results>/<study>/<run id>/`:
   - `run.json`: run id, study, label, round, seed; the phase times in UTC; the harness git commit (and whether the
     folder had uncommitted changes); the command line with secrets masked; the engine's version, image and image
     digest; the settings dump (`config/settings.tsv`); the CPU and memory limits and NUMA node, for the engine and
     the client; host load before and after; the dataset's scale, fingerprint and every table's checksum from
     `_dataset_info`; the index set; the workload settings; the metrics; validity and its reasons.
   - `raw/` (every timing; a mix's per-second time series), `plans/`, `config/`, `metrics.json`.
   - one summary line in `<results>/<study>/runs.jsonl`, which `report` reads.

A run is invalid when an answer differs from the reference engine's, a pair does not return the same rows, a check
finds a violation, an operation never succeeds, failures outnumber successes, or the runner fails. Invalid runs are
kept, with their reasons, and never charted.

## Reading the report

```
QUERY                    ENGINE    SETTING      MEDIAN ms  SPREAD      CV%   N     COLD ms  ANSWER  BAR (time)                VS BEST
q2-order-lines           postgres  indexes=none      3.94  2.15..4.93  21.9  100w     7.69  ref     ########################  >spread
q2-order-lines           postgres  indexes=pk        0.74  0.53..1.40  25.1  100w     1.88  ok      #####                     best
```

- **N**: `3r` = three rounds (the median, spread and CV are the rounds' medians'); `100w` = one round's warm repeats
  (the spread is their fastest 80%: the slowest fifth is noise from outside the engine).
- **VS BEST**: against the best row of the same query. `>spread`: the two spreads do not overlap, a real difference.
  `~spread`: they overlap, so the difference may be noise. `1 value`: no spread to judge (one round of a mix: use
  `--rounds 3`).
- **ANSWER**: `ref` (the reference engine wrote it), `ok` (the same rows as the reference), `~14.2%` (an approximate
  query: its largest relative error against the exact one).
- **Pairs**: each SAME_AS or APPROX_OF pair side by side in the same cell, with B/A and whether B is faster or slower
  by more than the spread.
- Mixes: goodput in operations per second (higher is better), p50 and p99, errors, retries, checks.
- `--format csv` gives every row with every number, for a spreadsheet; `--format md` gives the same tables in Markdown.

## Fairness rules

These come from the study of how others benchmark (and how they went wrong):
- **Same limits.** Every engine gets the same `--cpus` and `--mem`. A container engine gets exactly `--cpus` CPUs of
  one NUMA node by cpuset (no quota: a quota spread over a node made short timings bimodal), and its memory on the same
  node; the client runs on another node. DuckDB runs inside the client, so the client shares its limits, and the
  record says so; DuckDB is told its `threads` and `memory_limit` (it would count the host's 48 CPUs otherwise).
- **Pinned versions.** Image tags and digests, JDBC driver versions and the harness commit are in every record.
- **Interleaved repeats.** With `--rounds`, the whole matrix runs again (A B A B), so drift on the host hits every
  cell alike. Three rounds or more before calling a difference real.
- **Cold and warm on purpose.** Cold restarts the engine; the operating system's file cache stays, because dropping
  it on a shared server slows everyone (`os-cold` for a machine of your own). The cold run is reported apart from the
  warm median.
- **Answer checks, fail closed.** Every query's rows (in canonical form, sorted, SHA-256) must match the reference
  engine's; every ORDER BY with LIMIT or FETCH FIRST ends with a unique key, so ties cannot pick different rows. An
  approximate query has its error recorded instead.
- **Noise.** The host's load is recorded before and after each run, and a run on a busy host is flagged. The report
  calls a difference real only when it is bigger than the spread.
- **Symmetric tuning.** Every engine has a vanilla profile (its defaults, apart from the limits) and a tuned one
  (the usual first settings, sized from the same limits). The same effort for every engine, or none.
- **Nothing faked.** A setting an engine cannot do is skipped and recorded.

## Licence and naming

- Never call a result TPC-C, TPC-H, tpmC or any TPC metric, and never compare it with published TPC results. Our
  use cases are our own: `u1-order-entry` has an order-entry shape, but not TPC-C's tables, weights, rules or audit.
  HammerDB words this well for its own workload: derived from a TPC specification, not comparable to published
  results, and never to be reported as tpmC.
- Before publishing numbers of one vendor against another, check each vendor's licence: some commercial licences
  forbid publishing benchmark results without permission. PostgreSQL, DuckDB and MariaDB Server (GPL) have no such clause.
- Say where a result comes from: the record of every run is kept, with its versions, limits and settings.

## Where the ideas come from

We read how about forty open benchmarks work, took the good ideas, wrote them our way, and copied no code.

| Source | Taken | Left out |
|---|---|---|
| HammerDB | separate steps (up, load, run, report, down); indexes after the load, then statistics; the users sweep (1, 8, 32); its fair-use wording; its datagen mode, flat files for each vendor's own loader | its TPC-C-derived schema and transactions; its job store (our run.json and runs.jsonl); generating per vendor (we generate once and export) |
| YuriyIvon/DatabaseBenchmark | the same file imported into every engine, each through its own bulk path; rows and size on disk recorded after each import | binary COPY (ours goes through CSV, which nearly every bulk loader reads) |
| db-benchmarks | one small plug-in per engine (`engine.conf`); pinned images with memory and cpuset per container; options that also work as environment variables; the measuring loop (the cold run kept apart, repeats until the CV of the fastest 80% is low enough); a checksum of the normalized answer; one default SQL file per query with per-engine overrides | its web front end; waiting for a quiet host (we record the load instead) |
| BenchBase | what one run writes (raw timings, a time series, a summary with versions, the database settings); dialect overrides; retries counted apart from errors; goodput | latency timed from when a statement starts (ours counts from when it was due); random arrivals (our open loop uses fixed intervals); XML configuration |
| YCSB | intended latency with a target rate; zipfian, scrambled zipfian and latest keys | HdrHistogram (we keep every latency and take exact percentiles); its key-value workloads |
| TSBS | the same question asked two ways gives different plans (the u4 pairs); printing answers to compare engines | its time-series generators |
| py-tpcc, HammerDB | how an order-entry mix is weighted and checked | their weights and transactions: u1 is our own business |
| benchANT's result repositories | one folder per run with the same files every time | what not to do: versions not pinned, single runs, warm-up inside the average, passwords in saved command lines |
| CostBench | a run that fails validation is never charted | its cost model (no cloud prices here) |

## Adding an engine

Make `engines/<name>/engine.conf` (bench.sh reads it as shell variables) and one settings file per config:

| Key | Meaning |
|---|---|
| `DESCRIPTION` | one line for `bench.sh engines` |
| `KIND` | `container` (its own container `bench-<name>`) or `in-runner` (in-process, inside the runner) |
| `IMAGE` | a pinned image tag (container engines) |
| `VENDOR` | the vendor name the DataZeus scripts know (`POSTGRES`, `DUCKDB`, ...) |
| `JDBC_URL` | the URL from inside `bench-net`; `{scale}` is filled with the scale in lower case |
| `DB_USER` | the user; when set, a password is generated once into `BENCH_STATE/secrets/` and mounted at `/run/secrets/bench-password` |
| `DOCKER_ENV` | `NAME=value` pairs for the container (e.g. the password file's path) |
| `DOCKER_ARGS` | extra `docker run` arguments that are container limits, not database settings (e.g. `--shm-size=1g`) |
| `VOLUME`, `VOLUME_PATH` | the data volume (`bench-<name>-data`) and where it is mounted |
| `SERVER_CMD`, `SETTING_ARG_PREFIX` | the server command, and the prefix that turns a setting into an argument (`-c` gives `-c name=value`) |
| `READY_CMD` | a command run in the container that succeeds once the engine takes connections |
| `VERSION_SQL` | returns the version string |
| `SETTINGS_SQL` | returns name, value, unit, source for every setting (the settings dump) |
| `PLAN_PREFIX` | put before a query to get its plan (`EXPLAIN ...`) |
| `COLD` | what cold means for this engine, in words (recorded) |
| `UNSUPPORTED` | settings it cannot do, like `durability=relaxed`: those cells are skipped and recorded |
| `STATS_SQL` | refreshes a table's statistics (`{table}`); empty when the engine keeps them as rows are written |
| `RELAXED_SQL` | run on each connection for `durability=relaxed` |
| `RETRY_SQLSTATES`, `RETRY_MESSAGE` | the SQL states, or a word in the message, of a transaction the engine refused on a conflict: retried, counted apart |
| `DROP_SCHEMA_SQL` | how a run's work schema is dropped (`{schema}`); default `DROP SCHEMA {schema} CASCADE`; MariaDB, whose schemas are databases: `DROP SCHEMA {schema}` |
| `LOAD` | `generator`: loaded by the DataZeus scripts (PostgreSQL, DuckDB; ClickHouse is next); `files`: loaded from `bench.sh export` (then it needs a `files.conf`, below) |

Settings: `settings-vanilla.conf` and `settings-tuned.conf` for a container engine (one server setting per line, passed
at start), or `settings-vanilla.sql` and `settings-tuned.sql` for an in-process engine (run on every connection). In
both, `{cpus}`, `{cpus_half}`, `{mem_mb}`, `{mem_mb_25}` and `{mem_mb_75}` are filled from the engine's limits. Then:
`bench.sh up --engine <name>`, `bench.sh load ... --scale S`, and the `sample` use cases first.

### An engine the generator scripts don't speak: loading from files

The generator scripts speak PostgreSQL, DuckDB and ClickHouse, and stay that way: a new vendor never means new branches
in four scripts. Any other engine loads the files `bench.sh export` made once per scale (see "Loading from files"). Set
`LOAD=files` in its `engine.conf` and add `engines/<name>/files.conf` (Java properties, read by `lib/files.groovy`;
PostgreSQL's own is the example: it proves this route against its generated data):

| Key | Meaning |
|---|---|
| `jdbc_url` | where the tables go, when not the engine's `JDBC_URL` (PostgreSQL: the database `bench_files`, so the generated schemas stay) |
| `create_database` | run once on the usual connection when `jdbc_url` cannot be opened yet |
| `quote` | the identifier quote: `"`, or `` ` `` for MariaDB (names like `Order Details` need it) |
| `drop_schema`, `create_schema` | `{schema}` is the schema's name, like `northwind_co_s` (a database on MariaDB) |
| `primary_key` | adds a key after the load; default `ALTER TABLE {table} ADD PRIMARY KEY ({columns})` |
| `bulk` | the engine's own bulk path, a few lines each in `lib/files.groovy`: `copy` (PostgreSQL's `COPY FROM STDIN`), `load-data` (MariaDB's and MySQL's `LOAD DATA LOCAL INFILE`; such a load turns bad values into warnings, so any warning fails the table) |
| `csv_options` | more options for DuckDB's CSV writer, like MariaDB's `FORCE_QUOTE *, NULLSTR 'NULL'` (every value quoted, NULL as a bare NULL, so a quoted "NULL" stays text) |
| `csv.<DuckDB type>` | an expression for that type's values in the CSV (`{col}`), like MariaDB's `csv.BOOLEAN = CAST({col} AS INTEGER)` |
| `size_sql` | returns the schema's size on disk in bytes (`{schema}`), for the load record; optional |
| `type.<DuckDB type>` | the type map: `type.VARCHAR = VARCHAR({len})`, `type.DECIMAL = NUMERIC({p},{s})`; one line for each of INTEGER, SMALLINT, BIGINT, DECIMAL, VARCHAR, DATE, TIMESTAMP, BOOLEAN |

`{len}` is the column's longest value in the export (DuckDB's catalog keeps no VARCHAR length, and an engine like
MariaDB needs one to index text). A use case that writes longer text into such a table needs a wider type in the map.
MariaDB's folder is the worked example: `engine.conf` sets ANSI_QUOTES (so the portable SQL's `"Order Details"` is a
name), utf8mb4_bin (its default collation ignores case and trailing spaces) and no buffer pool reload across restarts
(cold stays cold); `files.conf` maps TIMESTAMP to DATETIME(6) (no time zone shifts a value) and BOOLEAN to TINYINT(1).
Where the map can't express a table, `engines/<name>/tables/<part>.<Table>.sql` (like `company.Order_Details.sql`,
`{schema}` filled in) is used instead of the generated `CREATE TABLE`. A new bulk path is one entry in the `BULK` map of
`lib/files.groovy`: it gets the table, its quoted columns and a CSV file, and returns the rows it loaded. The checksum
check is shared, so every engine is checked the same way. Then `bench.sh up --engine <name>`, `bench.sh export --scale
S --with dw,bench` (once) and `bench.sh load --engine <name> --scale S --with dw,bench`.

## Loading from files

Generate once, load anywhere: the data comes from the generator scripts once, in DuckDB, and every other engine loads
those very rows.

```
./bench.sh load   --engine duckdb --scale S --with dw,bench                  # the source: generated and verified
./bench.sh export --scale S --with dw,bench                                   # -> BENCH_DATA/northwind_co_s/ ...
./bench.sh load   --engine postgres --scale S --with dw,bench --from-files    # into PostgreSQL's database bench_files
```

- **export** opens DuckDB's file of that scale read-only and writes each schema to `BENCH_DATA/<schema>/`: one
  Parquet file per table (`Order Details` becomes `Order_Details.parquet`), `_dataset_info` included, and
  `manifest.json`. Each table is sorted by its key (by all its columns where it has none), so two exports of the same
  data are the same files, byte for byte. A folder is written beside as `.<schema>.part` and swapped in at the end:
  a half export never replaces a whole one.
- **manifest.json**: the schema, scale and dataset; the source (file name, md5, size, DuckDB version); for each table
  its file, row count, checksum (from `_dataset_info`, as academy-verify computes it), key, sort order, the file's
  size and md5, and every column with its DuckDB type, whether it may be NULL, precision and scale (DECIMAL) and the
  longest value (VARCHAR).
- **load --from-files** reads every manifest first (a missing export stops it before anything is dropped), keeps a
  schema that is already there unless `--fresh`, and then for each table: `CREATE TABLE` from the manifest and the
  engine's type map; DuckDB, in memory in the runner, turns the Parquet file into CSV (most bulk loaders read CSV, not
  Parquet; NULL is an empty field, an empty string is `""`); the engine's own bulk path loads it; the rows are counted
  against the manifest; then the key is added.
- **the check**: every table's checksum is recomputed on the engine, the way academy-verify does it (the same class,
  kept identical), and compared with the loaded `_dataset_info`, which is compared with the manifest too. Where
  academy-verify speaks the engine (PostgreSQL, DuckDB, ClickHouse), it runs as well. The load record has the time of
  each table's steps, the peak heap, the checks and the size on disk.

The files carry the keys only, as DuckDB's catalog does; PostgreSQL's generated schemas also have foreign-key indexes.
u1 and u3 always work on copies with their own index sets. u4 reads the loaded schemas at `indexes=pk`, so there an
engine loaded from files (or DuckDB) has fewer indexes than generated PostgreSQL; `--set indexes=none,full` works on
copies, the same on every engine.

## Adding a use case

Make `usecases/<name>/` with a `usecase.conf`:

| Key | Meaning |
|---|---|
| `DESCRIPTION` | one line for `bench.sh usecases` |
| `KIND` | `queries` or `mix` |
| `SCHEMAS` | the schemas it reads: `company`, `dw`, `changes`, `bench` |
| `SWITCHES` | the `--set` keys it understands, besides `config` and `cache` |
| `COPY` | `always` for a use case that writes: it then works on copies of `WORK_TABLES` |
| `WORK_TABLES` | the tables copied into the work schema, comma-separated, as `schema.Table` (a name may hold a space: `company.Order Details`) |
| `WEIGHTS` | for a mix: `operation=weight` for each `mix/<operation>.sql` |

In the SQL, `{company}`, `{dw}`, `{changes}` and `{bench}` name the schemas (or the work copy). Then:
- **queries:** `queries/<id>/portable.sql`, standard SQL wherever it can be. A `<engine>.sql` beside it is used with
  `--set sql=vendor`. A query with no portable form (an approximate count) has only `<engine>.sql` files, and is
  skipped on engines without one. A vendor file says in one comment why it exists. `query.conf` may say
  `SAME_AS=<id>` (a rewrite: it must return the same rows) or `APPROX_OF=<id>` (its error is recorded). Query ids run
  in name order, so the first of a pair sorts first.
- **mix:** `mix/<operation>.sql`, one transaction per operation, statements ending with `;` at the end of a line.
  Parameters are `:name`, each declared in a comment line: `-- param name = key(schema.Table.Column)` (an existing
  value, picked by `--keys`), `int(lo,hi)`, or `seq(schema.Table.Column)` (the next new id).
- **indexes:** `indexes/<set>.sql` (and `<set>.<engine>.sql` where an engine needs its own); `none` needs no file.
- **checks:** `checks/<name>.sql`, each statement returning a count of violations; a run with any is invalid.
- Every ORDER BY with LIMIT or FETCH FIRST ends with a unique key. Fixed parameters must exist at every scale.

Run it at S on every engine before anything bigger.

## Where things are kept

- Volumes: `bench-postgres-data` (PostgreSQL's data), `bench-mariadb-data` (MariaDB's), `bench-duckdb-data` (one
  DuckDB file per scale: `bench_s.duckdb` ...), `bench-runner-tmp` (the runner's temporary files). `bench.sh down` keeps them; `bench.sh
  status` shows their sizes. Removing one removes that engine's loaded scales.
- Exports: `BENCH_DATA/<schema>/`, a Parquet file per table and `manifest.json` (S with dw and bench: about 11 MB).
  PostgreSQL's from-files proof lives in its own database, `bench_files`, in the same volume.
- Folders: `BENCH_RESULTS`, `BENCH_DATA` and `BENCH_STATE` above. The shipped `datasets/northwind-co/northwind_co.duckdb`
  is never a target.
