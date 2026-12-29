// @description Benchmark dataset: builds "Northwind Company Bench", the benchmark's own business tables, from an installed Northwind Company schema of the same scale. No lesson reads it. Set SCALE below. Idempotent — drops and recreates the schema.
// Bindings provided by GenericSeedExecutor:
//   dbSql  — groovy.sql.Sql connected to the target database
//   vendor — String (uppercase): POSTGRES, DUCKDB, CLICKHOUSE
//   log    — SLF4J Logger
//   params — Map; optional key: SCALE

import groovy.transform.CompileStatic
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

// ═════════════════════════════════════════════════════════════════════════════════════════════
// SCALE — 'S', 'M', 'L' or 'XL', the same as the installed Northwind Company it is built from: northwind_co_s becomes
// northwind_co_bench_s, and so on. params.SCALE, when one is passed (bench.sh load passes it), wins over this line.
// ═════════════════════════════════════════════════════════════════════════════════════════════
String SCALE = (params?.SCALE ?: 'S').toString().toUpperCase()

// THE SIZES OF EACH SCALE. Only what is not a rate is listed here; every other volume follows the Company's own rows
// (orders, customers, products) of the same scale, so the tables grow with the scale they are built from.
Map<String, Map<String, Object>> SIZES = [
    // WAREHOUSES: how many of the warehouse sites (section 2) this scale has. COLD_ROOM_MINUTES, VAN_MINUTES: how often
    // a cold room and a van send a reading (section 5); denser at the bigger scales, so S stays small.
    S : [WAREHOUSES: 3, COLD_ROOM_MINUTES: 60, VAN_MINUTES: 30],
    M : [WAREHOUSES: 4, COLD_ROOM_MINUTES: 30, VAN_MINUTES: 15],
    L : [WAREHOUSES: 6, COLD_ROOM_MINUTES: 15, VAN_MINUTES: 10],
    XL: [WAREHOUSES: 8, COLD_ROOM_MINUTES: 15, VAN_MINUTES: 10],
]
// WEB VISITS (section 6): web shop sessions per Web order, on average, the one that places the order included. The
// others buy nothing. The clickstream (WebEvents) is about 6 events per session.
int WEB_SESSIONS_PER_WEB_ORDER = 6
// ═════════════════════════════════════════════════════════════════════════════════════════════

// ─────────────────────────────────────────────────────────────────────────────────────────────
// WHAT THIS IS
// The benchmark's own tables (bench.sh, in benchmark/ of this repo): what a food wholesaler keeps besides its orders,
// so that one benchmark can measure several kinds of work on one company's data. Built from Northwind Company, never
// on its own: every row points at real customers, orders and products of the same scale.
// NO LESSON OF LEARN SQL SERIES 1–3 READS IT: they use northwind_co_s, its warehouse and its change log. Series 3's project
// and Series 4 reach it through bench.sh. So it is FREE TO EXTEND AND TO CHANGE (the owner's wish, 2026-12-26): add,
// change or remove tables when a benchmark needs it; a table freezes only once a published episode quotes a figure
// from it. Kept from datasets/README.md, "Rules for changing a relational dataset":
//   3. ONE RANDOM STREAM PER TABLE, seeded northwind_co_bench|1|<SCALE>|<table>, so a new table never moves another's rows;
//   4. no faker libraries: every word comes from this file or from the Company's own rows;
//   5. exact DECIMALs for money AND for measurements (temperatures, percentages, positions), so totals match on every
//      engine;
//   6. every install writes per-table row counts and checksums to _dataset_info (academy-verify checks them).
//
// THE TABLES
//   Warehouses          where the stock is: the central warehouse in Bristol (the company ships from the UK) and
//                       regional ones, WAREHOUSES per scale, with their cold rooms and their position
//   ProductAttributes   (E) one JSON document per product whose keys differ per category and per product: allergens,
//                       storage temperature, shelf life, alcohol %, fat %, catch method … (a document store's data)
//   WarehouseStock      (C) each product's stock per warehouse, adding up to Products.UnitsInStock: the rows an
//                       order-entry workload updates all the time (hot rows)
//   Accounts            (C) a small chart of accounts: cash, receivables, inventory, revenue, freight income, refunds,
//                       cost of goods sold
//   Payments            (C) the money: an invoice paid in one go or in parts (the last part on Invoices.PaidDate), part
//                       payments on unpaid invoices, refunds of returned items (Kind 'Refund', pointing at the Return
//                       movement); the method follows the order's channel
//   LedgerEntries       (C) double-entry bookkeeping: one entry per invoice, payment, refund and stock receipt,
//   LedgerLines             numbered by date; each entry's lines balance (debits = credits), to the 1/100 of a cent
//                           (costs are UnitCost × quantity, exact)
//   Devices             (B) the cold chain's sensors: each warehouse's cold rooms (room 1 a freezer, the others
//                       chillers) and the shippers' refrigerated vans
//   DeliveryTrips       (B) a van's trip with chilled orders: shipper, warehouse, country, departed, delivered
//   TripOrders          (B) the orders on each trip, in stop order
//   SensorReadings      (B) a time series: device, reading time, temperature, door open, a van's position, and when
//                       the reading arrived (ReceivedAt: late when a van was out of coverage)
//   WebSessions         (A) visits to the web shop: a signed-in customer or anonymous, device, country, where the
//                       visitor came from, the landing page
//   WebEvents           (A) the clickstream, to the second: page and product views, searches, cart adds and removes,
//                       checkouts and purchases (each Web order's, at its CreatedAt), with each hit's browser, screen,
//                       language and load time (a wide table); ReceivedAt late when a phone was offline
//   SupportTickets      (D) customer service: tickets about warm deliveries (the cold chain's breaches), late
//                       deliveries, returns, refunds, invoices and products, with a subject and a body in plain text
//   ProductReviews      (D) a customer's rating and words on a product they bought and received
//   _dataset_info       row counts and checksums, as in every academy schema
//
// KEYS AND INDEXES: primary keys only; the benchmark adds its own index sets (bench.sh --set indexes=…). NO FOREIGN KEYS.
// LOADING: S takes batched INSERTs; M, L and XL stream their rows to a CSV file and load it with COPY, as the Company does.
// SensorReadings, WebSessions and WebEvents, big already at S, take COPY at every scale (ClickHouse: batched INSERTs,
// as always).
// ENGINES: PostgreSQL, DuckDB and ClickHouse, the engine the Company was installed on. Any other engine loads the
// exported files instead (bench.sh export, then bench.sh load --from-files).
// ─────────────────────────────────────────────────────────────────────────────────────────────

if (!SIZES.containsKey(SCALE)) throw new IllegalArgumentException("SCALE must be S, M, L or XL (got ${SCALE}).")
if (!(vendor in ['POSTGRES', 'DUCKDB', 'CLICKHOUSE'])) throw new IllegalArgumentException("Only PostgreSQL, DuckDB and ClickHouse are supported (connection is ${vendor}).")
Map SIZE = SIZES[SCALE]
String DATASET = 'northwind_co_bench'
String SRC = "northwind_co_${SCALE.toLowerCase()}".toString()
String SCHEMA = "${DATASET}_${SCALE.toLowerCase()}".toString()
int WAREHOUSES = SIZE.WAREHOUSES as int
int COLD_ROOM_MINUTES = SIZE.COLD_ROOM_MINUTES as int, VAN_MINUTES = SIZE.VAN_MINUTES as int
boolean BULK_LOAD = SCALE != 'S'

// ── deterministic helpers ────────────────────────────────────────────────────────────────────
def rnd = { String table -> new Random(("${DATASET}|1|${SCALE}|${table}".toString()).hashCode() * 2654435761L) }
def pick = { Random r, List xs -> xs[r.nextInt(xs.size())] }
def between = { Random r, int lo, int hi -> lo + r.nextInt(hi - lo + 1) }
def dec = { long units, int scale -> BigDecimal.valueOf(units, scale) }         // dec(45, 1) = 4.5, exact
def q = { String name -> "\"${name}\"".toString() }
def T = { String table -> "${SCHEMA}.\"${table}\"".toString() }
def S = { String table -> "${SRC}.\"${table}\"".toString() }
def count = { String sql -> (dbSql.firstRow(sql.toString()).values().first() as Number).longValue() }
LocalDate LAST_DAY = LocalDate.of(2024, 12, 31)                                  // "today" in the Company
// Reads a big table in pieces: PostgreSQL otherwise fetches every row into memory before the first one is seen.
def eachRowStreamed = { String sql, Closure c ->
    if (vendor != 'POSTGRES') { dbSql.eachRow(sql, c); return }
    def conn = dbSql.connection
    boolean autoCommit = conn.autoCommit
    conn.autoCommit = false
    try { dbSql.withStatement { it.fetchSize = 10_000 }; dbSql.eachRow(sql, c) }
    finally { dbSql.withStatement { it.fetchSize = 0 }; conn.commit(); conn.autoCommit = autoCommit }
}

// ── ClickHouse ──────────────────────────────────────────────────────────────────────────────
// The tables are written once, in the DDL PostgreSQL and DuckDB share, and translated for ClickHouse, as in
// academy-northwind-co-install: VARCHAR → String, INTEGER → Int32, a column that may be NULL → Nullable(…), and
// ENGINE = MergeTree ordered by the primary key.
boolean CH = vendor == 'CLICKHOUSE'
def chType = { String type, String col ->
    String u = type.toUpperCase().replaceAll('\\s', '')
    if (u.startsWith('VARCHAR') || u == 'TEXT') return 'String'
    if (u == 'INTEGER') return 'Int32'
    if (u == 'SMALLINT') return 'Int16'
    if (u == 'BIGINT') return 'Int64'
    if (u.startsWith('DECIMAL')) return u.replace('DECIMAL', 'Decimal')
    if (u == 'TIMESTAMP') return 'DateTime'
    if (u == 'DATE') return 'Date'
    if (u == 'BOOLEAN') return 'Bool'
    throw new IllegalArgumentException("No ClickHouse type for ${type} (column ${col}).")
}
def chDdl = { String ddl ->
    def m = ddl =~ /(?s)^\s*CREATE TABLE\s+([^(]+?)\s*\((.*)\)\s*$/
    if (!m.matches()) throw new IllegalArgumentException("Not a CREATE TABLE: ${ddl}")
    String name = m.group(1), body = m.group(2)
    List<String> parts = []
    StringBuilder part = new StringBuilder()
    int depth = 0
    for (char c : body.toCharArray()) {
        if (c == '(' as char) depth++
        if (c == ')' as char) depth--
        if (c == ',' as char && depth == 0) { parts << part.toString().trim(); part.setLength(0) } else part.append(c)
    }
    parts << part.toString().trim()
    String tableKey = parts.find { it.toUpperCase().startsWith('PRIMARY KEY') }
    List<String> key = tableKey ? (tableKey =~ /\(([^)]*)\)/)[0][1].toString().split(',').collect { it.trim() } : []
    List<String> cols = parts.findAll { !it.toUpperCase().startsWith('PRIMARY KEY') }.collect { String p ->
        def c = p =~ /(?s)^("[^"]+"|\w+)\s+(\w+(?:\s*\([^)]*\))?)(.*)$/
        if (!c.matches()) throw new IllegalArgumentException("Cannot read column '${p}' in ${name}.")
        String col = c.group(1), rest = c.group(3).toUpperCase()
        if (rest.contains('PRIMARY KEY')) key << col
        String type = chType(c.group(2), col.replace('"', ''))
        "${col} ${rest.contains('NOT NULL') || rest.contains('PRIMARY KEY') || col in key ? type : "Nullable(${type})"}".toString()
    }
    "CREATE TABLE ${name} (${cols.join(', ')}) ENGINE = MergeTree ORDER BY ${key ? "(${key.join(', ')})" : 'tuple()'}".toString()
}
// Dates and times go to ClickHouse as text in its own format, which it stores as that same wall-clock value on any
// server; a java.sql.Timestamp would pass through the driver's time zone first.
DateTimeFormatter CH_TS = DateTimeFormatter.ofPattern('yyyy-MM-dd HH:mm:ss')
def chValue = { v ->
    if (v instanceof Timestamp) return (v as Timestamp).toLocalDateTime().format(CH_TS)
    if (v instanceof LocalDateTime) return (v as LocalDateTime).format(CH_TS)
    if (v instanceof java.sql.Date || v instanceof LocalDate) return v.toString()
    if (v instanceof GString) return v.toString()
    return v
}
// A DATE column read back: as text on ClickHouse (for the same reason), as java.sql.Date from PostgreSQL and as
// LocalDate from DuckDB; day() makes each a LocalDate.
def dateCol = { String alias, String col -> CH ? "toString(${alias}.\"${col}\") AS \"${col}\"".toString() : "${alias}.\"${col}\"".toString() }
def day = { Object v -> v == null ? null : v instanceof java.sql.Date ? ((java.sql.Date) v).toLocalDate() : v instanceof CharSequence ? LocalDate.parse(v.toString()) : v as LocalDate }
// The same for a TIMESTAMP column (java.sql.Timestamp or LocalDateTime; text on ClickHouse), and a TIMESTAMP literal.
def moment = { Object v -> v == null ? null : v instanceof Timestamp ? ((Timestamp) v).toLocalDateTime() : v instanceof CharSequence ? LocalDateTime.parse(v.toString().replace(' ', 'T')) : v as LocalDateTime }
def tsLiteral = { String v -> CH ? "toDateTime('${v}')".toString() : "TIMESTAMP '${v}'".toString() }
// A TIMESTAMP column's day, read back: CAST(… AS DATE), as text on ClickHouse.
def dayOf = { String expr, String name -> CH ? "toString(toDate(${expr})) AS \"${name}\"".toString() : "CAST(${expr} AS DATE) AS \"${name}\"".toString() }
// Seconds from one TIMESTAMP to another.
def secondsBetween = { String from, String to -> CH ? "dateDiff('second', ${from}, ${to})".toString() : vendor == 'DUCKDB' ? "date_diff('second', ${from}, ${to})".toString() : "EXTRACT(EPOCH FROM (${to} - ${from}))".toString() }
// CREATE TABLE … AS SELECT: ClickHouse needs the table's engine.
def ctas = { String table -> CH ? "CREATE TABLE ${T(table)} ENGINE = MergeTree ORDER BY tuple() AS".toString() : "CREATE TABLE ${T(table)} AS".toString() }

// ── 0. the source must be there, and be what it says it is ─────────────────────────────────────
List srcInfo
try { srcInfo = dbSql.rows("SELECT \"Dataset\", \"Scale\", \"TableName\" FROM ${S('_dataset_info')}".toString()) }
catch (Exception e) { throw new IllegalStateException("Install Northwind Company scale ${SCALE} first (schema ${SRC} not found: ${e.message}).") }
if (srcInfo.isEmpty() || srcInfo[0].Scale != SCALE || srcInfo[0].Dataset != 'northwind_co')
    throw new IllegalStateException("${SRC} is not Northwind Company scale ${SCALE}.")
log.info("=== Benchmark tables {} from {} on {} ===", SCHEMA, SRC, vendor)

