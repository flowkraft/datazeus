package datazeus.learnsql.series3._12

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _12
 * "Gaps & Islands — Find Streaks, Runs and Missing Periods".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video's first draft (silent, 2026-12-27)
 * and its trailer put in front of a learner is asserted here; the article, the koans and the Short come after the
 * owner's Studio check and add their own sections then. The lesson's scripts, and the sections that run them:
 *
 *    week-minus-row-number, islands-week-minus-row-number         §1 Series 2 · 10's outage, the first way
 *    islands-lag-running-sum                                      §2 the second way: LAG and a running SUM, and its
 *                                                                    Changes and Run week by week (the-changes)
 *    order-numbers, invoiced-order-numbers, invoice-gaps,         §3 missing numbers, with LEAD, and why they are missing
 *      never-invoiced
 *    days-without-orders                                          §4 missing days: the calendar first
 *    bramble-months-no-spine, bramble-month-spine                 §5 the trap: a month with no row
 *    customer-runs-no-distinct                                    §6 two orders in one month
 *    longest-runs, runs-for-the-chart                             §7 sales' answer, and the chart of the runs
 *
 * §8 asserts the trailer's numbers.
 *
 * ── ONE FORM FOR BOTH ENGINES ────────────────────────────────────────────────────────────────────
 * Every script runs unchanged on both engines. date_trunc gives a DATE on DuckDB and a timestamp on PostgreSQL, so the
 * scripts CAST it to DATE; EXTRACT gives a BIGINT on DuckDB and a NUMERIC on PostgreSQL, compared here by value.
 *
 * ── THE HAND-OVER ─────────────────────────────────────────────────────────────────────────────────
 * Series 3 · 10 ends on Mnemosyne's "Next lesson: Gaps and Islands." and Leo's "Good: streaks, runs, and the missing
 * days in between."; that lesson has no article yet (its video is a silent draft), so the hand-over is asserted when its
 * article is written.
 *
 * ── NOTHING HERE CREATES ANYTHING ─────────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class GapsAndIslandsSpec extends NorthwindCoGateSpec {

    // --- 1. THE OUTAGE, THE FIRST WAY -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-outage: 2024 has 53 weeks; 178 of its orders are Shipped with no ship date, in weeks 10 to 35 and week 44"() {
        given:
        def db = sqlFor(engine)

        expect:
        (cellsOf(db, YEAR_2024_WEEKS)[0] as int) == 53
        (cellsOf(db, NO_SHIP_DATE_2024)[0] as int) == 178
        norm(rowsOf(db, script("week-minus-row-number"))).collect { it[2] }.sort { it as int } ==
                ((10..35) + [44]).collect { plain(it) }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-difference: week number minus row number is 9 for weeks 10 to 35 and 17 for week 44 (44 - 27), newest first"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("week-minus-row-number")))

        expect:
        rows.size() == 27
        rows.take(9) == norm(DIFFERENCE_FIRST_9)
        rows.drop(1).every { it[4] == plain(9) }
        rows.last() == norm([["2024-03-04", 8, 10, 1, 9]])[0]
        rows.collect { it[1] as int }.sum() == 178

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-islands: GROUP BY the difference gives 2 islands: 2024-03-04 to 2024-08-26, 26 weeks, 177 orders; 2024-10-28, 1 week, 1 order"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("islands-week-minus-row-number"))) == norm(ISLANDS)

        where:
        engine << ENGINES
    }

    // --- 2. THE SECOND WAY: LAG AND A RUNNING SUM -------------------------------------------------------------------

    @Unroll
    def "[#engine] the-runs: every week of 2024 in 5 runs, 9 + 26 + 8 + 1 + 9 = 53 weeks; runs 2 and 4 are the first way's islands"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("islands-lag-running-sum")))

        expect:
        rows == norm(RUNS)
        rows.collect { it[3] as int }.sum() == 53
        // koan:equivalent: the runs with orders are the first way's islands, row for row
        rows.findAll { (it[4] as int) > 0 }.collect { it.drop(1) } == norm(rowsOf(sqlFor(engine), script("islands-week-minus-row-number")))

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-changes: Changes is 1 at weeks 1, 10, 36, 44 and 45 and 0 in the other 48; the running SUM numbers the runs 1 to 5"() {
        given:
        def db = sqlFor(engine)
        // the script's CTEs as they are, then a look at "numbered", the step the slide draws
        def ctes = script("islands-lag-running-sum").with { it.substring(0, it.lastIndexOf('SELECT "Run"')) }

        expect:
        norm(rowsOf(db, ctes + 'SELECT EXTRACT(WEEK FROM "Week"), "Run" FROM numbered WHERE "Changes" = 1 ORDER BY "Week"')) ==
                norm([[1, 1], [10, 2], [36, 3], [44, 4], [45, 5]])
        (cellsOf(db, ctes + 'SELECT COUNT(*) FROM numbered WHERE "Changes" = 0')[0] as int) == 48

        where:
        engine << ENGINES
    }

    // --- 3. MISSING NUMBERS -----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] any-gaps: OrderID runs 1 to 10000 with 10000 orders (no gap); the invoiced order numbers run 1 to 9949 with 9532 invoices: 417 missing"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("order-numbers"))) == norm([[1, 10000, 10000]])
        norm(rowsOf(db, script("invoiced-order-numbers"))) == norm([[1, 9949, 9532]])
        9949 - 9532 == 417
        // one invoice per order: the count is the number of invoiced order numbers
        (cellsOf(db, 'SELECT COUNT(DISTINCT "OrderID") FROM "Invoices"')[0] as int) == 9532

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] invoice-gaps: LEAD finds 368 gaps, 417 numbers in all, the longest 4; the first is 46, the smallest unused number"() {
        given:
        def db = sqlFor(engine)
        def rows = norm(rowsOf(db, script("invoice-gaps")))

        expect:
        rows.size() == 368
        rows.take(6) == norm(GAPS_FIRST_6)
        rows.collect { it[2] as int }.sum() == 417
        rows.collect { it[2] as int }.max() == 4
        // the smallest order number with no invoice
        (cellsOf(db, 'SELECT MIN(o."OrderID") FROM "Orders" o LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID" WHERE i."OrderID" IS NULL')[0] as int) == 46

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] why-no-invoice: 188 Shipped, 175 Cancelled, 54 Open; the 188 are every order Shipped with no ship date (178 in 2024, 10 before)"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("never-invoiced"))) == norm([["Shipped", 188], ["Cancelled", 175], ["Open", 54]])
        188 + 175 + 54 == 417
        // every cancelled order is without an invoice
        (cellsOf(db, 'SELECT COUNT(*) FROM "Orders" WHERE "Status" = \'Cancelled\'')[0] as int) == 175
        // the shipped orders without an invoice are exactly the shipped orders without a ship date
        (cellsOf(db, 'SELECT COUNT(*) FROM "Orders" WHERE "Status" = \'Shipped\' AND "ShippedDate" IS NULL')[0] as int) == 188
        (cellsOf(db, '''SELECT COUNT(*) FROM "Orders" o LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
WHERE o."Status" = 'Shipped' AND o."ShippedDate" IS NULL AND i."OrderID" IS NULL''')[0] as int) == 188
        (cellsOf(db, NO_SHIP_DATE_2024)[0] as int) == 178

        where:
        engine << ENGINES
    }

    // --- 4. MISSING DAYS --------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] days-without-orders: 9 of the 1827 days of 2020 to 2024 have no order; orders come in on weekends too"() {
        given:
        def db = sqlFor(engine)

        expect:
        rowsOf(db, script("days-without-orders")).collect { it[0].toString().take(10) } == NO_ORDER_DAYS
        (cellsOf(db, 'SELECT COUNT(DISTINCT CAST("OrderDate" AS DATE)) FROM "Orders"')[0] as int) == 1827 - 9
        (cellsOf(db, 'SELECT COUNT(*) FROM "Orders" WHERE EXTRACT(DOW FROM "OrderDate") IN (0, 6)')[0] as int) == 2828

        where:
        engine << ENGINES
    }

    // --- 5. THE TRAP: A MONTH WITH NO ROW ---------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-trap: Bramble Grocers' months with an order, compared row to row, make one run of 59 months, January 2020 to December 2024"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, 'SELECT "CompanyName" FROM "Customers" WHERE "CustomerID" = \'BRAM2\'')) == norm([["Bramble Grocers"]])
        norm(rowsOf(db, script("bramble-months-no-spine"))) == norm([[1, true, "2020-01-01", "2024-12-01", 59]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-spine: all 60 months first: 3 runs, 6 months with orders, July 2020 without, 53 with; the first way sees the gap without a calendar"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("bramble-month-spine"))) == norm([
                [1, true, "2020-01-01", "2020-06-01", 6], [2, false, "2020-07-01", "2020-07-01", 1], [3, true, "2020-08-01", "2024-12-01", 53]])
        6 + 1 + 53 == 60
        // the first way counts the calendar (year * 12 + month), not the rows: two islands, 6 and 53 months
        norm(rowsOf(db, script("runs-for-the-chart")).findAll { it[0] == "Bramble Grocers" }) ==
                norm([["Bramble Grocers", "2020-01-01", 6], ["Bramble Grocers", "2020-08-01", 53]])

        where:
        engine << ENGINES
    }

    // --- 6. TWO ORDERS IN ONE MONTH ---------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-duplicates: Dune Provisions ordered in all 60 months, 221 orders: without DISTINCT 162 runs, with DISTINCT 1 run of 60 rows"() {
        given:
        def db = sqlFor(engine)
        String withDistinct = script("customer-runs-no-distinct").replace('  SELECT "CustomerID",\n', '  SELECT DISTINCT "CustomerID",\n')

        expect:
        norm(rowsOf(db, 'SELECT "CompanyName" FROM "Customers" WHERE "CustomerID" = \'DUNEP\'')) == norm([["Dune Provisions"]])
        norm(rowsOf(db, script("customer-runs-no-distinct"))) == norm([[162, 221]])
        withDistinct.contains("SELECT DISTINCT")
        norm(rowsOf(db, withDistinct)) == norm([[1, 60]])

        where:
        engine << ENGINES
    }

    // --- 7. SALES' ANSWER, AND THE CHART ----------------------------------------------------------------------------

    @Unroll
    def "[#engine] longest-runs: 32 customers with a run of 12 months or more; Golden Supermarket stopped in March 2023, 12 ordered in all 60 months"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("longest-runs")))

        expect:
        rows == norm(LONGEST)
        rows.count { it[1] == plain(60) } == 12
        rows.findAll { it[2] != "2024-12-01" } == norm([["Golden Supermarket", 39, "2023-03-01"]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-chart: the 87 runs of those 32 customers, as the video draws them; each customer's longest is longest-runs' figure"() {
        given:
        def db = sqlFor(engine)
        def rows = norm(rowsOf(db, script("runs-for-the-chart")))

        expect:
        rows == norm(CHART)
        rows.groupBy { it[0] }.collectEntries { k, v -> [k, v.collect { it[2] as int }.max()] } ==
                LONGEST.collectEntries { [it[0], it[1]] }
        // the customers lower down come back again and again: Emerald Delicatessen 13 runs, Yarrow Grocers 10
        rows.count { it[0] == "Emerald Delicatessen" } == 13
        rows.count { it[0] == "Yarrow Grocers" } == 10

        where:
        engine << ENGINES
    }

    // --- 8. THE TRAILER ---------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: differences of 9, then 17; Bramble Grocers' 59 months in one run, 6 + 1 + 53 with the calendar; Golden Supermarket's 39 months, to March 2023"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("week-minus-row-number"))).collect { it[4] }.unique() == [17, 9].collect { plain(it) }
        norm(rowsOf(db, script("bramble-months-no-spine")))[0][4] == plain(59)
        norm(rowsOf(db, script("bramble-month-spine"))).collect { it[4] } == [6, 1, 53].collect { plain(it) }
        norm(rowsOf(db, script("longest-runs")))[0] == norm([["Golden Supermarket", 39, "2023-03-01"]])[0]

        where:
        engine << ENGINES
    }

    // --- DATA -------------------------------------------------------------------------------------------------------

    private static final List<List> DIFFERENCE_FIRST_9 = [
            ["2024-10-28", 1, 44, 27, 17], ["2024-08-26", 4, 35, 26, 9], ["2024-08-19", 7, 34, 25, 9],
            ["2024-08-12", 7, 33, 24, 9], ["2024-08-05", 5, 32, 23, 9], ["2024-07-29", 7, 31, 22, 9],
            ["2024-07-22", 6, 30, 21, 9], ["2024-07-15", 8, 29, 20, 9], ["2024-07-08", 6, 28, 19, 9]]

    private static final List<List> ISLANDS = [["2024-03-04", "2024-08-26", 26, 177], ["2024-10-28", "2024-10-28", 1, 1]]

    private static final List<List> RUNS = [
            [1, "2024-01-01", "2024-02-26", 9, 0], [2, "2024-03-04", "2024-08-26", 26, 177], [3, "2024-09-02", "2024-10-21", 8, 0],
            [4, "2024-10-28", "2024-10-28", 1, 1], [5, "2024-11-04", "2024-12-30", 9, 0]]

    private static final List<List> GAPS_FIRST_6 = [[46, 46, 1], [148, 148, 1], [167, 167, 1], [259, 259, 1], [268, 268, 1], [291, 292, 2]]

    private static final List<String> NO_ORDER_DAYS = ["2020-02-01", "2020-02-28", "2020-03-15", "2020-06-04", "2021-06-27",
                                                      "2021-12-17", "2022-06-27", "2024-01-15", "2024-09-02"]

    private static final List<List> LONGEST = [
            ["Golden Supermarket", 39, "2023-03-01"],
            ["Dune Provisions", 60, "2024-12-01"], ["Elm Wholefoods", 60, "2024-12-01"], ["Fjord Foods", 60, "2024-12-01"],
            ["Juniper Pantry", 60, "2024-12-01"], ["Juniper Trading", 60, "2024-12-01"], ["Nordic Delicatessen", 60, "2024-12-01"],
            ["Olive Foods", 60, "2024-12-01"], ["Quayside Traders", 60, "2024-12-01"], ["Valley Delicatessen", 60, "2024-12-01"],
            ["Valley Trading", 60, "2024-12-01"], ["Willow Grocers", 60, "2024-12-01"], ["Yarrow Pantry", 60, "2024-12-01"],
            ["Bramble Grocers", 53, "2024-12-01"], ["Alpine Provisions", 49, "2024-12-01"], ["Golden Pantry", 44, "2024-12-01"],
            ["Tundra Pantry", 41, "2024-12-01"], ["Valley Food Hall", 36, "2024-12-01"], ["Alpine Kitchen", 32, "2024-12-01"],
            ["Alpine Stores", 30, "2024-12-01"], ["Upland Delicatessen", 30, "2024-12-01"], ["Yarrow Trading", 29, "2024-12-01"],
            ["Olive Pantry", 26, "2024-12-01"], ["Golden Food Hall", 24, "2024-12-01"], ["Amber Grocers", 23, "2024-12-01"],
            ["Quayside Food Hall", 18, "2024-12-01"], ["Yarrow Grocers", 18, "2024-12-01"], ["Zenith Food Hall", 17, "2024-12-01"],
            ["Coastal Grocers", 16, "2024-12-01"], ["Baltic Supermarket", 14, "2024-12-01"], ["Emerald Grocers", 14, "2024-12-01"],
            ["Emerald Delicatessen", 13, "2024-12-01"]]

    /** runs-for-the-chart's rows, customer | first month | months: the bars the-chart draws (the video's RUNS_CHART) */
    private static final List<List> CHART = '''
            Alpine Kitchen|2021-07-01|9
            Alpine Kitchen|2022-05-01|32
            Alpine Provisions|2020-12-01|49
            Alpine Stores|2020-01-01|30
            Alpine Stores|2022-08-01|1
            Alpine Stores|2022-10-01|1
            Alpine Stores|2022-12-01|22
            Alpine Stores|2024-11-01|2
            Amber Grocers|2020-01-01|3
            Amber Grocers|2020-05-01|1
            Amber Grocers|2020-07-01|7
            Amber Grocers|2021-03-01|11
            Amber Grocers|2022-03-01|10
            Amber Grocers|2023-02-01|23
            Baltic Supermarket|2023-11-01|14
            Bramble Grocers|2020-01-01|6
            Bramble Grocers|2020-08-01|53
            Coastal Grocers|2020-01-01|16
            Coastal Grocers|2021-06-01|7
            Coastal Grocers|2022-02-01|1
            Coastal Grocers|2022-04-01|11
            Coastal Grocers|2023-04-01|5
            Coastal Grocers|2023-10-01|15
            Dune Provisions|2020-01-01|60
            Elm Wholefoods|2020-01-01|60
            Emerald Delicatessen|2020-01-01|1
            Emerald Delicatessen|2020-04-01|11
            Emerald Delicatessen|2021-04-01|1
            Emerald Delicatessen|2021-06-01|2
            Emerald Delicatessen|2021-09-01|1
            Emerald Delicatessen|2021-12-01|3
            Emerald Delicatessen|2022-04-01|4
            Emerald Delicatessen|2022-09-01|1
            Emerald Delicatessen|2022-11-01|3
            Emerald Delicatessen|2023-03-01|3
            Emerald Delicatessen|2023-07-01|1
            Emerald Delicatessen|2023-10-01|13
            Emerald Delicatessen|2024-12-01|1
            Emerald Grocers|2020-02-01|2
            Emerald Grocers|2020-05-01|14
            Emerald Grocers|2021-10-01|11
            Emerald Grocers|2022-11-01|6
            Emerald Grocers|2023-06-01|2
            Emerald Grocers|2023-10-01|4
            Emerald Grocers|2024-03-01|3
            Emerald Grocers|2024-07-01|6
            Fjord Foods|2020-01-01|60
            Golden Food Hall|2020-01-01|19
            Golden Food Hall|2021-09-01|24
            Golden Food Hall|2023-10-01|15
            Golden Pantry|2021-05-01|44
            Golden Supermarket|2020-01-01|39
            Juniper Pantry|2020-01-01|60
            Juniper Trading|2020-01-01|60
            Nordic Delicatessen|2020-01-01|60
            Olive Foods|2020-01-01|60
            Olive Pantry|2020-01-01|26
            Olive Pantry|2022-04-01|15
            Olive Pantry|2023-08-01|17
            Quayside Food Hall|2021-09-01|9
            Quayside Food Hall|2022-07-01|2
            Quayside Food Hall|2022-10-01|18
            Quayside Food Hall|2024-05-01|3
            Quayside Food Hall|2024-09-01|4
            Quayside Traders|2020-01-01|60
            Tundra Pantry|2021-08-01|41
            Upland Delicatessen|2022-07-01|30
            Valley Delicatessen|2020-01-01|60
            Valley Food Hall|2022-01-01|36
            Valley Trading|2020-01-01|60
            Willow Grocers|2020-01-01|60
            Yarrow Grocers|2020-01-01|1
            Yarrow Grocers|2020-03-01|2
            Yarrow Grocers|2020-06-01|2
            Yarrow Grocers|2020-09-01|18
            Yarrow Grocers|2022-04-01|2
            Yarrow Grocers|2022-07-01|2
            Yarrow Grocers|2022-10-01|8
            Yarrow Grocers|2023-07-01|5
            Yarrow Grocers|2024-01-01|7
            Yarrow Grocers|2024-09-01|4
            Yarrow Pantry|2020-01-01|60
            Yarrow Trading|2020-01-01|20
            Yarrow Trading|2021-12-01|5
            Yarrow Trading|2022-06-01|29
            Yarrow Trading|2024-12-01|1
            Zenith Food Hall|2023-08-01|17
            '''.readLines()*.trim().findAll { it }.collect { l -> def c = l.split(/\|/); [c[0], c[1], c[2] as int] }

    private static final String YEAR_2024_WEEKS =
            "SELECT COUNT(DISTINCT CAST(date_trunc('week', \"OrderDate\") AS DATE)) FROM \"Orders\" WHERE \"OrderDate\" >= DATE '2024-01-01' AND \"OrderDate\" < DATE '2025-01-01'"

    private static final String NO_SHIP_DATE_2024 =
            "SELECT COUNT(*) FROM \"Orders\" WHERE \"Status\" = 'Shipped' AND \"ShippedDate\" IS NULL AND \"OrderDate\" >= DATE '2024-01-01' AND \"OrderDate\" < DATE '2025-01-01'"

    // --- HELPERS ----------------------------------------------------------------------------------------------------

    private static final String DIR = "../courses/learnsql/series3-advanced/12-gaps-and-islands/scripts/"

    private static String script(String name) { new File(DIR + name + ".sql").text }

    /** The first row's cells, by position. */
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

    /** Numbers by value (DuckDB's BIGINT and PostgreSQL's NUMERIC compare as numbers), dates as yyyy-MM-dd, booleans and
     *  anything else by its text. */
    private static Object plain(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        if (v instanceof java.util.Date || v instanceof java.time.temporal.Temporal) return v.toString().take(10)
        v.toString()
    }
}
