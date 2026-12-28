package datazeus.learnsql.series3._15

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _15
 * "Cohorts & Repeat-Purchase Analysis — Measuring Who Comes Back, and When".
 *
 * Runs on NORTHWIND COMPANY L (schema northwind_co_l: 20,000 customers, 1,000,000 orders) on BOTH engines, each
 * re-checksummed against `_dataset_info` before any assertion (NorthwindCoGateSpec, scale "l"). The learner installs L in
 * this lesson, the way the Learn Data page says. Every figure the video's first draft (silent, 2026-12-28) and its trailer
 * put in front of a learner is asserted here; the article, the koans and the Short come after the owner's Studio check and
 * add their own sections then. The lesson's scripts, and the sections that run them:
 *
 *    company-l                                    §1 Company L, installed: 20,000 customers, 4,000 since 2020
 *    first-orders-by-year, who-is-new             §2 the first order in the data is not a new customer
 *    cohorts                                      §3 the cohorts: each joiner's first purchase month
 *    retention-grid                               §4 the grid (3 · 00's FILTER), and its triangle of zeros
 *    retention-by-month                           §5 one row per cohort and month it has lived, the per cent, and the
 *                                                    heatmap the video draws from it
 *    came-back, quiet-2023                        §6 came back within 30, 90, 365 days; a quiet year is not churn
 *
 * §7 asserts the trailer's numbers.
 *
 * ── WHO IS A NEW CUSTOMER ─────────────────────────────────────────────────────────────────────────
 * A customer created in 2020 or later ("Customers"."CreatedAt", the generator's joiners: 4,000 on L). A cohort is the
 * month of a joiner's first purchase, and a purchase is an order that is not 'Cancelled'; 597 joiners never bought, so
 * they are in no cohort, and the video says so.
 *
 * ── ONE FORM FOR BOTH ENGINES ────────────────────────────────────────────────────────────────────
 * Every script runs unchanged on both engines. date_trunc gives a DATE on DuckDB and a timestamp on PostgreSQL, so the
 * scripts CAST it to DATE; EXTRACT and ROUND give a BIGINT or DOUBLE on DuckDB and a NUMERIC on PostgreSQL, compared
 * here by value.
 *
 * ── THE HAND-OVER ─────────────────────────────────────────────────────────────────────────────────
 * Series 3 · 12 ends on Mnemosyne's "Next lesson: Cohorts and Repeat-Purchase Analysis." and Leo's "Good: which customers
 * come back, and how soon."; that lesson has no article yet (its video is a silent draft), so the hand-over is asserted
 * when its article is written.
 *
 * ── NOTHING HERE CREATES ANYTHING ─────────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class CohortsAndRepeatPurchaseSpec extends NorthwindCoGateSpec {

    @Override
    protected String scale() { "l" }

    // --- 1. COMPANY L -----------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] company-l: 20,000 customers, 4,000 of them joined in 2020 or later, 1,000,000 orders"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("company-l"))) == norm([[20000, 4000, 1000000]])

        where:
        engine << ENGINES
    }

    // --- 2. THE FIRST ORDER IN THE DATA -----------------------------------------------------------------------------

    @Unroll
    def "[#engine] first-orders: a first order per customer, by year: 12,030, 2,667, 1,836, 1,437 and 879, 18,849 in all"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("first-orders-by-year")))

        expect:
        rows == norm(FIRST_ORDERS)
        rows.collect { it[1] as int }.sum() == 18849

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] who-is-new: of the 18,849 first orders, 3,403 are customers who joined in 2020 or later; 15,446 were customers already; 2024: 879, 600 new"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("who-is-new")))

        expect:
        rows == norm(WHO_IS_NEW)
        rows.collect { it[1] as int }.sum() == 18849
        rows.collect { it[2] as int }.sum() == 3403
        18849 - 3403 == 15446
        rows.last()[1] as int == 879 && rows.last()[2] as int == 600

        where:
        engine << ENGINES
    }

    // --- 3. THE COHORTS ---------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-cohorts: 54 monthly cohorts, July 2020 to December 2024, of 9 to 107 customers, 3,403 in all; 4,000 - 3,403 = 597 never bought"() {
        given:
        def db = sqlFor(engine)
        def rows = norm(rowsOf(db, script("cohorts")))
        def sizes = rows.collect { it[1] as int }

        expect:
        rows.size() == 54
        rows.take(9) == norm(COHORTS_FIRST_9)
        rows.first()[0] == "2020-07-01" && rows.last()[0] == "2024-12-01"
        sizes.min() == 9 && sizes.max() == 107
        sizes.sum() == 3403
        4000 - 3403 == 597
        // a cancelled order is not a purchase: a joiner whose only orders were cancelled is in no cohort
        (cellsOf(db, NEVER_BOUGHT)[0] as int) == 597

        where:
        engine << ENGINES
    }

    // --- 4. THE GRID, AND ITS TRIANGLE ------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-grid: Size and the customers back in months 1, 2, 3, 6 and 12, one row per cohort; July 2020: 9, then 7, 7, 7, 4, 6"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("retention-grid")))

        expect:
        rows.size() == 54
        rows.take(9) == norm(GRID_FIRST_9)
        rows.collect { it[1] as int }.sum() == 3403

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-triangle: a cohort's month k is 0 exactly when the data ends before it (December 2024 has 28, then five 0s); every month it has lived has a customer back"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("retention-grid")))

        expect:
        rows.takeRight(7) == norm(GRID_LAST_7)
        rows.every { r ->
            int age = monthsBetween(r[0] as String, "2024-12-01")
            [1, 2, 3, 6, 12].withIndex().every { k, i -> ((r[2 + i] as int) == 0) == (k > age) }
        }

        where:
        engine << ENGINES
    }

    // --- 5. ONE ROW PER COHORT AND MONTH, THE PER CENT, THE HEATMAP ---------------------------------------------------

    @Unroll
    def "[#engine] per-cent: 1,485 rows = 1 + 2 + ... + 54, one per cohort and month it has lived; the share is month k over month 0, July 2020: 100, 78, 78, 78, 89 ..."() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("retention-by-month")))

        expect:
        rows.size() == 1485 && (1..54).sum() == 1485
        rows.take(13) == norm(BY_MONTH_FIRST_13)
        rows.groupBy { it[0] }.every { c, v -> v.collect { it[1] as int } == (0..monthsBetween(c as String, "2024-12-01")).toList() }
        rows.groupBy { it[0] }.every { c, v ->
            int size = v[0][2] as int
            v.every { (it[3] as BigDecimal) == (100.0 * (it[2] as int) / size).setScale(0, java.math.RoundingMode.HALF_UP) }
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-heatmap: the cells the video draws; month 1 is 55 to 85% for the 2020 cohorts, 28 to 49% for 2022 and 2023"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("retention-by-month")))
        def m1 = { String years -> rows.findAll { (it[1] as int) == 1 && it[0].take(4) in years.split(",").toList() }.collect { it[3] as int } }

        expect:
        rows.groupBy { it[0] }.collect { c, v -> c + "|" + v.collect { (it[3] as BigDecimal).toPlainString() }.join(" ") } == HEAT
        m1("2020").min() == 55 && m1("2020").max() == 85
        m1("2022,2023").min() == 28 && m1("2022,2023").max() == 49

        where:
        engine << ENGINES
    }

    // --- 6. CAME BACK, AND A QUIET YEAR -----------------------------------------------------------------------------

    @Unroll
    def "[#engine] came-back: of 3,403 buyers, 1,411 (41%) buy again within 30 days, 1,986 (58%) within 90, 2,633 (77%) within 365; 509 (15%) never"() {
        given:
        def r = norm(rowsOf(sqlFor(engine), script("came-back")))[0].collect { it as int }

        expect:
        r == [3403, 1411, 1986, 2633, 509]
        r.drop(1).collect { Math.round(100.0 * it / r[0]) } == [41, 58, 77, 15]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] quiet-2023: 392 joiners who had bought before 2023 had no order in all of 2023; 160 of them bought again in 2024"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("quiet-2023"))) == norm([[392, 160]])

        where:
        engine << ENGINES
    }

    // --- 7. THE TRAILER ---------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: 18,849 first orders, 3,403 new customers; December 2024's row: 28, then 0s; 41% back within 30 days"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("who-is-new"))).collect { it[1] as int }.sum() == 18849
        norm(rowsOf(db, script("cohorts"))).collect { it[1] as int }.sum() == 3403
        norm(rowsOf(db, script("retention-grid"))).last() == norm([["2024-12-01", 28, 0, 0, 0, 0, 0]])[0]
        norm(rowsOf(db, script("came-back")))[0][1] == plain(1411)

        where:
        engine << ENGINES
    }

    // --- DATA -------------------------------------------------------------------------------------------------------

    private static final List<List> FIRST_ORDERS = [[2020, 12030], [2021, 2667], [2022, 1836], [2023, 1437], [2024, 879]]

    private static final List<List> WHO_IS_NEW = [[2020, 12030, 226], [2021, 2667, 809], [2022, 1836, 869], [2023, 1437, 899], [2024, 879, 600]]

    private static final List<List> COHORTS_FIRST_9 = [
            ["2020-07-01", 9], ["2020-08-01", 27], ["2020-09-01", 36], ["2020-10-01", 48], ["2020-11-01", 50],
            ["2020-12-01", 56], ["2021-01-01", 46], ["2021-02-01", 67], ["2021-03-01", 57]]

    private static final List<List> GRID_FIRST_9 = [
            ["2020-07-01", 9, 7, 7, 7, 4, 6], ["2020-08-01", 27, 23, 20, 24, 24, 20], ["2020-09-01", 36, 22, 23, 25, 27, 26],
            ["2020-10-01", 48, 38, 31, 33, 33, 30], ["2020-11-01", 50, 31, 30, 30, 29, 29], ["2020-12-01", 56, 31, 27, 30, 32, 37],
            ["2021-01-01", 46, 27, 26, 29, 29, 27], ["2021-02-01", 67, 36, 38, 31, 27, 29], ["2021-03-01", 57, 20, 31, 29, 34, 30]]

    private static final List<List> GRID_LAST_7 = [
            ["2024-06-01", 48, 7, 7, 8, 9, 0], ["2024-07-01", 31, 2, 3, 5, 0, 0], ["2024-08-01", 29, 3, 7, 6, 0, 0],
            ["2024-09-01", 30, 5, 1, 1, 0, 0], ["2024-10-01", 29, 4, 2, 0, 0, 0], ["2024-11-01", 36, 7, 0, 0, 0, 0],
            ["2024-12-01", 28, 0, 0, 0, 0, 0]]

    private static final List<List> BY_MONTH_FIRST_13 = [
            ["2020-07-01", 0, 9, 100], ["2020-07-01", 1, 7, 78], ["2020-07-01", 2, 7, 78], ["2020-07-01", 3, 7, 78],
            ["2020-07-01", 4, 8, 89], ["2020-07-01", 5, 8, 89], ["2020-07-01", 6, 4, 44], ["2020-07-01", 7, 7, 78],
            ["2020-07-01", 8, 8, 89], ["2020-07-01", 9, 6, 67], ["2020-07-01", 10, 7, 78], ["2020-07-01", 11, 8, 89],
            ["2020-07-01", 12, 6, 67]]

    /** retention-by-month's per cents, one line per cohort, months 0 to its last: the cells the-heatmap draws (the video's HEAT) */
    private static final List<String> HEAT = '''
            2020-07-01|100 78 78 78 89 89 44 78 89 67 78 89 67 67 67 67 78 78 89 67 78 89 67 67 89 56 56 78 78 89 78 78 67 89 78 67 78 56 89 78 78 89 78 89 89 78 67 78 78 67 78 78 78 89
            2020-08-01|100 85 74 89 93 85 89 85 89 89 81 96 74 81 81 85 93 81 85 89 96 78 89 89 81 89 81 89 85 81 85 93 74 85 85 85 74 85 85 93 89 96 93 85 89 85 89 81 74 89 74 89 85
            2020-09-01|100 61 64 69 58 78 75 72 72 69 83 56 72 75 78 75 75 78 69 67 72 72 61 69 69 69 78 69 64 69 67 64 67 61 64 64 64 69 64 72 69 64 69 67 61 67 69 58 58 69 61 72
            2020-10-01|100 79 65 69 75 69 69 75 71 71 58 69 63 69 69 65 69 60 67 65 71 71 63 67 73 67 67 65 65 69 58 60 65 60 65 60 67 63 60 60 73 56 60 63 71 54 50 58 63 60 63
            2020-11-01|100 62 60 60 50 58 58 60 52 46 52 50 58 64 52 66 60 54 44 50 58 48 52 56 58 58 62 60 56 52 46 50 52 52 38 62 68 70 58 52 52 60 52 52 56 46 54 58 62 70
            2020-12-01|100 55 48 54 52 55 57 66 55 55 55 63 66 59 59 61 59 68 54 55 57 55 54 61 55 61 48 57 63 57 54 59 39 52 59 57 52 52 57 48 52 52 52 45 45 59 63 61 64
            2021-01-01|100 59 57 63 54 61 63 46 57 67 67 63 59 59 61 63 57 59 65 50 63 52 65 59 63 61 50 57 52 57 54 43 57 63 52 57 57 54 50 57 46 54 59 41 50 48 61 61
            2021-02-01|100 54 57 46 45 49 40 45 51 57 54 55 43 51 48 49 37 42 43 58 43 63 52 43 51 52 43 46 52 51 33 52 51 49 45 48 52 57 45 43 58 43 49 48 43 49 51
            2021-03-01|100 35 54 51 49 42 60 46 51 61 53 54 53 56 53 56 49 42 46 51 58 58 47 51 46 47 46 49 47 44 47 46 54 53 47 54 40 49 46 49 51 44 51 49 54 51
            2021-04-01|100 58 54 58 44 54 52 58 65 56 54 50 48 54 60 44 46 56 54 58 52 58 52 58 54 58 56 54 54 48 50 52 54 52 56 50 48 54 50 52 44 48 50 54 60
            2021-05-01|100 48 44 39 50 47 50 53 52 41 48 56 52 47 47 42 42 48 47 50 48 48 39 44 41 47 53 45 50 44 50 48 50 44 52 45 45 42 48 47 48 42 44 53
            2021-06-01|100 49 46 41 43 51 57 46 52 49 52 51 46 52 44 49 52 54 51 46 48 48 49 56 52 51 37 51 49 49 49 54 46 48 51 49 48 49 51 49 54 52 56
            2021-07-01|100 44 44 45 52 50 43 51 49 51 48 51 53 43 44 55 55 58 49 48 43 43 56 49 51 41 42 45 50 49 44 42 49 47 38 45 45 43 49 43 45 45
            2021-08-01|100 52 48 55 59 61 56 53 45 52 48 45 45 56 52 58 55 56 48 56 53 53 47 50 52 44 52 55 48 52 42 42 44 41 47 52 38 53 55 53 45
            2021-09-01|100 48 47 51 43 52 45 51 47 43 55 49 53 47 61 49 43 44 44 53 47 56 48 45 51 47 49 53 45 49 47 44 49 48 48 43 39 44 52 61
            2021-10-01|100 52 46 46 48 51 45 44 48 44 37 48 41 52 46 48 49 49 45 49 42 46 34 44 46 51 51 46 45 45 45 44 46 49 45 48 48 51 52
            2021-11-01|100 44 44 40 44 41 40 41 45 35 43 41 47 44 51 40 40 40 45 41 41 37 45 32 51 45 45 39 41 45 47 41 48 40 40 45 49 47
            2021-12-01|100 45 49 45 47 39 41 39 39 45 45 48 46 40 40 47 43 43 37 42 41 41 41 42 43 39 46 41 40 35 41 39 33 47 41 49 42
            2022-01-01|100 40 40 37 43 40 39 31 36 41 45 43 39 39 36 41 31 44 39 36 39 44 43 43 43 44 37 43 40 41 33 33 41 41 47 43
            2022-02-01|100 30 32 40 22 40 29 30 32 33 35 27 29 24 33 32 24 30 32 35 33 33 30 29 30 32 29 32 32 38 32 33 29 48 32
            2022-03-01|100 39 42 37 40 39 45 33 49 45 34 48 40 42 45 36 33 36 39 36 46 43 43 48 40 37 40 34 33 36 43 39 45 45
            2022-04-01|100 47 39 44 41 40 50 49 50 40 46 50 41 44 49 34 40 47 39 44 51 47 41 53 53 41 47 50 37 43 50 59 57
            2022-05-01|100 39 46 34 39 40 50 40 40 44 43 44 38 41 43 36 44 48 51 39 41 41 43 41 38 44 36 35 36 39 41 49
            2022-06-01|100 39 34 36 38 36 41 39 34 42 33 38 36 34 36 39 44 44 44 42 30 41 33 38 33 33 28 28 31 41 44
            2022-07-01|100 38 41 34 42 47 41 45 39 39 45 35 36 34 39 41 50 51 46 49 42 41 42 41 39 41 41 38 46 47
            2022-08-01|100 38 31 41 34 27 27 31 36 36 28 36 28 19 34 36 31 30 33 36 31 28 25 34 31 30 28 44 45
            2022-09-01|100 46 47 54 50 47 50 43 39 47 43 49 46 47 49 49 51 44 44 47 49 47 43 33 44 47 54 57
            2022-10-01|100 44 48 44 39 38 36 34 39 39 33 39 38 31 42 38 38 31 41 33 39 36 38 41 42 41 48
            2022-11-01|100 49 45 44 48 44 48 45 41 33 43 47 44 44 40 43 44 49 42 40 45 43 43 44 51 48
            2022-12-01|100 36 29 33 31 29 29 34 28 36 30 39 33 32 33 38 34 32 32 32 31 31 37 31 41
            2023-01-01|100 45 47 42 48 40 48 40 45 53 52 47 44 39 48 52 44 45 45 42 44 44 47 45
            2023-02-01|100 46 41 48 48 40 35 54 46 43 56 44 46 49 46 48 49 41 37 43 48 51 51
            2023-03-01|100 35 41 37 42 40 44 38 40 47 42 38 35 41 35 41 45 24 44 45 38 49
            2023-04-01|100 43 40 37 32 39 37 44 48 39 43 36 39 42 44 45 35 44 40 45 48
            2023-05-01|100 28 28 31 36 43 31 36 34 32 41 36 32 38 41 28 34 31 39 47
            2023-06-01|100 36 32 40 33 35 39 38 35 39 31 38 38 35 38 31 38 42 36
            2023-07-01|100 49 47 49 49 54 47 38 50 47 49 51 41 50 49 46 57 56
            2023-08-01|100 47 46 51 46 42 42 39 44 42 46 44 32 27 29 51 44
            2023-09-01|100 46 47 50 41 43 39 39 43 36 41 33 37 36 43 46
            2023-10-01|100 43 51 45 41 43 48 41 39 41 37 39 48 43 41
            2023-11-01|100 46 41 43 38 39 37 34 39 36 36 38 37 43
            2023-12-01|100 35 29 32 33 33 36 35 35 39 35 40 37
            2024-01-01|100 39 41 43 43 43 28 33 32 41 43 42
            2024-02-01|100 39 38 32 38 34 30 34 40 47 40
            2024-03-01|100 32 32 35 37 26 41 40 38 40
            2024-04-01|100 30 43 30 30 32 35 35 40
            2024-05-01|100 29 47 29 38 44 40 42
            2024-06-01|100 15 15 17 21 25 19
            2024-07-01|100 6 10 16 13 13
            2024-08-01|100 10 24 21 24
            2024-09-01|100 17 3 3
            2024-10-01|100 14 7
            2024-11-01|100 19
            2024-12-01|100
            '''.readLines()*.trim().findAll { it }

    private static final String NEVER_BOUGHT = '''SELECT COUNT(*) FROM "Customers" c
        WHERE c."CreatedAt" >= DATE '2020-01-01'
          AND NOT EXISTS (SELECT 1 FROM "Orders" o WHERE o."CustomerID" = c."CustomerID" AND o."Status" <> 'Cancelled')'''

    // --- HELPERS ----------------------------------------------------------------------------------------------------

    private static final String DIR = "../courses/learnsql/series3-advanced/15-cohorts-and-repeat-purchase/scripts/"

    private static String script(String name) { new File(DIR + name + ".sql").text }

    /** Whole months from one yyyy-MM-01 to another. */
    private static int monthsBetween(String from, String to) {
        (to.take(4) as int) * 12 + (to.substring(5, 7) as int) - (from.take(4) as int) * 12 - (from.substring(5, 7) as int)
    }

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

    /** Numbers by value (DuckDB's BIGINT and DOUBLE and PostgreSQL's NUMERIC compare as numbers), dates as yyyy-MM-dd,
     *  booleans and anything else by its text. */
    private static Object plain(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        if (v instanceof java.util.Date || v instanceof java.time.temporal.Temporal) return v.toString().take(10)
        v.toString()
    }
}