// ── 1. schema and tables ─────────────────────────────────────────────────────────────────────
if (CH) {
    dbSql.execute("DROP DATABASE IF EXISTS ${SCHEMA} SYNC".toString())
    dbSql.execute("CREATE DATABASE ${SCHEMA}".toString())
} else {
    dbSql.execute("DROP SCHEMA IF EXISTS ${SCHEMA} CASCADE".toString())
    dbSql.execute("CREATE SCHEMA ${SCHEMA}".toString())
}
String DDL = """
CREATE TABLE ${T('Warehouses')} ("WarehouseID" INTEGER PRIMARY KEY, "WarehouseName" VARCHAR(40) NOT NULL, "Kind" VARCHAR(10) NOT NULL, "City" VARCHAR(40) NOT NULL, "Country" VARCHAR(40) NOT NULL, "Latitude" DECIMAL(9,6) NOT NULL, "Longitude" DECIMAL(9,6) NOT NULL, "FloorAreaM2" INTEGER NOT NULL, "ColdRooms" SMALLINT NOT NULL);
CREATE TABLE ${T('ProductAttributes')} ("ProductID" INTEGER PRIMARY KEY, "CategoryID" INTEGER NOT NULL, "Attributes" VARCHAR(1000) NOT NULL);
CREATE TABLE ${T('WarehouseStock')} ("ProductID" INTEGER NOT NULL, "WarehouseID" INTEGER NOT NULL, "UnitsInStock" INTEGER NOT NULL, "Bin" VARCHAR(8) NOT NULL, PRIMARY KEY ("ProductID", "WarehouseID"));
CREATE TABLE ${T('Accounts')} ("AccountID" INTEGER PRIMARY KEY, "AccountName" VARCHAR(30) NOT NULL, "AccountType" VARCHAR(10) NOT NULL, "NormalSide" VARCHAR(6) NOT NULL);
CREATE TABLE ${T('Payments')} ("PaymentID" INTEGER PRIMARY KEY, "InvoiceID" INTEGER NOT NULL, "OrderID" INTEGER NOT NULL, "CustomerID" VARCHAR(8) NOT NULL, "Kind" VARCHAR(8) NOT NULL, "Method" VARCHAR(15) NOT NULL, "PaymentDate" DATE NOT NULL, "Amount" DECIMAL(19,2) NOT NULL, "ReturnMovementID" INTEGER);
CREATE TABLE ${T('LedgerEntries')} ("EntryID" INTEGER PRIMARY KEY, "EntryDate" DATE NOT NULL, "SourceType" VARCHAR(8) NOT NULL, "SourceID" INTEGER NOT NULL);
CREATE TABLE ${T('LedgerLines')} ("EntryID" INTEGER NOT NULL, "LineNo" SMALLINT NOT NULL, "AccountID" INTEGER NOT NULL, "Debit" DECIMAL(19,4) NOT NULL, "Credit" DECIMAL(19,4) NOT NULL, PRIMARY KEY ("EntryID", "LineNo"));
CREATE TABLE ${T('Devices')} ("DeviceID" INTEGER PRIMARY KEY, "Kind" VARCHAR(8) NOT NULL, "WarehouseID" INTEGER, "ShipperID" INTEGER, "Label" VARCHAR(50) NOT NULL, "Serial" VARCHAR(10) NOT NULL, "InstalledDate" DATE NOT NULL, "TargetMinC" DECIMAL(4,1) NOT NULL, "TargetMaxC" DECIMAL(4,1) NOT NULL, "ReadingMinutes" SMALLINT NOT NULL);
CREATE TABLE ${T('DeliveryTrips')} ("TripID" INTEGER PRIMARY KEY, "DeviceID" INTEGER NOT NULL, "ShipperID" INTEGER NOT NULL, "WarehouseID" INTEGER NOT NULL, "ShipCountry" VARCHAR(40) NOT NULL, "DepartedAt" TIMESTAMP NOT NULL, "DeliveredAt" TIMESTAMP NOT NULL, "OrderCount" SMALLINT NOT NULL);
CREATE TABLE ${T('TripOrders')} ("TripID" INTEGER NOT NULL, "OrderID" INTEGER NOT NULL, "StopNo" SMALLINT NOT NULL, PRIMARY KEY ("TripID", "OrderID"));
CREATE TABLE ${T('SensorReadings')} ("DeviceID" INTEGER NOT NULL, "ReadingTime" TIMESTAMP NOT NULL, "TripID" INTEGER, "TemperatureC" DECIMAL(4,1) NOT NULL, "DoorOpen" BOOLEAN NOT NULL, "Latitude" DECIMAL(9,6), "Longitude" DECIMAL(9,6), "ReceivedAt" TIMESTAMP NOT NULL, PRIMARY KEY ("DeviceID", "ReadingTime"));
CREATE TABLE ${T('WebSessions')} ("SessionID" INTEGER PRIMARY KEY, "CustomerID" VARCHAR(8), "Device" VARCHAR(8) NOT NULL, "Country" VARCHAR(40) NOT NULL, "Referrer" VARCHAR(10) NOT NULL, "LandingPage" VARCHAR(80) NOT NULL, "StartedAt" TIMESTAMP NOT NULL, "EndedAt" TIMESTAMP NOT NULL);
CREATE TABLE ${T('SupportTickets')} ("TicketID" INTEGER PRIMARY KEY, "CustomerID" VARCHAR(8) NOT NULL, "OrderID" INTEGER, "ProductID" INTEGER, "OpenedAt" TIMESTAMP NOT NULL, "ClosedAt" TIMESTAMP, "Channel" VARCHAR(8) NOT NULL, "Topic" VARCHAR(20) NOT NULL, "Priority" VARCHAR(8) NOT NULL, "Status" VARCHAR(8) NOT NULL, "Subject" VARCHAR(120) NOT NULL, "Body" VARCHAR(1000) NOT NULL);
CREATE TABLE ${T('ProductReviews')} ("ReviewID" INTEGER PRIMARY KEY, "ProductID" INTEGER NOT NULL, "CustomerID" VARCHAR(8) NOT NULL, "OrderID" INTEGER NOT NULL, "ReviewDate" DATE NOT NULL, "Rating" SMALLINT NOT NULL, "Title" VARCHAR(80) NOT NULL, "Body" VARCHAR(500) NOT NULL);
CREATE TABLE ${T('WebEvents')} ("EventID" BIGINT PRIMARY KEY, "SessionID" INTEGER NOT NULL, "EventTime" TIMESTAMP NOT NULL, "ReceivedAt" TIMESTAMP NOT NULL, "EventType" VARCHAR(16) NOT NULL, "Page" VARCHAR(80) NOT NULL, "ProductID" INTEGER, "CategoryID" INTEGER, "Quantity" SMALLINT, "SearchTerm" VARCHAR(40), "OrderID" INTEGER, "Browser" VARCHAR(10) NOT NULL, "OS" VARCHAR(10) NOT NULL, "ScreenWidth" SMALLINT NOT NULL, "Language" VARCHAR(5) NOT NULL, "LoadMs" INTEGER, "ScrollPercent" SMALLINT);
"""
DDL.split(';').collect { it.trim() }.findAll { it }.each { dbSql.execute(CH ? chDdl(it) : it) }

// ── loading rows ────────────────────────────────────────────────────────────────────────────
// A SINK takes a table's rows one at a time, in order, and never holds more than a chunk of them (the same sink as
// academy-northwind-co-install's):
//   BULK_LOAD false (S) — batched INSERTs of 2,000 rows;
//   BULK_LOAD true (M, L, XL) — rows go to a temporary CSV file, loaded in one COPY when the sink is closed
//                               (PostgreSQL: COPY … FROM STDIN through the driver; DuckDB: COPY … FROM the file).
// ClickHouse always takes batched INSERTs, 20,000 rows at a time (each batch is one INSERT, one part on disk).
// openSink(table, cols, true) asks for the CSV file and COPY at every scale (the tables big already at S).
boolean CSV_SINK = BULK_LOAD && !CH
int BATCH = CH ? 20_000 : 2000
DateTimeFormatter TS_CSV = DateTimeFormatter.ofPattern('yyyy-MM-dd HH:mm:ss')
def csvValue = { v ->
    if (v == null) return '\\N'
    if (v instanceof CharSequence) return '"' + v.toString().replace('"', '""') + '"'
    if (v instanceof BigDecimal) return (v as BigDecimal).toPlainString()
    if (v instanceof Timestamp) return (v as Timestamp).toLocalDateTime().format(TS_CSV)
    return v.toString()                                    // integers, booleans, java.sql.Date (yyyy-MM-dd)
}
// ClickHouse: the driver keeps its HTTP connections in a pool, and one that sat there while a long read was open (or
// the read's own) may already be closed by the server (keep_alive_timeout). A batch that fails that way never reached
// the server, so it is sent again on a new connection, up to 3 tries; an error from the server itself is not retried.
def flushBatch = { Map s ->
    if (s.buf) {
        for (int attempt = 1; ; attempt++) {
            try {
                dbSql.withBatch((s.buf as List).size(), s.sql as String) { ps -> (s.buf as List).each { ps.addBatch(CH ? (it as List).collect(chValue) : it) } }
                break
            } catch (java.sql.SQLException e) {
                if (!CH || attempt == 3 || !(e.message ?: '').startsWith('Query request failed')) throw e
                log.warn("  {}: batch sent again after a dropped connection ({})", s.table, e.message)
            }
        }
    }
    s.buf = []
}
def openSink = { String table, List<String> cols, boolean csv = CSV_SINK ->
    Map s = [table: table, cols: cols, n: 0L, csv: csv]
    if (csv) {
        s.file = File.createTempFile("${SCHEMA}-", '.csv')
        s.out = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(s.file as File), 'UTF-8'), 1 << 20)
    } else {
        s.sql = "INSERT INTO ${T(table)} (${cols.collect { q(it) }.join(', ')}) VALUES (${cols.collect { '?' }.join(', ')})".toString()
        s.buf = []
    }
    s
}
def put = { Map s, List row ->
    s.n = (s.n as long) + 1
    if (s.csv) { Writer w = s.out as Writer; w.write(row.collect(csvValue).join(',')); w.write('\n') }
    else { (s.buf as List) << row; if ((s.buf as List).size() == BATCH) flushBatch(s) }
}
def closeSink = { Map s ->
    if (s.csv) {
        (s.out as Writer).close()
        File f = s.file as File
        String target = "${T(s.table as String)} (${(s.cols as List<String>).collect { q(it) }.join(', ')})"
        try {
            if (vendor == 'DUCKDB') {
                String path = f.absolutePath.replace('\\', '/').replace("'", "''")
                dbSql.execute("COPY ${target} FROM '${path}' (FORMAT csv, HEADER false, DELIMITER ',', QUOTE '\"', ESCAPE '\"', NULL '\\N')".toString())
            } else {
                def copyApi = dbSql.connection.unwrap(Class.forName('org.postgresql.PGConnection')).getCopyAPI()
                f.withReader('UTF-8') { r -> copyApi.copyIn("COPY ${target} FROM STDIN WITH (FORMAT csv, NULL '\\N')".toString(), r) }
            }
        } finally { f.delete() }
    } else flushBatch(s)
    log.info("  {}: {} rows", s.table, s.n)
}
def insert = { String table, List<String> cols, List<List> rows ->
    if (rows.isEmpty()) return
    Map s = openSink(table, cols)
    rows.each { put(s, it) }
    closeSink(s)
}
// Rows made while another query's rows are being read go straight to the CSV file (M, L, XL) or to ClickHouse. At S
// on PostgreSQL and DuckDB they are held until that read ends (S is small), so that no INSERT runs on the connection
// while the read is still open.
List<List> held = []
def putWhileReading = { Map s, List row -> if (CSV_SINK || CH) put(s, row) else held << row }
def readingDone = { Map s -> held.each { put(s, it) }; held.clear() }

// ── 2. Warehouses ────────────────────────────────────────────────────────────────────────────
// Bristol first: the central warehouse every scale has. Then the regional ones, in the order they opened; a scale
// takes the first WAREHOUSES of them. Positions are the cities' own, to six decimals; the delivery vans of the cold
// chain start from them.
List<List> WAREHOUSE_SITES = [
    // city, country, latitude, longitude (in millionths of a degree)
    ['Bristol', 'United Kingdom', 51_454_500, -2_587_900],
    ['Rotterdam', 'Netherlands', 51_924_400, 4_477_700],
    ['Hamburg', 'Germany', 53_551_100, 9_993_700],
    ['Lyon', 'France', 45_764_000, 4_835_700],
    ['Milan', 'Italy', 45_464_200, 9_190_000],
    ['Gothenburg', 'Sweden', 57_708_900, 11_974_600],
    ['Madrid', 'Spain', 40_416_800, -3_703_800],
    ['Boston', 'USA', 42_360_100, -71_058_900],
]
assert WAREHOUSES >= 2 && WAREHOUSES <= WAREHOUSE_SITES.size() : "WAREHOUSES must be 2..${WAREHOUSE_SITES.size()}"
Random rW = rnd('Warehouses')
List<List> warehouses = []
WAREHOUSE_SITES.take(WAREHOUSES).eachWithIndex { site, i ->
    boolean central = i == 0
    warehouses << [i + 1, central ? "${site[0]} Distribution Centre".toString() : "${site[0]} Hub".toString(), central ? 'Central' : 'Regional',
                   site[0], site[1], dec(site[2] as long, 6), dec(site[3] as long, 6),
                   central ? between(rW, 48, 64) * 500 : between(rW, 12, 28) * 500, central ? 6 : between(rW, 2, 4)]
}
insert('Warehouses', ['WarehouseID', 'WarehouseName', 'Kind', 'City', 'Country', 'Latitude', 'Longitude', 'FloorAreaM2', 'ColdRooms'], warehouses)

