package datazeus.learnsql.series3._00

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

import java.sql.SQLException
import java.util.regex.Pattern

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _00
 * "PIVOT & UNPIVOT — Turn Rows into a Cross-Tab Report, the Portable Way".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video's first draft (silent, 2026-12-27)
 * and its trailer put in front of a learner is asserted here; the article and the Short come after the owner's Studio
 * check and add their own sections then. The lesson's scripts, and the sections that run them:
 *
 *    orders-per-channel-and-year                                   §1 the orders are one row each: 20 rows
 *    channel-by-year                                               §2 CASE inside SUM: the grid sales asked for
 *    status-by-year-written-in-2023, the-status-values             §3 a column list written in 2023; list the values first
 *    open-null-or-zero                                             §4 an empty cell: NULL or 0
 *    status-by-year-every-status, status-by-year-duckdb-pivot,
 *    status-by-year-group-by, status-by-year-filter                §5 DuckDB's PIVOT finds the columns; it is a GROUP BY on
 *                                                                  two columns with one of them turned into column names;
 *                                                                  FILTER writes the CASE form shorter
 *    two-customers-changes, one-value-per-cell-with-max,
 *    the-latest-value-first, both-cities-in-one-cell               §6 no pivot without an aggregate; MAX is not the latest;
 *                                                                  STRING_AGG puts both cities in one cell
 *    one-order-three-dates, order-dates-union-all,
 *    order-dates-duckdb-unpivot                                    §7 columns into rows: UNION ALL keeps the NULL
 *    orders-with-no-ship-date, unpivot-row-count,
 *    unpivot-include-nulls-row-count                               §8 UNPIVOT drops 468 rows; INCLUDE NULLS keeps them
 *
 * §9 asserts the trailer's numbers.
 *
 * §10 walks the koans file, src/koans/groovy/datazeus/learnsql/series3/_00/PivotAndUnpivotKoans.groovy (2026-12-28), as
 * Series 2 · 58's spec walks its own: its comments' facts, every blank filled with its intended answer on both engines and,
 * on DuckDB, compared exactly as KoanBase compares (the three DuckDB-only koans on DuckDB, refused by PostgreSQL), its
 * CAREFUL notes, its compile, its Series 2 shape, and the video's do-koans slide.
 *
 * ── THE ENGINES DIFFER WHERE THE LESSON SAYS SO, AND NOWHERE ELSE ─────────────────────────────────────
 * PIVOT, UNPIVOT and UNPIVOT INCLUDE NULLS are DuckDB's: PostgreSQL 16 refuses all four DuckDB scripts (asserted), and
 * the video badges them "DuckDB only". Every portable script returns the same rows on both engines.
 *
 * ── THE HAND-OVER ─────────────────────────────────────────────────────────────────────────────────
 * Series 2 · 60's article ends on Leo's "Good: harder questions, and making a slow query fast."; this lesson's first
 * line opens on it (§0). The forward reference this lesson makes, 3 · 00 -> 3 · 15 "a cohort grid is a pivot", is
 * listed in curriculum.yaml's Series 3 header; it becomes a `kept:` entry in promises.yaml when 3 · 15's lesson is
 * written (HEAD's PromisesSpec reads written lessons only).
 *
 * ── NOTHING HERE CREATES ANYTHING ─────────────────────────────────────────────────────────────────
 * Every statement is a SELECT (or DuckDB's PIVOT / UNPIVOT, which read), so no transaction or rollback is needed.
 */
class PivotAndUnpivotSpec extends NorthwindCoGateSpec {

    // --- 0. THE HAND-OVER ------------------------------------------------------------------------------------------

    def "the project lesson (Series 2 · 60) hands over to this one: its article ends on Leo's harder questions and slow queries"() {
        expect:
        new File("../courses/learnsql/series2-intermediate/60-project-a-real-business-question/60-project-a-real-business-question.mdx").text
                .contains("**Good: harder questions, and making a slow query fast.**")
    }

    // --- 1. THE ORDERS ARE ONE ROW EACH -----------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-rows: one row per channel and year, 20 rows, EDI's 159 in 2020 and 184 in 2021 first"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("orders-per-channel-and-year"))) == norm(LONG_ROWS)
        LONG_ROWS.size() == 20
        LONG_ROWS.take(2) == [["EDI", 2020, 159], ["EDI", 2021, 184]]

        where:
        engine << ENGINES
    }

    // --- 2. CASE INSIDE SUM: THE GRID -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-pivot: 4 channels x 5 years; Web 159 -> 985, Sales rep 920 -> 521; totals 1001 + 2485 + 3749 + 2765 = 10000, every order"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("channel-by-year"))) == norm(GRID)
        GRID.collect { it[6] as int }.sum() == 10000
        (cellsOf(db, 'SELECT COUNT(*) FROM "Orders"')[0] as int) == 10000
        GRID.find { it[0] == "Web" }.with { [it[1], it[5]] } == [159, 985]
        GRID.find { it[0] == "Sales rep" }.with { [it[1], it[5]] } == [920, 521]
        // the grid holds exactly the 20 long rows of §1, each in the cell of its year
        GRID.collectMany { r -> (2020..2024).collect { y -> [r[0], y, r[y - 2019]] } } == LONG_ROWS
        // the fold draws the Web channel's five rows
        LONG_ROWS.findAll { it[0] == "Web" }.collect { it[2] } == [159, 323, 560, 738, 985]

        where:
        engine << ENGINES
    }

    // --- 3. A COLUMN LIST WRITTEN IN 2023 ---------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-list: Shipped and Cancelled only; 2020 1610 + 28 = 1638; 2024 2253 + 40 = 2293, not 2398: 105 orders in no column"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("status-by-year-written-in-2023"))) == norm([
                [2020, 1610, 28, 1638], [2021, 1765, 37, 1802], [2022, 1952, 30, 1982],
                [2023, 2140, 40, 2180], [2024, 2253, 40, 2398]])
        1610 + 28 == 1638
        2253 + 40 == 2293 && 2398 - 2293 == 105
        // through 2023 every order was Shipped or Cancelled: the list was complete when it was written
        (cellsOf(db, '''SELECT COUNT(*) FROM "Orders"
                        WHERE EXTRACT(YEAR FROM "OrderDate") <= 2023 AND "Status" NOT IN ('Shipped', 'Cancelled')''')[0] as int) == 0
        // the 105 are the Open orders, all placed in 2024
        norm(rowsOf(db, '''SELECT COUNT(*), MIN(EXTRACT(YEAR FROM "OrderDate")), MAX(EXTRACT(YEAR FROM "OrderDate"))
                           FROM "Orders" WHERE "Status" = 'Open\'''')) == norm([[105, 2024, 2024]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] list-first: three statuses, Cancelled 175, Open 105, Shipped 9720; 10000 in all"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("the-status-values"))) == norm([["Cancelled", 175], ["Open", 105], ["Shipped", 9720]])
        175 + 105 + 9720 == 10000

        where:
        engine << ENGINES
    }

    // --- 4. AN EMPTY CELL: NULL OR 0 --------------------------------------------------------------------------------

    @Unroll
    def "[#engine] null-or-zero: without ELSE the 2020 to 2023 Open cells are NULL, with ELSE 0 they are 0; 2024 is 105 both ways"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("open-null-or-zero"))) == norm([
                [2020, null, 0], [2021, null, 0], [2022, null, 0], [2023, null, 0], [2024, 105, 105]])

        where:
        engine << ENGINES
    }

    // --- 5. DUCKDB'S PIVOT FINDS THE COLUMNS ------------------------------------------------------------------------

    @Unroll
    def "[#engine] duckdb-pivot: the CASE form with every status, Cancelled / Open / Shipped, ELSE 0"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("status-by-year-every-status"))) == norm(EVERY_STATUS)

        where:
        engine << ENGINES
    }

    def "[duckdb] duckdb-pivot: PIVOT finds the three statuses itself, in that order, and gives the same grid cell for cell, 0 in the empty cells; USING SUM leaves them NULL"() {
        given:
        def db = sqlFor("duckdb")
        def rows = []
        List<String> cols = null
        db.eachRow(script("status-by-year-duckdb-pivot")) { r ->
            def md = r.getMetaData()
            if (cols == null) cols = (1..md.columnCount).collect { md.getColumnLabel(it) }
            rows << (1..md.columnCount).collect { r.getObject(it) }
        }

        expect:
        cols == ["Year", "Cancelled", "Open", "Shipped"]
        norm(rows) == norm(EVERY_STATUS)

        and: "Mnemosyne: USING SUM would leave the empty cells NULL, as the CASE form without ELSE"
        norm(rowsOf(db, USING_SUM_PIVOT).collect { [it[0], it[2]] }) == norm([[2020, null], [2021, null], [2022, null], [2023, null], [2024, 105]])
    }

    @Unroll
    def "[#engine] pivot-group-by: GROUP BY the year and the status gives 11 rows, one per year and status that has orders; 2023 and 2024's five: Cancelled 40, Shipped 2140; Cancelled 40, Open 105, Shipped 2253"() {
        given:
        def db = sqlFor(engine)
        def rows = norm(rowsOf(db, script("status-by-year-group-by")))

        expect:
        rows == norm(LONG_STATUS)
        rows.size() == 11
        rows.takeRight(5) == norm([[2023, "Cancelled", 40], [2023, "Shipped", 2140], [2024, "Cancelled", 40], [2024, "Open", 105], [2024, "Shipped", 2253]])

        where:
        engine << ENGINES
    }

    def "[duckdb] pivot-group-by: PIVOT's grid holds the GROUP BY's numbers, each row's count in the cell of its year and status, and 0 where no row is (2020 to 2023's Open)"() {
        given:
        def db = sqlFor("duckdb")
        def cols = ["Cancelled", "Open", "Shipped"]
        def cell = [:]
        norm(rowsOf(db, script("status-by-year-group-by"))).each { cell[[it[0], it[1]]] = it[2] }
        def grid = norm(rowsOf(db, script("status-by-year-duckdb-pivot")))

        expect: "Leo: the same five numbers, only moved; 2023 has no Open row, so its Open cell is 0"
        grid.every { r -> (0..2).every { k -> r[k + 1] == (cell[[r[0], cols[k]]] ?: plain(0)) } }
        grid.sum { r -> (1..3).count { r[it] != 0 } } == 11
        grid.find { it[0] == 2023 }[2] == 0
    }

    def "[postgres] the DuckDB-only scripts: PostgreSQL 16 refuses PIVOT, UNPIVOT and UNPIVOT INCLUDE NULLS"() {
        given:
        def db = sqlFor("postgres")

        expect:
        ["status-by-year-duckdb-pivot", "order-dates-duckdb-unpivot", "unpivot-row-count", "unpivot-include-nulls-row-count"].every {
            refused(db, script(it))
        }
    }

    @Unroll
    def "[#engine] count-filter: COUNT(*) FILTER (WHERE ...) gives the CASE form's grid cell for cell, 0 where no row passes the filter"() {
        given:
        def db = sqlFor(engine)
        def filtered = norm(rowsOf(db, script("status-by-year-filter")))

        expect: "Leo: the same grid, cell for cell"
        filtered == norm(rowsOf(db, script("status-by-year-every-status")))
        filtered == norm(EVERY_STATUS)

        where:
        engine << ENGINES
    }

    // --- 6. NO PIVOT WITHOUT AN AGGREGATE ---------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-changes: KEST3 to Rotterdam 2021-02-14, back to Amsterdam 2023-12-27; KEST4's contact Zoe Bauer 2023-06-25, then Felix Schmidt 2024-08-11"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("two-customers-changes"))) == norm([
                ["KEST3", "City", "2021-02-14", "Rotterdam"],
                ["KEST3", "City", "2023-12-27", "Amsterdam"],
                ["KEST4", "ContactName", "2023-06-25", "Zoe Bauer"],
                ["KEST4", "ContactName", "2024-08-11", "Felix Schmidt"]])
        // where KEST3 lived before 2021, as the change's OldValue says: Amsterdam, so it moved back
        (cellsOf(db, '''SELECT "OldValue" FROM "CustomerChanges" WHERE "CustomerID" = 'KEST3' AND "ChangedDate" = DATE '2021-02-14\'''')[0]) == "Amsterdam"

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] max-picks: MAX returns Rotterdam and Zoe Bauer, the alphabetically biggest; 15 attributes of a customer changed twice, MAX is the old value for 7"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("one-value-per-cell-with-max"))) == norm([["KEST3", "Rotterdam", null], ["KEST4", null, "Zoe Bauer"]])
        norm(rowsOf(db, CHANGED_TWICE)) == norm([[15, 7, 2]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-latest: the latest change first, then the pivot: Amsterdam and Felix Schmidt, what the Customers table holds today; STRING_AGG puts both cities in one cell, Rotterdam, Amsterdam"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("the-latest-value-first"))) == norm([["KEST3", "Amsterdam", null], ["KEST4", null, "Felix Schmidt"]])
        norm(rowsOf(db, '''SELECT "CustomerID", "City", "ContactName" FROM "Customers"
                           WHERE "CustomerID" IN ('KEST3', 'KEST4') ORDER BY "CustomerID"''')).with { [it[0][1], it[1][2]] } ==
                ["Amsterdam", "Felix Schmidt"]
        // both cities in one cell (the next slide, both-cities): STRING_AGG, oldest first
        norm(rowsOf(db, script("both-cities-in-one-cell"))) == norm([["KEST3", "Rotterdam, Amsterdam"]])

        where:
        engine << ENGINES
    }

    // --- 7. COLUMNS INTO ROWS ---------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] three-dates and union-all: order 7619, Open, placed 2024-01-03, required 2024-01-17, no ship date; UNION ALL gives three rows, the NULL kept"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("one-order-three-dates"))) == norm([[7619, "2024-01-03 00:00:00", "2024-01-17 00:00:00", null]])
        (cellsOf(db, 'SELECT "Status" FROM "Orders" WHERE "OrderID" = 7619')[0]) == "Open"
        norm(rowsOf(db, script("order-dates-union-all"))) == norm([
                [7619, "OrderDate", "2024-01-03 00:00:00"],
                [7619, "RequiredDate", "2024-01-17 00:00:00"],
                [7619, "ShippedDate", null]])

        where:
        engine << ENGINES
    }

    def "[duckdb] unpivot-duckdb: UNPIVOT gives order 7619 two rows; the ShippedDate row is gone"() {
        expect:
        norm(rowsOf(sqlFor("duckdb"), script("order-dates-duckdb-unpivot"))) == norm([
                [7619, "OrderDate", "2024-01-03 00:00:00"],
                [7619, "RequiredDate", "2024-01-17 00:00:00"]])
    }

    // --- 8. THE 468 -------------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-468: 10000 orders, 9532 with a ship date, so 468 without, the 105 open and the 175 cancelled among them; three dates each would be 30000 rows, and UNION ALL gives 30000"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("orders-with-no-ship-date"))) == norm([[10000, 9532]])
        10000 - 9532 == 468 && 10000 * 3 == 30000
        (cellsOf(db, UNION_ALL_COUNT)[0] as int) == 30000
        // Leo: "the 468 orders with no ship date, the open ones and the cancelled ones among them" (and 188 marked
        // Shipped with no date, which the line leaves out: "among them" claims no more than this)
        norm(rowsOf(db, NO_SHIP_DATE_BY_STATUS)) == norm([["Cancelled", 175], ["Open", 105], ["Shipped", 188]])
        175 + 105 + 188 == 468

        where:
        engine << ENGINES
    }

    def "[duckdb] the-468: UNPIVOT returns 29532 rows, 30000 - 29532 = 468; UNPIVOT INCLUDE NULLS returns 30000"() {
        given:
        def db = sqlFor("duckdb")

        expect:
        (cellsOf(db, script("unpivot-row-count"))[0] as int) == 29532
        30000 - 29532 == 468
        (cellsOf(db, script("unpivot-include-nulls-row-count"))[0] as int) == 30000
    }

    // --- 9. THE TRAILER ---------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: the 20 long rows turn into the 4 x 5 grid; Web 159 -> 985, Sales rep 920 -> 521; order 7619's ship date lost by UNPIVOT, 468 in all"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("orders-per-channel-and-year"))) == norm(LONG_ROWS)
        norm(rowsOf(db, script("channel-by-year"))).collect { it.take(6) } == norm(GRID).collect { it.take(6) }
        (cellsOf(db, 'SELECT COUNT(*) FROM "Orders" WHERE "ShippedDate" IS NULL')[0] as int) == 468

        where:
        engine << ENGINES
    }

    // --- 10. THE KOANS ----------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the koan comments' facts are true: the schema notes, and the figures each koan gives"() {
        given:
        def db = sqlFor(engine)
        def seafood2024 = '''FROM "StockMovements" m JOIN "Products" p ON p."ProductID" = m."ProductID"
                   WHERE m."MovementDate" >= DATE '2024-01-01' AND m."MovementDate" < DATE '2025-01-01' '''

        expect: "the schema notes: the tables' rows, their values, Seafood is category 8, ten products in each, every order has a courier"
        ['StockMovements': 29264, 'Orders': 10000, 'Shippers': 4, 'PriceChanges': 255, 'Products': 80, 'Categories': 8,
         'Customers': 120, 'Invoices': 9532].every { t, n -> (cellsOf(db, "SELECT COUNT(*) FROM \"${t}\"".toString())[0] as int) == n }
        norm(rowsOf(db, '''SELECT MIN(EXTRACT(YEAR FROM "MovementDate")), MAX(EXTRACT(YEAR FROM "MovementDate")) FROM "StockMovements"''')) == norm([[2020, 2024]])
        rowsOf(db, 'SELECT DISTINCT "MovementType" FROM "StockMovements" ORDER BY 1').collect { it[0] } == ["Adjustment", "Receipt", "Return", "Sale"]
        (cellsOf(db, '''SELECT MAX("Quantity") FROM "StockMovements" WHERE "MovementType" = 'Sale' ''')[0] as int) < 0
        rowsOf(db, 'SELECT DISTINCT "Segment" FROM "Customers" ORDER BY 1').collect { it[0] } == ["Restaurant", "Retail", "Wholesale"]
        (cellsOf(db, 'SELECT COUNT(*) FROM "PriceChanges" WHERE "NewPrice" * 100 <> ROUND("NewPrice" * 100)')[0] as int) == 0
        cellsOf(db, 'SELECT "CategoryName" FROM "Categories" WHERE "CategoryID" = 8')[0] == "Seafood"
        rowsOf(db, 'SELECT COUNT(*) FROM "Products" GROUP BY "CategoryID"').every { (it[0] as int) == 10 }
        (cellsOf(db, 'SELECT COUNT(*) FROM "Orders" o JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"')[0] as int) == 10000

        and: "koan 1: receipts brought 183,777 units in, in 2022"
        dec(cellsOf(db, '''SELECT SUM("Quantity") FROM "StockMovements"
                   WHERE "MovementType" = 'Receipt' AND EXTRACT(YEAR FROM "MovementDate") = 2022''')[0]) == 183777G

        and: "koan 2: three statuses, Cancelled, Open, Shipped; Speedy Express carries 7,513 orders"
        rowsOf(db, 'SELECT DISTINCT "Status" FROM "Orders" ORDER BY 1').collect { it[0] } == ["Cancelled", "Open", "Shipped"]
        (cellsOf(db, '''SELECT COUNT(*) FROM "Orders" o JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
                   WHERE s."CompanyName" = 'Speedy Express' ''')[0] as int) == 7513

        and: "koan 3: all ten Seafood products changed their price in 2022 or 2023; Stone Mussels in 2022: 40.33, 38.12, 39.4"
        (cellsOf(db, '''SELECT COUNT(DISTINCT pc."ProductID") FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID"
                   WHERE p."CategoryID" = 8 AND pc."ChangedDate" >= DATE '2022-01-01' AND pc."ChangedDate" < DATE '2024-01-01' ''')[0] as int) == 10
        rowsOf(db, '''SELECT pc."ChangedDate", pc."NewPrice" FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID"
                   WHERE p."ProductName" = 'Stone Mussels' AND EXTRACT(YEAR FROM pc."ChangedDate") = 2022 ORDER BY 1''')
                .collect { [it[0].toString(), dec(it[1])] } == [["2022-04-20", 40.33G], ["2022-08-21", 38.12G], ["2022-10-05", 39.4G]]

        and: "koan 4: Riverside Kelp had 47 stock movements in 2024, and not one return"
        norm(rowsOf(db, '''SELECT COUNT(*), SUM(CASE WHEN m."MovementType" = 'Return' THEN 1 ELSE 0 END) ''' + seafood2024 +
                ''' AND p."ProductName" = 'Riverside Kelp' ''')) == norm([[47, 0]])

        and: "koan 5: in 2024, Riverside Kelp and Spiced Mussels had no return and no adjustment; Stone Mussels 2 returns, 1 adjustment"
        rowsOf(db, '''SELECT p."ProductName" ''' + seafood2024 + ''' AND p."CategoryID" = 8 GROUP BY p."ProductName"
                   HAVING SUM(CASE WHEN m."MovementType" IN ('Return', 'Adjustment') THEN 1 ELSE 0 END) = 0 ORDER BY 1''')
                .collect { it[0] } == ["Riverside Kelp", "Spiced Mussels"]
        norm(rowsOf(db, '''SELECT SUM(CASE WHEN m."MovementType" = 'Return' THEN 1 ELSE 0 END),
                   SUM(CASE WHEN m."MovementType" = 'Adjustment' THEN 1 ELSE 0 END) ''' + seafood2024 +
                ''' AND p."ProductName" = 'Stone Mussels' ''')) == norm([[2, 1]])

        and: "koan 6: the long form has 8 rows on 2023's orders and 12 on 2024's; all 4 couriers have orders in both years"
        [2023: [8, 4], 2024: [12, 4]].every { y, n ->
            norm(rowsOf(db, """SELECT COUNT(*), COUNT(DISTINCT c) FROM (SELECT s."CompanyName" AS c, o."Status" FROM "Orders" o
                   JOIN "Shippers" s ON s."ShipperID" = o."ShipVia" WHERE EXTRACT(YEAR FROM o."OrderDate") = ${y} GROUP BY 1, 2) t""".toString())) == norm([n])
        }

        and: "koan 8: Germany has three customers in each segment; the Netherlands four restaurants, one wholesaler, no retailer"
        norm(rowsOf(db, '''SELECT "Country", "Segment", COUNT(*) FROM "Customers" WHERE "Country" IN ('Germany', 'Netherlands')
                   GROUP BY 1, 2 ORDER BY 1, 2''')) == norm([["Germany", "Restaurant", 3], ["Germany", "Retail", 3], ["Germany", "Wholesale", 3],
                                                            ["Netherlands", "Restaurant", 4], ["Netherlands", "Wholesale", 1]])

        and: "koans 9 and 10: 2,103 invoices are dated 2024 (none later), 281 of them not paid"
        norm(rowsOf(db, '''SELECT COUNT(*), COUNT(*) - COUNT("PaidDate") FROM "Invoices" WHERE "InvoiceDate" >= DATE '2024-01-01' ''')) == norm([[2103, 281]])
        cellsOf(db, 'SELECT MAX("InvoiceDate") FROM "Invoices"')[0].toString() == "2024-12-29"

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan file, as written: all ten koans, in order, return exactly what they claim (the three DuckDB-only ones on DuckDB)"() {
        expect:
        walkKoans(engine, sqlFor(engine)) == []

        where:
        engine << ENGINES
    }

    def "[postgres] the DuckDB-only koans: PostgreSQL 16 refuses koan 6's and koan 9's queries, koan 7's, and the forms the CAREFUL notes of koans 3 and 10 name"() {
        given:
        def db = sqlFor("postgres")
        def written = DUCKDB_ONLY.findAll { isPrediction(it) }.collectMany { t -> givenQueries(t) }

        expect:
        written.size() == 4
        written.every { refused(db, it) }
        refused(db, fill(checkSql(DUCKDB_ONLY[1]), ANSWERS[DUCKDB_ONLY[1]]))
        refused(db, YEAR_IN_THE_WINDOW)
        refused(db, UNPIVOT_TIMELINE)
    }

    def "[duckdb] the CAREFUL notes hold: koan 3 passes with \"Year\" in the window; INCLUDE NULLS in UNPIVOT's short form is a syntax error; UNPIVOT INCLUDE NULLS passes koan 10"() {
        given:
        def db = sqlFor("duckdb")

        expect:
        db.rows(YEAR_IN_THE_WINDOW).collect { r -> r.values().toList() } == expectedOf("the latest value first, then the pivot")
        refused(db, '''SELECT COUNT(*) FROM (UNPIVOT INCLUDE NULLS (SELECT "InvoiceID", "InvoiceDate", "PaidDate" FROM "Invoices"
                   WHERE "InvoiceDate" >= DATE '2024-01-01') ON "InvoiceDate", "PaidDate" INTO NAME "Event" VALUE "Date")''')
        db.rows(UNPIVOT_TIMELINE).collect { r -> r.values().toList() } ==
                expectedOf("write the whole thing: the invoice timeline, UNION ALL and its NULLs")
    }

    def "the koans file compiles, the way zeus koans compiles it"() {
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "PivotAndUnpivotKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series3._00.PivotAndUnpivotKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's do-koans slide: its three names first, three predictions, UNION ALL and its NULLs last"() {
        // koanChecks of the do-koans scene in learnsql-series3-00-pivot-and-unpivot/index.tsx: the first three names, as the
        // runner prints them, then "…and more, ending on UNION ALL and its NULLs".
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "equivalent: CASE inside SUM, and FILTER, the same grid"
        titles[1] == "complete: the column list, every status"
        titles[2] == "the latest value first, then the pivot"
        titles[9].startsWith("write the whole thing:") && titles[9].endsWith("UNION ALL and its NULLs")
        titles.findAll { isPrediction(it) } == [titles[3], titles[5], titles[8]]
        checkSql(titles[9]).trim() == "___"

        and: "the Series 2 shape: every other koan's query is written out around its blanks, and the file holds only its koans"
        titles.take(9).findAll { !isPrediction(it) }.every { checkSql(it).trim() != "___" }
        (koansSource() =~ /(?m)^    (def|private|protected|public|static)\b/).count == 10

        and: "the three DuckDB-only koans are marked so, in the header's list and in their own comment"
        DUCKDB_ONLY == [titles[5], titles[6], titles[8]]
        DUCKDB_ONLY.every { t -> koansSource() =~ /(?m)^ \*\s+\d+\s+${Pattern.quote(t)}\s+\(DuckDB only\)$/ }
        DUCKDB_ONLY.every { t -> koanComment(t).contains("DuckDB ONLY") }
        koansSource().contains("extends NorthwindCoKoanBase")
        koansSource().contains("SET search_path TO northwind_co_s;")
    }

    // --- DATA -------------------------------------------------------------------------------------------------------

    private static final List<List> LONG_ROWS = [
            ["EDI", 2020, 159], ["EDI", 2021, 184], ["EDI", 2022, 174], ["EDI", 2023, 218], ["EDI", 2024, 266],
            ["Phone", 2020, 400], ["Phone", 2021, 435], ["Phone", 2022, 483], ["Phone", 2023, 541], ["Phone", 2024, 626],
            ["Sales rep", 2020, 920], ["Sales rep", 2021, 860], ["Sales rep", 2022, 765], ["Sales rep", 2023, 683], ["Sales rep", 2024, 521],
            ["Web", 2020, 159], ["Web", 2021, 323], ["Web", 2022, 560], ["Web", 2023, 738], ["Web", 2024, 985]]

    private static final List<List> GRID = [
            ["EDI", 159, 184, 174, 218, 266, 1001],
            ["Phone", 400, 435, 483, 541, 626, 2485],
            ["Sales rep", 920, 860, 765, 683, 521, 3749],
            ["Web", 159, 323, 560, 738, 985, 2765]]

    private static final List<List> EVERY_STATUS = [
            [2020, 28, 0, 1610], [2021, 37, 0, 1765], [2022, 30, 0, 1952], [2023, 40, 0, 2140], [2024, 40, 105, 2253]]

    /** GROUP BY the year and the status: one row per pair that has orders (no Open row before 2024). */
    private static final List<List> LONG_STATUS = [
            [2020, "Cancelled", 28], [2020, "Shipped", 1610], [2021, "Cancelled", 37], [2021, "Shipped", 1765],
            [2022, "Cancelled", 30], [2022, "Shipped", 1952], [2023, "Cancelled", 40], [2023, "Shipped", 2140],
            [2024, "Cancelled", 40], [2024, "Open", 105], [2024, "Shipped", 2253]]

    /** How many (customer, attribute) pairs changed more than once, for how many MAX(NewValue) is not the latest
     *  NewValue, and the most changes any pair had. */
    private static final String CHANGED_TWICE = '''
        WITH c AS (
          SELECT "CustomerID", "Attribute", "NewValue",
                 ROW_NUMBER() OVER (PARTITION BY "CustomerID", "Attribute" ORDER BY "ChangedDate" DESC) AS rn,
                 COUNT(*) OVER (PARTITION BY "CustomerID", "Attribute") AS n
          FROM "CustomerChanges"
        ), p AS (
          SELECT "CustomerID", "Attribute", MAX(CASE WHEN rn = 1 THEN "NewValue" END) AS latest,
                 MAX("NewValue") AS biggest, MAX(n) AS n
          FROM c WHERE n > 1 GROUP BY "CustomerID", "Attribute"
        )
        SELECT COUNT(*), SUM(CASE WHEN latest <> biggest THEN 1 ELSE 0 END), MAX(n) FROM p'''

    private static final String USING_SUM_PIVOT = '''
        PIVOT (SELECT EXTRACT(YEAR FROM "OrderDate") AS "Year", "Status" FROM "Orders")
        ON "Status" USING SUM(1) GROUP BY "Year" ORDER BY "Year"
    '''
    private static final String NO_SHIP_DATE_BY_STATUS = '''
        SELECT "Status", COUNT(*) AS n FROM "Orders" WHERE "ShippedDate" IS NULL GROUP BY "Status" ORDER BY "Status"
    '''
    private static final String UNION_ALL_COUNT = '''
        SELECT COUNT(*) FROM (
          SELECT "OrderID", 'OrderDate' AS "Event", "OrderDate" AS "Date" FROM "Orders"
          UNION ALL
          SELECT "OrderID", 'RequiredDate', "RequiredDate" FROM "Orders"
          UNION ALL
          SELECT "OrderID", 'ShippedDate', "ShippedDate" FROM "Orders"
        ) u'''

    /** The koans PostgreSQL has no answer to: no PIVOT, no UNPIVOT. */
    private static final List<String> DUCKDB_ONLY = ["predict: the columns DuckDB's PIVOT finds",
                                                     "DuckDB's PIVOT: koan 1's grid, the short way",
                                                     "predict: UNPIVOT, INCLUDE NULLS, and the rows"]

    /** Koan 3's CAREFUL: its blank filled with "Year", the name made in the same SELECT (DuckDB takes it, PostgreSQL does not). */
    private static final String YEAR_IN_THE_WINDOW = '''
        WITH latest AS (
          SELECT p."ProductName", EXTRACT(YEAR FROM pc."ChangedDate") AS "Year", pc."NewPrice",
                 ROW_NUMBER() OVER (PARTITION BY pc."ProductID", "Year" ORDER BY pc."ChangedDate" DESC) AS rn
          FROM "PriceChanges" pc
          JOIN "Products" p ON p."ProductID" = pc."ProductID"
          WHERE p."CategoryID" = 8
        )
        SELECT "ProductName",
               MAX(CASE WHEN "Year" = 2022 THEN "NewPrice" END) AS "2022",
               MAX(CASE WHEN "Year" = 2023 THEN "NewPrice" END) AS "2023"
        FROM latest
        WHERE rn = 1 AND "Year" IN (2022, 2023)
        GROUP BY "ProductName"
        ORDER BY "ProductName"'''

    /** Koan 10's CAREFUL: on DuckDB, UNPIVOT INCLUDE NULLS gives the timeline UNION ALL gives. */
    private static final String UNPIVOT_TIMELINE = '''
        WITH timeline AS (
          SELECT * FROM (SELECT "InvoiceID", "InvoiceDate", "PaidDate" FROM "Invoices" WHERE "InvoiceDate" >= DATE '2024-01-01') i
          UNPIVOT INCLUDE NULLS ("Date" FOR "Event" IN ("InvoiceDate", "PaidDate"))
        )
        SELECT "Event", COUNT(*) AS "Rows", COUNT("Date") AS "With a date" FROM timeline GROUP BY "Event" ORDER BY "Event"'''

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order: what fills each `___` of a koan's query, or a prediction's
     *  answers ("null" for an empty cell). The kit's fill script reads them out of this text, so each is a plain string. */
    private static final Map<String, List<String>> ANSWERS = [
            "equivalent: CASE inside SUM, and FILTER, the same grid": [
                    'CASE WHEN EXTRACT(YEAR FROM "MovementDate") = 2023 THEN "Quantity" ELSE 0 END',
                    'FILTER (WHERE EXTRACT(YEAR FROM "MovementDate") = 2024)'],
            "complete: the column list, every status": ['''SUM(CASE WHEN o."Status" = 'Cancelled' THEN 1 ELSE 0 END) AS "Cancelled",
                   SUM(CASE WHEN o."Status" = 'Open' THEN 1 ELSE 0 END) AS "Open",
                   SUM(CASE WHEN o."Status" = 'Shipped' THEN 1 ELSE 0 END) AS "Shipped"'''],
            "the latest value first, then the pivot": [
                    'PARTITION BY pc."ProductID", EXTRACT(YEAR FROM pc."ChangedDate") ORDER BY pc."ChangedDate" DESC'],
            "predict: an empty cell, NULL or 0": ["null", "0", "47"],
            "an empty cell, decided: 0 where nothing happened": [
                    '''SUM(CASE WHEN m."MovementType" = 'Return' THEN 1 ELSE 0 END)''',
                    '''SUM(CASE WHEN m."MovementType" = 'Adjustment' THEN 1 ELSE 0 END)'''],
            "predict: the columns DuckDB's PIVOT finds": ["3", "4"],
            "DuckDB's PIVOT: koan 1's grid, the short way": ['"Year"', 'SUM("Quantity")'],
            "STRING_AGG: every name in its cell": [
                    '''STRING_AGG(CASE WHEN "Segment" = 'Restaurant' THEN "CompanyName" END, '; ' ORDER BY "CompanyName")''',
                    '''STRING_AGG(CASE WHEN "Segment" = 'Retail' THEN "CompanyName" END, '; ' ORDER BY "CompanyName")''',
                    '''STRING_AGG(CASE WHEN "Segment" = 'Wholesale' THEN "CompanyName" END, '; ' ORDER BY "CompanyName")'''],
            "predict: UNPIVOT, INCLUDE NULLS, and the rows": ["3925", "4206"],
            "write the whole thing: the invoice timeline, UNION ALL and its NULLs": ['''WITH timeline AS (
              SELECT "InvoiceID", 'InvoiceDate' AS "Event", "InvoiceDate" AS "Date"
              FROM "Invoices" WHERE "InvoiceDate" >= DATE '2024-01-01'
              UNION ALL
              SELECT "InvoiceID", 'PaidDate', "PaidDate"
              FROM "Invoices" WHERE "InvoiceDate" >= DATE '2024-01-01'
            )
            SELECT "Event", COUNT(*) AS "Rows", COUNT("Date") AS "With a date"
            FROM timeline
            GROUP BY "Event"
            ORDER BY "Event"'''],
    ]

    // --- HELPERS ----------------------------------------------------------------------------------------------------

    private static String script(String name) {
        new File("../courses/learnsql/series3-advanced/00-pivot-and-unpivot/scripts/${name}.sql").text
    }

    /** True when the engine refuses the query. */
    private static boolean refused(Sql db, String q) {
        try { db.rows(q); false } catch (SQLException ignored) { true }
    }

    /** The first row's cells, by position (a row map would merge two columns of the same name). */
    private static List cellsOf(Sql sql, String q) {
        List out = null
        sql.eachRow(q) { r -> if (out == null) out = (1..r.getMetaData().columnCount).collect { i -> r.getObject(i) } }
        out
    }

    /** Every row's cells, by position. */
    private static List rowsOf(Sql sql, String q) {
        List out = []
        sql.eachRow(q) { r -> out << (1..r.getMetaData().columnCount).collect { i -> r.getObject(i) } }
        out
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** Numbers by value (DuckDB's BIGINT year and PostgreSQL's NUMERIC one are the same 2020), timestamps and dates by
     *  their text to the second (CloudBeaver adds .000; the video does that through timestampAsShownInCloudBeaver). */
    private static Object plain(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        if (v instanceof java.time.LocalDateTime) return v.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        if (v instanceof java.sql.Timestamp) return v.toString().take(19)
        v.toString()
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }

    // --- THE KOANS FILE, READ AND WALKED (as Series 2 · 58's spec reads its file) -----------------------------------

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series3/_00/PivotAndUnpivotKoans.groovy").text
    }

    private static String koanBody(String title) {
        def src = koansSource()
        int at = src.indexOf('def "' + title + '"()')
        assert at >= 0: "no koan titled '${title}' in the koans file — it was renamed or removed"
        int next = src.indexOf('\n    def "', at + 1)
        next < 0 ? src.substring(at) : src.substring(at, next)
    }

    /** The `//` comment right above a koan. */
    private static String koanComment(String title) {
        def src = koansSource()
        int at = src.indexOf('    def "' + title + '"()')
        assert at >= 0: "no koan titled '${title}' in the koans file"
        (src.substring(0, at).split("\n") as List).reverse().takeWhile { it.trim().startsWith("//") }.reverse().join("\n")
    }

    private static boolean isPrediction(String title) { title.startsWith("predict: ") }

    /** The SQL handed to shouldReturn — the one the learner fills. */
    private static String checkSql(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(.*?,\s*'''(.*?)'''\)/)
        assert m.find(): "koan '${title}' has no shouldReturn(…, '''…''')"
        m.group(1)
    }

    /** The queries a koan runs for you, in order: rows('''…''') — a prediction's. */
    private static List<String> givenQueries(String title) {
        (koanBody(title) =~ /(?s)rows\('''(.*?)'''\)/).collect { it[1] }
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

    /** The expected value shouldReturn declares: a row list, followed by the SQL. */
    private static List expectedOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(\s*(\[.*?\])\s*,\s*'''/)
        assert m.find(): "koan '${title}' declares no expected rows"
        Eval.me(m.group(1)) as List
    }

    /** A prediction's values, blank by blank: each `x[i] == ___` or `x.size() == ___`, from its given queries' first rows. */
    private static List predicted(Sql sql, String title) {
        def body = koanBody(title)
        Map<String, List> first = [:]
        (body =~ /(?s)def (\w+) = rows\('''(.*?)'''\)\[0\]/).each { m -> first[m[1] as String] = rowsOf(sql, m[2] as String)[0] }
        (body =~ /(?m)^\s+(\w+)(?:\[(\d+)\]|(\.size\(\))) == ___\s*$/).collect { m ->
            List row = first[m[1] as String]
            m[3] ? row.size() : row[m[2] as int]
        }
    }

    /**
     * Walk the ten koans in order, the way @Stepwise does. Returns the koans that did not return what they claim
     * (empty = all green). A prediction's given queries run as written and each blank's value is compared with its
     * answer; every other koan's blanks are filled and its rows compared with shouldReturn's, on DuckDB also exactly as
     * KoanBase compares them (Groovy ==, in order). PostgreSQL skips the DuckDB-only koans (another test proves it refuses
     * them).
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        ANSWERS.each { String title, List<String> answers ->
            if (engine == "postgres" && DUCKDB_ONLY.contains(title)) return
            if (isPrediction(title)) {
                List got = predicted(sql, title)
                if (got.size() != answers.size()) { failures << "${title}: ${got.size()} blanks, ${answers.size()} answers".toString(); return }
                answers.eachWithIndex { String a, int i ->
                    boolean same = a == "null" ? got[i] == null : (got[i] != null && dec(got[i]) == dec(a))
                    if (!same) failures << "${title} [${i}]: ${got[i]} vs ${a}".toString()
                }
                return
            }
            String filled = fill(checkSql(title), answers)
            List expected = expectedOf(title)
            List got = engine == "duckdb" ? sql.rows(filled).collect { r -> r.values().toList() } : rowsOf(sql, filled)
            if (engine == "duckdb" && got != expected) failures << "${title} [KoanBase ==]: ${got} vs ${expected}".toString()
            if (norm(got) != norm(expected)) failures << "${title}: ${norm(got)} vs ${norm(expected)}".toString()
        }
        failures
    }
}
