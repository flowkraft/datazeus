package datazeus.learnsql.series2._50

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _50
 * "GROUPING SETS, ROLLUP & CUBE — Subtotals and Grand Totals in One Pass".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer and the koans put in front of a learner is asserted here. The lesson's scripts, and the
 * sections that run them:
 *
 *    sales-2024-category-quarter-union-all-report                                §1 the report as it stands (2·48's)
 *    sales-2024-grouping-sets, union-all-report-equals-grouping-sets             §2 one GROUP BY, proved with EXCEPT
 *    sales-2024-rollup, sales-2024-cube                                          §3 ROLLUP and CUBE
 *    customers-canada-germany-regions, sales-2024-country-region-group-by,       §4 two kinds of NULL, the money twice
 *    sales-2024-country-region-rollup, null-region-rows-added-up
 *    sales-2024-country-region-labelled, sales-2024-category-quarter-labelled    §5 GROUPING() and the label
 *    freight-by-country-rollup-line-grain, freight-by-country-rollup-order-grain §6 the grain, rolled up
 *    customers-per-segment-union-all, customers-per-segment-grouping-sets        §10 the old way and the new way,
 *    customers-per-country-city-grouping-sets, customers-per-country-city-rollup     side by side
 *    customers-per-country-segment-union-all, customers-per-country-segment-cube
 *    customers-per-country-segment-rollup, customers-per-country-segment-cube        (ROLLUP or CUBE: what CUBE adds)
 *    customers-germany-total-flag-union-all, customers-germany-grouping
 *
 * §11 asserts the plans behind her speed answer on the shorter-faster slide: the UNION ALL report reads the
 * WITH rows three times, GROUPING SETS once (the timings are not asserted).
 *
 * §12 asserts the two slides after rollup-cube (2026-12-17): what CUBE adds to ROLLUP, the rows each grouping makes and
 * the rows on screen; and the column order: it picks ROLLUP's middle level, changes nothing inside one grouping or in
 * CUBE, and two ROLLUPs stacked give 136 rows.
 *
 * §7 asserts the trailer's numbers, §8 the data facts the lesson and the KOANS' comments lean on, and §9
 * walks the koans file itself, as written, on both engines, in order — the predictions with their
 * answers, the equivalence koan against the UNION ALL report it gives — plus, on DuckDB, the comparison
 * exactly as KoanBase makes it.
 *
 * ── THE PROMISES THIS LESSON KEEPS ARE ASSERTED AGAINST THE LESSONS THAT MADE THEM ─────────────────
 * Series 2 · 48 closed on Leo's wish, the category report with one GROUP BY, not three: §1 checks the
 * report on screen is 2·48's script, byte for byte, and §2 that one GROUP BY gives its 41 rows exactly.
 * Series 1 · 30 deferred GROUPING SETS / ROLLUP / CUBE here (curriculum.yaml): §2 to §5. The grain slide
 * names the views lesson's 2161332.75: §6 checks the views lesson's article says it.
 *
 * ── NOTHING HERE CREATES ANYTHING ──────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class GroupingSetsRollupCubeSpec extends NorthwindCoGateSpec {

    // --- 1. THE REPORT AS IT STANDS -----------------------------------------------------------------------------

    def "the report on screen is the set operations lesson's script, byte for byte"() {
        expect:
        script("sales-2024-category-quarter-union-all-report") ==
                new File("../courses/learnsql/series2-intermediate/48-set-operations/scripts/sales-2024-category-quarter-union-all-report.sql").text
    }

    @Unroll
    def "[#engine] three-group-bys: 41 rows, 32 + 8 + 1, ending on Seafood's Q4, Seafood's total and 3628572.55"() {
        given:
        def rows = report(engine, "sales-2024-category-quarter-union-all-report")

        expect:
        rows.size() == 41
        rows.findAll { it[0] != null && it[1] != null }.size() == 32
        rows.findAll { it[0] != null && it[1] == null }.size() == 8
        rows.findAll { it[0] == null }.size() == 1
        rows.takeRight(3) == [["Seafood", 4, 157717.34G], ["Seafood", null, 480039.91G], [null, null, 3628572.55G]]

        where:
        engine << ENGINES
    }

    // --- 2. ONE GROUP BY, PROVED --------------------------------------------------------------------------------

    @Unroll
    def "[#engine] one-pass: GROUPING SETS returns the three-pass report's 41 rows exactly, ending on the same 3628572.55"() {
        given:
        def one = report(engine, "sales-2024-grouping-sets")

        expect:
        one == report(engine, "sales-2024-category-quarter-union-all-report")
        one.size() == 41
        one.last() == [null, null, 3628572.55G]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] prove-it: three EXCEPT one, and one EXCEPT three — 0 and 0"() {
        given:
        def rows = sqlFor(engine).rows(script("union-all-report-equals-grouping-sets")).collect { [it.Which, it.Rows as int] }

        expect:
        rows == [["three EXCEPT one", 0], ["one EXCEPT three", 0]]

        where:
        engine << ENGINES
    }

    // --- 3. ROLLUP AND CUBE -------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] rollup: the same 41 rows; Beverages' four quarters, then its total 366863.23"() {
        given:
        def rows = report(engine, "sales-2024-rollup")

        expect:
        rows == report(engine, "sales-2024-grouping-sets")
        rows.take(5) == [["Beverages", 1, 71374.42G], ["Beverages", 2, 88102.21G], ["Beverages", 3, 90738.55G],
                         ["Beverages", 4, 116648.05G], ["Beverages", null, 366863.23G]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] cube: 45 rows, the 41 and a total per quarter; Q4 is the big one, 1134450.96"() {
        given:
        def rows = report(engine, "sales-2024-cube")
        def quarterTotals = rows.findAll { it[0] == null && it[1] != null }

        expect: "the engines sort the NULL category apart (PostgreSQL first, DuckDB last): compared as a set"
        rows.size() == 45
        (rows - quarterTotals) as Set == report(engine, "sales-2024-rollup") as Set
        quarterTotals.sort { it[1] } == [[null, 1, 871294.47G], [null, 2, 824947.98G], [null, 3, 797879.14G], [null, 4, 1134450.96G]]
        quarterTotals.max { it[2] }[1] == 4

        and: "two columns make four groupings; four columns would make sixteen"
        (sqlFor(engine).firstRow('''
            SELECT COUNT(DISTINCT g) AS n FROM (
              SELECT 8 * GROUPING(c."CategoryName") + 4 * GROUPING(cu."Country") + 2 * GROUPING(o."Channel") + GROUPING(o."ShipVia") AS g
              FROM "Orders" o
              JOIN "Order Details" d ON d."OrderID" = o."OrderID"
              JOIN "Products" p ON p."ProductID" = d."ProductID"
              JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
              JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
              GROUP BY CUBE (c."CategoryName", cu."Country", o."Channel", o."ShipVia")) t''').n as int) == 16

        where:
        engine << ENGINES
    }

    // --- 4. TWO KINDS OF NULL, AND THE MONEY TWICE --------------------------------------------------------------

    @Unroll
    def "[#engine] two-nulls: Canada's regions and total, Germany 400944.83 twice, 423184.87 in all"() {
        given:
        def rows = sqlFor(engine).rows(script("sales-2024-country-region-rollup")).collect { [it.Country, it.Region, dec(it.Sales)] }

        expect:
        rows == [["Canada", "BC", 14298.4G], ["Canada", "QC", 7941.64G], ["Canada", null, 22240.04G],
                 ["Germany", null, 400944.83G], ["Germany", null, 400944.83G], [null, null, 423184.87G]]

        and: "Germany's customers have no region: nine customers, not one Region filled"
        sqlFor(engine).firstRow('''SELECT COUNT(*) AS n, COUNT("Region") AS r FROM "Customers" WHERE "Country" = 'Germany' ''')
                .with { [it.n as int, it.r as int] } == [9, 0]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] regions: Canada's 5 customers all have a region (BC or QC), Germany's 9 none; only the USA, Canada and Brazil have regions, 15 of 120"() {
        given:
        def rows = sqlFor(engine).rows(script("customers-canada-germany-regions")).collect { [it.Country, it.CompanyName, it.Region] }

        expect:
        rows.size() == 14
        rows.take(8) == [["Canada", "Emerald Fine Foods", "BC"], ["Canada", "Golden Supermarket", "BC"], ["Canada", "Pampas Foods", "BC"],
                         ["Canada", "Tundra Foods", "QC"], ["Canada", "Upland Trading", "QC"],
                         ["Germany", "Amber Grocers", null], ["Germany", "Bramble Grocers", null], ["Germany", "Coastal Foods", null]]
        rows.count { it[0] == "Germany" } == 9
        rows.findAll { it[0] == "Germany" }.every { it[2] == null }

        and: "only the USA, Canada and Brazil have regions filled in: 15 of the 120 customers"
        sqlFor(engine).rows('''SELECT "Country" AS c FROM "Customers" WHERE "Region" IS NOT NULL GROUP BY "Country" ORDER BY 1''').collect { it.c } == ["Brazil", "Canada", "USA"]
        sqlFor(engine).firstRow('''SELECT COUNT(*) AS n, COUNT("Region") AS r FROM "Customers"''').with { [it.n as int, it.r as int] } == [120, 15]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] two-nulls side by side: a plain GROUP BY gives Canada's BC and QC and ONE Germany row; ROLLUP keeps those and adds 3 totals, Germany's printing the same; GROUPING SETS gives ROLLUP's rows, CUBE has Germany twice too"() {
        given:
        def db = sqlFor(engine)
        def rowsOfSql = { String q -> db.rows(q).collect { [it.Country, it.Region, dec(it.Sales)] } }
        def rollupSql = script("sales-2024-country-region-rollup")
        def line = 'GROUP BY ROLLUP (cu."Country", cu."Region")'
        def plain = rowsOfSql(script("sales-2024-country-region-group-by"))
        def rollup = rowsOfSql(rollupSql)

        expect:
        plain == [["Canada", "BC", 14298.4G], ["Canada", "QC", 7941.64G], ["Germany", null, 400944.83G]]
        rollup.size() == plain.size() + 3
        rollup.containsAll(plain)
        rollup.count { it == ["Germany", null, 400944.83G] } == 2
        rollupSql.contains(line)
        rowsOfSql(rollupSql.replace(line, 'GROUP BY GROUPING SETS ((cu."Country", cu."Region"), (cu."Country"), ())')).toSorted { it.toString() } == rollup.toSorted { it.toString() }
        rowsOfSql(rollupSql.replace(line, 'GROUP BY CUBE (cu."Country", cu."Region")')).count { it == ["Germany", null, 400944.83G] } == 2

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] twice: the NULL-region rows added up, 37 rows and 6452194.87 — more than the year's 3628572.55"() {
        given:
        def db = sqlFor(engine)
        def r = db.firstRow(script("null-region-rows-added-up"))
        def one = { String q -> db.firstRow(q).values().toList()[0] }

        expect:
        (r.Rows as int) == 37
        dec(r.Sales) == 6452194.87G
        dec(r.Sales) > 3628572.55G

        and: "each country with no regions is in it twice (17 countries, 2823622.32), and the three countries with regions through their totals"
        (one('''SELECT COUNT(DISTINCT "Country") FROM "Customers" WHERE "Country" NOT IN (SELECT "Country" FROM "Customers" WHERE "Region" IS NOT NULL)
                AND "CustomerID" IN (SELECT o."CustomerID" FROM "Orders" o WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01')''') as int) == 17
        db.rows('''SELECT DISTINCT "Country" AS c FROM "Customers" WHERE "Region" IS NOT NULL ORDER BY 1''').collect { it.c } == ["Brazil", "Canada", "USA"]
        dec(one('''SELECT ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2)
                   FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID" JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
                   WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
                     AND cu."Country" NOT IN ('Brazil', 'Canada', 'USA')''')) == 2823622.32G
        2 * 2823622.32G + regionCountriesTotal(db) == 6452194.87G

        and: "Leo wants the country totals: 20 countries had orders in 2024, so 20 rows, not 37"
        (one('''SELECT COUNT(DISTINCT cu."Country") FROM "Orders" o JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
                WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' AND cu."Country" IS NOT NULL''') as int) == 20

        where:
        engine << ENGINES
    }

    // --- 5. GROUPING() AND THE LABEL ----------------------------------------------------------------------------

    @Unroll
    def "[#engine] label: GROUPING 1 says All regions, a real NULL (no region) — Germany's two rows told apart"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("sales-2024-country-region-labelled")).collect { [it.Country, it.Region, dec(it.Sales)] }

        expect:
        rows == [["Canada", "BC", 14298.4G], ["Canada", "QC", 7941.64G], ["Canada", "All regions", 22240.04G],
                 ["Germany", "(no region)", 400944.83G], ["Germany", "All regions", 400944.83G], [null, "All regions", 423184.87G]]

        and: "GROUPING is 0 on Germany's real NULL and 1 on its total"
        db.rows('''SELECT GROUPING(cu."Region") AS g
                   FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID" JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
                   WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' AND cu."Country" = 'Germany'
                   GROUP BY ROLLUP (cu."Country", cu."Region")
                   HAVING cu."Country" IS NOT NULL
                   ORDER BY 1''').collect { it.g as int } == [0, 1]

        and: "COALESCE alone would say All regions on both of Germany's rows: two totals, the same money twice"
        db.rows('''SELECT cu."Country" AS c, COALESCE(cu."Region", 'All regions') AS r
                   FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID" JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
                   WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' AND cu."Country" = 'Germany'
                   GROUP BY ROLLUP (cu."Country", cu."Region")
                   HAVING cu."Country" IS NOT NULL''').collect { [it.c, it.r] } == [["Germany", "All regions"], ["Germany", "All regions"]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] report-labelled: 41 rows, Q1 to Q4 and All quarters, the last three Seafood Q4, Seafood All quarters, All categories"() {
        given:
        def rows = sqlFor(engine).rows(script("sales-2024-category-quarter-labelled")).collect { [it.Category, it.Quarter, dec(it.Sales)] }

        expect: "sorted on GROUPING() first: the same order on both engines"
        rows.size() == 41
        rows.take(5) == [["Beverages", "Q1", 71374.42G], ["Beverages", "Q2", 88102.21G], ["Beverages", "Q3", 90738.55G],
                         ["Beverages", "Q4", 116648.05G], ["Beverages", "All quarters", 366863.23G]]
        rows.takeRight(3) == [["Seafood", "Q4", 157717.34G], ["Seafood", "All quarters", 480039.91G], ["All categories", "All quarters", 3628572.55G]]
        rows.every { it[0] != null && it[1] != null }

        where:
        engine << ENGINES
    }

    // --- 6. THE GRAIN, ROLLED UP --------------------------------------------------------------------------------

    def "the grain slide's 2161332.75 is the views lesson's"() {
        expect:
        new File("../courses/learnsql/series2-intermediate/22-views/22-views.mdx").text.contains("2161332.75")
    }

    @Unroll
    def "[#engine] grain: over the line join, 15017031.15 in sales and 2161332.75 in freight; Germany 285422.62, Spain 263284.89"() {
        given:
        def rows = sqlFor(engine).rows(script("freight-by-country-rollup-line-grain")).collect { [it.Country, dec(it.Sales), dec(it.Freight)] }

        expect:
        rows.size() == 22
        rows.take(3) == [[null, 15017031.15G, 2161332.75G], ["Germany", 1843311.18G, 285422.62G], ["Spain", 1888866.87G, 263284.89G]]
        rows.drop(1).sum { it[2] } == 2161332.75G

        and: "2161332.75 is every order's freight once for every line: 25233 lines"
        def lines = sqlFor(engine).firstRow('''SELECT COUNT(*) AS n, ROUND(SUM(o."Freight"), 2) AS f FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"''')
        [lines.n as int, dec(lines.f)] == [25233, 2161332.75G]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] grain-fix: one row per order first — 693052.88; Germany 88364.1, Spain 86520.02; the sales unchanged"() {
        given:
        def db = sqlFor(engine)
        def right = db.rows(script("freight-by-country-rollup-order-grain")).collect { [it.Country, dec(it.Sales), dec(it.Freight)] }
        def wrong = db.rows(script("freight-by-country-rollup-line-grain")).collect { [it.Country, dec(it.Sales), dec(it.Freight)] }

        expect:
        right.size() == 22
        right.take(3) == [[null, 15017031.15G, 693052.88G], ["Germany", 1843311.18G, 88364.1G], ["Spain", 1888866.87G, 86520.02G]]
        dec(db.firstRow('''SELECT ROUND(SUM("Freight"), 2) AS f FROM "Orders"''').f) == 693052.88G
        right.collect { [it[0], it[1]] } as Set == wrong.collect { [it[0], it[1]] } as Set

        and: "Germany's freight was 3.23 times too big, Spain's 3.04: every total wrong by a different amount, adding up to a grand total just as wrong"
        def factor = { String c -> (wrong.find { it[0] == c }[2] / right.find { it[0] == c }[2]).setScale(2, java.math.RoundingMode.HALF_UP) }
        factor("Germany") == 3.23G
        factor("Spain") == 3.04G
        def factors = right.drop(1).collect { factor(it[0]) }
        factors.toSet().size() > 1
        factors.min() == 2.71G
        factors.max() == 4.60G
        right.drop(1).sum { it[2] } == 693052.88G
        // Leo: "those wrong country totals added up to a grand total just as wrong" - the line-grain 2161332.75 (owner 12-16)
        wrong.findAll { it[0] != null }.sum { it[2] } == 2161332.75G

        where:
        engine << ENGINES
    }

    // --- 7. THE TRAILER -----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: 32, 8 and 1 rows into 41; Beverages' quarters fold into 366863.23; CUBE 32 + 8 + 4 + 1 = 45; Germany 400944.83 twice"() {
        given:
        def db = sqlFor(engine)
        def cube = report(engine, "sales-2024-cube")

        expect:
        cube.findAll { it[0] != null && it[1] != null }.size() == 32
        cube.findAll { it[0] != null && it[1] == null }.size() == 8
        cube.findAll { it[0] == null && it[1] != null }.size() == 4
        cube.findAll { it[0] == null && it[1] == null }.size() == 1
        cube.findAll { it[0] == "Beverages" && it[1] != null }.collect { it[2] } == [71374.42G, 88102.21G, 90738.55G, 116648.05G]
        [71374.42G, 88102.21G, 90738.55G, 116648.05G].sum() == 366863.23G
        db.rows(script("sales-2024-country-region-rollup")).findAll { it.Country == "Germany" }.collect { [it.Region, dec(it.Sales)] } ==
                [[null, 400944.83G], [null, 400944.83G]]

        where:
        engine << ENGINES
    }

    // --- 8. THE DATA FACTS, AND WHAT THE KOANS STAND ON ---------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Order Details': 25233, 'Customers': 120, 'Employees': 29, 'Products': 80, 'Categories': 8, 'Suppliers': 20,
         'Shippers': 4, 'StockMovements': 29264].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the lesson's data facts: Region filled for 15 of the 120 customers; every order line's sales add up to 15017031.15"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.firstRow('''SELECT COUNT(*) AS n, COUNT("Region") AS r FROM "Customers"''').with { [it.n as int, it.r as int] } == [120, 15]
        dec(db.firstRow('''SELECT ROUND(SUM("UnitPrice" * "Quantity" * (1 - "Discount")), 2) AS s FROM "Order Details"''').s) == 15017031.15G

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> db.firstRow(q).values().toList()[0] }

        expect: "the schema notes: orders 2020-01-01 to 2024-12-31, four channels, each in every year; Maya Bauer (1) reports to nobody"
        def span = db.firstRow('''SELECT MIN("OrderDate") AS a, MAX("OrderDate") AS b FROM "Orders"''')
        [day(span.a), day(span.b)] == ["2020-01-01", "2024-12-31"]
        db.rows('''SELECT DISTINCT "Channel" AS c FROM "Orders" ORDER BY 1''').collect { it.c } == ["EDI", "Phone", "Sales rep", "Web"]
        (one('''SELECT COUNT(*) FROM (SELECT "Channel", EXTRACT(YEAR FROM "OrderDate") AS y FROM "Orders" GROUP BY 1, 2) t''') as int) == 20
        db.rows('''SELECT DISTINCT "MovementType" AS t FROM "StockMovements" ORDER BY 1''').collect { it.t } == ["Adjustment", "Receipt", "Return", "Sale"]
        db.rows('''SELECT "CategoryID" AS c, count(*) AS n FROM "Products" GROUP BY "CategoryID"''').every { (it.n as int) == 10 }
        db.firstRow('''SELECT "FirstName" AS f, "LastName" AS l, "ReportsTo" AS r FROM "Employees" WHERE "EmployeeID" = 1''')
                .with { [it.f, it.l, it.r] } == ["Maya", "Bauer", null]
        (one('''SELECT COUNT(*) FROM "Employees" WHERE "ReportsTo" IS NULL''') as int) == 1

        and: "koan 1: 4,578 orders in 2023 and 2024"
        (one('''SELECT COUNT(*) FROM "Orders" WHERE "OrderDate" >= DATE '2023-01-01' AND "OrderDate" < DATE '2025-01-01' ''') as int) == 4578

        and: "koan 2: every 2024 order has a courier, so the one-pass JOIN loses none (2,398 both ways)"
        (one('''SELECT COUNT(*) FROM "Orders" o JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
                WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' ''') as int) == 2398
        (one('''SELECT COUNT(*) FROM "Orders" WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01' ''') as int) == 2398

        and: "koan 3: -3,988 units in 2023, -3,550 in 2024"
        db.rows('''SELECT EXTRACT(YEAR FROM "MovementDate") AS y, SUM("Quantity") AS q FROM "StockMovements"
                   WHERE "MovementDate" >= DATE '2023-01-01' AND "MovementDate" < DATE '2025-01-01' GROUP BY 1 ORDER BY 1''')
                .collect { [it.y as int, it.q as int] } == [[2023, -3988], [2024, -3550]]

        and: "koan 4: one Beverages product is discontinued and no Seafood product is; 19 of the 20 still sold"
        db.rows('''SELECT c."CategoryName" AS c, SUM(CASE WHEN p."Discontinued" THEN 1 ELSE 0 END) AS d, COUNT(*) AS n
                   FROM "Products" p JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
                   WHERE c."CategoryName" IN ('Beverages', 'Seafood') GROUP BY 1 ORDER BY 1''')
                .collect { [it.c, it.d as int, it.n as int] } == [["Beverages", 1, 10], ["Seafood", 0, 10]]

        and: "koan 8: Maya Bauer and the two sales managers have 4 + 5 + 4 people under them"
        db.rows('''SELECT "ReportsTo" AS m, COUNT(*) AS n FROM "Employees" WHERE "ReportsTo" IN (1, 2, 3) GROUP BY 1 ORDER BY 1''')
                .collect { [it.m as int, it.n as int] } == [[1, 4], [2, 5], [3, 4]]

        and: "koan 9: 2024's 220,309 units and 167,683.21 in freight; summed over the lines the freight would be 522,639.25"
        db.firstRow('''SELECT SUM(d."Quantity") AS u FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                       WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' ''').with { it.u as int } == 220309
        dec(one('''SELECT ROUND(SUM("Freight"), 2) FROM "Orders" WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01' ''')) == 167683.21G
        dec(one('''SELECT ROUND(SUM(o."Freight"), 2) FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                   WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' ''')) == 522639.25G

        and: "koan 10: 2024's stock movements add up to -3,550, and no movement type is NULL"
        (one('''SELECT COUNT(*) - COUNT("MovementType") FROM "StockMovements"''') as int) == 0

        where:
        engine << ENGINES
    }

    // --- 9. THE KOAN FILE ITSELF, WALKED AS WRITTEN ------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all ten koans, in order, return exactly what they claim"() {
        expect:
        walkKoans(engine, sqlFor(engine)) == []

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 2: ROLLUP and CUBE do not give the UNION ALL report's rows — only GROUPING SETS does"() {
        given:
        def db = sqlFor(engine)
        def title = "equivalent: the UNION ALL report, in one GROUP BY"
        def stacked = norm(rowsOf(db, givenQueries(title)[0]))
        def with = { String groupBy -> norm(rowsOf(db, checkSql(title).replace("___", groupBy))) }

        expect:
        stacked.size() == 9
        with('ROLLUP (o."Channel", s."CompanyName")').size() == 21
        with('CUBE (o."Channel", s."CompanyName")').size() == 25
        with(ANSWERS[title][0]) == stacked

        where:
        engine << ENGINES
    }

    def "the koans file compiles, the way zeus koans compiles it"() {
        // Copied from Series 2 · 15's spec (owner 2026-12-02: "add a compile check for the koans file to
        // the spec"). The walk above runs each koan's SQL out of the file's TEXT, so a koans file that does
        // not compile would still pass it.
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "GroupingSetsRollupCubeKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._50.GroupingSetsRollupCubeKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: ten koans, its three names, an equivalence, three predictions, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "GROUPING SETS: orders per channel and year, and the totals"
        titles[1] == "equivalent: the UNION ALL report, in one GROUP BY"
        titles[2] == "ROLLUP: stock movements per year and type, and the totals"
        titles.findAll { it.startsWith("equivalent:") } == [titles[1]]
        titles.findAll { it.startsWith("predict:") } == [titles[4], titles[5], titles[6]]
        checkSql(titles[9]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 98   Col : 37") and animFill (ANSWER ("Channel", EXTRACT(YEAR FROM "OrderDate")), ("Channel"), ())
        // hard-code koan 1's blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[97] == '            GROUP BY GROUPING SETS (___)'
        lines[97].indexOf("___") == 36
    }

    // --- 10. THE OLD WAY AND THE NEW WAY, SIDE BY SIDE --------------------------------------------------------

    @Unroll
    def "[#engine] side by side: each written-out way returns the new keyword's rows exactly, in order: 4, 80, 80 and 2 rows (ROLLUP beside GROUPING SETS, the others beside UNION ALL)"() {
        given:
        def db = sqlFor(engine)

        expect:
        [["customers-per-segment-union-all", "customers-per-segment-grouping-sets", 4],
         ["customers-per-country-city-grouping-sets", "customers-per-country-city-rollup", 80],
         ["customers-per-country-segment-union-all", "customers-per-country-segment-cube", 80],
         ["customers-germany-total-flag-union-all", "customers-germany-grouping", 2]].each { oldWay, newWay, n ->
            def a = norm(rowsOf(db, script(oldWay))), b = norm(rowsOf(db, script(newWay)))
            assert a == b: "${oldWay} vs ${newWay}"
            assert b.size() == n: "${newWay}: ${b.size()} rows"
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] side by side, the rows on screen: segments 35, 46, 39, 120; Austria 3 + 3 = 6, the last row 120; CUBE's last four; Germany's 9 with 0, then 1"() {
        given:
        def db = sqlFor(engine)
        def rows = { String name -> norm(rowsOf(db, script(name))) }
        def rollup = rows("customers-per-country-city-rollup")

        expect:
        rows("customers-per-segment-grouping-sets") == [["Restaurant", 35], ["Retail", 46], ["Wholesale", 39], [null, 120]]
        rollup.findAll { it[0] == "Austria" } == [["Austria", "Graz", 3], ["Austria", "Vienna", 3], ["Austria", null, 6]]
        rollup.last() == [null, null, 120]
        rows("customers-per-country-segment-cube").takeRight(4) == [[null, "Restaurant", 35], [null, "Retail", 46], [null, "Wholesale", 39], [null, null, 120]]
        rows("customers-germany-grouping") == [["Germany", null, 0, 9], ["Germany", null, 1, 9]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] ROLLUP or CUBE, the rows on screen: ROLLUP of country and segment 77 rows, Austria 1, 4, 1 and 6, the last 120; CUBE 80, its 3 more exactly the segment totals 35, 46 and 39"() {
        given:
        def db = sqlFor(engine)
        def rollup = norm(rowsOf(db, script("customers-per-country-segment-rollup")))
        def cube = norm(rowsOf(db, script("customers-per-country-segment-cube")))

        expect:
        rollup.size() == 77
        cube.size() == 80
        rollup.findAll { it[0] == "Austria" } == [["Austria", "Restaurant", 1], ["Austria", "Retail", 4], ["Austria", "Wholesale", 1], ["Austria", null, 6]]
        rollup.last() == [null, null, 120]
        cube.containsAll(rollup)
        (cube - rollup) == [[null, "Restaurant", 35], [null, "Retail", 46], [null, "Wholesale", 39]]

        where:
        engine << ENGINES
    }

    // --- 11. SHORTER, AND FASTER? ------------------------------------------------------------------------------
    // Her answer on the shorter-faster slide: the database does not merge the UNION ALL's SELECTs. Each of the report's
    // three SELECTs reads the WITH rows, GROUPING SETS reads them once. The timings behind "usually faster, but not
    // always" move with the machine and are not asserted (measured 2026-12-17: PostgreSQL faster with GROUPING SETS,
    // DuckDB on many threads sometimes faster with UNION ALL).

    @Unroll
    def "[#engine] shorter-faster: the UNION ALL report reads the WITH rows three times, GROUPING SETS once"() {
        given:
        def db = sqlFor(engine)
        def planOf = { String name ->
            db.rows("EXPLAIN " + script(name).replaceAll(/;\s*$/, "")).collectMany { r -> r.values().collectMany { it.toString().readLines() } }.join("\n")
        }
        def three = planOf("sales-2024-category-quarter-union-all-report")
        def one = planOf("sales-2024-grouping-sets")
        def ops = engine == "postgres" ? [read: "CTE Scan on sales", agg: ~/Aggregate/] : [read: "CTE_SCAN", agg: ~/HASH_GROUP_BY|UNGROUPED_AGGREGATE/]

        expect: "three reads of the WITH rows, one per SELECT; one aggregate, with no second read"
        three.count(ops.read) == 3
        one.count(ops.read) == 0
        one.readLines().count { it =~ ops.agg } == 1

        where:
        engine << ENGINES
    }

    // --- 12. WHAT CUBE ADDS, AND DOES THE ORDER MATTER? ----------------------------------------------------------
    // The two slides after rollup-cube (owner 2026-12-17: "'all combinations' is risky"; "does it matter or not?").
    // GROUPING(column) is 0 where the column is in the grouping, 1 where it is left out (see perGrouping).

    @Unroll
    def "[#engine] what-cube-adds: ROLLUP's groupings make 55, 21 and 1 rows, 77; CUBE adds the segment alone, 3 rows, 80; the rows on screen: Austria Retail 4, Austria 6, 120, Retail 46"() {
        given:
        def db = sqlFor(engine)
        def cube = norm(rowsOf(db, script("customers-per-country-segment-cube")))

        expect:
        perGrouping(db, 'ROLLUP ("Country", "Segment")') == [[0, 0, 55], [0, 1, 21], [1, 1, 1]]
        perGrouping(db, 'CUBE ("Country", "Segment")') == [[0, 0, 55], [0, 1, 21], [1, 0, 3], [1, 1, 1]]
        cube.any { it == ["Austria", "Retail", 4] }
        cube.any { it == ["Austria", null, 6] }
        cube.any { it == [null, null, 120] }
        cube.any { it == [null, "Retail", 46] }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] column-order: segment first, ROLLUP makes 55, 3 and 1 rows, 59; segment and country is the same 55 rows as country and segment; the two ROLLUPs stacked 136 rows, 56 of them twice; CUBE the same 80 rows in either order"() {
        given:
        def db = sqlFor(engine)
        def by = { g -> ('SELECT "Country", "Segment", COUNT(*) AS "Customers" FROM "Customers" GROUP BY ' + g).toString() }
        def n = { sql -> db.firstRow(("SELECT COUNT(*) AS n FROM (" + sql + ") x").toString()).n as int }
        def cs = by('ROLLUP ("Country", "Segment")'), sc = by('ROLLUP ("Segment", "Country")')
        def cubeCS = by('CUBE ("Country", "Segment")'), cubeSC = by('CUBE ("Segment", "Country")')
        def plainCS = by('"Country", "Segment"'), plainSC = by('"Segment", "Country"')

        expect: "in ROLLUP the order picks the middle level: 21 country totals, or 3 segment totals"
        perGrouping(db, 'ROLLUP ("Segment", "Country")') == [[0, 0, 55], [1, 0, 3], [1, 1, 1]]
        n(cs + " EXCEPT ALL " + sc) == 21
        n(sc + " EXCEPT ALL " + cs) == 3

        and: "inside one grouping the order changes nothing"
        n(plainSC) == 55
        n(plainCS + " EXCEPT ALL " + plainSC) == 0
        n(plainSC + " EXCEPT ALL " + plainCS) == 0

        and: "stacked, the 55 rows and the grand total come twice; CUBE makes each grouping once, in either order"
        n(cs + " UNION ALL " + sc) == 136
        n("(" + cs + " UNION ALL " + sc + ") EXCEPT ALL " + cubeCS) == 56
        n(cubeCS) == 80
        n(cubeCS + " EXCEPT ALL " + cubeSC) == 0
        n(cubeSC + " EXCEPT ALL " + cubeCS) == 0

        where:
        engine << ENGINES
    }

    // --- helpers ---------------------------------------------------------------------------------

    /** The rows each grouping of the customers' GROUP BY `groupBy` makes, as [GROUPING("Country"), GROUPING("Segment"),
     *  rows], in that order: 0 = the column is in the grouping, 1 = left out. */
    private static List perGrouping(Sql db, String groupBy) {
        db.rows(("""SELECT gc, gs, COUNT(*) AS n FROM (
                       SELECT GROUPING("Country") AS gc, GROUPING("Segment") AS gs FROM "Customers" GROUP BY """ + groupBy + """) x
                     GROUP BY gc, gs ORDER BY gc, gs""").toString()).collect { [it.gc as int, it.gs as int, it.n as int] }
    }

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/50-grouping-sets-rollup-cube/scripts/${name}.sql").text
    }

    /** A category x quarter report as [category, quarter, sales], by position. */
    private List report(String engine, String name) {
        rowsOf(sqlFor(engine), script(name)).collect { r -> [r[0], r[1] == null ? null : r[1] as int, dec(r[2])] }
    }

    /** The 2024 sales of the three countries whose customers have regions, Brazil, Canada and the USA. */
    private static BigDecimal regionCountriesTotal(Sql db) {
        dec(db.firstRow('''SELECT ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS s
                           FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID" JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
                           WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
                             AND cu."Country" IN ('Brazil', 'Canada', 'USA')''').s)
    }

    /** A date or a timestamp, as its day: both engines print it the same way. */
    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_50/GroupingSetsRollupCubeKoans.groovy").text
    }

    private static String koanBody(String title) {
        def src = koansSource()
        int at = src.indexOf('def "' + title + '"()')
        assert at >= 0: "no koan titled '${title}' in the koans file — it was renamed or removed"
        int next = src.indexOf('\n    def "', at + 1)
        next < 0 ? src.substring(at) : src.substring(at, next)
    }

    /** The SQL handed to shouldReturn — the one the learner fills. */
    private static String checkSql(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(.*?,\s*'''(.*?)'''\)/)
        assert m.find(): "koan '${title}' has no shouldReturn(…, '''…''')"
        m.group(1)
    }

    /** The queries a koan runs for you, in order: rows('''…''') — a prediction's, or the equivalence koan's given report. */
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

    /**
     * Walk the ten koans in order, the way @Stepwise does. Returns the koans that did not return what
     * they claim (empty = all green). A prediction koan's given queries are run and their cells compared
     * with the answers; the equivalence koan's filled query is compared with the rows of the report it
     * gives; every other koan's blank is filled and its result compared with shouldReturn's.
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        ANSWERS.each { title, answers ->
            if (title.startsWith("predict:")) {
                def actual = givenQueries(title).collectMany { q -> cellsOf(sql, q) }.collect { it instanceof Number ? dec(it).toPlainString() : String.valueOf(it) }
                if (actual != answers) failures << "${title}: ${actual} vs ${answers}".toString()
                return
            }
            String filled = fill(checkSql(title), answers)
            if (koanBody(title).contains("shouldReturn(stacked,")) {
                def stacked = rowsOf(sql, givenQueries(title)[0])
                def got = rowsOf(sql, filled)
                if (stacked.isEmpty() || norm(got) != norm(stacked)) failures << "${title}: ${norm(got)} vs ${norm(stacked)}".toString()
                return
            }
            def expected = expectedOf(title)
            def got = engine == "duckdb" ? sql.rows(filled).collect { r -> r.values().toList() } : rowsOf(sql, filled)
            if (engine == "duckdb" && got != expected) failures << "${title} [KoanBase ==]: ${got} vs ${expected}".toString()
            if (norm(got) != norm(expected)) failures << "${title}: ${norm(got)} vs ${norm(expected)}".toString()
        }
        failures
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

    /** The expected value shouldReturn declares: a row list, followed by the SQL. */
    private static Object expectedOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(\s*(\[.*?\])\s*,\s*'''/)
        assert m.find(): "koan '${title}' declares no expected value"
        Eval.me(m.group(1))
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s250-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "GROUPING SETS: orders per channel and year, and the totals"               : ['("Channel", EXTRACT(YEAR FROM "OrderDate")), ("Channel"), ()'],
            "equivalent: the UNION ALL report, in one GROUP BY"                         : ['GROUPING SETS ((o."Channel"), (s."CompanyName"), ())'],
            "ROLLUP: stock movements per year and type, and the totals"                : ['EXTRACT(YEAR FROM "MovementDate"), "MovementType"'],
            "each column in or out: the products of two categories"                    : ['CUBE'],
            "predict: how many rows, ROLLUP against CUBE"                              : ["25", "30"],
            "predict: where the NULLs land"                                            : ["2", "1"],
            "predict: every row added up"                                              : ["30000", "40000"],
            "a label from GROUPING: the employees per manager"                         : ['GROUPING("Manager") = 1'],
            "the grain: 2024's units and freight per courier"                          : ['o."OrderID", o."ShipVia", o."Freight"'],
            "write the whole thing: 2024's stock movements, labelled, the total last"  : ['''SELECT CASE WHEN GROUPING("MovementType") = 1 THEN 'All movements' ELSE "MovementType" END AS "MovementType",
                   SUM("Quantity") AS "Units"
            FROM "StockMovements"
            WHERE "MovementDate" >= DATE '2024-01-01' AND "MovementDate" < DATE '2025-01-01'
            GROUP BY ROLLUP ("MovementType")
            ORDER BY GROUPING("MovementType"), "MovementType"'''],
    ]

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