// ── 3. ProductAttributes (E): one JSON document per product ───────────────────────────────────
// Each product's facts follow what it is: the noun of its name (the Company names a product "<word> <noun>", the
// noun from its category's list). The keys differ per category and, inside one, per product (only a beer has an
// alcohol %, only an aged cheese its months), so a query must cope with a key that is missing. Nested values: the
// storage temperature (an object, in whole °C) and the allergens (an array, EU allergen names). Dairy, meat and
// seafood always carry a storage temperature: the cold chain keeps them at it. The text is written by json() below, keys in
// a fixed order, so the same product gives the same text on every engine and every build.
def json
json = { Object v ->
    if (v == null) return 'null'
    if (v instanceof Map) return '{' + (v as Map).collect { k, x -> json(k.toString()) + ': ' + json(x) }.join(', ') + '}'
    if (v instanceof List) return '[' + (v as List).collect { json(it) }.join(', ') + ']'
    if (v instanceof CharSequence) return '"' + v.toString().replace('\\', '\\\\').replace('"', '\\"') + '"'
    if (v instanceof BigDecimal) return (v as BigDecimal).toPlainString()
    return v.toString()                                    // integers, booleans
}
Map<Integer, List<String>> NOUNS = [
    1: ['Coffee', 'Tea', 'Lager', 'Ale', 'Cola', 'Lemonade', 'Cider', 'Tonic'],
    2: ['Mustard', 'Relish', 'Chutney', 'Ketchup', 'Pesto', 'Hot Sauce', 'Syrup', 'Vinegar'],
    3: ['Chocolate', 'Biscuits', 'Fudge', 'Marzipan', 'Toffee', 'Gingerbread', 'Nougat', 'Waffles'],
    4: ['Cheddar', 'Brie', 'Gouda', 'Feta', 'Parmesan', 'Camembert', 'Butter', 'Yoghurt'],
    5: ['Rye Bread', 'Crispbread', 'Pasta', 'Granola', 'Couscous', 'Oat Flakes', 'Crackers', 'Gnocchi'],
    6: ['Sausages', 'Ham', 'Pate', 'Salami', 'Bacon', 'Meatballs', 'Duck Confit', 'Chicken Pie'],
    7: ['Dried Apricots', 'Tofu', 'Figs', 'Raisins', 'Dried Pears', 'Beans', 'Olives', 'Tomatoes'],
    8: ['Herring', 'Salmon', 'Crab Meat', 'Mussels', 'Kelp', 'Anchovies', 'Caviar', 'Shrimp'],
]
Random rA = rnd('ProductAttributes')
def temp = { int min, int max -> [min: min, max: max] }
def attributesOf = { int category, String noun ->
    Map a = [:]
    switch (category) {
        case 1:                                            // Beverages
            if (noun in ['Coffee', 'Tea']) {
                a.net_weight_g = pick(rA, [250, 500, 1000])
                a.caffeine = noun == 'Coffee' || rA.nextInt(4) > 0
                if (noun == 'Coffee') a.roast = pick(rA, ['light', 'medium', 'dark'])
                else a.tea_type = a.caffeine ? pick(rA, ['black', 'green']) : 'herbal'
                a.shelf_life_days = noun == 'Coffee' ? 365 : 730
            } else {
                a.volume_ml = pick(rA, [330, 500, 750])
                a.container = pick(rA, ['bottle', 'can'])
                if (noun == 'Lager') a.alcohol_pct = dec(between(rA, 40, 55), 1)
                if (noun == 'Ale') a.alcohol_pct = dec(between(rA, 38, 70), 1)
                if (noun == 'Cider') a.alcohol_pct = dec(between(rA, 45, 80), 1)
                if (noun in ['Cola', 'Lemonade', 'Tonic']) a.sugar_g_per_100ml = rA.nextInt(4) == 0 ? dec(0, 1) : dec(between(rA, 60, 106), 1)
                a.caffeine = noun == 'Cola'
                a.gluten_free = noun != 'Lager' && noun != 'Ale'
                a.shelf_life_days = 270
            }
            a.organic = rA.nextInt(5) == 0
            break
        case 2:                                            // Condiments
            a.net_weight_g = pick(rA, [150, 250, 350, 500])
            a.spice_level = noun == 'Hot Sauce' ? between(rA, 4, 5) : noun == 'Mustard' ? between(rA, 2, 3) : noun in ['Chutney', 'Relish'] ? between(rA, 1, 2) : 0
            a.vegan = noun != 'Pesto'
            a.allergens = noun in ['Mustard', 'Relish'] ? ['mustard'] : noun == 'Pesto' ? ['milk', 'nuts'] : []
            a.shelf_life_days = noun == 'Pesto' ? 180 : between(rA, 12, 24) * 30
            break
        case 3:                                            // Confections
            a.net_weight_g = pick(rA, [100, 150, 200, 250, 400])
            if (noun == 'Chocolate') a.cocoa_pct = between(rA, 30, 85)
            a.sugar_pct = between(rA, 25, 60)
            a.allergens = [Chocolate: (a.cocoa_pct ?: 0) >= 70 ? ['soy'] : ['milk', 'soy'], Biscuits: ['gluten', 'milk', 'egg'], Fudge: ['milk'],
                           Marzipan: ['nuts'], Toffee: ['milk'], Gingerbread: ['gluten', 'egg'], Nougat: ['nuts', 'egg'], Waffles: ['gluten', 'milk', 'egg']][noun]
            a.shelf_life_days = between(rA, 9, 12) * 30
            break
        case 4:                                            // Dairy Products
            a.milk = noun == 'Feta' ? pick(rA, ['sheep', 'sheep', 'goat']) : 'cow'
            a.fat_pct = noun == 'Butter' ? dec(between(rA, 800, 820), 1) : noun == 'Yoghurt' ? dec(between(rA, 1, 100), 1) : dec(between(rA, 200, 340), 1)
            if (noun == 'Cheddar') a.aged_months = between(rA, 3, 24)
            if (noun == 'Gouda') a.aged_months = between(rA, 2, 18)
            if (noun == 'Parmesan') a.aged_months = between(rA, 12, 36)
            a.storage_temp_c = noun == 'Parmesan' ? temp(2, 8) : temp(2, 6)
            a.shelf_life_days = [Yoghurt: between(rA, 21, 28), Butter: between(rA, 60, 90), Brie: between(rA, 35, 49), Camembert: between(rA, 35, 49),
                                 Feta: between(rA, 60, 90), Cheddar: between(rA, 120, 180), Gouda: between(rA, 120, 180), Parmesan: between(rA, 240, 365)][noun]
            a.allergens = ['milk']
            break
        case 5:                                            // Grains/Cereals
            a.net_weight_g = pick(rA, [250, 375, 500, 1000])
            a.gluten_free = noun in ['Granola', 'Oat Flakes'] ? rA.nextInt(3) == 0 : noun in ['Rye Bread', 'Couscous'] ? false : rA.nextInt(6) == 0
            a.wholegrain = noun in ['Rye Bread', 'Crispbread'] || rA.nextInt(2) == 0
            List<String> allergens = a.gluten_free ? [] : ['gluten']
            if (noun == 'Granola') allergens << 'nuts'
            if (noun == 'Crackers' && rA.nextInt(3) == 0) allergens << 'sesame'
            a.allergens = allergens
            a.shelf_life_days = noun == 'Rye Bread' ? between(rA, 10, 21) : noun == 'Gnocchi' ? between(rA, 30, 60) : between(rA, 6, 12) * 30
            break
        case 6:                                            // Meat/Poultry
            a.animal = [Sausages: pick(rA, ['pork', 'beef', 'chicken']), Ham: 'pork', Pate: pick(rA, ['pork', 'duck', 'chicken']), Salami: pick(rA, ['pork', 'beef']),
                        Bacon: 'pork', Meatballs: pick(rA, ['beef', 'pork']), 'Duck Confit': 'duck', 'Chicken Pie': 'chicken'][noun]
            a.fat_pct = dec(between(rA, 80, 450), 1)
            a.storage_temp_c = temp(0, 4)
            a.shelf_life_days = noun == 'Salami' ? between(rA, 60, 120) : noun == 'Duck Confit' ? between(rA, 90, 180) : between(rA, 7, 28)
            a.halal = a.animal in ['beef', 'chicken'] && rA.nextInt(3) == 0
            a.allergens = ['Chicken Pie': ['gluten', 'milk', 'egg'], Meatballs: ['gluten', 'egg'], Sausages: ['sulphites'], Pate: ['milk']][noun] ?: []
            break
        case 7:                                            // Produce
            a.origin = ['Dried Apricots': pick(rA, ['Turkey', 'Spain']), Figs: pick(rA, ['Turkey', 'Greece']), Raisins: pick(rA, ['Greece', 'USA', 'Chile']),
                        'Dried Pears': pick(rA, ['Italy', 'France']), Tofu: pick(rA, ['Netherlands', 'Germany']), Beans: pick(rA, ['Italy', 'Spain']),
                        Olives: pick(rA, ['Spain', 'Greece', 'Italy']), Tomatoes: pick(rA, ['Italy', 'Spain'])][noun]
            a.organic = rA.nextInt(3) == 0
            a.dried = noun in ['Dried Apricots', 'Figs', 'Raisins', 'Dried Pears']
            a.net_weight_g = pick(rA, [200, 250, 400, 500])
            if (noun == 'Tofu') a.storage_temp_c = temp(2, 6)
            a.allergens = noun == 'Tofu' ? ['soy'] : noun == 'Dried Apricots' && rA.nextInt(2) == 0 ? ['sulphites'] : []
            a.shelf_life_days = noun == 'Tofu' ? between(rA, 30, 60) : between(rA, 9, 18) * 30
            break
        case 8:                                            // Seafood
            a.catch_method = [Herring: pick(rA, ['trawled', 'line-caught']), Salmon: rA.nextInt(4) > 0 ? 'farmed' : 'line-caught', 'Crab Meat': 'pot-caught',
                              Mussels: 'rope-grown', Kelp: 'hand-harvested', Anchovies: 'purse-seine', Caviar: 'farmed', Shrimp: pick(rA, ['trawled', 'farmed'])][noun]
            a.fao_area = [Anchovies: 'FAO 37 Mediterranean and Black Sea', Caviar: 'FAO 05 Inland waters, Europe', 'Crab Meat': pick(rA, ['FAO 27 North-East Atlantic', 'FAO 21 North-West Atlantic'])][noun] ?: 'FAO 27 North-East Atlantic'
            a.frozen = noun == 'Shrimp' ? rA.nextInt(2) == 0 : noun == 'Crab Meat' ? rA.nextInt(3) == 0 : noun == 'Salmon' ? rA.nextInt(4) == 0 : false
            a.storage_temp_c = a.frozen ? temp(-25, -18) : temp(0, 2)
            a.shelf_life_days = a.frozen ? between(rA, 9, 12) * 30 : noun == 'Caviar' ? between(rA, 60, 120) : noun == 'Anchovies' ? between(rA, 90, 180) : between(rA, 5, 21)
            a.allergens = noun in ['Crab Meat', 'Shrimp'] ? ['crustaceans'] : noun == 'Mussels' ? ['molluscs'] : noun == 'Kelp' ? [] : ['fish']
            break
        default:
            throw new IllegalStateException("No attributes for category ${category}.")
    }
    a
}
Map s = openSink('ProductAttributes', ['ProductID', 'CategoryID', 'Attributes'])
long products = 0
dbSql.eachRow("SELECT \"ProductID\", \"ProductName\", \"CategoryID\" FROM ${S('Products')} ORDER BY \"ProductID\"".toString()) { r ->
    int category = r.CategoryID as int
    String name = r.ProductName as String
    String noun = (NOUNS[category] ?: []).findAll { name.endsWith(" ${it}") }.max { it.length() }
    if (noun == null) throw new IllegalStateException("Product ${r.ProductID} '${name}' has no known noun for category ${category}.")
    Map a = attributesOf(category, noun)
    if (category in [4, 6, 8] && !a.storage_temp_c) throw new IllegalStateException("Product ${r.ProductID} is chilled food without a storage temperature.")
    put(s, [r.ProductID, category, json(a)])
    products++
}
closeSink(s)

// ── 4. payments and ledger (C) ───────────────────────────────────────────────────────────────
// WarehouseStock: each product's Products.UnitsInStock split over the warehouses, about half in Bristol, each with a
// bin (aisle-bay-level). The split is in whole units, so the parts add up exactly.
Random rS = rnd('WarehouseStock')
List<List> stock = []
dbSql.rows("SELECT \"ProductID\", \"UnitsInStock\" FROM ${S('Products')} ORDER BY \"ProductID\"".toString()).each { r ->
    int units = r.UnitsInStock as int
    List<Integer> weights = (1..<WAREHOUSES).collect { between(rS, 10, 30) }
    weights.add(0, between(rS, 20, 40) * (WAREHOUSES - 1))
    int total = weights.sum() as int
    List<Integer> parts = weights.collect { (((long) units) * it).intdiv(total) as int }
    parts[0] += units - (parts.sum() as int)
    parts.eachWithIndex { int u, int i ->
        stock << [r.ProductID, i + 1, u, "${(char) (65 + rS.nextInt(12))}-${String.format('%02d', 1 + rS.nextInt(40))}-${1 + rS.nextInt(5)}".toString()]
    }
}
insert('WarehouseStock', ['ProductID', 'WarehouseID', 'UnitsInStock', 'Bin'], stock)

// Accounts: the chart the ledger posts to. NormalSide is the side that increases the account.
int CASH = 1000, RECEIVABLES = 1100, INVENTORY = 1200, REVENUE = 4000, FREIGHT = 4100, REFUNDS = 4900, COGS = 5000
insert('Accounts', ['AccountID', 'AccountName', 'AccountType', 'NormalSide'], [
    [CASH, 'Cash', 'Asset', 'Debit'], [RECEIVABLES, 'Receivables', 'Asset', 'Debit'], [INVENTORY, 'Inventory', 'Asset', 'Debit'],
    [REVENUE, 'Revenue', 'Revenue', 'Credit'], [FREIGHT, 'Freight income', 'Revenue', 'Credit'], [REFUNDS, 'Refunds', 'Revenue', 'Debit'],
    [COGS, 'Cost of goods sold', 'Expense', 'Debit']])

// Payments. An invoice's total due is its Amount + Freight (the customer pays the delivery too). A paid invoice is paid
// in one go (85%), in two parts (12%) or three (3%); the earlier parts fall between the invoice and its PaidDate, the
// last on PaidDate. An unpaid invoice has one part payment in 15% of cases, within 60 days and by the Company's last
// day. One invoice is paid one way, the method drawn by the order's channel. Then the refunds: each Return movement on
// a paid invoice gives back the returned quantity at the line's net price, 1–10 days after the later of the return and
// the payment (by the last day). Returns on unpaid or not yet invoiced orders get no refund: nothing was paid.
Map<String, List<List>> METHODS = [
    'Web'      : [['Card', 90], ['Bank transfer', 10]],
    'Phone'    : [['Card', 50], ['Bank transfer', 50]],
    'EDI'      : [['Bank transfer', 70], ['Direct debit', 30]],
    'Sales rep': [['Bank transfer', 60], ['Direct debit', 25], ['Cheque', 15]],
]
Random rP = rnd('Payments')
def method = { String channel ->
    List<List> ms = METHODS[channel] ?: [['Bank transfer', 1]]
    int x = rP.nextInt(ms.sum { it[1] as int } as int)
    for (List m : ms) { x -= m[1] as int; if (x < 0) return m[0] }
}
def daysBetween = { LocalDate a, LocalDate b -> (int) ChronoUnit.DAYS.between(a, b) }
Map pay = openSink('Payments', ['PaymentID', 'InvoiceID', 'OrderID', 'CustomerID', 'Kind', 'Method', 'PaymentDate', 'Amount', 'ReturnMovementID'])
int paymentId = 0
long paidInParts = 0, openWithPart = 0, refunds = 0
// Every column named with AS, so that ClickHouse names it as PostgreSQL and DuckDB do (it prefixes a column whose
// name two joined tables share).
eachRowStreamed("""SELECT i."InvoiceID" AS "InvoiceID", i."OrderID" AS "OrderID", ${dateCol('i', 'InvoiceDate')}, i."Amount" AS "Amount", i."Freight" AS "Freight",
                          ${dateCol('i', 'PaidDate')}, o."CustomerID" AS "CustomerID", o."Channel" AS "Channel"
                   FROM ${S('Invoices')} i JOIN ${S('Orders')} o ON o."OrderID" = i."OrderID" ORDER BY i."InvoiceID\"""".toString()) { r ->
    LocalDate invoiced = day(r.InvoiceDate), paid = day(r.PaidDate)
    BigDecimal due = (r.Amount as BigDecimal) + (r.Freight as BigDecimal)
    String m = method(r.Channel as String)
    List<List> parts = []
    if (paid != null) {
        int n = rP.nextInt(100) < 3 ? 3 : rP.nextInt(100) < 12 ? 2 : 1
        List<LocalDate> earlier = (1..<n).collect { invoiced.plusDays(rP.nextInt(daysBetween(invoiced, paid) + 1)) }.sort()
        BigDecimal left = due
        earlier.each { LocalDate d ->
            BigDecimal part = (left * dec(between(rP, 20, 60), 2)).setScale(2, RoundingMode.HALF_UP)
            if (part.signum() > 0 && part < left) { parts << [d, part]; left -= part }
        }
        parts << [paid, left]
        if (parts.size() > 1) paidInParts++
    } else if (rP.nextInt(100) < 15) {
        LocalDate until = [invoiced.plusDays(60), LAST_DAY].min()
        parts << [invoiced.plusDays(rP.nextInt(daysBetween(invoiced, until) + 1)), (due * dec(between(rP, 20, 70), 2)).setScale(2, RoundingMode.HALF_UP)]
        openWithPart++
    }
    parts.each { p -> putWhileReading(pay, [++paymentId, r.InvoiceID, r.OrderID, r.CustomerID, 'Payment', m, java.sql.Date.valueOf(p[0] as LocalDate), p[1], null]) }
}
readingDone(pay)
eachRowStreamed("""SELECT m."MovementID" AS "MovementID", m."OrderID" AS "OrderID", ${dateCol('m', 'MovementDate')}, m."Quantity" AS "Quantity", d."UnitPrice" AS "UnitPrice",
                          d."Discount" AS "Discount", i."InvoiceID" AS "InvoiceID", ${dateCol('i', 'PaidDate')}, o."CustomerID" AS "CustomerID", o."Channel" AS "Channel"
                   FROM ${S('StockMovements')} m JOIN ${S('Order Details')} d ON d."OrderID" = m."OrderID" AND d."ProductID" = m."ProductID"
                   JOIN ${S('Invoices')} i ON i."OrderID" = m."OrderID" JOIN ${S('Orders')} o ON o."OrderID" = m."OrderID"
                   WHERE m."MovementType" = 'Return' AND i."PaidDate" IS NOT NULL ORDER BY m."MovementID\"""".toString()) { r ->
    BigDecimal amount = ((r.UnitPrice as BigDecimal) * (r.Quantity as int) * (BigDecimal.ONE - (r.Discount as BigDecimal))).setScale(2, RoundingMode.HALF_UP)
    LocalDate from = [day(r.MovementDate), day(r.PaidDate)].max()
    LocalDate on = [from.plusDays(between(rP, 1, 10)), [from, LAST_DAY].max()].min()
    putWhileReading(pay, [++paymentId, r.InvoiceID, r.OrderID, r.CustomerID, 'Refund', r.Channel == 'Web' ? 'Card' : 'Bank transfer', java.sql.Date.valueOf(on), amount, r.MovementID])
    refunds++
}
readingDone(pay)
closeSink(pay)

// The ledger, built in SQL from the Company's invoices and stock receipts and the payments above. One entry per
// invoice, payment, refund and stock receipt, numbered by date (then invoice, payment, refund, receipt, then the
// source's own number), as a ledger is read. Costs are UnitCost × quantity, exact to 4 decimals, so no rounding can
// unbalance an entry.
//   invoice   Dr Receivables (Amount + Freight); Cr Revenue (Amount), Cr Freight income (Freight); Dr Cost of goods
//             sold, Cr Inventory (the order's cost)
//   payment   Dr Cash, Cr Receivables
//   refund    Dr Refunds, Cr Cash (the refund); Dr Inventory, Cr Cost of goods sold (the returned items' cost)
//   receipt   Dr Inventory, Cr Cash (suppliers are paid on delivery)
dbSql.execute("""INSERT INTO ${T('LedgerEntries')} ("EntryID", "EntryDate", "SourceType", "SourceID")
    SELECT ROW_NUMBER() OVER (ORDER BY e.d, e.k, e.src), e.d, e.t, e.src FROM (
        SELECT "InvoiceDate" AS d, 1 AS k, 'Invoice' AS t, "InvoiceID" AS src FROM ${S('Invoices')}
        UNION ALL SELECT "PaymentDate" AS d, 2 AS k, 'Payment' AS t, "PaymentID" AS src FROM ${T('Payments')} WHERE "Kind" = 'Payment'
        UNION ALL SELECT "PaymentDate" AS d, 3 AS k, 'Refund' AS t, "PaymentID" AS src FROM ${T('Payments')} WHERE "Kind" = 'Refund'
        UNION ALL SELECT "MovementDate" AS d, 4 AS k, 'Receipt' AS t, "MovementID" AS src FROM ${S('StockMovements')} WHERE "MovementType" = 'Receipt') e""".toString())
