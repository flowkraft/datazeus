package datazeus.learnsql.series2._56

import datazeus.support.NorthwindCoGateSpec
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _56
 * "UPSERT & MERGE — Insert or Update in One Statement, and Loads You Can Run Twice".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the trailer and the
 * koans put in front of a learner is asserted here. The lesson's scripts, and the sections that run them:
 *
 *    bramble-products-copy                    §1 the copy: Bramble Producers' 7 products, no key
 *    import-twice-no-key                      §2 the same import twice: 11 rows for 9 products, no error
 *    add-key-import-twice                     §3 the key; the second run dies (PostgreSQL 23505)
 *    insert-on-conflict-do-nothing            §4 three runs: 2, 0, 0; 9 rows
 *    insert-on-conflict-do-update             §5 9 rows reported; 7 updated, 2 inserted
 *    price-history-upsert-same-key-twice      §6 THE TRAP: PostgreSQL 21000; DuckDB the oldest prices, no error
 *    price-history-one-row-per-product        §7 one row per product: 7 rows, all 7 = the catalogue
 *    price-history-one-row-per-product-from-zero-prices   §7 as on the card (every price 0 first), with the check: the article's whole script
 *    merge-and-drop-copy                      §8 MERGE: 9; the copy dropped
 *
 * §9 asserts the trailer's and the Short's numbers, §10 the data facts the lesson and the KOANS' comments lean on, and
 * §11 walks the koans file itself, as written, on both engines, in order, plus the compile check.
 *
 * ── THE LEARNER'S DATABASE IS LEFT AS IT WAS ────────────────────────────────────────────────────
 * The lesson writes only to its own copy, bramble_products: made by §1's script, keyed by §3's first
 * statement, every write after that between BEGIN and ROLLBACK, dropped by §8's script. Each feature here
 * makes the copy it needs and drops it in a cleanup that runs even when a check fails. The DuckDB engine is a
 * throwaway copy of the file (GateEngines); on a PostgreSQL the next spec sees exactly the data this one saw.
 * NOTE: PostgreSQL's copy of the data has no primary key on any table (DuckDB's has them); the lesson and the
 * koans add a key to their own copies, so neither depends on that difference.
 *
 * ── THE PROMISES THIS LESSON KEEPS ──────────────────────────────────────────────────────────────
 * 2·55 closed on Leo's "an import I can run twice": §1 and §4.
 */
class UpsertAndMergeSpec extends NorthwindCoGateSpec {

    // --- 1. THE COPY --------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-ask: the copy holds Bramble Producers' 7 products, the first three 13, 21, 34; no key; the catalogue untouched"() {
        given:
        def out = runE(engine, script("bramble-products-copy"))
        def keys = one(sqlFor(engine), '''SELECT COUNT(*) FROM information_schema.table_constraints
                                          WHERE table_name = 'bramble_products' AND constraint_type = 'PRIMARY KEY\'''')

        expect:
        errors(out) == []
        norm(selects(out)[0]) == norm(BRAMBLE)
        norm(selects(out)[0].take(3)) == norm([[13, "Nordic Couscous", 18.37], [21, "Classic Oat Flakes", 10.05], [34, "Highland Syrup", 48.01]])
        (keys as int) == 0
        catalogue(engine) == [80, dec(1921.04)]

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    // --- 2. THE SAME IMPORT, TWICE ------------------------------------------------------------------------------

