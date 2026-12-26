// @description Benchmark dataset: builds "Northwind Company Bench", the benchmark's own business tables, from an installed Northwind Company schema of the same scale. No lesson reads it. Set SCALE below. Idempotent — drops and recreates the schema.
// Bindings provided by GenericSeedExecutor:
//   dbSql  — groovy.sql.Sql connected to the target database
//   vendor — String (uppercase): POSTGRES, DUCKDB, CLICKHOUSE
//   log    — SLF4J Logger
//   params — Map; optional key: SCALE

import groovy.transform.CompileStatic
import java.math.BigDecimal
import java.security.MessageDigest
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// ═════════════════════════════════════════════════════════════════════════════════════════════
// SCALE — 'S', 'M', 'L' or 'XL', the same as the installed Northwind Company it is built from: northwind_co_s becomes
// northwind_co_bench_s, and so on. params.SCALE, when one is passed (bench.sh load passes it), wins over this line.
// ═════════════════════════════════════════════════════════════════════════════════════════════
String SCALE = (params?.SCALE ?: 'S').toString().toUpperCase()

// THE SIZES OF EACH SCALE. Only what is not a rate is listed here; every other volume follows the Company's own rows
// (orders, customers, products) of the same scale, so the tables grow with the scale they are built from.
Map<String, Map<String, Object>> SIZES = [
    S : [WAREHOUSES: 3],
    M : [WAREHOUSES: 4],
    L : [WAREHOUSES: 6],
    XL: [WAREHOUSES: 8],
]
// ═════════════════════════════════════════════════════════════════════════════════════════════

// ─────────────────────────────────────────────────────────────────────────────────────────────
// WHAT THIS IS
// The benchmark's own tables (bench.sh, in benchmark/ of this repo): what a food wholesaler keeps besides its orders,
// so that one benchmark can measure several kinds of work on one company's data. Built from Northwind Company, never
// on its own: every row points at real customers, orders and products of the same scale.
// NO LESSON OF LEARN SQL SERIES 1–3 READS IT: they use northwind_co_s, its warehouse and its change log. Series 3 · 30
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
//   _dataset_info       row counts and checksums, as in every academy schema
//
// KEYS AND INDEXES: primary keys only; the benchmark adds its own index sets (bench.sh --set indexes=…). NO FOREIGN KEYS.
// LOADING: S takes batched INSERTs; M, L and XL stream their rows to a CSV file and load it with COPY, as the Company does.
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
CREATE TABLE ${T('Warehouses')} ("WarehouseID" INTEGER PRIMARY KEY, "WarehouseName" VARCHAR(40) NOT NULL, "Kind" VARCHAR(10) NOT NULL, "City" VARCHAR(15) NOT NULL, "Country" VARCHAR(15) NOT NULL, "Latitude" DECIMAL(9,6) NOT NULL, "Longitude" DECIMAL(9,6) NOT NULL, "FloorAreaM2" INTEGER NOT NULL, "ColdRooms" SMALLINT NOT NULL);
CREATE TABLE ${T('ProductAttributes')} ("ProductID" INTEGER PRIMARY KEY, "CategoryID" INTEGER NOT NULL, "Attributes" VARCHAR(1000) NOT NULL);
"""
DDL.split(';').collect { it.trim() }.findAll { it }.each { dbSql.execute(CH ? chDdl(it) : it) }

// ── loading rows ────────────────────────────────────────────────────────────────────────────
// A SINK takes a table's rows one at a time, in order, and never holds more than a chunk of them (the same sink as
// academy-northwind-co-install's):
//   BULK_LOAD false (S) — batched INSERTs of 2,000 rows;
//   BULK_LOAD true (M, L, XL) — rows go to a temporary CSV file, loaded in one COPY when the sink is closed
//                               (PostgreSQL: COPY … FROM STDIN through the driver; DuckDB: COPY … FROM the file).
// ClickHouse always takes batched INSERTs, 20,000 rows at a time (each batch is one INSERT, one part on disk).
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
def flushBatch = { Map s ->
    if (s.buf) dbSql.withBatch((s.buf as List).size(), s.sql as String) { ps -> (s.buf as List).each { ps.addBatch(CH ? (it as List).collect(chValue) : it) } }
    s.buf = []
}
def openSink = { String table, List<String> cols ->
    Map s = [table: table, cols: cols, n: 0L]
    if (CSV_SINK) {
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
    if (CSV_SINK) { Writer w = s.out as Writer; w.write(row.collect(csvValue).join(',')); w.write('\n') }
    else { (s.buf as List) << row; if ((s.buf as List).size() == BATCH) flushBatch(s) }
}
def closeSink = { Map s ->
    if (CSV_SINK) {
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

// ── 2. Warehouses ────────────────────────────────────────────────────────────────────────────
// Bristol first: the central warehouse every scale has. Then the regional ones, in the order a growing wholesaler
// would open them (its biggest customer countries first); a scale takes the first WAREHOUSES of them. Positions are
// the cities' own, to six decimals; the delivery vans of the cold chain start from them.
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

// ── 4. checks: the install fails rather than leave tables that do not agree with the Company ───
Map<String, String> GATES = [
    'every product has exactly one attributes document, in its own category':
        """SELECT (SELECT COUNT(*) FROM ${S('Products')}) - (SELECT COUNT(*) FROM ${T('ProductAttributes')} a JOIN ${S('Products')} p ON p."ProductID" = a."ProductID" AND p."CategoryID" = a."CategoryID")
                + (SELECT COUNT(*) FROM ${T('ProductAttributes')}) - (SELECT COUNT(*) FROM ${S('Products')})""",
    'one central warehouse, the first':
        """SELECT COUNT(*) FROM ${T('Warehouses')} WHERE ("Kind" = 'Central') <> ("WarehouseID" = 1)""",
]
GATES.each { String what, String sql ->
    long off = count(sql)
    if (off != 0) throw new IllegalStateException("Bench check failed — ${what} (off by ${off}). The Company is fine; this script has a bug.")
    log.info("  ok: {}", what)
}

// ── 5. _dataset_info: counts and checksums (the same canonical form and checksums as the Company's) ──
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
// Reads a big table in pieces: PostgreSQL otherwise fetches every row into memory before the first one is seen.
def eachRowStreamed = { String sql, Closure c ->
    if (vendor != 'POSTGRES') { dbSql.eachRow(sql, c); return }
    def conn = dbSql.connection
    boolean autoCommit = conn.autoCommit
    conn.autoCommit = false
    try { dbSql.withStatement { it.fetchSize = 10_000 }; dbSql.eachRow(sql, c) }
    finally { dbSql.withStatement { it.fetchSize = 0 }; conn.commit(); conn.autoCommit = autoCommit }
}
List<String> TABLES = ['Warehouses', 'ProductAttributes']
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

log.info("=== {} built from {}: {} warehouses, {} product documents ===", SCHEMA, SRC, warehouses.size(), products)