log.info("  LedgerEntries: {} rows", count("SELECT COUNT(*) FROM ${T('LedgerEntries')}"))
dbSql.execute("""${ctas('_stage_invoice_cost')}
    SELECT i."InvoiceID" AS invoice_id, SUM(d."Quantity" * p."UnitCost") AS cost
    FROM ${S('Invoices')} i JOIN ${S('Order Details')} d ON d."OrderID" = i."OrderID" JOIN ${S('Products')} p ON p."ProductID" = d."ProductID"
    GROUP BY i."InvoiceID\"""".toString())
String ZERO = 'CAST(0 AS DECIMAL(19,4))'
// One INSERT per line of an entry kind: [line number, account, debit, credit, an extra condition or null].
def post = { String type, String from, List<List> lines ->
    lines.each { List l ->
        dbSql.execute("""INSERT INTO ${T('LedgerLines')} ("EntryID", "LineNo", "AccountID", "Debit", "Credit")
            SELECT e."EntryID", ${l[0]}, ${l[1]}, ${l[2]}, ${l[3]} FROM ${T('LedgerEntries')} e ${from}
            WHERE e."SourceType" = '${type}'${l[4] ? " AND ${l[4]}" : ''}""".toString())
    }
}
post('Invoice', """JOIN ${S('Invoices')} i ON i."InvoiceID" = e."SourceID" JOIN ${T('_stage_invoice_cost')} c ON c.invoice_id = i."InvoiceID\"""", [
    [1, RECEIVABLES, 'i."Amount" + i."Freight"', ZERO], [2, REVENUE, ZERO, 'i."Amount"'], [3, FREIGHT, ZERO, 'i."Freight"', 'i."Freight" <> 0'],
    [4, COGS, 'c.cost', ZERO], [5, INVENTORY, ZERO, 'c.cost']])
post('Payment', """JOIN ${T('Payments')} p ON p."PaymentID" = e."SourceID\"""", [[1, CASH, 'p."Amount"', ZERO], [2, RECEIVABLES, ZERO, 'p."Amount"']])
post('Refund', """JOIN ${T('Payments')} p ON p."PaymentID" = e."SourceID" JOIN ${S('StockMovements')} m ON m."MovementID" = p."ReturnMovementID"
                  JOIN ${S('Products')} pr ON pr."ProductID" = m."ProductID\"""", [
    [1, REFUNDS, 'p."Amount"', ZERO], [2, CASH, ZERO, 'p."Amount"'], [3, INVENTORY, 'm."Quantity" * pr."UnitCost"', ZERO], [4, COGS, ZERO, 'm."Quantity" * pr."UnitCost"']])
post('Receipt', """JOIN ${S('StockMovements')} m ON m."MovementID" = e."SourceID" JOIN ${S('Products')} pr ON pr."ProductID" = m."ProductID\"""", [
    [1, INVENTORY, 'm."Quantity" * pr."UnitCost"', ZERO], [2, CASH, ZERO, 'm."Quantity" * pr."UnitCost"']])
dbSql.execute("DROP TABLE ${T('_stage_invoice_cost')}".toString())
log.info("  LedgerLines: {} rows", count("SELECT COUNT(*) FROM ${T('LedgerLines')}"))

// ── 5. the cold chain (B) ────────────────────────────────────────────────────────────────────
// The cold-chain monitoring went live on 2024-01-01: the devices read from then to the Company's last day.
//   COLD ROOMS  each warehouse has ColdRooms of them, room 1 a freezer (-25..-18 °C), the others chillers (0..5 °C);
//               each reads every COLD_ROOM_MINUTES, a door opened now and then in working hours.
//   VAN TRIPS   every order with a chilled line (Dairy Products, Meat/Poultry, Seafood) shipped in 2024 to a European
//               country leaves on its ShippedDate in a refrigerated van of its shipper: one trip per shipper, day,
//               country and delivery day, at most VAN_CAPACITY orders, from the warehouse in that country if this
//               scale has one, otherwise from Bristol. A trip is delivered on the courier's DeliveredDate where a
//               confirmation within 10 days of shipping exists, otherwise after the country's road transit days. The
//               van reads every VAN_MINUTES from departure to delivery, with its position on the way (a straight line
//               to the country's first city), and is back for another trip after the same transit days. Orders to the
//               Americas go by air or sea, so they have no van trip; nor have orders whose ship date was never
//               recorded (the Speedy Express outage).
// PLANTED, counted in the install log; the checks below find exactly them and nothing else:
//   breaches  a van climbing above 8.0 °C for a while (a door left open, a unit failing): 2% of trips, 6% in
//             June–August. Nothing else ever goes above 8.0 °C (a freezer above -15.0 °C).
//   gaps      a device sending nothing for a while: 0–2 outages per cold room (3–24 hours), 1% of trips (6–24
//             readings, never on a breach trip, so every breach can be seen)
//   late      a van out of coverage sending a block of 3–12 readings late (ReceivedAt 5–15 minutes after the block's
//             last reading): 3% of trips. Every other reading arrives 2–40 seconds after it was taken.
int VAN_CAPACITY = 20
LocalDateTime MONITORING_FROM = LocalDateTime.of(2024, 1, 1, 0, 0)
Map<String, List<Integer>> ROAD = [   // country: its first city's latitude and longitude (millionths of a degree), road transit days from Bristol
    'United Kingdom': [51_507_351, -127_758, 1], 'Ireland': [53_349_804, -6_260_310, 2], 'France': [48_856_613, 2_352_222, 2],
    'Belgium': [50_850_346, 4_351_721, 2], 'Netherlands': [52_367_573, 4_904_139, 2], 'Germany': [52_520_008, 13_404_954, 2],
    'Switzerland': [47_376_888, 8_541_694, 2], 'Denmark': [55_676_098, 12_568_337, 2], 'Austria': [48_208_176, 16_373_819, 3],
    'Italy': [45_464_203, 9_189_982, 3], 'Spain': [40_416_775, -3_703_790, 3], 'Poland': [52_229_675, 21_012_230, 3],
    'Sweden': [59_329_323, 18_068_581, 3], 'Norway': [59_913_868, 10_752_245, 3], 'Portugal': [38_722_252, -9_139_337, 4],
    'Finland': [60_169_857, 24_938_379, 4]]
Map<String, List> warehouseIn = warehouses.collectEntries { [(it[4]): it] }
def clamp = { int v, int lo, int hi -> Math.max(lo, Math.min(hi, v)) }

// The trips, from the orders as they stream in, a block of one day, shipper and country at a time.
class Trip { int id, shipper, transit, device; List warehouse; String country; LocalDateTime departed, delivered; List<Integer> orders }
Random rT = rnd('DeliveryTrips')
List<Trip> trips = []
List<List> block = []
LocalDate blockDay = null
int blockShipper = 0
String blockCountry = null
def endBlock = {
    if (!block) return
    List wh = warehouseIn[blockCountry] ?: warehouses[0]
    int transit = warehouseIn[blockCountry] ? 1 : (ROAD[blockCountry][2] as int)
    Map<LocalDate, List<Integer>> byDelivery = new TreeMap<>()
    block.each { List b ->
        LocalDate confirmed = b[1] as LocalDate
        LocalDate d = confirmed != null && !confirmed.isBefore(blockDay) && !confirmed.isAfter(blockDay.plusDays(10)) ? confirmed : blockDay.plusDays(transit)
        byDelivery.computeIfAbsent(d) { [] } << (b[0] as Integer)
    }
    byDelivery.each { LocalDate d, List<Integer> ids ->
        ids.collate(VAN_CAPACITY).each { List<Integer> chunk ->
            LocalDateTime departed = blockDay.atTime(6 + rT.nextInt(4), rT.nextInt(60))
            LocalDateTime delivered = d.atTime(9 + rT.nextInt(8), rT.nextInt(60))
            if (delivered.isBefore(departed.plusHours(3))) delivered = departed.plusHours(3)
            trips << new Trip(id: trips.size() + 1, shipper: blockShipper, transit: transit, warehouse: wh, country: blockCountry,
                              departed: departed, delivered: delivered, orders: chunk)
        }
    }
    block.clear()
}
// The orders that go by van (Orders o): a chilled line, shipped in 2024, to a country on the road map.
String VAN_ORDERS = """o."ShippedDate" >= ${tsLiteral('2024-01-01 00:00:00')} AND o."ShippedDate" < ${tsLiteral('2025-01-01 00:00:00')}
                     AND o."ShipCountry" IN (${ROAD.keySet().collect { "'${it}'" }.join(', ')})
                     AND o."OrderID" IN (SELECT d."OrderID" FROM ${S('Order Details')} d JOIN ${S('Products')} p ON p."ProductID" = d."ProductID" WHERE p."CategoryID" IN (4, 6, 8))""".toString()
eachRowStreamed("""SELECT o."OrderID" AS "OrderID", o."ShipVia" AS "ShipVia", ${dayOf('o."ShippedDate"', 'ShippedDay')}, o."ShipCountry" AS "ShipCountry",
                          ${CH ? 'toString(c.delivered)' : 'c.delivered'} AS "Confirmed"
                   FROM ${S('Orders')} o LEFT JOIN (SELECT "OrderID", MIN("DeliveredDate") AS delivered FROM ${S('CourierConfirmations')} GROUP BY "OrderID") c ON c."OrderID" = o."OrderID"
                   WHERE ${VAN_ORDERS}
                   ORDER BY o."ShippedDate", o."ShipVia", o."ShipCountry", o."OrderID"${CH ? ' SETTINGS join_use_nulls = 1' : ''}""".toString()) { r ->
    LocalDate d = day(r.ShippedDay)
    int shipper = r.ShipVia as int
    String country = r.ShipCountry as String
    if (block && (d != blockDay || shipper != blockShipper || country != blockCountry)) endBlock()
    blockDay = d; blockShipper = shipper; blockCountry = country
    block << [r.OrderID as Integer, day(r.Confirmed)]
}
endBlock()

// The vans: each trip, in order of departure, takes its shipper's first van that is back, or a new one.
Map<Integer, List<LocalDateTime>> backAt = new TreeMap<>()
Map<Trip, Integer> vanOf = [:]
trips.sort(false) { Trip a, Trip b -> a.departed <=> b.departed ?: a.id <=> b.id }.each { Trip t ->
    List<LocalDateTime> vans = backAt.computeIfAbsent(t.shipper) { [] }
    int v = vans.findIndexOf { !it.isAfter(t.departed) }
    if (v < 0) { vans << null; v = vans.size() - 1 }
    vans[v] = t.delivered.plusDays(t.transit)
    vanOf[t] = v
}

// Devices: the cold rooms, warehouse by warehouse, then the vans, shipper by shipper.
Random rD = rnd('Devices')
Map<Integer, String> shipperName = dbSql.rows("SELECT \"ShipperID\", \"CompanyName\" FROM ${S('Shippers')} ORDER BY 1".toString()).collectEntries { [(it.ShipperID as int): it.CompanyName as String] }
List<List> devices = []
List<List> rooms = []                                      // [device id, freezer?]
warehouses.each { List w ->
    (1..(w[8] as int)).each { int room ->
        boolean freezer = room == 1
        int id = devices.size() + 1
        devices << [id, freezer ? 'Freezer' : 'Chiller', w[0], null, "${w[3]} ${freezer ? 'freezer' : 'chiller'} ${room}".toString(), String.format('CR-%05d', id),
                    java.sql.Date.valueOf(LocalDate.of(2023, 11, 1).plusDays(rD.nextInt(61))), freezer ? dec(-250, 1) : dec(0, 1), freezer ? dec(-180, 1) : dec(50, 1), COLD_ROOM_MINUTES]
        rooms << [id, freezer]
    }
}
Map<String, Integer> vanDevice = [:]
backAt.each { int shipper, List vans ->
    (0..<vans.size()).each { int v ->
        int id = devices.size() + 1
        devices << [id, 'Van', null, shipper, "${shipperName[shipper]} van ${v + 1}".toString(), String.format('VN-%05d', id),
                    java.sql.Date.valueOf(LocalDate.of(2023, 12, 1).plusDays(rD.nextInt(31))), dec(0, 1), dec(50, 1), VAN_MINUTES]
        vanDevice["${shipper}/${v}".toString()] = id
    }
}
trips.each { Trip t -> t.device = vanDevice["${t.shipper}/${vanOf[t]}".toString()] }
insert('Devices', ['DeviceID', 'Kind', 'WarehouseID', 'ShipperID', 'Label', 'Serial', 'InstalledDate', 'TargetMinC', 'TargetMaxC', 'ReadingMinutes'], devices)
Map tripSink = openSink('DeliveryTrips', ['TripID', 'DeviceID', 'ShipperID', 'WarehouseID', 'ShipCountry', 'DepartedAt', 'DeliveredAt', 'OrderCount'])
Map stopSink = openSink('TripOrders', ['TripID', 'OrderID', 'StopNo'])
trips.each { Trip t ->
    put(tripSink, [t.id, t.device, t.shipper, t.warehouse[0], t.country, Timestamp.valueOf(t.departed), Timestamp.valueOf(t.delivered), t.orders.size()])
    t.orders.eachWithIndex { Integer o, int i -> put(stopSink, [t.id, o, i + 1]) }
}
closeSink(tripSink)
closeSink(stopSink)

// The readings. Temperatures are drawn in tenths of a degree and stored as exact DECIMALs.
Random rR = rnd('SensorReadings')
// The one big table already at S (a year of readings): COPY at every scale, except on ClickHouse.
Map readingSink = openSink('SensorReadings', ['DeviceID', 'ReadingTime', 'TripID', 'TemperatureC', 'DoorOpen', 'Latitude', 'Longitude', 'ReceivedAt'], !CH)
long readings = 0, plantedGaps = 0, plantedLate = 0, plantedBreaches = 0
def onTime = { LocalDateTime t -> Timestamp.valueOf(t.plusSeconds(2 + rR.nextInt(39))) }
int roomReadings = (int) (ChronoUnit.MINUTES.between(MONITORING_FROM, LAST_DAY.plusDays(1).atStartOfDay()).intdiv(COLD_ROOM_MINUTES))
rooms.each { List room ->
    int id = room[0] as int
    boolean freezer = room[1] as boolean
    List<List<Integer>> outages = []
    int planned = rR.nextInt(3)
    for (int k = 0; k < planned; k++) {
        int len = (between(rR, 3, 24) * 60).intdiv(COLD_ROOM_MINUTES) as int
        int from = between(rR, 10, roomReadings - len - 10)
        outages << [from, from + len]
    }
    List<List<Integer>> kept = []
    outages.sort { it[0] }.each { o -> if (!kept || o[0] > kept[-1][1] + 1) kept << o }
    plantedGaps += kept.size()
    int tenths = freezer ? between(rR, -230, -190) : between(rR, 15, 40)
    for (int i = 0; i < roomReadings; i++) {
        tenths = freezer ? clamp(tenths + between(rR, -2, 2), -240, -185) : clamp(tenths + between(rR, -1, 1), 10, 45)
        LocalDateTime t = MONITORING_FROM.plusMinutes((long) i * COLD_ROOM_MINUTES)
        boolean door = t.hour >= 7 && t.hour < 19 && rR.nextInt(100) < (freezer ? 2 : 3)
        int shown = door ? tenths + (freezer ? between(rR, 5, 20) : between(rR, 3, 10)) : tenths
        if (kept.any { i >= it[0] && i < it[1] }) continue
        put(readingSink, [id, Timestamp.valueOf(t), null, dec(shown, 1), door, null, null, onTime(t)])
        readings++
    }
}
trips.each { Trip t ->
    List<LocalDateTime> times = []
    for (LocalDateTime x = t.departed; !x.isAfter(t.delivered); x = x.plusMinutes(VAN_MINUTES)) times << x
    int n = times.size()
    boolean breach = rR.nextInt(100) < (t.departed.monthValue in 6..8 ? 6 : 2) && n >= 16
    int breachAt = breach ? between(rR, n.intdiv(4), Math.min((3 * n).intdiv(4), n - 10)) : -1   // room to climb above 8.0 °C
    int peak = breach ? between(rR, 85, 120) : 0
    int hold = breach ? between(rR, 1, 3) : 0
    int gapFrom = -1, gapTo = -1
    if (!breach && n >= 40 && rR.nextInt(100) < 1) {
        int len = between(rR, 6, Math.min(24, n.intdiv(3)))
        gapFrom = between(rR, 3, n - len - 3)
        gapTo = gapFrom + len
    }
    long wLat = t.warehouse[5].movePointRight(6).longValueExact(), wLon = t.warehouse[6].movePointRight(6).longValueExact()
    long dLat = ROAD[t.country][0] as long, dLon = ROAD[t.country][1] as long
    List<List> rows = []
    int tenths = 0
    for (int i = 0; i < n; i++) {
        if (i == 0) tenths = between(rR, 55, 65)                                        // loading: doors open, still warm
        else if (breach && i >= breachAt && hold > 0) {
            if (tenths < peak) { tenths = Math.min(tenths + between(rR, 10, 20), peak) } else { hold-- }
        }
        else if (tenths > 45) tenths -= between(rR, 6, 10)                                // cooling down
        else tenths = clamp(tenths + between(rR, -2, 2), 20, 45)
        boolean door = i == 0 || i == n - 1
        int shown = i == n - 1 && i > 0 ? tenths + between(rR, 3, 10) : tenths           // unloading
        long lat = wLat + Math.floorDiv((dLat - wLat) * i, (long) (n - 1)) + between(rR, -1500, 1500)
        long lon = wLon + Math.floorDiv((dLon - wLon) * i, (long) (n - 1)) + between(rR, -1500, 1500)
        if (i >= gapFrom && i < gapTo) continue
        rows << [t.device, times[i], t.id, dec(shown, 1), door, dec(lat, 6), dec(lon, 6), null]
    }
    if (gapFrom >= 0) plantedGaps++
    if (breach) plantedBreaches++
    int lateFrom = -1, lateTo = -1
    if (rows.size() >= 20 && rR.nextInt(100) < 3) {
        int len = between(rR, 3, 12)
        lateFrom = between(rR, 1, rows.size() - len - 1)
        lateTo = lateFrom + len
        plantedLate += len
    }
    LocalDateTime lateArrival = lateFrom >= 0 ? (rows[lateTo - 1][1] as LocalDateTime).plusMinutes(between(rR, 5, 15)).plusSeconds(rR.nextInt(60)) : null
    rows.eachWithIndex { List row, int i ->
        LocalDateTime at = row[1] as LocalDateTime
        row[7] = i >= lateFrom && i < lateTo ? Timestamp.valueOf(lateArrival) : onTime(at)
        row[1] = Timestamp.valueOf(at)
        put(readingSink, row)
    }
    readings += rows.size()
}
closeSink(readingSink)