    @Unroll
    def "[#engine] run-twice: with no key, 2 rows and 2 rows, 11 rows for 9 products, no error; 7 after the ROLLBACK"() {
        given:
        makeCopy(engine, false)
        def out = runE(engine, script("import-twice-no-key"))

        expect:
        errors(out) == []
        writes(out) == [2, 2]
        selects(out)[0].collect { it.collect { it as int } } == [[11, 9]]
        copyCount(engine) == 7

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    // --- 3. A KEY, AND A SECOND RUN THAT DIES -------------------------------------------------------------------

    @Unroll
    def "[#engine] the-key: ON CONFLICT on the copy with no key is refused; the key goes on; the second run dies on the duplicate key; 7 rows after"() {
        given:
        makeCopy(engine, false)
        def refused = runE(engine, '''INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40)
ON CONFLICT ("ProductID") DO NOTHING;''')
        def out = runE(engine, script("add-key-import-twice"))

        expect:
        refused[0].error != null
        engine != "postgres" || refused[0].state == "42P10"
        engine != "postgres" || refused[0].error.contains("there is no unique or exclusion constraint matching the ON CONFLICT specification")
        engine != "duckdb" || refused[0].error.contains("conflict target are not referenced by a UNIQUE/PRIMARY KEY CONSTRAINT or INDEX")
        out[0].error == null                                   // ADD PRIMARY KEY
        out[2].count == 2                                      // the first run
        out[3].error != null                                   // the second run
        engine != "postgres" || out[3].state == "23505"
        engine != "postgres" || out[3].error.contains('duplicate key value violates unique constraint "bramble_products_pkey"')
        engine != "duckdb" || out[3].error.toLowerCase().contains("duplicate key")
        copyCount(engine) == 7
        copyHasKey(engine)

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    // --- 4. ON CONFLICT DO NOTHING ------------------------------------------------------------------------------

    @Unroll
    def "[#engine] do-nothing: three runs report 2, 0 and 0; 9 rows, no error; 7 after the ROLLBACK"() {
        given:
        makeCopy(engine, true)
        def out = runE(engine, script("insert-on-conflict-do-nothing"))

        expect:
        errors(out) == []
        writes(out) == [2, 0, 0]
        selects(out)[0].collect { it[0] as int } == [9]
        copyCount(engine) == 7

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    // --- 5. ON CONFLICT DO UPDATE -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] do-update: 9 rows reported; the 7 at the catalogue's price +4%, 81 and 82 added; the card's last three rows"() {
        given:
        makeCopy(engine, true)
        def out = runE(engine, script("insert-on-conflict-do-update"))
        def rows = selects(out)[0]

        expect:
        errors(out) == []
        writes(out) == [9]
        norm(rows) == norm(NEW_LIST)
        norm(rows.takeRight(3)) == norm([[74, "Heritage Pesto", 28.01], [81, "Alpine Muesli", 12.4], [82, "Mountain Honey", 16.9]])
        norm(rows.take(7).collect { [it[0], it[2]] }) == norm(BRAMBLE.collect { [it[0], (it[2] * 1.04).setScale(2, java.math.RoundingMode.HALF_UP)] })
        copyCount(engine) == 7

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    // --- 6. THE TRAP: THE SAME KEY TWICE ------------------------------------------------------------------------

    @Unroll
    def "[#engine] the feed: 26 price changes for Bramble's 7 products, Nordic Couscous 5 times, June 2020 to September 2024"() {
        given:
        def r = sqlFor(engine).firstRow('''SELECT COUNT(*) AS n, COUNT(DISTINCT pc."ProductID") AS products,
                   SUM(CASE WHEN pc."ProductID" = 13 THEN 1 ELSE 0 END) AS couscous, MIN(pc."ChangedDate") AS first,
                   MAX(pc."ChangedDate") AS last
            FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID" WHERE p."SupplierID" = 3''')

        expect:
        [r.n as int, r.products as int, r.couscous as int, day(r.first), day(r.last)] == [26, 7, 5, "2020-06-09", "2024-09-09"]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-feed / on-duckdb: PostgreSQL refuses (21000, cannot affect row a second time); DuckDB updates 7 rows with each one's OLDEST price"() {
        given:
        makeCopy(engine, true)
        def out = runE(engine, script("price-history-upsert-same-key-twice"))

        expect:
        if (engine == "postgres") {
            assert out[1].state == "21000"
            assert out[1].error.contains("ON CONFLICT DO UPDATE command cannot affect row a second time")
        } else {
            assert out[1].count == 7
            assert norm(selects(out)[0]) == norm(OLDEST)
            assert norm(selects(out)[0].take(3)) == norm([[13, 14.65, 18.37], [21, 9.17, 10.05], [34, 39.33, 48.01]])
        }
        copyCount(engine) == 7

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the oldest price is each product's first NewPrice in the history: Nordic Couscous 14.65, set in 2020"() {
        given:
        def rows = sqlFor(engine).rows('''SELECT pc."ProductID", pc."NewPrice", pc."ChangedDate" FROM "PriceChanges" pc
            JOIN "Products" p ON p."ProductID" = pc."ProductID" WHERE p."SupplierID" = 3 ORDER BY pc."ProductID", pc."ChangedDate"''')
        def first = rows.groupBy { it[0] as int }.collect { id, rs -> [id, rs[0][1]] }

        expect:
        norm(first) == norm(OLDEST.collect { [it[0], it[1]] })
        day(rows.find { (it[0] as int) == 13 }[2]) == "2020-10-08"

        where:
        engine << ENGINES
    }

    // --- 7. ONE ROW PER PRODUCT ---------------------------------------------------------------------------------

    @Unroll
    def "[#engine] one-per-key: 7 rows updated, no error; all seven equal the catalogue; the card's first three"() {
        given:
        makeCopy(engine, true)
        def out = runE(engine, script("price-history-one-row-per-product"))
        def rows = selects(out)[0]

        expect:
        errors(out) == []
        writes(out) == [7]
        rows.size() == 7
        rows.every { dec(it[1]) == dec(it[2]) }
        norm(rows.take(3)) == norm([[13, 18.37, 18.37], [21, 10.05, 10.05], [34, 48.01, 48.01]])

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    // --- 8. MERGE -----------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] merge: 9 rows merged, 9 in the copy before the ROLLBACK; the DROP leaves no copy and the catalogue as it was"() {
        given:
        makeCopy(engine, true)
        def out = runE(engine, script("merge-and-drop-copy"))

        expect:
        errors(out) == []
        writes(out) == [9]
        selects(out)[0].collect { it[0] as int } == [9]
        (one(sqlFor(engine), "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'bramble_products'") as int) == 0
        catalogue(engine) == [80, dec(1921.04)]

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] MERGE and DO UPDATE leave the copy the same: the same nine rows"() {
        given:
        makeCopy(engine, true)
        def body = statements(script("merge-and-drop-copy"))[1]
        def out = runE(engine, "BEGIN;\n${body};\nSELECT * FROM bramble_products ORDER BY \"ProductID\";\nROLLBACK;".toString())

        expect:
        errors(out) == []
        norm(selects(out)[0]) == norm(NEW_LIST)

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    // --- 9. THE TRAILER -----------------------------------------------------------------------------------------

    def "the trailer's figures are the lesson's: 11 rows for 9 products, the +4% prices, 7 updated and 2 added, Couscous's five prices"() {
        given:
        def intro = new File("../../../../cli-remotion/src/videos/rb/learnsql-series2-56-upsert-and-merge/intro.tsx")

        expect:
        // the prices on the trailer's chips are NEW_LIST's, the history card values Couscous's five NewPrices
        NEW_LIST.collect { String.format("%.2f", it[2] as BigDecimal) } ==
                ["19.10", "10.45", "49.93", "10.08", "28.11", "55.16", "28.01", "12.40", "16.90"]
        HISTORY_13 == ["14.65", "15.45", "16.12", "17.03", "18.37"]
        !intro.exists() || ["19.10", "55.16", "16.90", "14.65", "17.03", "rows for 9 products", "7 updated", "2 added"].every { intro.text.contains(it) }
    }

    @Unroll
    def "[#engine] the trailer's Nordic Couscous history: 14.65, 15.45, 16.12, 17.03, 18.37"() {
        expect:
        sqlFor(engine).rows('''SELECT "NewPrice" FROM "PriceChanges" WHERE "ProductID" = 13 ORDER BY "ChangedDate"''')
                .collect { dec(it[0]).setScale(2).toPlainString() } == HISTORY_13

        where:
        engine << ENGINES
    }

    // --- 9b. THE SHORT -----------------------------------------------------------------------------------------
    // shorts/learnsql-series2-56-short-upsert, "INSERT vs UPSERT vs MERGE — What's the Difference?": one story on
    // the lesson's copy, every figure it shows or says, run with the lesson's own statements.

    @Unroll
    def "[#engine] the Short: 7 rows, Nordic Couscous at 18.37; INSERT of 81 and 82 twice with no primary key, 11 rows for 9 products, no error; UPSERT refused with no primary key, with one 9 rows (19.10) and still 9 on the second run; MERGE with no primary key, the same 9 rows, once or twice"() {
        given:
        def upsert = statements(script("insert-on-conflict-do-update"))[1]
        def merge = statements(script("merge-and-drop-copy"))[1]
        def list = 'SELECT * FROM bramble_products ORDER BY "ProductID"'
        def short56 = new File("../../../../cli-remotion/src/videos/rb/shorts/learnsql-series2-56-short-upsert/index.tsx")

        when:
        makeCopy(engine, false)
        def first = runE(engine, 'SELECT COUNT(*) FROM bramble_products;\nSELECT "UnitPrice" FROM bramble_products WHERE "ProductID" = 13;')
        def insert = runE(engine, script("import-twice-no-key"))
        def refused = runE(engine, "${upsert};".toString())
        def merged = runE(engine, "BEGIN;\n${merge};\n${merge};\n${list};\nROLLBACK;".toString())
        makeCopy(engine, true)
        def upserted = runE(engine, "BEGIN;\n${upsert};\n${list};\n${upsert};\n${list};\nROLLBACK;".toString())

        then: "the-question: the copy as it is"
        (selects(first)[0][0][0] as int) == 7
        dec(selects(first)[1][0][0]) == dec(18.37)

        and: "insert: 2 rows, 2 rows again, 11 rows for 9 products, no error"
        errors(insert) == []
        writes(insert) == [2, 2]
        selects(insert)[0].collect { it.collect { it as int } } == [[11, 9]]

        and: "upsert: refused with no primary key; with one, 9 rows (7 updated, 81 and 82 added), and the second run still 9"
        refused.size() == 1 && refused[0].error != null
        errors(upserted) == []
        writes(upserted) == [9, 9]
        norm(selects(upserted)[0]) == norm(NEW_LIST)
        norm(selects(upserted)[1]) == norm(NEW_LIST)
        dec(selects(upserted)[0][0][2]) == dec(19.10)

        and: "merge: no primary key needed, the same 9 rows, run once or twice"
        errors(merged) == []
        writes(merged) == [9, 9]
        norm(selects(merged)[0]) == norm(NEW_LIST)

        and: "the Short shows these figures"
        !short56.exists() || ['"18.37"', '"19.10"', "11 rows · 9 products · no error", "7 updated · 2 added", "run 2: still 9 rows",
                              "9 rows · no primary key needed"].every { short56.text.contains(it) }

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    // --- 10. THE DATA FACTS, AND WHAT THE KOANS STAND ON --------------------------------------------------------

    @Unroll
    def "[#engine] the lesson's data facts: supplier 3 is Bramble Producers; the catalogue ends at 80; Alpine Muesli and Mountain Honey are not in it"() {
        given:
        def db = sqlFor(engine)

        expect:
        one(db, 'SELECT "CompanyName" FROM "Suppliers" WHERE "SupplierID" = 3') == "Bramble Producers"
        (one(db, 'SELECT MAX("ProductID") FROM "Products"') as int) == 80
        (one(db, '''SELECT COUNT(*) FROM "Products" WHERE "ProductName" IN ('Alpine Muesli', 'Mountain Honey')''') as int) == 0
        (one(db, 'SELECT COUNT(*) FROM "PriceChanges"') as int) == 255

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows('SELECT "RegionID", "RegionDescription" FROM "Region" ORDER BY 1').collect { [it[0] as int, it[1]] } ==
                [[1, "Northern"], [2, "Southern"], [3, "Western"], [4, "Eastern"]]
        db.rows('SELECT "ShipperID", "CompanyName", "Phone" FROM "Shippers" ORDER BY 1').collect { [it[0] as int, it[1], it[2]] } ==
                [[1, "Speedy Express", "+44 20 7946 0101"], [2, "United Package", "+49 30 901820"],
                 [3, "Federal Shipping", "+1 206 555 0199"], [4, "Northern Freight Lines", "+46 8 505 000"]]
        (one(db, 'SELECT COUNT(*) FROM "Categories"') as int) == 8
        one(db, 'SELECT "CategoryName" FROM "Categories" WHERE "CategoryID" = 5') == "Grains/Cereals"
        one(db, 'SELECT "CategoryName" FROM "Categories" WHERE "CategoryID" = 8') == "Seafood"
        // koan 7: supplier 6's six products; 10 changes before 2023 for 5 of them; 46 has none and keeps 18.76
        db.rows('SELECT "ProductID" FROM "Products" WHERE "SupplierID" = 6 ORDER BY 1').collect { it[0] as int } == [9, 31, 40, 45, 46, 69]
        db.firstRow('''SELECT COUNT(*) AS n, COUNT(DISTINCT pc."ProductID") AS products FROM "PriceChanges" pc
                       JOIN "Products" p ON p."ProductID" = pc."ProductID"
                       WHERE p."SupplierID" = 6 AND pc."ChangedDate" < DATE '2023-01-01\'''').with { [it.n as int, it.products as int] } == [10, 5]
        dec(one(db, 'SELECT "UnitPrice" FROM "Products" WHERE "ProductID" = 46')) == dec(18.76)
        (one(db, '''SELECT COUNT(*) FROM "PriceChanges" WHERE "ProductID" = 46 AND "ChangedDate" < DATE '2023-01-01\'''') as int) == 0

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 7's comment: fed every change before 2023, PostgreSQL refuses and DuckDB keeps the oldest (Meadow Cider at 9.92)"() {
        given:
        def out = runE(engine, '''CREATE TABLE prices_copy AS SELECT "ProductID", "UnitPrice" FROM "Products" WHERE "SupplierID" = 6;
ALTER TABLE prices_copy ADD PRIMARY KEY ("ProductID");
BEGIN;
INSERT INTO prices_copy ("ProductID", "UnitPrice")
SELECT pc."ProductID", pc."NewPrice" FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID"
WHERE p."SupplierID" = 6 AND pc."ChangedDate" < DATE '2023-01-01'
ON CONFLICT ("ProductID") DO UPDATE SET "UnitPrice" = EXCLUDED."UnitPrice";
SELECT "UnitPrice" FROM prices_copy WHERE "ProductID" = 9;
ROLLBACK;''')

        expect:
        engine != "postgres" || out[3].state == "21000"
        engine != "duckdb" || dec(selects(out)[0][0][0]) == dec(9.92)

        cleanup:
        runE(engine, "DROP TABLE IF EXISTS prices_copy;")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 10's comment: a list sorted by date is still not one row per region (DuckDB lands Midlands by luck, PostgreSQL refuses)"() {
        given:
        def out = runE(engine, '''CREATE TABLE region_copy AS SELECT * FROM "Region";
ALTER TABLE region_copy ADD PRIMARY KEY ("RegionID");
BEGIN;
''' + changeOf("write the whole thing: the regions, renamed from a list of changes").setup.trim() + ''';
INSERT INTO region_copy ("RegionID", "RegionDescription")
SELECT "RegionID", "RegionDescription" FROM region_list ORDER BY "ChangedDate" DESC
ON CONFLICT ("RegionID") DO UPDATE SET "RegionDescription" = EXCLUDED."RegionDescription";
SELECT "RegionDescription" FROM region_copy WHERE "RegionID" = 5;
ROLLBACK;''')

        expect:
        engine != "postgres" || out[4].state == "21000"
        engine != "duckdb" || (errors(out) == [] && selects(out)[0][0][0] == "Midlands")

        cleanup:
        runE(engine, "DROP TABLE IF EXISTS region_copy;")

        where:
        engine << ENGINES
    }

    // --- 10b. THE ARTICLE'S OWN NOTES (keep blocks: scripts/drop-copy-if-you-stop-halfway, insert-on-conflict-do-update-where-twice) --

    private static final String IMPORT = '''INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40), (82, 'Mountain Honey', 16.90)'''

    private static final String FEED = '''SELECT pc."ProductID", p."ProductName", pc."NewPrice"
FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID"
WHERE p."SupplierID" = 3'''

    @Unroll
    def "[#engine] article: ON CONFLICT with no target, on the copy with no key — PostgreSQL inserts both times (11 rows), DuckDB refuses"() {
        given:
        makeCopy(engine, false)
        def out = runE(engine, "${IMPORT}\nON CONFLICT DO NOTHING;\n${IMPORT}\nON CONFLICT DO NOTHING;".toString())

        expect:
        engine != "postgres" || (errors(out) == [] && writes(out) == [2, 2] && copyCount(engine) == 11)
        engine != "duckdb" || (out.size() == 2 && out.every { it.error?.contains("There are no UNIQUE/PRIMARY KEY constraints that refer to this table, specify ON CONFLICT columns manually") }
                               && copyCount(engine) == 7)

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: the key added after the duplicates is refused on both engines; the 11 rows stay"() {
        given:
        makeCopy(engine, false)
        def out = runE(engine, "${IMPORT};\n${IMPORT};\n".toString() + statements(script("add-key-import-twice"))[0] + ";")

        expect:
        writes(out) == [2, 2]
        out[2].error != null
        engine != "postgres" || out[2].error.contains('could not create unique index "bramble_products_pkey"')
        engine != "duckdb" || out[2].error.contains("Data contains duplicates on indexed column(s)")
        copyCount(engine) == 11
        !copyHasKey(engine)

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: a key error stops the transaction on both engines (unlike the last lesson's mistyped column); 7 after the ROLLBACK"() {
        given:
        makeCopy(engine, true)
        def out = runE(engine, "BEGIN;\n${IMPORT};\n${IMPORT};\nSELECT COUNT(*) FROM bramble_products;\nROLLBACK;".toString())

        expect:
        out[1].count == 2
        out[2].error != null
        engine != "postgres" || out[3].error.contains("current transaction is aborted")
        engine != "duckdb" || out[3].error.contains("Current transaction is aborted (please ROLLBACK)")
        copyCount(engine) == 7

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: count only what changed — DO UPDATE with a WHERE reports 9, then 0; 9 rows; 7 after the ROLLBACK"() {
        given:
        makeCopy(engine, true)
        def out = runE(engine, article("insert-on-conflict-do-update-where-twice"))

        expect:
        errors(out) == []
        writes(out) == [9, 0]
        selects(out)[0].collect { it[0] as int } == [9]
        copyCount(engine) == 7

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: the lesson's DO UPDATE, with no WHERE, run twice, reports 9 both times"() {
        given:
        makeCopy(engine, true)
        def body = statements(script("insert-on-conflict-do-update"))[1]
        def out = runE(engine, "BEGIN;\n${body};\n${body};\nROLLBACK;".toString())

        expect:
        errors(out) == []
        writes(out) == [9, 9]

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: an ORDER BY in the feed — DuckDB keeps the oldest (ASC) or lands the catalogue (DESC); PostgreSQL refuses all three"() {
        given:
        makeCopy(engine, true)
        def upsert = { String order -> runE(engine, """BEGIN;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
${FEED}${order}
ON CONFLICT ("ProductID") DO UPDATE SET "UnitPrice" = EXCLUDED."UnitPrice";
SELECT "ProductID", "UnitPrice" FROM bramble_products ORDER BY "ProductID";
ROLLBACK;""".toString()) }
        def runs = ["", "\nORDER BY pc.\"ChangedDate\"", "\nORDER BY pc.\"ChangedDate\" DESC"].collect { upsert(it) }

        expect:
        engine != "postgres" || runs.every { it[1].state == "21000" }
        engine != "duckdb" || runs.every { it[1].count == 7 }
        engine != "duckdb" || norm(selects(runs[1])[0]) == norm(OLDEST.collect { [it[0], it[1]] })
        engine != "duckdb" || norm(selects(runs[2])[0]) == norm(BRAMBLE.collect { [it[0], it[2]] })

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] one-per-key as on the card: every price set to 0 first, the one-row-per-product INSERT brings all 7 back to the catalogue's prices"() {
        given:
        makeCopy(engine, true)
        def out = runE(engine, article("price-history-one-row-per-product-from-zero-prices"))
        def rows = selects(out)[0]

        expect:
        errors(out) == []
        writes(out) == [7, 7]
        rows.size() == 7
        rows.every { dec(it[1]) == dec(it[2]) }
        copyCount(engine) == 7

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: MERGE needs no key (9 rows on the copy without one); fed the 26 changes, PostgreSQL refuses and DuckDB reports 26 and lands a mix"() {
        given:
        makeCopy(engine, false)
        def merge = statements(script("merge-and-drop-copy"))[1]
        def nokey = runE(engine, "BEGIN;\n${merge};\nSELECT COUNT(*) FROM bramble_products;\nROLLBACK;".toString())
        def keyed = runE(engine, statements(script("add-key-import-twice"))[0] + ";")
        def dup = runE(engine, """BEGIN;
MERGE INTO bramble_products AS t
USING (${FEED}) AS s
ON t."ProductID" = s."ProductID"
WHEN MATCHED THEN UPDATE SET "UnitPrice" = s."NewPrice"
WHEN NOT MATCHED THEN INSERT ("ProductID", "ProductName", "UnitPrice") VALUES (s."ProductID", s."ProductName", s."NewPrice");
SELECT "ProductID", "UnitPrice" FROM bramble_products ORDER BY "ProductID";
ROLLBACK;""".toString())

        expect:
        errors(nokey) == []
        writes(nokey) == [9]
        (selects(nokey)[0][0][0] as int) == 9
        errors(keyed) == []
        engine != "postgres" || (dup[1].state == "21000" && dup[1].error.contains("MERGE command cannot affect row a second time"))
        // the mix: 13 neither its first price (14.65) nor its last (18.37); 34 its latest; the other five their oldest
        engine != "duckdb" || (dup[1].count == 26 && norm(selects(dup)[0]) == norm([[13, 15.45], [21, 9.17], [34, 48.01], [41, 8], [47, 25.63], [68, 47.13], [74, 24.44]]))
        copyCount(engine) == 7

        cleanup:
        dropCopy(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: the DROP for a learner who stops halfway removes the copy, and runs with no copy too"() {
        given:
        makeCopy(engine, true)
        def first = runE(engine, article("drop-copy-if-you-stop-halfway"))
        def again = runE(engine, article("drop-copy-if-you-stop-halfway"))

        expect:
        errors(first) == []
        errors(again) == []
        (one(sqlFor(engine), "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'bramble_products'") as int) == 0

        where:
        engine << ENGINES
    }

    def "article: the keep blocks run the article's own scripts, and the page says what this spec measured"() {
        given:
        def mdx = new File("${S2}/56-upsert-and-merge/56-upsert-and-merge.mdx").text

        expect:
        ["drop-copy-if-you-stop-halfway", "insert-on-conflict-do-update-where-twice"].every { n ->
            mdx.contains("```sql\n" + article(n).trim() + "\n```")
        }
        mdx.contains("```sql {14-16}\n" + article("price-history-one-row-per-product-from-zero-prices").trim() + "\n```")
        ["Bramble Producers: supplier 3, 7 products.", "26 changes for Bramble's 7 products, June 2020 to September 2024.",
         "inserts both times: 11 rows", "specify ON CONFLICT columns manually", 'could not create unique index "bramble_products_pkey"',
         "Data contains duplicates on indexed column(s)", "The 11 rows stay.", "Current transaction is aborted (please ROLLBACK)",
         "the copy is back to 7 rows", "reports 9 rows both times", "The first run reports 9 rows, the second 0, and the copy holds 9 rows after both.",
         "DuckDB keeps the same oldest prices", "it lands the catalogue's prices", "PostgreSQL refuses all three",
         "MERGE command cannot affect row a second time", "DuckDB reports 26 rows and lands a mix",
         "Nordic Couscous gets 15.45", "Highland Syrup gets its latest, 48.01"].every { mdx.contains(it) }
    }

    private static String article(String name) { script(name) }

    // --- 11. THE KOAN FILE ITSELF, WALKED AS WRITTEN ------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all ten koans, in order, return exactly what they claim, and leave the data as it was"() {
        given:
        def before = fingerprint(sqlFor(engine))

        expect:
        walkKoans(engine, ANSWERS) == []
        fingerprint(sqlFor(engine)) == before

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the other right answers pass too: koan 2 with no conflict target (the copy has a key), koan 10 as MERGE"() {
        given:
        def other = new LinkedHashMap(ANSWERS)
        other["ON CONFLICT DO NOTHING: a new courier, imported twice"] = ["ON CONFLICT DO NOTHING"]
        other["write the whole thing: the regions, renamed from a list of changes"] = ['''MERGE INTO region_copy AS t
            USING (SELECT "RegionID", "RegionDescription"
                   FROM (SELECT "RegionID", "RegionDescription",
                                ROW_NUMBER() OVER (PARTITION BY "RegionID" ORDER BY "ChangedDate" DESC) AS rn
                         FROM region_list) AS l
                   WHERE rn = 1) AS s
            ON t."RegionID" = s."RegionID"
            WHEN MATCHED THEN UPDATE SET "RegionDescription" = s."RegionDescription"
            WHEN NOT MATCHED THEN INSERT VALUES (s."RegionID", s."RegionDescription")''']

        expect:
        walkKoans(engine, other) == []

        where:
        engine << ENGINES
    }

    def "the koans file compiles, the way zeus koans compiles it, against a KoanBase that has shouldChange"() {
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "UpsertAndMergeKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._56.UpsertAndMergeKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"
        koans.superclass.superclass.declaredMethods.any { it.name == "shouldChange" }

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: ten koans, its three names, four predictions, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "predict: a plain INSERT, run twice, with no key"
        titles[1] == "ON CONFLICT DO NOTHING: a new courier, imported twice"
        titles[2] == "predict: two runs of DO NOTHING, one row already there"
        titles.findAll { it.startsWith("predict:") } == [titles[0], titles[2], titles[3], titles[5]]
        changeOf(titles[9]).statement.trim() == "___"
        !koansSource().toLowerCase().contains("bramble")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 100   Col : 22") and animFill (ANSWER 6) hard-code koan 1's first blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[99] == '        counts[0] == ___'
        lines[99].indexOf("___") == 21
        PREDICTIONS["predict: a plain INSERT, run twice, with no key"].answer[0] == "6"
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static final String S2 = "../courses/learnsql/series2-intermediate"

    private static String script(String name) {
        new File("${S2}/56-upsert-and-merge/scripts/${name}.sql").text
    }

    /** Bramble Producers' 7 products as the catalogue has them. */
    private static final List BRAMBLE = [[13, "Nordic Couscous", 18.37], [21, "Classic Oat Flakes", 10.05], [34, "Highland Syrup", 48.01],
                                         [41, "Nordic Ale", 9.69], [47, "Spiced Dried Apricots", 27.03], [68, "Smoked Feta", 53.04],
                                         [74, "Heritage Pesto", 26.93]]

    /** The made-up list: the 7 at +4% (to the cent), and 81 and 82. */
    private static final List NEW_LIST = [[13, "Nordic Couscous", 19.10], [21, "Classic Oat Flakes", 10.45], [34, "Highland Syrup", 49.93],
                                          [41, "Nordic Ale", 10.08], [47, "Spiced Dried Apricots", 28.11], [68, "Smoked Feta", 55.16],
                                          [74, "Heritage Pesto", 28.01], [81, "Alpine Muesli", 12.40], [82, "Mountain Honey", 16.90]]

    /** DuckDB's answer to the trap: [product, the price it wrote (the oldest NewPrice), the catalogue's]. */
    private static final List OLDEST = [[13, 14.65, 18.37], [21, 9.17, 10.05], [34, 39.33, 48.01], [41, 8, 9.69],
                                        [47, 25.63, 27.03], [68, 47.13, 53.04], [74, 24.44, 26.93]]

    private static final List<String> HISTORY_13 = ["14.65", "15.45", "16.12", "17.03", "18.37"]

    /** The copy, as §1's script makes it, and §3's key on it when `keyed`. */
    private void makeCopy(String engine, boolean keyed) {
        dropCopy(engine)
        def s = statements(script("bramble-products-copy"))[0]
        def k = statements(script("add-key-import-twice"))[0]
        def out = runE(engine, s + ";\n" + (keyed ? k + ";" : ""))
        assert errors(out) == []
    }

    private void dropCopy(String engine) { runE(engine, "DROP TABLE IF EXISTS bramble_products;") }

    private int copyCount(String engine) { one(sqlFor(engine), "SELECT COUNT(*) FROM bramble_products") as int }

    private boolean copyHasKey(String engine) {
        (one(sqlFor(engine), '''SELECT COUNT(*) FROM information_schema.table_constraints
                                WHERE table_name = 'bramble_products' AND constraint_type = 'PRIMARY KEY\'''') as int) == 1
    }

    private List catalogue(String engine) {
        def r = sqlFor(engine).firstRow('SELECT COUNT(*) AS n, SUM("UnitPrice") AS s FROM "Products"')
        [r.n as int, dec(r.s)]
    }

    /** A script's statements, its -- comment lines left out, split on the semicolon that ends a line. */
    private static List<String> statements(String text) {
        text.readLines().findAll { !it.trim().startsWith("--") }.join("\n")
            .split(/;\s*(\n|$)/).collect { it.trim() }.findAll { it }
    }

    /**
     * EVERY STATEMENT OF `text`, RUN LITERALLY, IN ORDER, ON THE ENGINE'S ONE CONNECTION (BEGIN, the writes,
     * ROLLBACK and all), CARRYING ON AFTER AN ERROR as CloudBeaver's script run does, and a ROLLBACK after the last
     * whatever happened. Each result: [sql, rows] for a statement that returns rows, [sql, count] for one that does
     * not, [sql, error, state] for one that failed.
     */
    private List runE(String engine, String text) {
        def conn = sqlFor(engine).connection
        assert conn != null: "the gate's ${engine} Sql holds no single connection"
        def out = []
        try {
            statements(text).each { s ->
                def st = conn.createStatement()
                try {
                    if (st.execute(s)) {
                        def rs = st.resultSet
                        int n = rs.metaData.columnCount
                        def rows = []
                        while (rs.next()) rows << (1..n).collect { rs.getObject(it) }
                        out << [sql: s, rows: rows]
                    } else {
                        out << [sql: s, count: st.updateCount]
                    }
                } catch (SQLException e) {
                    out << [sql: s, error: e.message, state: e.SQLState]
                } finally {
                    st.close()
                }
            }
        } finally {
            def st = conn.createStatement()
            try { st.execute("ROLLBACK") } catch (SQLException ignored) { } finally { st.close() }
        }
        out
    }

    private static List selects(List out) { out.findAll { it.rows != null }.collect { it.rows } }

    private static List errors(List out) { out.findAll { it.error != null }.collect { it.sql.readLines()[0] + ": " + it.error } }

    /** The rows-affected counts of the INSERTs, UPDATEs and MERGEs (a WITH in front included), in order. */
    private static List<Integer> writes(List out) {
        out.findAll { it.rows == null && it.error == null && !(it.sql =~ /(?i)^(BEGIN|COMMIT|ROLLBACK|CREATE|DROP|ALTER)\b/) }.collect { it.count as int }
    }

    private static Object one(def db, String q) {
        def out = null
        db.eachRow(q) { r -> if (out == null) out = r.getObject(1) }
        out
    }

    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }

    private static Object plain(Object v) { v == null ? null : (v instanceof Number ? dec(v) : v) }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** What the koans and the lesson could change, summed: a walk must leave every figure as it found it. */
    private static List fingerprint(def db) {
        def r = db.firstRow('''SELECT (SELECT COUNT(*) FROM "Products") AS p, (SELECT SUM("UnitPrice") FROM "Products") AS ps,
                                      (SELECT COUNT(*) FROM "Region") AS rg, (SELECT COUNT(*) FROM "Shippers") AS sh,
                                      (SELECT COUNT(*) FROM "Categories") AS ca, (SELECT COUNT(*) FROM "PriceChanges") AS pc,
                                      (SELECT COUNT(*) FROM information_schema.tables
                                       WHERE table_name IN ('region_copy', 'region_list', 'shippers_copy', 'categories_copy', 'prices_copy', 'bramble_products')) AS leftovers''')
        [r.p as int, dec(r.ps), r.rg as int, r.sh as int, r.ca as int, r.pc as int, r.leftovers as int]
    }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_56/UpsertAndMergeKoans.groovy").text
    }

    private static String koanBody(String title) {
        def src = koansSource()
        int at = src.indexOf('def "' + title + '"()')
        assert at >= 0: "no koan titled '${title}' in the koans file — it was renamed or removed"
        int next = src.indexOf('\n    def "', at + 1)
        next < 0 ? src.substring(at) : src.substring(at, next)
    }

    private static String squash(String s) { s.replaceAll(/\s+/, " ").trim() }

    /** The single-quoted db.execute('…') statements of a koan's given: block (its copy and its key). */
    private static List<String> givenStatements(String title) {
        def body = koanBody(title)
        def given = body.substring(0, body.indexOf("expect:"))
        (given =~ /db\.execute\('([^'\n]*)'\)/).collect { it[1] }
    }

    /** A write koan's shouldChange(expected, '''statement''', '''check''' [, ['''setup''']]), in its parts. */
    private static Map changeOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldChange\(\s*(\[.*?\])\s*,\s*'''(.*?)'''\s*,\s*'''(.*?)'''\s*(?:,\s*\[\s*'''(.*?)'''\s*\]\s*)?\)/)
        assert m.find(): "koan '${title}' has no shouldChange(…)"
        [expected: Eval.me(m.group(1)), statement: m.group(2), check: m.group(3), setup: m.group(4)]
    }

    /** Replace each blank outside a // comment line with the next answer. */
    private static String fill(String text, List<String> answers) {
        def out = new StringBuilder()
        int k = 0
        text.split("\n", -1).eachWithIndex { line, i ->
            if (i) out << "\n"
            if (line.trim().startsWith("//")) { out << line; return }
            while (line.contains("___")) {
                assert k < answers.size(): "more blanks than answers"
                int at = line.indexOf("___")
                line = line.substring(0, at) + answers[k++] + line.substring(at + 3)
            }
            out << line
        }
        assert k == answers.size(): "${answers.size()} answers for ${k} blanks"
        out.toString()
    }

    /**
     * Walk the ten koans in order, the way @Stepwise does. Returns the koans that did not return what they
     * claim (empty = all green). A prediction runs its statements, each of which must stand in the koan's text
     * (whitespace aside), and compares its values with the answers. A write koan runs its given: statements
     * (the copy and its key), then its setup, the filled statement and its check inside one transaction, rolled
     * back, as KoanBase.shouldChange does, and drops the copy, as its cleanup: does. On DuckDB the comparison is
     * also made exactly as KoanBase makes it (Groovy ==, no normalising).
     */
    private List<String> walkKoans(String engine, Map<String, List<String>> answers) {
        def failures = []
        answers.each { title, ans ->
            def body = squash(koanBody(title))
            if (title.startsWith("predict:")) {
                def p = PREDICTIONS[title]
                p.steps.each { kind, q -> q.split("\nWHERE ").each { part -> if (!body.contains(squash(part))) failures << "${title}: not in the koan: ${squash(part)}".toString() } }
                def got = predict(engine, p.steps).collect { it instanceof Number ? dec(it).toPlainString() : String.valueOf(it) }
                if (got != ans) failures << "${title}: ${got} vs ${ans}".toString()
                if (p.answer != ans) failures << "${title}: PREDICTIONS and ANSWERS differ".toString()
                return
            }
            def c = changeOf(title)
            def given = givenStatements(title)
            def drop = "DROP TABLE IF EXISTS " + (given[0] =~ /CREATE TABLE (\w+)/).with { it.find(); it.group(1) } + ";"
            def text = given.join(";\n") + ";\nBEGIN;\n" + (c.setup ? c.setup + ";\n" : "") + fill(c.statement, ans) + ";\n" + c.check + ";"
            def out = runE(engine, text)
            runE(engine, drop)
            if (errors(out)) { failures << "${title}: ${errors(out)}".toString(); return }
            def got = selects(out).last()
            if (engine == "duckdb" && got != c.expected) failures << "${title} [KoanBase ==]: ${got} vs ${c.expected}".toString()
            if (norm(got) != norm(c.expected)) failures << "${title}: ${norm(got)} vs ${norm(c.expected)}".toString()
        }
        failures
    }

    /**
     * A prediction's statements, run in order on one connection as the koan runs them: execute runs, update gives
     * its rows-affected count, first its first cell, row its first row's cells, fails true when it is refused.
     */
    private List predict(String engine, List steps) {
        def conn = sqlFor(engine).connection
        def values = []
        try {
            steps.each { kind, q ->
                def st = conn.createStatement()
                try {
                    if (kind == "fails") { // the koan's try/catch: true when the database refuses the statement
                        boolean failed = false
                        try { st.execute(q) } catch (SQLException ignored) { failed = true }
                        values << failed
                        return
                    }
                    boolean isRs = st.execute(q)
                    if (kind == "first" || kind == "row") {
                        assert isRs: "${q} returned no rows"
                        def rs = st.resultSet
                        rs.next()
                        def cells = (1..rs.metaData.columnCount).collect { rs.getObject(it) }
                        values.addAll(kind == "first" ? [cells[0]] : cells)
                    } else if (kind == "update") {
                        values << st.updateCount
                    }
                } finally {
                    st.close()
                }
            }
        } finally {
            def st = conn.createStatement()
            try { st.execute("ROLLBACK") } catch (SQLException ignored) { } finally { st.close() }
            runE(engine, "DROP TABLE IF EXISTS region_copy;\nDROP TABLE IF EXISTS categories_copy;")
        }
        values
    }

    private static final String REGION_5 = '''INSERT INTO region_copy ("RegionID", "RegionDescription") VALUES (5, 'Central')'''

    private static final String CATEGORY_LIST = '''INSERT INTO categories_copy ("CategoryID", "CategoryName")
                      VALUES (8, 'Seafood'), (9, 'Bakery'), (10, 'Frozen Foods')
                      ON CONFLICT ("CategoryID") DO NOTHING'''

    private static final String RENAME = '''INSERT INTO categories_copy ("CategoryID", "CategoryName")
                      SELECT "CategoryID", CASE WHEN "CategoryID" = 5 THEN 'Grains & Cereals' ELSE "CategoryName" END
                      FROM "Categories"
                      ON CONFLICT ("CategoryID") DO UPDATE
                      SET "CategoryName" = EXCLUDED."CategoryName"'''

    /** The four predictions: their statements as the koans run them, and the answers. */
    private static final Map PREDICTIONS = [
            "predict: a plain INSERT, run twice, with no key"                  : [answer: ["6", "5"], steps: [
                    ["execute", 'CREATE TABLE region_copy AS SELECT * FROM "Region"'],
                    ["execute", '''INSERT INTO region_copy ("RegionID", "RegionDescription") VALUES (5, 'Central')'''],
                    ["execute", '''INSERT INTO region_copy ("RegionID", "RegionDescription") VALUES (5, 'Central')'''],
                    ["row", 'SELECT COUNT(*), COUNT(DISTINCT "RegionID") FROM region_copy']]],
            "predict: two runs of DO NOTHING, one row already there"           : [answer: ["2", "0", "10"], steps: [
                    ["execute", 'CREATE TABLE categories_copy AS SELECT "CategoryID", "CategoryName" FROM "Categories"'],
                    ["execute", 'ALTER TABLE categories_copy ADD PRIMARY KEY ("CategoryID")'],
                    ["update", CATEGORY_LIST],
                    ["update", CATEGORY_LIST],
                    ["first", 'SELECT COUNT(*) FROM categories_copy']]],
            "predict: the same INSERT twice, with a key on the copy"           : [answer: ["1", "true", "5"], steps: [
                    ["execute", 'CREATE TABLE region_copy AS SELECT * FROM "Region"'],
                    ["execute", 'ALTER TABLE region_copy ADD PRIMARY KEY ("RegionID")'],
                    ["update", REGION_5],
                    ["fails", REGION_5],
                    ["first", 'SELECT COUNT(*) FROM region_copy']]],
            "predict: the rows a DO UPDATE reports, with and without a WHERE"  : [answer: ["8", "1"], steps: [
                    ["execute", 'CREATE TABLE categories_copy AS SELECT "CategoryID", "CategoryName" FROM "Categories"'],
                    ["execute", 'ALTER TABLE categories_copy ADD PRIMARY KEY ("CategoryID")'],
                    ["execute", "BEGIN TRANSACTION"],
                    ["update", RENAME],
                    ["execute", "ROLLBACK"],
                    ["execute", "BEGIN TRANSACTION"],
                    ["update", RENAME + '\nWHERE categories_copy."CategoryName" <> EXCLUDED."CategoryName"'],
                    ["execute", "ROLLBACK"]]],
    ]

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s256-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "predict: a plain INSERT, run twice, with no key"                  : ["6", "5"],
            "ON CONFLICT DO NOTHING: a new courier, imported twice"            : ['ON CONFLICT ("ShipperID") DO NOTHING'],
            "predict: two runs of DO NOTHING, one row already there"           : ["2", "0", "10"],
            "predict: the same INSERT twice, with a key on the copy"           : ["1", "true", "5"],
            "ON CONFLICT DO UPDATE: a new phone number, and a new courier"     : ['"Phone" = EXCLUDED."Phone"'],
            "predict: the rows a DO UPDATE reports, with and without a WHERE"  : ["8", "1"],
            "one source row per key: the prices at the start of 2023"          : ['''SELECT pc."ProductID", pc."NewPrice",
                       ROW_NUMBER() OVER (PARTITION BY pc."ProductID" ORDER BY pc."ChangedDate" DESC) AS rn
                FROM "PriceChanges" pc
                JOIN "Products" p ON p."ProductID" = pc."ProductID"
                WHERE p."SupplierID" = 6 AND pc."ChangedDate" < DATE '2023-01-01\''''],
            "MERGE: the couriers' import, written as MERGE"                    : ['''WHEN MATCHED THEN UPDATE SET "Phone" = s."Phone"
            WHEN NOT MATCHED THEN INSERT ("ShipperID", "CompanyName", "Phone")
              VALUES (s."ShipperID", s."CompanyName", s."Phone")'''],
            "MERGE needs no key: the categories, imported again"               : ['''ON t."CategoryID" = s."CategoryID"
            WHEN MATCHED THEN UPDATE SET "CategoryName" = s."CategoryName"
            WHEN NOT MATCHED THEN INSERT ("CategoryID", "CategoryName")
              VALUES (s."CategoryID", s."CategoryName")'''],
            "write the whole thing: the regions, renamed from a list of changes": ['''WITH latest AS (
                SELECT "RegionID", "RegionDescription",
                       ROW_NUMBER() OVER (PARTITION BY "RegionID" ORDER BY "ChangedDate" DESC) AS rn
                FROM region_list
            )
            INSERT INTO region_copy ("RegionID", "RegionDescription")
            SELECT "RegionID", "RegionDescription" FROM latest WHERE rn = 1
            ON CONFLICT ("RegionID") DO UPDATE
            SET "RegionDescription" = EXCLUDED."RegionDescription"'''],
    ]
}