// ── 6. web visits (A) ────────────────────────────────────────────────────────────────────────
// The web shop's clickstream. Every Web order was placed in a session of its customer, which ends with the purchase at
// the order's CreatedAt. In it the customer looked at each product of the order and put it in the cart with the order's
// quantity (now and then something else went in and came out again), looked at the cart, checked out and paid.
// Around each Web order come WEB_SESSIONS_PER_WEB_ORDER - 1 sessions, on average, that buy nothing. A visitor, signed in
// (a customer registered by then) or anonymous, lands, looks around, searches, sometimes fills a cart and leaves it,
// now and then even at the checkout. These sessions start between the Web order before and this one, more by day than
// by night, so the traffic follows the Web orders through the years. Sessions are numbered in the order they start, one
// Web order's sessions at a time; events in the order they happen, session by session.
// A session's device, browser, screen and language are the same on all its events. An anonymous visitor's country is
// that of a random customer. Products are the Company's own, search terms are words of their names, and pages are the
// shop's paths (/product/<ProductID>, /catalog/<category>, /search?q=<terms>, /cart, /checkout …).
// PLANTED, counted in the install log: a phone out of coverage sends the rest of its session late (ReceivedAt 2–30
// minutes after the session's last event), in 3% of phone sessions with 3 events or more. Every other event arrives
// within 2 seconds.
Random rV = rnd('WebSessions'), rE = rnd('WebEvents')
List<List> webProducts = dbSql.rows("SELECT \"ProductID\", \"ProductName\", \"CategoryID\" FROM ${S('Products')} ORDER BY 1".toString())
                              .collect { [it.ProductID as int, it.ProductName as String, it.CategoryID as int] }
Map<Integer, List> productById = webProducts.collectEntries { [(it[0] as int): it] }
Map<Integer, List<List>> productsIn = webProducts.groupBy { it[2] as int }
Map<Integer, String> categoryPage = dbSql.rows("SELECT \"CategoryID\", \"CategoryName\" FROM ${S('Categories')} ORDER BY 1".toString())
                                         .collectEntries { [(it.CategoryID as int): '/catalog/' + (it.CategoryName as String).toLowerCase().replaceAll('[^a-z]+', '-')] }
List<Integer> categoryIds = categoryPage.keySet().toList()
// The customers in the order they registered: a signed-in visitor is one registered by the session's start.
List<List> customersByAge = dbSql.rows("""SELECT "CustomerID" AS "CustomerID", "Country" AS "Country", ${CH ? 'toString("CreatedAt")' : '"CreatedAt"'} AS "CreatedAt"
                                          FROM ${S('Customers')} ORDER BY "CreatedAt", "CustomerID" """.toString())
                                 .collect { [it.CustomerID as String, it.Country as String, moment(it.CreatedAt)] }
Map<String, String> customerCountry = customersByAge.collectEntries { [(it[0]): it[1]] }
def registeredBy = { LocalDateTime at ->                    // how many customers had registered by then
    int lo = 0, hi = customersByAge.size()
    while (lo < hi) {
        int mid = (lo + hi) >>> 1
        if ((customersByAge[mid][2] as LocalDateTime).isAfter(at)) { hi = mid } else { lo = mid + 1 }
    }
    lo
}
Map<String, String> LANGUAGE = ['United Kingdom': 'en-GB', 'Ireland': 'en-IE', 'USA': 'en-US', 'Canada': 'en-CA', 'Germany': 'de-DE', 'Austria': 'de-AT',
    'Switzerland': 'de-CH', 'France': 'fr-FR', 'Belgium': 'fr-BE', 'Spain': 'es-ES', 'Mexico': 'es-MX', 'Argentina': 'es-AR', 'Venezuela': 'es-VE',
    'Brazil': 'pt-BR', 'Portugal': 'pt-PT', 'Italy': 'it-IT', 'Netherlands': 'nl-NL', 'Denmark': 'da-DK', 'Sweden': 'sv-SE', 'Norway': 'nb-NO',
    'Finland': 'fi-FI', 'Poland': 'pl-PL']
Map<String, List<List<String>>> CLIENTS = [                // browser, OS
    Desktop: [['Chrome', 'Windows'], ['Edge', 'Windows'], ['Firefox', 'Windows'], ['Chrome', 'macOS'], ['Safari', 'macOS'], ['Firefox', 'Linux']],
    Mobile : [['Chrome', 'Android'], ['Samsung', 'Android'], ['Safari', 'iOS'], ['Safari', 'iOS']],
    Tablet : [['Safari', 'iPadOS'], ['Chrome', 'Android']]]
Map<String, List<Integer>> WIDTHS = [Desktop: [1280, 1366, 1440, 1536, 1920, 2560], Mobile: [360, 375, 390, 393, 412, 430], Tablet: [768, 810, 820, 1024]]
Map<String, List<Integer>> LOAD_MS = [Desktop: [180, 1200], Mobile: [350, 3500], Tablet: [250, 2000]]   // a page's load time; 1 in 50 four times slower
Map<String, Integer> BUYER_DEVICES = [Desktop: 75, Mobile: 18, Tablet: 7], VISITOR_DEVICES = [Desktop: 55, Mobile: 35, Tablet: 10]
Map<String, Integer> BUYER_REFERRERS = [Direct: 50, Email: 25, Search: 15, Partner: 10], VISITOR_REFERRERS = [Search: 35, Direct: 25, Social: 15, Email: 15, Partner: 10]
List<String> OTHER_PAGES = ['/delivery', '/offers', '/about', '/contact', '/account']
int[] HOUR_WEIGHT = [2, 1, 1, 1, 1, 2, 4, 7, 9, 10, 10, 10, 9, 10, 10, 10, 9, 8, 7, 7, 6, 5, 4, 3] as int[]   // visits by hour of day, of 10
Map<String, List<Integer>> DWELL = [page_view: [8, 120], product_view: [5, 90], search: [3, 25], add_to_cart: [4, 40], remove_from_cart: [4, 30],
                                    checkout: [40, 400], purchase: [0, 0]]      // seconds until the next event
Set<String> PAGES_LOADED = ['page_view', 'product_view', 'search', 'checkout', 'purchase'] as Set
def weighted = { Random r, Map<String, Integer> mix ->
    int x = r.nextInt(mix.values().sum() as int)
    mix.find { String k, Integer v -> (x -= v) < 0 }.key
}
// An event: [type, page, ProductID, CategoryID, Quantity, SearchTerm, OrderID].
def pageView = { String page, Integer category -> ['page_view', page, null, category, null, null, null] }
def productView = { List p -> ['product_view', "/product/${p[0]}".toString(), p[0], p[2], null, null, null] }
def cartEvent = { List p, int qty, boolean add -> [add ? 'add_to_cart' : 'remove_from_cart', "/product/${p[0]}".toString(), p[0], p[2], qty, null, null] }
def searchEvent = { Random r, List p ->
    List<String> words = (p[1] as String).toLowerCase().split(' ').toList()
    String term = r.nextInt(10) < 7 ? words[-1] : words.join(' ')
    ['search', "/search?q=${term.replace(' ', '+')}".toString(), null, null, null, term, null]
}
def checkoutEvent = { -> ['checkout', '/checkout', null, null, null, null, null] }
def landingEvent = { Random r, String referrer ->
    if (referrer == 'Email') return pageView('/offers', null)
    if (referrer == 'Partner') return pageView('/catalog', null)
    if (referrer == 'Direct') return pageView('/', null)
    if (referrer == 'Social' || r.nextBoolean()) return productView(pick(r, webProducts) as List)
    int category = pick(r, categoryIds) as int
    pageView(categoryPage[category], category)
}
def dwell = { Random r, List e -> List<Integer> d = DWELL[e[0] as String]; between(r, d[0], d[1]) }
def newSession = { String customer, String country, Map<String, Integer> deviceMix, Map<String, Integer> referrerMix ->
    String device = weighted(rV, deviceMix)
    List<String> client = pick(rV, CLIENTS[device]) as List<String>
    [customer: customer, country: country, device: device, referrer: weighted(rV, referrerMix), browser: client[0], os: client[1],
     width: pick(rV, WIDTHS[device]), language: rV.nextInt(10) < 8 ? (LANGUAGE[country] ?: 'en-GB') : 'en-GB']
}
// The session that places a Web order: its events end with the purchase at the order's CreatedAt.
def buyingSession = { String customer, int orderId, LocalDateTime placed, List<List> lines ->
    Map ws = newSession(customer, customerCountry[customer], BUYER_DEVICES, BUYER_REFERRERS)
    List<List> steps = [landingEvent(rE, ws.referrer as String)]
    List<List> bought = lines.collect { [productById[it[0] as int], it[1] as int] }
    Collections.shuffle(bought, rE)
    if (rE.nextInt(100) < 30) steps << searchEvent(rE, bought[0][0] as List)
    List extra = null                                       // something else put in the cart and taken out again
    if (rE.nextInt(100) < 15) {
        List<List> others = productsIn[(bought[0][0] as List)[2] as int].findAll { List p -> !bought.any { it[0][0] == p[0] } }
        if (others) extra = pick(rE, others) as List
    }
    int extraAt = extra ? rE.nextInt(bought.size()) : -1
    int extraQty = extra ? between(rE, 1, 12) : 0
    bought.eachWithIndex { List b, int i ->
        List p = b[0] as List
        if (rE.nextInt(100) < 25) steps << pageView(categoryPage[p[2] as int], p[2] as Integer)
        steps << productView(p) << cartEvent(p, b[1] as int, true)
        if (i == extraAt) steps << productView(extra) << cartEvent(extra, extraQty, true)
    }
    steps << pageView('/cart', null)
    if (extra) steps << cartEvent(extra, extraQty, false)
    steps << checkoutEvent() << ['purchase', '/checkout/done', null, null, null, null, orderId]
    List<Integer> gaps = steps.collect { dwell(rE, it) }
    LocalDateTime at = placed.minusSeconds((gaps.take(gaps.size() - 1).sum() as Integer).longValue())
    ws.events = []
    steps.eachWithIndex { List e, int i -> (ws.events as List) << [at, e]; at = at.plusSeconds(gaps[i]) }
    ws
}
// A session that buys nothing.
def browsingSession = { LocalDateTime start ->
    int known = registeredBy(start)
    List c = known > 0 && rV.nextInt(100) < 30 ? customersByAge[rV.nextInt(known)] : null
    String country = c ? c[1] as String : (pick(rV, customersByAge) as List)[1] as String
    Map ws = newSession(c ? c[0] as String : null, country, VISITOR_DEVICES, VISITOR_REFERRERS)
    List<List> steps = [landingEvent(rE, ws.referrer as String)]
    if (rE.nextInt(100) >= 40) {                            // 40% leave after the first page
        List<List> cart = []
        List last = steps[0][0] == 'product_view' ? productById[steps[0][2] as int] : null
        int more = between(rE, 1, 12)
        for (int k = 0; k < more; k++) {
            int a = rE.nextInt(100)
            if (a < 25) { int category = pick(rE, categoryIds) as int; steps << pageView(categoryPage[category], category); last = null }
            else if (a < 60) { last = pick(rE, webProducts) as List; steps << productView(last) }
            else if (a < 75) { steps << searchEvent(rE, pick(rE, webProducts) as List); last = null }
            else if (a < 90 && last != null) { int qty = between(rE, 1, 24); steps << cartEvent(last, qty, true); cart << [last, qty]; last = null }
            else { steps << pageView(pick(rE, OTHER_PAGES) as String, null); last = null }
        }
        if (cart && rE.nextInt(100) < 30) { List gone = cart[rE.nextInt(cart.size())]; steps << cartEvent(gone[0] as List, gone[1] as int, false) }
        if (cart && rE.nextInt(100) < 40) { steps << pageView('/cart', null); if (rE.nextInt(100) < 35) steps << checkoutEvent() }
    }
    LocalDateTime at = start
    ws.events = []
    steps.each { List e -> (ws.events as List) << [at, e]; at = at.plusSeconds(dwell(rE, e)) }
    ws
}
def visitTime = { LocalDateTime from, LocalDateTime to ->   // between two Web orders, more by day than by night
    long span = ChronoUnit.SECONDS.between(from, to)
    LocalDateTime at = to
    for (int k = 0; k < 20; k++) {
        at = from.plusSeconds((long) (rV.nextDouble() * span))
        if (rV.nextInt(10) < HOUR_WEIGHT[at.hour]) break
    }
    at
}
Map sessionSink = openSink('WebSessions', ['SessionID', 'CustomerID', 'Device', 'Country', 'Referrer', 'LandingPage', 'StartedAt', 'EndedAt'], !CH)
Map eventSink = openSink('WebEvents', ['EventID', 'SessionID', 'EventTime', 'ReceivedAt', 'EventType', 'Page', 'ProductID', 'CategoryID', 'Quantity',
                                       'SearchTerm', 'OrderID', 'Browser', 'OS', 'ScreenWidth', 'Language', 'LoadMs', 'ScrollPercent'], !CH)
long webSessions = 0, webEvents = 0, plantedLateEvents = 0
Map<String, Long> funnel = [product: 0L, cart: 0L, checkout: 0L, purchase: 0L]     // sessions that got that far
def emitSession = { Map ws ->
    List<List> events = ws.events as List<List>
    int n = events.size()
    webSessions++
    LocalDateTime first = events[0][0] as LocalDateTime, end = events[-1][0] as LocalDateTime
    put(sessionSink, [webSessions as int, ws.customer, ws.device, ws.country, ws.referrer, (events[0][1] as List)[1], Timestamp.valueOf(first), Timestamp.valueOf(end)])
    int lateFrom = ws.device == 'Mobile' && n >= 3 && rE.nextInt(100) < 3 ? between(rE, 1, n - 1) : n
    LocalDateTime lateAt = end.plusMinutes(between(rE, 2, 30)).plusSeconds(rE.nextInt(60))
    plantedLateEvents += n - lateFrom
    Set<String> types = new HashSet<>()
    events.eachWithIndex { List te, int i ->
        LocalDateTime at = te[0] as LocalDateTime
        List e = te[1] as List
        String type = e[0] as String
        types << type
        List<Integer> ms = LOAD_MS[ws.device as String]
        Integer load = type in PAGES_LOADED ? between(rE, ms[0], ms[1]) * (rE.nextInt(50) == 0 ? 4 : 1) : null
        Integer scroll = type == 'page_view' || type == 'product_view' ? between(rE, 0, 10) * 10 : null
        webEvents++
        put(eventSink, [webEvents, webSessions as int, Timestamp.valueOf(at), Timestamp.valueOf(i >= lateFrom ? lateAt : at.plusSeconds(rE.nextInt(3))),
                        type, e[1], e[2], e[3], e[4], e[5], e[6], ws.browser, ws.os, ws.width, ws.language, load, scroll])
    }
    if ('product_view' in types) funnel.product++
    if ('add_to_cart' in types) funnel.cart++
    if ('checkout' in types) funnel.checkout++
    if ('purchase' in types) funnel.purchase++
}
// The Web orders as they stream in, by CreatedAt, with their lines; each order's sessions are made and written when the
// next order begins.
LocalDateTime prevPlaced = null, webPlaced = null
Integer webOrder = null
String webCustomer = null
List<List> webLines = []
def endWebOrder = {
    if (webOrder == null) return
    LocalDateTime from = prevPlaced ?: webPlaced.minusDays(2)
    List<Map> group = []
    int others = between(rV, 0, 2 * (WEB_SESSIONS_PER_WEB_ORDER - 1))
    for (int k = 0; k < others; k++) group << browsingSession(visitTime(from, webPlaced))
    group << buyingSession(webCustomer, webOrder, webPlaced, webLines)
    group.sort { (it.events as List<List>)[0][0] as LocalDateTime }
    group.each { emitSession(it) }
    prevPlaced = webPlaced
    webLines = []
}
eachRowStreamed("""SELECT o."OrderID" AS "OrderID", o."CustomerID" AS "CustomerID", ${CH ? 'toString(o."CreatedAt")' : 'o."CreatedAt"'} AS "CreatedAt",
                          d."ProductID" AS "ProductID", d."Quantity" AS "Quantity"
                   FROM ${S('Orders')} o JOIN ${S('Order Details')} d ON d."OrderID" = o."OrderID"
                   WHERE o."Channel" = 'Web'
                   ORDER BY o."CreatedAt", o."OrderID", d."ProductID" """.toString()) { r ->
    int orderId = r.OrderID as int
    if (webOrder != orderId) { endWebOrder(); webOrder = orderId; webCustomer = r.CustomerID as String; webPlaced = moment(r.CreatedAt) }
    webLines << [r.ProductID as int, r.Quantity as int]
}
endWebOrder()
closeSink(sessionSink)
closeSink(eventSink)
// For the checks: each session's cart, product by product, and the session of each purchase.
String WEB_CART = """SELECT "SessionID", "ProductID", SUM(CASE WHEN "EventType" = 'add_to_cart' THEN "Quantity" ELSE -"Quantity" END) AS net
                     FROM ${T('WebEvents')} WHERE "EventType" IN ('add_to_cart', 'remove_from_cart') GROUP BY "SessionID", "ProductID" """.toString()
String WEB_BUYS = """SELECT "SessionID", "OrderID" FROM ${T('WebEvents')} WHERE "EventType" = 'purchase'""".toString()

// ── 7. support tickets and product reviews (D) ───────────────────────────────────────────────
// Customer service follows what happened to the orders:
//   Warm delivery     70% of the orders on a van trip whose readings went above 8.0 °C (section 5), within 36 hours of
//                     the delivery, about a chilled product of the order. Some customers complain without cause: 0.5%
//                     of the orders on the other trips. The install log gives the share that match a breach.
//   Late delivery     30% of the orders shipped after their RequiredDate, between the day after it and the ship day;
//                     50% of the orders whose ship date was never recorded (the Speedy Express outage).
//   Return            90% of the Return movements, 1–4 days before the movement, about its product; closed that day.
//   Refund            40% of the refunds paid 7 days or more after their return ("where is our refund?"), closed on the
//                     day the refund was paid (section 4).
//   Invoice           4% of the invoices (10% of the unpaid ones), 2–30 days after the invoice.
//   Product question  2% of the orders, 1–14 days before the order, about its first product, with no order.
// Nothing is opened after the Company's last day; a ticket still open then has no ClosedAt (Status Open, or Pending
// when older than 3 days). Tickets are numbered in the order they were opened. Subject and body come from the templates
// below and name the real product, order, invoice and dates.
// Reviews: 3% of the shipped order lines, the first time a customer buys that product (one review per customer and
// product), 2–45 days after the goods arrived: the van's delivery where there was one, else the courier's confirmed day,
// else 3 days after shipping. Nothing is reviewed after the Company's last day. A chilled product that came on a warm
// van gets 1–2 stars, a returned one 1–3, the others mostly 4–5. Reviews are numbered by date.
Random rK = rnd('SupportTickets'), rQ = rnd('ProductReviews')
LocalDateTime COMPANY_END = LAST_DAY.plusDays(1).atStartOfDay()
String AFTER_LAST_DAY = tsLiteral("${LAST_DAY.plusDays(1)} 00:00:00".toString())   // for the checks
DateTimeFormatter TEXT_DAY = DateTimeFormatter.ofPattern('d MMMM yyyy', Locale.ENGLISH)
Map<String, Map<String, Integer>> PRIORITY = ['Warm delivery': [High: 60, Urgent: 40], 'Late delivery': [Normal: 50, High: 50], 'Return': [Normal: 80, High: 20],
                                              'Refund': [Normal: 60, High: 40], 'Invoice': [Low: 50, Normal: 50], 'Product question': [Low: 80, Normal: 20]]
Map<String, Integer> CHANNELS = [Email: 45, Phone: 30, Web: 20, Chat: 5]
List<String> RETURN_REASONS = ['The packaging was damaged.', 'The best-before date was too short.', 'We received the wrong item.',
                               'The quality was not what we expected.', 'We ordered too many by mistake.']
Map<String, List<String>> SUBJECTS = [
    'Warm delivery'   : ['Warm delivery: {product} on order {order}', 'Chilled goods arrived warm (order {order})', 'Temperature problem with the delivery of {date}'],
    'Late delivery'   : ['Order {order} has not arrived', 'Late delivery: order {order}', 'Where is order {order}?'],
    'Return'          : ['Return request: {product} (order {order})', 'We would like to return {qty} x {product}', 'Problem with order {order}'],
    'Refund'          : ['Refund for order {order} not received', 'Where is our refund? (order {order})'],
    'Invoice'         : ['Question about invoice {invoice}', 'Invoice {invoice}: amount', 'Copy of invoice {invoice}, please'],
    'Product question': ['Question about {product}', '{product}: pack sizes', '{product}: allergens and shelf life']]
Map<String, List<String>> BODIES = [
    'Warm delivery'   : ['Our delivery of {date} (order {order}) arrived warm. We cannot sell the {product} like this. Please tell us how you will replace it.',
                         'Hello, the {product} from order {order} came in above temperature on {date}. The boxes were wet and the cold packs had melted. We have kept the goods aside for inspection.',
                         'We received order {order} on {date} and the chilled items, the {product} among them, felt warm. Can you check the temperature log of the van?'],
    'Late delivery'   : ['Order {order} was due on {date} and we still have not received it. Please give us a delivery date.',
                         'We needed order {order} by {date} for our customers. Can you tell us where it is?',
                         'The tracking of order {order} shows nothing new since it was confirmed. It was due on {date}.'],
    'Return'          : ['We would like to return {qty} x {product} from order {order}. {reason} Please send us a return label.',
                         'Hello, {qty} units of {product} in order {order} cannot be sold. {reason} Can we send them back for a credit?'],
    'Refund'          : ['We returned {product} from order {order} on {date} but have not seen the refund yet. Can you confirm when it will be paid?',
                         'Our return of {date} for order {order} was accepted, but the credit is still missing from our account.'],
    'Invoice'         : ['Could you send us a copy of invoice {invoice} for order {order}? We cannot find it.',
                         'Invoice {invoice} of {date} shows {amount} in total; we expected a lower delivery charge. Can you check it?',
                         'Please confirm the payment terms of invoice {invoice} (order {order}, {date}).'],
    'Product question': ['Before we order, can you tell us the shelf life of {product}?', 'Do you have {product} in larger packs for catering?',
                         'Which of the common allergens are in {product}? Our customers ask us.']]
Map<Integer, List<String>> REVIEW_TITLES = [5: ['Excellent', 'Our customers love it', 'Always reliable', 'Top quality'], 4: ['Very good', 'Good value', 'Would order again'],
                                            3: ['Fine', 'Average', 'Does the job'], 2: ['Disappointing', 'Not as described', 'Quality has dropped'], 1: ['Poor', 'Not again']]
Map<Integer, List<String>> REVIEW_BODIES = [
    5: ['Excellent {product}; it sells well in our shop.', 'Consistent quality with every delivery. {product}: a regular on our shelves.'],
    4: ['Good {noun} at a fair price, delivered on time.', 'We like the {product}; the packaging could be better.'],
    3: ['{product}: fine, nothing special.', 'An average {noun}. Our customers are neither excited nor unhappy.'],
    2: ['Below what we expected from {product}.', 'The last batch of {product} was not as good as before.'],
    1: ['Poor quality {product}; we will not order it again.', 'Very disappointed with the {product}.']]
List<String> WARM_TITLES = ['Arrived warm', 'Cold chain problem'], RETURN_TITLES = ['Had to return part of it', 'Not what we ordered']
List<String> WARM_BODIES = ['Our delivery of {date} arrived warm and the {product} had to be thrown away.', 'The {product} arrived warm ({date}). We cannot take that risk.']
List<String> RETURN_BODIES = ['We sent part of the {product} back; the rest was acceptable.', 'Some of the {product} went back to the supplier. Mixed experience.']
Map<String, Integer> RATINGS = ['5': 42, '4': 31, '3': 14, '2': 8, '1': 5]
def fill = { String template, Map v -> template.replaceAll(/\{(\w+)\}/) { String all, String key -> String.valueOf(v[key]) } }
def timeOn = { LocalDate d, int fromHour, int toHour -> d.atTime(between(rK, fromHour, toHour - 1), rK.nextInt(60), rK.nextInt(60)) }
List<List> tickets = []         // [OpenedAt, ClosedAt, CustomerID, OrderID, ProductID, Topic, Priority, Channel, facts for the text]
def ticket = { LocalDateTime opened, LocalDateTime closed, String customer, Integer order, Integer product, String topic, Map facts ->
    if (!opened.isBefore(COMPANY_END)) return
    tickets << [opened, closed.isBefore(COMPANY_END) ? closed : null, customer, order, product, topic, weighted(rK, PRIORITY[topic]), weighted(rK, CHANNELS), facts]
}
// Warm deliveries: every order on a van trip, with the trip's delivery, whether its readings went above 8.0 °C, and
// its first chilled product.
Set<Integer> warmOrders = new HashSet<>()
eachRowStreamed("""SELECT x."OrderID" AS "OrderID", o."CustomerID" AS "CustomerID", ${CH ? 'toString(t."DeliveredAt")' : 't."DeliveredAt"'} AS "DeliveredAt",
                          CASE WHEN t."TripID" IN (SELECT "TripID" FROM ${T('SensorReadings')} WHERE "TemperatureC" > 8 AND "TripID" IS NOT NULL) THEN 1 ELSE 0 END AS "Warm",
                          c.chilled AS "Chilled"
                   FROM ${T('TripOrders')} x JOIN ${T('DeliveryTrips')} t ON t."TripID" = x."TripID" JOIN ${S('Orders')} o ON o."OrderID" = x."OrderID"
                   JOIN (SELECT d."OrderID" AS "OrderID", MIN(d."ProductID") AS chilled FROM ${S('Order Details')} d JOIN ${S('Products')} p ON p."ProductID" = d."ProductID"
                         WHERE p."CategoryID" IN (4, 6, 8) GROUP BY d."OrderID") c ON c."OrderID" = x."OrderID"
                   ORDER BY x."OrderID" """.toString()) { r ->
    boolean warm = (r.Warm as int) == 1
    if (warm) warmOrders << (r.OrderID as Integer)
    if (rK.nextInt(1000) < (warm ? 700 : 5)) {
        LocalDateTime delivered = moment(r.DeliveredAt)
        LocalDateTime opened = delivered.plusMinutes(between(rK, 30, 36 * 60))
        ticket(opened, opened.plusHours(between(rK, 4, 72)), r.CustomerID as String, r.OrderID as Integer, r.Chilled as Integer, 'Warm delivery',
               [day: delivered.toLocalDate(), onBreach: warm])
    }
}
// Returns, and the refunds that took long.
Set<String> returnedLines = new HashSet<>()
eachRowStreamed("""SELECT m."MovementID" AS "MovementID", m."OrderID" AS "OrderID", m."ProductID" AS "ProductID", ${dateCol('m', 'MovementDate')},
                          m."Quantity" AS "Quantity", o."CustomerID" AS "CustomerID", ${CH ? 'toString(r.refund_day)' : 'r.refund_day'} AS "RefundDate"
                   FROM ${S('StockMovements')} m JOIN ${S('Orders')} o ON o."OrderID" = m."OrderID"
                   LEFT JOIN (SELECT "ReturnMovementID", MIN("PaymentDate") AS refund_day FROM ${T('Payments')} WHERE "Kind" = 'Refund' GROUP BY "ReturnMovementID") r
                     ON r."ReturnMovementID" = m."MovementID"
                   WHERE m."MovementType" = 'Return'
                   ORDER BY m."MovementID"${CH ? ' SETTINGS join_use_nulls = 1' : ''}""".toString()) { r ->
    LocalDate moved = day(r.MovementDate), refunded = day(r.RefundDate)
    String customer = r.CustomerID as String
    Integer order = r.OrderID as Integer, product = r.ProductID as Integer
    returnedLines << "${order}|${product}".toString()
    if (rK.nextInt(10) < 9) {
        LocalDateTime opened = timeOn(moved.minusDays(between(rK, 1, 4)), 8, 18)
        ticket(opened, timeOn(moved, 10, 17), customer, order, product, 'Return', [qty: r.Quantity, reason: pick(rK, RETURN_REASONS)])
    }
    int waited = refunded == null ? 0 : (int) ChronoUnit.DAYS.between(moved, refunded)
    if (waited >= 7 && rK.nextInt(10) < 4) {
        LocalDateTime opened = timeOn(moved.plusDays(between(rK, 5, waited - 1)), 8, 18)
        ticket(opened, timeOn(refunded, 9, 17), customer, order, product, 'Refund', [day: moved])
    }
}
// Late deliveries and product questions, from the orders.
eachRowStreamed("""SELECT o."OrderID" AS "OrderID", o."CustomerID" AS "CustomerID", ${dayOf('o."OrderDate"', 'OrderDay')}, ${dayOf('o."RequiredDate"', 'RequiredDay')},
                          ${dayOf('o."ShippedDate"', 'ShippedDay')}, o."Status" AS "Status", f.first_product AS "FirstProduct"
                   FROM ${S('Orders')} o JOIN (SELECT "OrderID", MIN("ProductID") AS first_product FROM ${S('Order Details')} GROUP BY "OrderID") f ON f."OrderID" = o."OrderID"
                   ORDER BY o."OrderID" """.toString()) { r ->
    LocalDate ordered = day(r.OrderDay), required = day(r.RequiredDay), shipped = day(r.ShippedDay)
    boolean shippedLate = shipped != null && shipped.isAfter(required), outage = shipped == null && r.Status == 'Shipped'
    if ((shippedLate && rK.nextInt(10) < 3) || (outage && rK.nextInt(10) < 5)) {
        LocalDate first = required.plusDays(1), last = shippedLate ? shipped : required.plusDays(6)
        LocalDateTime opened = timeOn(first.plusDays(rK.nextInt((int) ChronoUnit.DAYS.between(first, last) + 1)), 8, 18)
        LocalDateTime closed = shippedLate ? timeOn(shipped.plusDays(between(rK, 1, 3)), 9, 17) : opened.plusHours(between(rK, 2, 96))
        ticket(opened, closed, r.CustomerID as String, r.OrderID as Integer, null, 'Late delivery', [day: required])
    }
    if (rK.nextInt(100) < 2) {
        LocalDateTime opened = timeOn(ordered.minusDays(between(rK, 1, 14)), 8, 18)
        ticket(opened, opened.plusMinutes(between(rK, 30, 2 * 24 * 60)), r.CustomerID as String, null, r.FirstProduct as Integer, 'Product question', [:])
    }
}
// Invoice questions.
eachRowStreamed("""SELECT i."InvoiceID" AS "InvoiceID", i."OrderID" AS "OrderID", o."CustomerID" AS "CustomerID", ${dateCol('i', 'InvoiceDate')}, ${dateCol('i', 'PaidDate')},
                          i."Amount" + i."Freight" AS "Total"
                   FROM ${S('Invoices')} i JOIN ${S('Orders')} o ON o."OrderID" = i."OrderID"
                   ORDER BY i."InvoiceID" """.toString()) { r ->
    LocalDate invoiced = day(r.InvoiceDate)
    if (rK.nextInt(100) < (r.PaidDate == null ? 10 : 4)) {
        LocalDateTime opened = timeOn(invoiced.plusDays(between(rK, 2, 30)), 8, 18)
        ticket(opened, opened.plusHours(between(rK, 3, 7 * 24)), r.CustomerID as String, r.OrderID as Integer, null, 'Invoice',
               [invoice: r.InvoiceID, total: (r.Total as BigDecimal).setScale(2, RoundingMode.HALF_UP).toPlainString(), day: invoiced])
    }
}
tickets.sort { List a, List b -> (a[0] as LocalDateTime) <=> (b[0] as LocalDateTime) }      // stable: same time, made first comes first
Map ticketSink = openSink('SupportTickets', ['TicketID', 'CustomerID', 'OrderID', 'ProductID', 'OpenedAt', 'ClosedAt', 'Channel', 'Topic', 'Priority', 'Status', 'Subject', 'Body'])
long warmTickets = 0, warmOnBreach = 0
Map<String, Long> ticketsByTopic = new TreeMap<>()
tickets.eachWithIndex { List k, int i ->
    LocalDateTime opened = k[0] as LocalDateTime, closed = k[1] as LocalDateTime
    String topic = k[5] as String
    Map facts = k[8] as Map
    String status = closed != null ? 'Closed' : opened.isAfter(COMPANY_END.minusDays(3)) ? 'Open' : 'Pending'
    Map v = facts + [order: k[3], product: k[4] != null ? productById[k[4] as int][1] : '', date: facts.day != null ? (facts.day as LocalDate).format(TEXT_DAY) : '',
                     amount: facts.total]
    put(ticketSink, [i + 1, k[2], k[3], k[4], Timestamp.valueOf(opened), closed != null ? Timestamp.valueOf(closed) : null, k[7], topic, k[6], status,
                     fill(pick(rK, SUBJECTS[topic]) as String, v), fill(pick(rK, BODIES[topic]) as String, v)])
    ticketsByTopic[topic] = (ticketsByTopic[topic] ?: 0L) + 1
    if (topic == 'Warm delivery') { warmTickets++; if (facts.onBreach) warmOnBreach++ }
}
closeSink(ticketSink)
// Reviews, from the shipped order lines with the day the goods arrived.
List<List> reviews = []         // [ReviewDate, ProductID, CustomerID, OrderID, kind, Rating]
Set<String> reviewed = new HashSet<>()
eachRowStreamed("""SELECT o."OrderID" AS "OrderID", o."CustomerID" AS "CustomerID", d."ProductID" AS "ProductID", ${dayOf('o."ShippedDate"', 'ShippedDay')},
                          ${CH ? 'toString(v.delivered)' : 'v.delivered'} AS "VanDelivered", ${CH ? 'toString(c.confirmed)' : 'c.confirmed'} AS "Confirmed"
                   FROM ${S('Orders')} o JOIN ${S('Order Details')} d ON d."OrderID" = o."OrderID"
                   LEFT JOIN (SELECT x."OrderID" AS "OrderID", CAST(t."DeliveredAt" AS DATE) AS delivered FROM ${T('TripOrders')} x JOIN ${T('DeliveryTrips')} t ON t."TripID" = x."TripID") v
                     ON v."OrderID" = o."OrderID"
                   LEFT JOIN (SELECT "OrderID", MIN("DeliveredDate") AS confirmed FROM ${S('CourierConfirmations')} GROUP BY "OrderID") c ON c."OrderID" = o."OrderID"
                   WHERE o."ShippedDate" IS NOT NULL
                   ORDER BY o."OrderID", d."ProductID"${CH ? ' SETTINGS join_use_nulls = 1' : ''}""".toString()) { r ->
    if (rQ.nextInt(100) >= 3) return
    if (!reviewed.add("${r.CustomerID}|${r.ProductID}".toString())) return
    LocalDate shipped = day(r.ShippedDay), van = day(r.VanDelivered), confirmed = day(r.Confirmed)
    LocalDate arrived = van ?: (confirmed != null && !confirmed.isBefore(shipped) && !confirmed.isAfter(shipped.plusDays(10)) ? confirmed : shipped.plusDays(3))
    LocalDate reviewDay = arrived.plusDays(between(rQ, 2, 45))
    if (reviewDay.isAfter(LAST_DAY)) return
    int product = r.ProductID as int, order = r.OrderID as int
    String kind = order in warmOrders && (productById[product][2] as int) in [4, 6, 8] ? 'warm' : returnedLines.contains("${order}|${product}".toString()) ? 'returned' : 'normal'
    int rating = kind == 'warm' ? between(rQ, 1, 2) : kind == 'returned' ? between(rQ, 1, 3) : (weighted(rQ, RATINGS) as String).toInteger()
    reviews << [reviewDay, product, r.CustomerID as String, order, kind, rating, arrived]
}
reviews.sort { List a, List b -> (a[0] as LocalDate) <=> (b[0] as LocalDate) ?: (a[3] as int) <=> (b[3] as int) ?: (a[1] as int) <=> (b[1] as int) }
Map reviewSink = openSink('ProductReviews', ['ReviewID', 'ProductID', 'CustomerID', 'OrderID', 'ReviewDate', 'Rating', 'Title', 'Body'])
long warmReviews = 0, ratingSum = 0
reviews.eachWithIndex { List w, int i ->
    int product = w[1] as int, rating = w[5] as int
    String kind = w[4] as String
    Map v = [product: productById[product][1], noun: (productById[product][1] as String).split(' ')[-1].toLowerCase(), date: (w[6] as LocalDate).format(TEXT_DAY)]
    String title = kind == 'warm' ? pick(rQ, WARM_TITLES) : kind == 'returned' && rQ.nextBoolean() ? pick(rQ, RETURN_TITLES) : pick(rQ, REVIEW_TITLES[rating])
    String body = kind == 'warm' ? pick(rQ, WARM_BODIES) : kind == 'returned' ? pick(rQ, RETURN_BODIES) : pick(rQ, REVIEW_BODIES[rating])
    put(reviewSink, [i + 1, product, w[2], w[3], java.sql.Date.valueOf(w[0] as LocalDate), rating, title, fill(body, v)])
    if (kind == 'warm') warmReviews++
    ratingSum += rating
}
closeSink(reviewSink)

// ── 8. checks: the install fails rather than leave tables that do not agree with the Company ───
Map<String, String> GATES = [
    'every product has exactly one attributes document, in its own category':
        """SELECT (SELECT COUNT(*) FROM ${S('Products')}) - (SELECT COUNT(*) FROM ${T('ProductAttributes')} a JOIN ${S('Products')} p ON p."ProductID" = a."ProductID" AND p."CategoryID" = a."CategoryID")
                + (SELECT COUNT(*) FROM ${T('ProductAttributes')}) - (SELECT COUNT(*) FROM ${S('Products')})""",
    'one central warehouse, the first':
        """SELECT COUNT(*) FROM ${T('Warehouses')} WHERE ("Kind" = 'Central') <> ("WarehouseID" = 1)""",
    'warehouse stock adds up to Products.UnitsInStock in every warehouse, and is never negative':
        """SELECT (SELECT COUNT(*) FROM ${S('Products')})
                - (SELECT COUNT(*) FROM ${S('Products')} p JOIN (SELECT "ProductID", SUM("UnitsInStock") AS units, COUNT(*) AS n FROM ${T('WarehouseStock')} GROUP BY "ProductID") w
                   ON w."ProductID" = p."ProductID" WHERE w.units = p."UnitsInStock" AND w.n = ${WAREHOUSES})
                + (SELECT COUNT(*) FROM ${T('WarehouseStock')} WHERE "UnitsInStock" < 0)""",
    'every ledger entry balances (debits = credits) and has lines':
        """SELECT (SELECT COUNT(*) FROM (SELECT "EntryID" FROM ${T('LedgerLines')} GROUP BY "EntryID" HAVING SUM("Debit") <> SUM("Credit")) x)
                + (SELECT COUNT(*) FROM ${T('LedgerEntries')}) - (SELECT COUNT(DISTINCT "EntryID") FROM ${T('LedgerLines')})""",
    'the payments of every paid invoice add up to Amount + Freight, the last one on PaidDate':
        """SELECT (SELECT COUNT(*) FROM ${S('Invoices')} WHERE "PaidDate" IS NOT NULL)
                - (SELECT COUNT(*) FROM ${S('Invoices')} i JOIN (SELECT "InvoiceID", SUM("Amount") AS paid, MAX("PaymentDate") AS last_day FROM ${T('Payments')} WHERE "Kind" = 'Payment' GROUP BY "InvoiceID") p
                   ON p."InvoiceID" = i."InvoiceID" WHERE i."PaidDate" IS NOT NULL AND p.paid = i."Amount" + i."Freight" AND p.last_day = i."PaidDate")""",
    'an unpaid invoice is never paid in full, and no payment comes before its invoice or names another order':
        """SELECT (SELECT COUNT(*) FROM ${S('Invoices')} i JOIN (SELECT "InvoiceID", SUM("Amount") AS paid FROM ${T('Payments')} WHERE "Kind" = 'Payment' GROUP BY "InvoiceID") p
                   ON p."InvoiceID" = i."InvoiceID" WHERE i."PaidDate" IS NULL AND p.paid >= i."Amount" + i."Freight")
                + (SELECT COUNT(*) FROM ${T('Payments')} p JOIN ${S('Invoices')} i ON i."InvoiceID" = p."InvoiceID" WHERE p."PaymentDate" < i."InvoiceDate" OR p."OrderID" <> i."OrderID")""",
    'every refund is for a Return movement of its own paid order, on or after the return and the payment; no invoice is refunded more than its Amount':
        """SELECT (SELECT COUNT(*) FROM ${T('Payments')} WHERE "Kind" = 'Refund')
                - (SELECT COUNT(*) FROM ${T('Payments')} p JOIN ${S('StockMovements')} m ON m."MovementID" = p."ReturnMovementID" JOIN ${S('Invoices')} i ON i."InvoiceID" = p."InvoiceID"
                   WHERE p."Kind" = 'Refund' AND m."MovementType" = 'Return' AND m."OrderID" = p."OrderID" AND i."PaidDate" IS NOT NULL
                     AND p."PaymentDate" >= m."MovementDate" AND p."PaymentDate" >= i."PaidDate")
                + (SELECT COUNT(*) FROM (SELECT p."InvoiceID" FROM ${T('Payments')} p JOIN ${S('Invoices')} i ON i."InvoiceID" = p."InvoiceID" WHERE p."Kind" = 'Refund'
                   GROUP BY p."InvoiceID", i."Amount" HAVING SUM(p."Amount") > i."Amount") x)
                + (SELECT COUNT(*) FROM ${T('Payments')} WHERE "Kind" = 'Payment' AND "ReturnMovementID" IS NOT NULL)""",
    'receivables in the ledger = invoiced (Amount + Freight) - paid, to the cent':
        """SELECT ABS((SELECT SUM("Debit" - "Credit") FROM ${T('LedgerLines')} WHERE "AccountID" = ${RECEIVABLES})
                   - (SELECT SUM("Amount" + "Freight") FROM ${S('Invoices')}) + (SELECT SUM("Amount") FROM ${T('Payments')} WHERE "Kind" = 'Payment')) * 100""",
    'every chilled order shipped in 2024 to a country on the road map is on exactly one van trip, which left that day with its shipper for its country; OrderCount counts them':
        """SELECT ABS((SELECT COUNT(*) FROM ${S('Orders')} o WHERE ${VAN_ORDERS}) - (SELECT COUNT(*) FROM ${T('TripOrders')}))
                + (SELECT COUNT(*) FROM ${T('TripOrders')}) - (SELECT COUNT(DISTINCT "OrderID") FROM ${T('TripOrders')})
                + (SELECT COUNT(*) FROM ${T('TripOrders')})
                - (SELECT COUNT(*) FROM ${T('TripOrders')} x JOIN ${T('DeliveryTrips')} t ON t."TripID" = x."TripID" JOIN ${S('Orders')} o ON o."OrderID" = x."OrderID"
                   WHERE ${VAN_ORDERS} AND CAST(o."ShippedDate" AS DATE) = CAST(t."DepartedAt" AS DATE) AND o."ShipVia" = t."ShipperID" AND o."ShipCountry" = t."ShipCountry")
                + (SELECT COUNT(*) FROM ${T('DeliveryTrips')} t LEFT JOIN (SELECT "TripID", COUNT(*) AS n FROM ${T('TripOrders')} GROUP BY "TripID") x ON x."TripID" = t."TripID"
                   WHERE x.n IS NULL OR x.n <> t."OrderCount" OR t."OrderCount" > ${VAN_CAPACITY})""",
    'every trip is delivered after it left, on the day the courier confirmed where a confirmation came within 10 days':
        """SELECT (SELECT COUNT(*) FROM ${T('DeliveryTrips')} WHERE "DeliveredAt" <= "DepartedAt")
                + (SELECT COUNT(*) FROM ${T('TripOrders')} x JOIN ${T('DeliveryTrips')} t ON t."TripID" = x."TripID"
                   JOIN (SELECT "OrderID", MIN("DeliveredDate") AS delivered FROM ${S('CourierConfirmations')} GROUP BY "OrderID") c ON c."OrderID" = x."OrderID"
                   WHERE c.delivered >= CAST(t."DepartedAt" AS DATE) AND c.delivered <= CAST(t."DepartedAt" AS DATE) + 10 AND c.delivered <> CAST(t."DeliveredAt" AS DATE))""",
    'every trip is in a van of its own shipper, and no van is on two trips at once':
        """SELECT (SELECT COUNT(*) FROM ${T('DeliveryTrips')})
                - (SELECT COUNT(*) FROM ${T('DeliveryTrips')} t JOIN ${T('Devices')} d ON d."DeviceID" = t."DeviceID" WHERE d."Kind" = 'Van' AND d."ShipperID" = t."ShipperID")
                + (SELECT COUNT(*) FROM (SELECT "DepartedAt" AS departed,
                          COUNT(*) OVER (PARTITION BY "DeviceID" ORDER BY "DepartedAt", "TripID" ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING) AS earlier,
                          MAX("DeliveredAt") OVER (PARTITION BY "DeviceID" ORDER BY "DepartedAt", "TripID" ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING) AS busy_until
                   FROM ${T('DeliveryTrips')}) x WHERE x.earlier > 0 AND x.busy_until >= x.departed)""",
    'every Web order has exactly one purchase event, in a session of its own customer, at its CreatedAt; there are no other purchases, and only purchases name an order':
        """SELECT ABS((SELECT COUNT(*) FROM ${S('Orders')} WHERE "Channel" = 'Web') - (SELECT COUNT(*) FROM ${T('WebEvents')} WHERE "EventType" = 'purchase'))
                + (SELECT COUNT(*) FROM ${S('Orders')} WHERE "Channel" = 'Web')
                - (SELECT COUNT(DISTINCT e."OrderID") FROM ${T('WebEvents')} e JOIN ${T('WebSessions')} s ON s."SessionID" = e."SessionID" JOIN ${S('Orders')} o ON o."OrderID" = e."OrderID"
                   WHERE e."EventType" = 'purchase' AND o."Channel" = 'Web' AND s."CustomerID" = o."CustomerID" AND e."EventTime" = o."CreatedAt")
                + (SELECT COUNT(*) FROM ${T('WebEvents')} WHERE "EventType" = 'purchase') - (SELECT COUNT(DISTINCT "OrderID") FROM ${T('WebEvents')} WHERE "EventType" = 'purchase')
                + (SELECT COUNT(*) FROM (SELECT "SessionID" FROM ${T('WebEvents')} WHERE "EventType" = 'purchase' GROUP BY "SessionID" HAVING COUNT(*) > 1) x)
                + (SELECT COUNT(*) FROM ${T('WebEvents')} WHERE ("OrderID" IS NOT NULL) <> ("EventType" = 'purchase'))""",
    'in the session of each purchase the cart (added minus removed) holds exactly the order lines':
        """SELECT (SELECT COUNT(*) FROM ${S('Order Details')} d JOIN ${S('Orders')} o ON o."OrderID" = d."OrderID" WHERE o."Channel" = 'Web')
                + (SELECT COUNT(*) FROM (${WEB_CART}) c JOIN (${WEB_BUYS}) b ON b."SessionID" = c."SessionID" WHERE c.net <> 0)
                - 2 * (SELECT COUNT(*) FROM (${WEB_CART}) c JOIN (${WEB_BUYS}) b ON b."SessionID" = c."SessionID"
                       JOIN ${S('Order Details')} d ON d."OrderID" = b."OrderID" AND d."ProductID" = c."ProductID" WHERE c.net = d."Quantity")""",
    'every session starts at its first event and ends at its last; product events name a real product of its category; most sessions buy nothing':
        """SELECT (SELECT COUNT(*) FROM ${T('WebSessions')})
                - (SELECT COUNT(*) FROM ${T('WebSessions')} s JOIN (SELECT "SessionID", MIN("EventTime") AS first_at, MAX("EventTime") AS last_at FROM ${T('WebEvents')} GROUP BY "SessionID") e
                   ON e."SessionID" = s."SessionID" WHERE e.first_at = s."StartedAt" AND e.last_at = s."EndedAt")
                + (SELECT COUNT(*) FROM ${T('WebEvents')}) - (SELECT COUNT(*) FROM ${T('WebEvents')} e JOIN ${T('WebSessions')} s ON s."SessionID" = e."SessionID")
                + (SELECT COUNT(*) FROM ${T('WebEvents')} WHERE "ProductID" IS NOT NULL)
                - (SELECT COUNT(*) FROM ${T('WebEvents')} e JOIN ${S('Products')} p ON p."ProductID" = e."ProductID" AND p."CategoryID" = e."CategoryID")
                + (SELECT COUNT(*) FROM ${T('WebEvents')} WHERE ("ProductID" IS NOT NULL) <> ("EventType" IN ('product_view', 'add_to_cart', 'remove_from_cart'))
                                                            OR ("Quantity" IS NOT NULL) <> ("EventType" IN ('add_to_cart', 'remove_from_cart')))
                + CASE WHEN 2 * (SELECT COUNT(*) FROM ${T('WebEvents')} WHERE "EventType" = 'purchase') < (SELECT COUNT(*) FROM ${T('WebSessions')}) THEN 0 ELSE 1 END""",
    'events arrive within 2 seconds, except the planted late ones':
        """SELECT ABS((SELECT COUNT(*) FROM ${T('WebEvents')} WHERE ${secondsBetween('"EventTime"', '"ReceivedAt"')} > 60) - ${plantedLateEvents})
                + (SELECT COUNT(*) FROM ${T('WebEvents')} WHERE "ReceivedAt" < "EventTime"
                   OR (${secondsBetween('"EventTime"', '"ReceivedAt"')} > 2 AND ${secondsBetween('"EventTime"', '"ReceivedAt"')} <= 60))""",
    'every ticket names a real customer, an order of that customer (if any), and a product of that order or, with no order, a real product':
        """SELECT (SELECT COUNT(*) FROM ${T('SupportTickets')}) - (SELECT COUNT(*) FROM ${T('SupportTickets')} k JOIN ${S('Customers')} c ON c."CustomerID" = k."CustomerID")
                + (SELECT COUNT(*) FROM ${T('SupportTickets')} WHERE "OrderID" IS NOT NULL)
                - (SELECT COUNT(*) FROM ${T('SupportTickets')} k JOIN ${S('Orders')} o ON o."OrderID" = k."OrderID" WHERE o."CustomerID" = k."CustomerID")
                + (SELECT COUNT(*) FROM ${T('SupportTickets')} WHERE "OrderID" IS NOT NULL AND "ProductID" IS NOT NULL)
                - (SELECT COUNT(*) FROM ${T('SupportTickets')} k JOIN ${S('Order Details')} d ON d."OrderID" = k."OrderID" AND d."ProductID" = k."ProductID")
                + (SELECT COUNT(*) FROM ${T('SupportTickets')} WHERE "OrderID" IS NULL)
                - (SELECT COUNT(*) FROM ${T('SupportTickets')} k JOIN ${S('Products')} p ON p."ProductID" = k."ProductID" WHERE k."OrderID" IS NULL AND k."Topic" = 'Product question')""",
    'each ticket follows its story: warm ones after a van delivery, about a chilled product; returns before their Return movement; refunds between the return and the refund; late ones after the required date of a late order; invoice ones after the invoice':
        """SELECT (SELECT COUNT(*) FROM ${T('SupportTickets')} WHERE "Topic" <> 'Product question')
                - (SELECT COUNT(*) FROM ${T('SupportTickets')} k JOIN ${T('TripOrders')} x ON x."OrderID" = k."OrderID" JOIN ${T('DeliveryTrips')} t ON t."TripID" = x."TripID"
                   JOIN ${S('Products')} p ON p."ProductID" = k."ProductID" WHERE k."Topic" = 'Warm delivery' AND p."CategoryID" IN (4, 6, 8) AND k."OpenedAt" > t."DeliveredAt")
                - (SELECT COUNT(DISTINCT k."TicketID") FROM ${T('SupportTickets')} k JOIN ${S('StockMovements')} m ON m."OrderID" = k."OrderID" AND m."ProductID" = k."ProductID"
                   WHERE k."Topic" = 'Return' AND m."MovementType" = 'Return' AND CAST(k."OpenedAt" AS DATE) < m."MovementDate")
                - (SELECT COUNT(DISTINCT k."TicketID") FROM ${T('SupportTickets')} k JOIN ${S('StockMovements')} m ON m."OrderID" = k."OrderID" AND m."ProductID" = k."ProductID"
                   JOIN ${T('Payments')} r ON r."ReturnMovementID" = m."MovementID"
                   WHERE k."Topic" = 'Refund' AND m."MovementType" = 'Return' AND r."Kind" = 'Refund' AND CAST(k."OpenedAt" AS DATE) > m."MovementDate" AND CAST(k."OpenedAt" AS DATE) < r."PaymentDate")
                - (SELECT COUNT(*) FROM ${T('SupportTickets')} k JOIN ${S('Orders')} o ON o."OrderID" = k."OrderID"
                   WHERE k."Topic" = 'Late delivery' AND k."OpenedAt" > o."RequiredDate" AND (o."ShippedDate" > o."RequiredDate" OR (o."ShippedDate" IS NULL AND o."Status" = 'Shipped')))
                - (SELECT COUNT(*) FROM ${T('SupportTickets')} k JOIN ${S('Invoices')} i ON i."OrderID" = k."OrderID" WHERE k."Topic" = 'Invoice' AND CAST(k."OpenedAt" AS DATE) > i."InvoiceDate")""",
    'a ticket is Closed exactly when it has a ClosedAt, after it was opened; nothing is opened or closed after the last day of the Company':
        """SELECT COUNT(*) FROM ${T('SupportTickets')} WHERE ("Status" = 'Closed') <> ("ClosedAt" IS NOT NULL) OR "ClosedAt" <= "OpenedAt"
                  OR "OpenedAt" >= ${AFTER_LAST_DAY} OR "ClosedAt" >= ${AFTER_LAST_DAY}""",
    'warm tickets about a van trip whose readings went above 8.0 °C: as many as were made':
        """SELECT ABS((SELECT COUNT(*) FROM ${T('SupportTickets')} k JOIN ${T('TripOrders')} x ON x."OrderID" = k."OrderID"
                       WHERE k."Topic" = 'Warm delivery' AND x."TripID" IN (SELECT "TripID" FROM ${T('SensorReadings')} WHERE "TemperatureC" > 8 AND "TripID" IS NOT NULL)) - ${warmOnBreach})""",
    'every review is by the customer who bought the product, 2 days or more after it was shipped (and after the van delivered it, where it came by van), by the last day; one per customer and product; ratings 1 to 5':
        """SELECT (SELECT COUNT(*) FROM ${T('ProductReviews')})
                - (SELECT COUNT(*) FROM ${T('ProductReviews')} w JOIN ${S('Order Details')} d ON d."OrderID" = w."OrderID" AND d."ProductID" = w."ProductID" JOIN ${S('Orders')} o ON o."OrderID" = w."OrderID"
                   WHERE o."CustomerID" = w."CustomerID" AND o."ShippedDate" IS NOT NULL AND w."ReviewDate" >= CAST(o."ShippedDate" AS DATE) + 2
                     AND w."ReviewDate" < CAST(${AFTER_LAST_DAY} AS DATE) AND w."Rating" BETWEEN 1 AND 5)
                + (SELECT COUNT(*) FROM ${T('ProductReviews')} w JOIN ${T('TripOrders')} x ON x."OrderID" = w."OrderID" JOIN ${T('DeliveryTrips')} t ON t."TripID" = x."TripID"
                   WHERE w."ReviewDate" < CAST(t."DeliveredAt" AS DATE) + 2)
                + (SELECT COUNT(*) FROM (SELECT "CustomerID", "ProductID" FROM ${T('ProductReviews')} GROUP BY "CustomerID", "ProductID" HAVING COUNT(*) > 1) x)""",
]
GATES.each { String what, String sql ->
    long off = count(sql)
    if (off != 0) throw new IllegalStateException("Bench check failed — ${what} (off by ${off}). The Company is fine; this script has a bug.")
    log.info("  ok: {}", what)
}
// The readings, read back in one pass: regular except the planted gaps, late only where planted, above 8.0 °C only on
// the planted breach trips (a freezer never above -15.0 °C), every van reading inside its own trip.
Map<Integer, List> deviceById = devices.collectEntries { [(it[0] as Integer): it] }
Map<Integer, Trip> tripById = trips.collectEntries { [(it.id): it] }
long irregular = 0, late = 0, outOfTrip = 0, roomTooWarm = 0, unordered = 0
Set<Integer> warmTrips = new HashSet<>()
Integer lastDevice = null, lastTrip = null
LocalDateTime lastTime = null
BigDecimal WARM = dec(80, 1), FREEZER_WARM = dec(-150, 1)
eachRowStreamed("""SELECT "DeviceID" AS "DeviceID", ${CH ? 'toString("ReadingTime")' : '"ReadingTime"'} AS "ReadingTime", "TripID" AS "TripID",
                          "TemperatureC" AS "TemperatureC", ${CH ? 'toString("ReceivedAt")' : '"ReceivedAt"'} AS "ReceivedAt"
                   FROM ${T('SensorReadings')} ORDER BY "DeviceID", "ReadingTime" """.toString()) { r ->
    Integer device = r.DeviceID as Integer, tripId = r.TripID as Integer
    LocalDateTime at = moment(r.ReadingTime), received = moment(r.ReceivedAt)
    BigDecimal c = r.TemperatureC as BigDecimal
    List d = deviceById[device]
    if (device == lastDevice && !at.isAfter(lastTime)) unordered++
    if (device == lastDevice && tripId == lastTrip && ChronoUnit.MINUTES.between(lastTime, at) != (d[9] as long)) irregular++
    if (ChronoUnit.SECONDS.between(at, received) > 240) late++
    if (d[1] == 'Van') {
        Trip t = tripById[tripId]
        if (t == null || t.device != device || at.isBefore(t.departed) || at.isAfter(t.delivered)) outOfTrip++
        if (c > WARM) warmTrips << tripId
    } else {
        if (tripId != null) outOfTrip++
        if (c > (d[1] == 'Freezer' ? FREEZER_WARM : WARM)) roomTooWarm++
    }
    lastDevice = device; lastTrip = tripId; lastTime = at
}
[['readings come every ReadingMinutes, except in the planted gaps', irregular, plantedGaps],
 ['readings arrive within 4 minutes, except the planted late ones', late, plantedLate],
 ['van readings go above 8.0 °C only on the planted breach trips', (long) warmTrips.size(), plantedBreaches],
 ['every van reading is inside its own trip, no cold room reading names a trip, and no device sends two readings at once', outOfTrip + unordered, 0L],
 ['no cold room goes above its limit (a freezer -15.0 °C, a chiller 8.0 °C)', roomTooWarm, 0L]].each { List g ->
    if (g[1] != g[2]) throw new IllegalStateException("Bench check failed — ${g[0]} (found ${g[1]}, planted ${g[2]}). The Company is fine; this script has a bug.")
    log.info("  ok: {} ({})", g[0], g[1])
}

// ── 9. _dataset_info: counts and checksums (the same canonical form and checksums as the Company's) ──
// The M, L and XL checksum. The same class sits in academy-northwind-co-install.groovy and academy-verify.groovy.
@CompileStatic
class RowSum {
    static final BigInteger MOD = BigInteger.ONE.shiftLeft(256)
    final MessageDigest sha = MessageDigest.getInstance('SHA-256')
    final StringBuilder line = new StringBuilder(256)
    BigInteger sum = BigInteger.ZERO
    int count = 0
    void add(java.sql.ResultSet r, int columns) {
        line.setLength(0)
        for (int i = 1; i <= columns; i++) { if (i > 1) line.append('\t'); line.append(canon(r.getObject(i))) }
        sum = sum.add(new BigInteger(1, sha.digest(line.toString().getBytes('UTF-8'))))
        count++
    }
    String hex() { String.format('%064x', sum.mod(MOD)) }
    static String canon(Object v) {
        if (v == null) return '<NULL>'
        if (v instanceof Boolean) return ((Boolean) v) ? 'true' : 'false'
        if (v instanceof Number) { String s = new BigDecimal(v.toString()).stripTrailingZeros().toPlainString(); return s == '-0' ? '0' : s }
        if (v instanceof Timestamp) return time(((Timestamp) v).toLocalDateTime().toString())
        if (v instanceof LocalDateTime) return time(v.toString())
        if (v instanceof java.sql.Date) return ((java.sql.Date) v).toLocalDate().toString()
        if (v instanceof LocalDate) return v.toString()
        return v.toString()
    }
    static String time(String iso) { iso.replace('T', ' ').padRight(19, ':00').substring(0, 19) }
}
List<String> TABLES = ['Warehouses', 'ProductAttributes', 'WarehouseStock', 'Accounts', 'Payments', 'LedgerEntries', 'LedgerLines',
                       'Devices', 'DeliveryTrips', 'TripOrders', 'SensorReadings', 'WebSessions', 'WebEvents',
                       'SupportTickets', 'ProductReviews']
if (vendor == 'POSTGRES' && SCALE != 'S') TABLES.each { dbSql.execute("ANALYZE ${T(it)}".toString()) }
String infoDdl = "CREATE TABLE ${T('_dataset_info')} (\"Dataset\" VARCHAR(40), \"Scale\" VARCHAR(2), \"TableName\" VARCHAR(40), \"RowCount\" INTEGER, \"Checksum\" VARCHAR(64))".toString()
dbSql.execute(CH ? chDdl(infoDdl) : infoDdl)
// A table's columns for the checksum, sorted case-insensitively, as SELECT expressions. ClickHouse is asked for its
// dates, times and booleans as text (toString), which is the canonical form already.
def checksumColumns = { String table ->
    if (!CH) return dbSql.rows("SELECT column_name FROM information_schema.columns WHERE table_schema = ? AND table_name = ?".toString(), [SCHEMA, table])
                         .collect { it.column_name as String }.sort { a, b -> a.compareToIgnoreCase(b) }.collect { q(it) }
    dbSql.rows("SELECT name, type FROM system.columns WHERE database = ? AND table = ?".toString(), [SCHEMA, table])
         .sort { a, b -> (a.name as String).compareToIgnoreCase(b.name as String) }
         .collect { (it.type as String) ==~ /^(Nullable\()?(Date|Date32|DateTime|Bool)\b.*/ ? "toString(${q(it.name as String)}) AS ${q(it.name as String)}".toString() : q(it.name as String) }
}
List<List> info = []
TABLES.each { table ->
    List<String> cols = checksumColumns(table)
    String select = "SELECT ${cols.join(', ')} FROM ${T(table)}".toString()
    String hex
    int n = 0
    if (SCALE == 'S') {
        List<String> rows = []
        dbSql.eachRow(select) { r -> rows << (1..cols.size()).collect { RowSum.canon(r.getObject(it)) }.join('\t') }
        rows.sort()
        n = rows.size()
        hex = MessageDigest.getInstance('SHA-256').digest(rows.join('\n').getBytes('UTF-8')).collect { String.format('%02x', it) }.join()
    } else {
        RowSum rs = new RowSum()
        eachRowStreamed(select) { r -> rs.add(r, cols.size()) }
        n = rs.count
        hex = rs.hex()
    }
    info << [DATASET, SCALE, table, n, hex]
}
insert('_dataset_info', ['Dataset', 'Scale', 'TableName', 'RowCount', 'Checksum'], info)

log.info("=== {} built from {}: {} warehouses, {} product documents, {} payments ({} invoices paid in parts, {} unpaid with a part payment, {} refunds) ===",
         SCHEMA, SRC, warehouses.size(), products, paymentId, paidInParts, openWithPart, refunds)
log.info("=== cold chain: {} devices ({} cold rooms, {} vans), {} trips, {} readings; planted {} breaches, {} gaps, {} late readings ===",
         devices.size(), rooms.size(), devices.size() - rooms.size(), trips.size(), readings, plantedBreaches, plantedGaps, plantedLate)
log.info("=== web: {} sessions, {} events; funnel: {} with a product view, {} with a cart, {} with a checkout, {} purchases; planted {} late events ===",
         webSessions, webEvents, funnel.product, funnel.cart, funnel.checkout, funnel.purchase, plantedLateEvents)
log.info("=== tickets: {} {}; warm: {}, {} of them about a trip whose readings went above 8.0 °C ({}%); reviews: {} (average rating {}, {} about a warm delivery) ===",
         tickets.size(), ticketsByTopic, warmTickets, warmOnBreach, warmTickets ? Math.round(100.0 * warmOnBreach / warmTickets) : 0,
         reviews.size(), reviews ? String.format(Locale.ROOT, '%.2f', ratingSum / (double) reviews.size()) : '-', warmReviews)
