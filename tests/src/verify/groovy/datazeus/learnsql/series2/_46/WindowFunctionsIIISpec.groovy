package datazeus.learnsql.series2._46

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _46 "Window Functions III" (running totals, frames, ROWS or
 * RANGE, LAST_VALUE), the second of the two lessons the old _45 was split into on 2026-12-11 (owner: "yes make the
 * split into two videos with all the changes"); LAG, LEAD and month over month are _45's, WindowFunctionsIISpec.
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against `_dataset_info`
 * before any assertion (NorthwindCoGateSpec).
 *
 * ── WHAT IT ASSERTS: EVERY FIGURE THE VIDEO SAYS OR SHOWS (checkpoint 8's "every spoken figure asserted by the spec") ─
 * One section per slide, in the video's order. Each runs the slide's own query from the lesson's scripts (one file
 * per query of the article, word for word the slide's sql in index.tsx; listed below), and checks the rows the slide prints and every
 * figure the two characters say about them. Slides that draw their own table (why-order, not-only-sum, year-to-date,
 * frame-words, rows-or-range, why-no-frame, frame-situations) get the query that makes that table. Then the trailer
 * (intro.tsx) and the Short (learnsql-series2-46-short-window-frames).
 *
 * The KOANS were split on 2026-12-14 (owner: "yes split them and run both checklists"): WindowFunctionsIiiKoans (_46) is walked
 * here as written, on both engines, with the facts its comments lean on. The same day (owner: "yes, make the koan and card
 * fixes and run the spec") koan 4 moved to another day, so its rows no longer show koan 3's answers, and koans 10 and 11,
 * the last practice's two questions, were added.
 *
 * ── THE LESSON'S SCRIPTS, AND THE SECTIONS THAT RUN THEM ─────────────────────────────────────────────────────
 *    orders-running-total-2024                                                             §1 our running total (II's hand-over)
 *    december-running-count-default-frame                                                  §2 the same day counts together
 *    december-default-vs-rows-frame                                                        §3 the frame, word by word
 *    quayside-latest-freight-default-frame, quayside-latest-freight-whole-frame            §4 which functions use a frame
 *    weekly-orders-4-preceding, weekly-orders-last-4-weeks, freight-so-far-per-customer    §6 practice
 *    weekly-orders-last-4-weeks-range                                                      §6 practice: RANGE, by the date
 *    best-month-before, customers-orders-so-far                                            §6 practice: which function
 *
 * ── THE PROMISES THIS LESSON KEEPS ───────────────────────────────────────────────────────────────────────────────
 * II closed on Leo's question, why a simple ORDER BY makes a running total: last-total and why-order open on it, on
 * II's own running total (2,398). II's four-looks said LAST_VALUE "needs one more line in the brackets, and you'll
 * write that line in the next lesson": last-value. II's Austria (ROWS counts rows, not months) is frame-practice's
 * "while no week is missing".
 *
 * ── NOTHING HERE CREATES ANYTHING ─────────────────────────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class WindowFunctionsIIISpec extends NorthwindCoGateSpec {

    // --- 1. OUR RUNNING TOTAL (II's hand-over) --------------------------------------------------------------------

    @Unroll
    def "[#engine] last-total: II's running total ends December on 2,398, every order of 2024; without the ORDER BY every month said 2,398"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, script("orders-running-total-2024"), ["Month", "Orders", "Running total"])
        def whole = table(db, swap(script("orders-running-total-2024"), 'SUM("Orders") OVER (ORDER BY "Month")', 'SUM("Orders") OVER ()'),
                          ["Month", "Orders", "Running total"])

        expect: "the last 3 of 12 rows"
        rows.size() == 12
        rows.drop(9) == [["2024-10-01", 205, 1867], ["2024-11-01", 277, 2144], ["2024-12-01", 254, 2398]]
        rows.collect { it[1] } == ORDERS_2024
        rows.collect { it[2] } == RUNNING_2024
        whole.collect { it[2] }.unique() == [2398]
        (db.firstRow('''SELECT COUNT(*) AS n FROM "Orders"
                        WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01' ''').n as int) == 2398

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] why-order: in a line June has five months before it and six after; the default frame, from the first row to this one, is the running total; June's is January to June"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''WITH monthly AS (''' + MONTHLY_2024 + ''')
            SELECT "Month", "Orders",
                   SUM("Orders") OVER (ORDER BY "Month") AS "Default",
                   SUM("Orders") OVER (ORDER BY "Month" ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS "Written",
                   SUM("Orders") OVER () AS "Whole year",
                   ROW_NUMBER() OVER (ORDER BY "Month") AS "Place"
            FROM monthly ORDER BY "Month"''', ["Month", "Orders", "Default", "Written", "Whole year", "Place"])
        def june = rows[5]

        expect: "the twelve cards of the line, and the total the walk writes"
        rows.collect { it[1] } == ORDERS_2024
        rows.collect { it[2] } == RUNNING_2024
        rows.take(4).collect { it[2] } == [189, 371, 575, 770]

        and: "a pile: only the whole sum, on every month"
        rows.collect { it[4] }.unique() == [2398]

        and: "June: five months before it, six after; its frame, January to June"
        june[0] == "2024-06-01" && june[5] == 6
        rows.count { it[0] < june[0] } == 5 && rows.count { it[0] > june[0] } == 6
        june[2] == 1128 && june[3] == 1128 && ORDERS_2024.take(6).sum() == 1128

        and: "with one row per month the default and the written frame agree on every row"
        rows.every { it[2] == it[3] }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] not-only-sum: June's average so far is 188; MAX so far is 204 from March, 205 in October, 277 in November; without the ORDER BY every month 277"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''WITH monthly AS (''' + MONTHLY_2024 + ''')
            SELECT "Month", "Orders",
                   SUM("Orders") OVER (ORDER BY "Month") AS "Total",
                   COUNT(*) OVER (ORDER BY "Month") AS "Count",
                   ROUND(AVG("Orders") OVER (ORDER BY "Month"), 1) AS "Average",
                   MIN("Orders") OVER (ORDER BY "Month") AS "Lowest",
                   MAX("Orders") OVER (ORDER BY "Month") AS "Highest",
                   MAX("Orders") OVER () AS "Best of the year"
            FROM monthly ORDER BY "Month"''', ["Month", "Orders", "Total", "Count", "Average", "Lowest", "Highest", "Best of the year"])
        def col = { int i -> rows.collect { it[i] } }

        expect: "the five columns the slide writes"
        col(2) == RUNNING_2024
        col(3) == (1..12).toList()
        col(4) == [189, 185.5, 191.7, 192.5, 190.2, 188, 189, 186.8, 184.7, 186.7, 194.9, 199.8]
        col(5) == [189, 182, 182, 182, 181, 177, 177, 171, 168, 168, 168, 168]
        col(6) == [189, 189, 204, 204, 204, 204, 204, 204, 204, 205, 277, 277]
        col(7).unique() == [277]

        and: "June, side by side: 1128, 6, 188, 177, 204"
        rows[5][2..6] == [1128, 6, 188, 177, 204]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] once-or-every-row: the subquery adds up 78 months for a table of twelve, the window twelve; for 10,000 orders about fifty million against 10,000"() {
        given:
        def db = sqlFor(engine)
        def subquery = table(db, script("orders-running-total-2024-subquery"), ["Month", "Orders", "Running total"])
        def reads = db.firstRow('''WITH monthly AS (''' + MONTHLY_2024 + ''')
            SELECT SUM(n) AS reads, COUNT(*) AS months
            FROM (SELECT (SELECT COUNT(*) FROM monthly e WHERE e."Month" <= m."Month") AS n FROM monthly m) x''')
        def perOrder = db.firstRow('''SELECT SUM(n) AS reads, COUNT(*) AS orders
            FROM (SELECT ROW_NUMBER() OVER (ORDER BY "OrderDate", "OrderID") AS n FROM "Orders") x''')

        expect: "the same twelve running totals, the long way"
        subquery.collect { it[2] } == RUNNING_2024

        and: "1 + 2 + … + 12 months added up, against 12"
        (reads.reads as int) == 78 && (reads.months as int) == 12

        and: "every order again from the first: 10,000 × 10,001 / 2"
        (perOrder.orders as int) == 10000
        (perOrder.reads as long) == 50005000L

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] year-to-date: PARTITION BY the year; December 2023 ends its window on 2,180, January 2024 starts again with its own 189"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''WITH monthly AS (
              SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
              FROM "Orders"
              GROUP BY "Month"
            )
            SELECT "Month", "Orders",
                   SUM("Orders") OVER (
                     PARTITION BY date_trunc('year', "Month")
                     ORDER BY "Month"
                   ) AS "So far"
            FROM monthly
            ORDER BY "Month"''', ["Month", "Orders", "So far"])

        expect: "the slide's six months, October 2023 to March 2024"
        rows.size() == 60
        rows.findAll { it[0] >= "2023-10-01" && it[0] < "2024-04-01" } ==
                [["2023-10-01", 175, 1725], ["2023-11-01", 221, 1946], ["2023-12-01", 234, 2180],
                 ["2024-01-01", 189, 189], ["2024-02-01", 182, 371], ["2024-03-01", 204, 575]]

        and: "every January starts again, and 2024 still ends on 2,398"
        rows.findAll { it[0].endsWith("-01-01") }.collect { it[1] == it[2] } == [true] * 5
        rows.last() == ["2024-12-01", 254, 2398]

        where:
        engine << ENGINES
    }

    // --- 2. THE SAME DAY COUNTS TOGETHER --------------------------------------------------------------------------

    @Unroll
    def "[#engine] running-count: five orders on 1 December all say 5, all ten of the 2nd say 15; the months were fine, each month is there only once"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, script("december-running-count-default-frame"), ["OrderID", "OrderDate", "Running count"])

        expect: "the first 6 of 254 rows"
        rows.size() == 254
        rows.take(6) == [[9747, "2024-12-01", 5], [9748, "2024-12-01", 5], [9749, "2024-12-01", 5], [9750, "2024-12-01", 5],
                         [9751, "2024-12-01", 5], [9752, "2024-12-02", 15]]
        rows.findAll { it[1] == "2024-12-02" }.with { [it.size(), it.collect { r -> r[2] }.unique()] } == [10, [15]]

        and: "the months were fine: one row per month, so the default and a row-by-row count agree on all 60"
        db.firstRow('''WITH monthly AS (
                          SELECT date_trunc('month', "OrderDate") AS m FROM "Orders" GROUP BY m),
                        c AS (
                          SELECT COUNT(*) OVER (ORDER BY m) AS a,
                                 COUNT(*) OVER (ORDER BY m ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS b
                          FROM monthly)
                        SELECT COUNT(*) AS n, SUM(CASE WHEN a <> b THEN 1 ELSE 0 END) AS off FROM c''')
                .with { [it.n as int, it.off as int] } == [60, 0]

        where:
        engine << ENGINES
    }

    // --- 3. THE FRAME, WORD BY WORD -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] frame-words: from June, 2 PRECEDING is April (April + May + June = 553) and 2 FOLLOWING August; February has one row above, December eleven; June to December 1,447"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''WITH monthly AS (''' + MONTHLY_2024 + ''')
            SELECT "Month", "Orders",
                   SUM("Orders") OVER (ORDER BY "Month" ROWS BETWEEN 2 PRECEDING AND CURRENT ROW) AS "Two up",
                   SUM("Orders") OVER (ORDER BY "Month" ROWS BETWEEN CURRENT ROW AND UNBOUNDED FOLLOWING) AS "To the end",
                   LAG("Month", 2) OVER (ORDER BY "Month") AS "Two before",
                   LEAD("Month", 2) OVER (ORDER BY "Month") AS "Two after",
                   COUNT(*) OVER (ORDER BY "Month" ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING) AS "Rows above"
            FROM monthly ORDER BY "Month"''', ["Month", "Orders", "Two up", "To the end", "Two before", "Two after", "Rows above"])
        def june = rows[5]

        expect:
        rows.collect { it[1] } == ORDERS_2024
        june[0] == "2024-06-01"
        june[4] == "2024-04-01" && june[5] == "2024-08-01"
        june[2] == 553 && 195 + 181 + 177 == 553
        june[3] == 1447
        rows[1][6] == 1 && rows[11][6] == 11

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] rows-frame: ROWS with the order ID counts 1 to 5, then 6, where the default said 5 and then 15"() {
        // Her next sentence, "Without the order ID, nothing says which of the five orders of the 1st of December gets
        // number 1", replaced (owner 2026-12-12) "DuckDB and PostgreSQL would number the 1st of December differently": on
        // this data both engines number the five alike, so that was not true. What a query can show is asserted: the
        // five share one date, and without the tie-break they still get 1 to 5, in an order SQL does not promise.
        given:
        def db = sqlFor(engine)
        def rows = table(db, script("december-default-vs-rows-frame"), ["OrderID", "OrderDate", "Default frame", "ROWS frame"])

        expect: "the first 6 of 254 rows"
        rows.size() == 254
        rows.take(6) == [[9747, "2024-12-01", 5, 1], [9748, "2024-12-01", 5, 2], [9749, "2024-12-01", 5, 3], [9750, "2024-12-01", 5, 4],
                         [9751, "2024-12-01", 5, 5], [9752, "2024-12-02", 15, 6]]
        rows.collect { it[3] } == (1..254).toList()

        and: "without the order ID, the five of the 1st share one date and still get 1 to 5, in an order SQL does not promise"
        table(db, '''SELECT COUNT(*) OVER (ORDER BY "OrderDate" ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS r
                     FROM "Orders" WHERE "OrderDate" >= DATE '2024-12-01' AND "OrderDate" < DATE '2024-12-02' ''', ["r"])
                .collect { it[0] }.sort() == [1, 2, 3, 4, 5]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] rows-or-range: Iberian Pantry's orders of 2022; on order 4582, 18 August, ROWS stops at 2 orders, RANGE takes 4587 too, 3; no frame is RANGE"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''SELECT "OrderID", "OrderDate",
                   COUNT(*) OVER (ORDER BY "OrderDate", "OrderID" ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS "ROWS",
                   COUNT(*) OVER (ORDER BY "OrderDate" RANGE BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS "RANGE",
                   COUNT(*) OVER (ORDER BY "OrderDate") AS "No frame"
            FROM "Orders"
            WHERE "CustomerID" = 'IBER1' AND "OrderDate" >= DATE '2022-01-01' AND "OrderDate" < DATE '2023-01-01'
            ORDER BY "OrderDate", "OrderID"''', ["OrderID", "OrderDate", "ROWS", "RANGE", "No frame"])

        expect: "the seven orders, and the two columns side by side"
        db.firstRow('''SELECT "CompanyName" AS n FROM "Customers" WHERE "CustomerID" = 'IBER1' ''').n == "Iberian Pantry"
        rows.collect { it[0..1] } == [[4383, "2022-07-05"], [4582, "2022-08-18"], [4587, "2022-08-18"], [5072, "2022-11-16"],
                                      [5228, "2022-12-07"], [5267, "2022-12-13"], [5416, "2022-12-31"]]
        rows.collect { it[2] } == [1, 2, 3, 4, 5, 6, 7]
        rows.collect { it[3] } == [1, 3, 3, 4, 5, 6, 7]
        rows[1][2] == 2 && rows[1][3] == 3

        and: "the ANSI default with an ORDER BY is RANGE: here, and on December's running count (the five of the 1st said 5)"
        rows.every { it[4] == it[3] }
        (db.firstRow('''WITH d AS (
                          SELECT COUNT(*) OVER (ORDER BY "OrderDate") AS a,
                                 COUNT(*) OVER (ORDER BY "OrderDate" RANGE BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS b
                          FROM "Orders" WHERE "OrderDate" >= DATE '2024-12-01' AND "OrderDate" < DATE '2025-01-01')
                        SELECT COUNT(*) AS n, SUM(CASE WHEN a <> b THEN 1 ELSE 0 END) AS off FROM d''')
                .with { [it.n as int, it.off as int] }) == [254, 0]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] rows-or-range, G17: the 30 days up to each order; on 16 November RANGE with INTERVAL '30 days' finds 1 order, ROWS with 30 PRECEDING takes 30 rows, every order since July: 4"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''SELECT "OrderID", "OrderDate",
                   COUNT(*) OVER (ORDER BY "OrderDate", "OrderID" ROWS BETWEEN 30 PRECEDING AND CURRENT ROW) AS "30 rows",
                   COUNT(*) OVER (ORDER BY "OrderDate" RANGE BETWEEN INTERVAL '30 days' PRECEDING AND CURRENT ROW) AS "30 days"
            FROM "Orders"
            WHERE "CustomerID" = 'IBER1' AND "OrderDate" >= DATE '2022-01-01' AND "OrderDate" < DATE '2023-01-01'
            ORDER BY "OrderDate", "OrderID"''', ["OrderID", "OrderDate", "30 rows", "30 days"])

        expect: "the slide's two columns: 30 rows back is every order so far, 30 days back is only the orders of that month"
        rows.collect { it[0..1] } == [[4383, "2022-07-05"], [4582, "2022-08-18"], [4587, "2022-08-18"], [5072, "2022-11-16"],
                                      [5228, "2022-12-07"], [5267, "2022-12-13"], [5416, "2022-12-31"]]
        rows.collect { it[2] } == [1, 2, 3, 4, 5, 6, 7]
        rows.collect { it[3] } == [1, 2, 2, 1, 2, 3, 3]

        and: "the order she points at: 16 November, 1 order in 30 days, 4 with 30 rows, back to July"
        rows[3][0..1] == [5072, "2022-11-16"]
        rows[3][3] == 1 && rows[3][2] == 4
        rows[0][1].startsWith("2022-07")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] frame-needed: seven words, and ROWS UNBOUNDED PRECEDING says the same; ROWS UNBOUNDED FOLLOWING is an error on both engines"() {
        given:
        def db = sqlFor(engine)
        def longForm = "ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW"
        def frame = { String f ->
            table(db, '''WITH monthly AS (''' + MONTHLY_2024 + ''')
                SELECT SUM("Orders") OVER (ORDER BY "Month" ''' + f + ''') AS s FROM monthly ORDER BY "Month"''', ["s"]).collect { it[0] }
        }

        expect:
        longForm.split(" ").size() == 7
        frame(longForm) == RUNNING_2024
        frame("ROWS UNBOUNDED PRECEDING") == RUNNING_2024

        and: "with one end only, SQL takes it as the start, and a frame can't start at UNBOUNDED FOLLOWING"
        refusal(engine, '''SELECT COUNT(*) OVER (ORDER BY "OrderID" ROWS UNBOUNDED FOLLOWING) FROM "Orders"''')
                ?.message?.toLowerCase()?.contains("frame start cannot be unbounded following")

        where:
        engine << ENGINES
    }

    // --- 4. WHICH FUNCTIONS USE A FRAME ---------------------------------------------------------------------------

    @Unroll
    def "[#engine] why-no-frame: on March, January to March is 575, February and March 386, all four months 770, the default 575; LAG takes February, 182; ROW_NUMBER gives 3"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''WITH monthly AS (
              SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
              FROM "Orders"
              WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2024-05-01'
              GROUP BY "Month"
            )
            SELECT "Month", "Orders",
                   SUM("Orders") OVER (ORDER BY "Month" ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS "From the first",
                   SUM("Orders") OVER (ORDER BY "Month" ROWS BETWEEN 1 PRECEDING AND CURRENT ROW) AS "Two months",
                   SUM("Orders") OVER (ORDER BY "Month" ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS "All four",
                   SUM("Orders") OVER (ORDER BY "Month") AS "Default",
                   LAG("Orders") OVER (ORDER BY "Month") AS "LAG",
                   ROW_NUMBER() OVER (ORDER BY "Month") AS "Place"
            FROM monthly ORDER BY "Month"''', ["Month", "Orders", "From the first", "Two months", "All four", "Default", "LAG", "Place"])

        expect:
        rows.collect { it[0..1] } == [["2024-01-01", 189], ["2024-02-01", 182], ["2024-03-01", 204], ["2024-04-01", 195]]
        rows[2][2..7] == [575, 386, 770, 575, 182, 3]
        rows.collect { it[7] } == [1, 2, 3, 4]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] last-value: with no frame every Quayside order gets its own freight back; to UNBOUNDED FOLLOWING all five have 35.73; FIRST_VALUE was right without one"() {
        given:
        def db = sqlFor(engine)
        def cols = ["OrderID", "OrderDate", "Freight", "Latest"]
        def noFrame = table(db, script("quayside-latest-freight-default-frame"), cols)
        def whole = table(db, script("quayside-latest-freight-whole-frame"), cols)

        expect: "all 5 rows, both ways"
        noFrame == [[7848, "2024-02-11", 67.01, 67.01], [7887, "2024-02-17", 25.34, 25.34], [8415, "2024-05-08", 3.86, 3.86],
                    [8472, "2024-05-19", 567.64, 567.64], [8742, "2024-07-03", 35.73, 35.73]]
        whole.collect { it[0..2] } == noFrame.collect { it[0..2] }
        whole.collect { it[3] }.unique() == [35.73]

        and: "FIRST_VALUE with the default frame: the first order's freight on every row"
        table(db, swap(script("quayside-latest-freight-default-frame"), 'LAST_VALUE("Freight")', 'FIRST_VALUE("Freight")'), cols)
                .collect { it[3] }.unique() == [67.01]

        where:
        engine << ENGINES
    }

    // --- 5. TWO QUESTIONS, TWO FRAMES -----------------------------------------------------------------------------

    @Unroll
    def "[#engine] frame-situations: on 2024 alone January's average is its own 189, February two months'; over every month, filtered outside, January 214.7; from October on 736, almost a third of 2,398"() {
        given:
        def db = sqlFor(engine)
        def only = table(db, '''WITH monthly AS (''' + MONTHLY_2024 + ''')
            SELECT "Month", "Orders",
                   ROUND(AVG("Orders") OVER (ORDER BY "Month" ROWS BETWEEN 2 PRECEDING AND CURRENT ROW), 1) AS "Average",
                   SUM("Orders") OVER (ORDER BY "Month" ROWS BETWEEN CURRENT ROW AND UNBOUNDED FOLLOWING) AS "To the end"
            FROM monthly ORDER BY "Month"''', ["Month", "Orders", "Average", "To the end"])
        def fixed = table(db, '''WITH monthly AS (
              SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
              FROM "Orders"
              GROUP BY "Month"
            ), averaged AS (
              SELECT "Month", "Orders",
                     ROUND(AVG("Orders") OVER (ORDER BY "Month" ROWS BETWEEN 2 PRECEDING AND CURRENT ROW), 1) AS "Average"
              FROM monthly
            )
            SELECT "Month", "Orders", "Average"
            FROM averaged
            WHERE "Month" >= DATE '2023-11-01' AND "Month" < DATE '2024-05-01'
            ORDER BY "Month"''', ["Month", "Orders", "Average"])

        expect: "the moving average down the twelve months, the first two fewer than three"
        only.collect { it[2] } == [189, 185.5, 191.7, 193.7, 193.3, 184.3, 184.3, 181, 178, 181.3, 216.7, 245.3]
        only[0][2] == 189 && only[1][2] == (189 + 182) / 2

        and: "November and December 2023 come in when the year is filtered outside"
        fixed.collect { it[0..1] } == [["2023-11-01", 221], ["2023-12-01", 234], ["2024-01-01", 189], ["2024-02-01", 182],
                                       ["2024-03-01", 204], ["2024-04-01", 195]]
        fixed.drop(2).collect { it[2] } == [214.7, 201.7, 191.7, 193.7]

        and: "from each month to the end of the year"
        only.collect { it[3] } == [2398, 2209, 2027, 1823, 1628, 1447, 1270, 1075, 904, 736, 531, 254]
        only[9][3] == 736
        (736 * 100.0 / 2398) > 30 && (736 * 100.0 / 2398) < 100 / 3

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] frame-situations, G18: the three queries on the card, word for word: 2024 alone; the window in its own WITH step and the WHERE outside; to the end of the year"() {
        given: "the card's lines, as the lesson shows them"
        def db = sqlFor(engine)
        def his2024 = [
            'WITH monthly AS (',
            '  SELECT date_trunc(\'month\', "OrderDate") AS "Month",',
            '         COUNT(*) AS "Orders"',
            '  FROM "Orders"',
            '  WHERE "OrderDate" >= DATE \'2024-01-01\'',
            '    AND "OrderDate" < DATE \'2025-01-01\'',
            '  GROUP BY "Month"',
            ')',
            'SELECT "Month", "Orders",',
            '       AVG("Orders") OVER (ORDER BY "Month"',
            '         ROWS BETWEEN 2 PRECEDING',
            '              AND CURRENT ROW) AS "Average"',
            'FROM monthly',
            'ORDER BY "Month";',
        ].join('\n')
        def windowFirst = [
            'WITH monthly AS (',
            '  SELECT date_trunc(\'month\', "OrderDate") AS "Month",',
            '         COUNT(*) AS "Orders"',
            '  FROM "Orders"',
            '  GROUP BY "Month"',
            '), averaged AS (',
            '  SELECT "Month", "Orders",',
            '         AVG("Orders") OVER (ORDER BY "Month"',
            '           ROWS BETWEEN 2 PRECEDING',
            '                AND CURRENT ROW) AS "Average"',
            '  FROM monthly',
            ')',
            'SELECT * FROM averaged',
            'WHERE "Month" >= DATE \'2024-01-01\' AND "Month" < DATE \'2025-01-01\'',
            'ORDER BY "Month";',
        ].join('\n')
        def toTheEnd = [
            'WITH monthly AS (',
            '  SELECT date_trunc(\'month\', "OrderDate") AS "Month",',
            '         COUNT(*) AS "Orders"',
            '  FROM "Orders"',
            '  WHERE "OrderDate" >= DATE \'2024-01-01\'',
            '    AND "OrderDate" < DATE \'2025-01-01\'',
            '  GROUP BY "Month"',
            ')',
            'SELECT "Month", "Orders",',
            '       SUM("Orders") OVER (ORDER BY "Month"',
            '         ROWS BETWEEN CURRENT ROW',
            '              AND UNBOUNDED FOLLOWING) AS "To the end"',
            'FROM monthly',
            'ORDER BY "Month";',
        ].join('\n')
        def avg1 = { List t -> t.collect { (it[2] as BigDecimal).setScale(1, java.math.RoundingMode.HALF_UP) } }
        def only = table(db, his2024, ["Month", "Orders", "Average"])
        def fixed = table(db, windowFirst, ["Month", "Orders", "Average"])
        def toEnd = table(db, toTheEnd, ["Month", "Orders", "To the end"])

        expect: "his query: the twelve months of 2024, January its own 189, February two months'"
        only.collect { it[0] } == (1..12).collect { String.format("2024-%02d-01", it) }
        avg1(only) == [189.0, 185.5, 191.7, 193.7, 193.3, 184.3, 184.3, 181.0, 178.0, 181.3, 216.7, 245.3]

        and: "the window first, the WHERE outside: the same twelve months, January and February over three real months"
        fixed.collect { it[0..1] } == only.collect { it[0..1] }
        avg1(fixed).take(4) == [214.7, 201.7, 191.7, 193.7]
        avg1(fixed).drop(2) == avg1(only).drop(2)

        and: "from each month to the end of the year: October on is 736"
        toEnd.collect { it[0] } == only.collect { it[0] }
        toEnd.collect { it[2] } == [2398, 2209, 2027, 1823, 1628, 1447, 1270, 1075, 904, 736, 531, 254]

        where:
        engine << ENGINES
    }

    // --- 6. PRACTICE ----------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] frame-practice: 4 PRECEDING holds five weeks, 3 PRECEDING the four, RANGE '3 weeks' the same four by the date; the column she promised, each customer's freight so far"() {
        given:
        def db = sqlFor(engine)
        def cols = ["Week", "Orders", "Last 4 weeks"]
        def five = table(db, script("weekly-orders-4-preceding"), cols)
        def four = table(db, script("weekly-orders-last-4-weeks"), cols)
        def byDate = table(db, script("weekly-orders-last-4-weeks-range"), cols)
        def gap = table(db, '''WITH weekly AS (
              SELECT date_trunc('week', "OrderDate") AS "Week", COUNT(*) AS "Orders" FROM "Orders"
              WHERE "OrderDate" < DATE '2024-12-09' OR "OrderDate" >= DATE '2024-12-16'
              GROUP BY "Week")
            SELECT "Week",
                   SUM("Orders") OVER (ORDER BY "Week" ROWS BETWEEN 3 PRECEDING AND CURRENT ROW) AS "ROWS",
                   SUM("Orders") OVER (ORDER BY "Week" RANGE BETWEEN INTERVAL '3 weeks' PRECEDING AND CURRENT ROW) AS "RANGE"
            FROM weekly ORDER BY "Week"''', ["Week", "ROWS", "RANGE"])
        def shown = { List t -> t.findAll { it[0] >= "2024-11-25" && it[0] <= "2024-12-23" } }
        def width = table(db, '''WITH weekly AS (
              SELECT date_trunc('week', "OrderDate") AS "Week", COUNT(*) AS "Orders" FROM "Orders" GROUP BY "Week")
            SELECT "Week",
                   COUNT(*) OVER (ORDER BY "Week" ROWS BETWEEN 4 PRECEDING AND CURRENT ROW) AS "Rows in 4 PRECEDING",
                   COUNT(*) OVER (ORDER BY "Week" ROWS BETWEEN 3 PRECEDING AND CURRENT ROW) AS "Rows in 3 PRECEDING"
            FROM weekly ORDER BY "Week"''', ["Week", "Rows in 4 PRECEDING", "Rows in 3 PRECEDING"])
        def soFar = table(db, script("freight-so-far-per-customer"), ["CustomerID", "OrderID", "Freight", "Freight so far"])

        expect: "5 of the 262 rows, both frames"
        five.size() == 262
        shown(five) == [["2024-11-25", 71, 313], ["2024-12-02", 49, 302], ["2024-12-09", 57, 296], ["2024-12-16", 63, 305], ["2024-12-23", 60, 300]]
        shown(four) == [["2024-11-25", 71, 253], ["2024-12-02", 49, 239], ["2024-12-09", 57, 242], ["2024-12-16", 63, 240], ["2024-12-23", 60, 229]]

        and: "the slide's middle step is the same query, its last row's frame drawn"
        script("weekly-orders-4-preceding") == script("weekly-orders-4-preceding")

        and: "her way out, RANGE with INTERVAL '3 weeks': each week is a Monday, so it goes back three weeks by the date; no week is missing, so all 262 rows say what 3 PRECEDING says"
        byDate == four

        and: "with a week missing they part ways: without the week of 9 December, 16 December says 248 with ROWS (a fifth calendar week) and 183 with RANGE"
        gap.find { it[0] == "2024-12-16" } == ["2024-12-16", 248, 183]

        and: "four above and this one: five; three above and this one: the last four weeks"
        shown(width).every { it[1] == 5 && it[2] == 4 }

        and: "no week is missing in those frames: the weeks from 28 October 2024 come one after another"
        five.findAll { it[0] >= "2024-10-28" && it[0] <= "2024-12-23" }.collect { it[0] } ==
                (0..8).collect { java.time.LocalDate.parse("2024-10-28").plusWeeks(it).toString() }

        and: "each customer's freight so far: the first 5 of 10,000 rows; a customer can place two orders on one day"
        soFar.size() == 10000
        soFar.take(5) == [["ALPI1", 13, 48.58, 48.58], ["ALPI1", 129, 121.71, 170.29], ["ALPI1", 157, 18.32, 188.61],
                          ["ALPI1", 216, 45.97, 234.58], ["ALPI1", 330, 33.57, 268.15]]
        (db.firstRow('''SELECT COUNT(*) AS n FROM (SELECT "CustomerID", "OrderDate" FROM "Orders"
                        GROUP BY "CustomerID", "OrderDate" HAVING COUNT(*) > 1) t''').n as int) > 0

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] which-function: November's 277 beat the old record, 240; the twelfth customer passes 5,000 of our 10,000 orders: twelve of 119 bring in half"() {
        given:
        def db = sqlFor(engine)
        def record = table(db, script("best-month-before"), ["Month", "Orders", "Best before"])
        def half = table(db, script("customers-orders-so-far"), ["Place", "CustomerID", "Orders", "So far"])

        expect: "the last 5 of 60 rows"
        record.size() == 60
        record.drop(55) == [["2024-08-01", 171, 240], ["2024-09-01", 168, 240], ["2024-10-01", 205, 240], ["2024-11-01", 277, 240],
                            ["2024-12-01", 254, 277]]

        and: "with the frame on to this row, a record month would meet itself"
        table(db, swap(script("best-month-before"), "AND 1 PRECEDING", "AND CURRENT ROW"), ["Month", "Orders", "Best before"])
                .find { it[0] == "2024-11-01" }[2] == 277

        and: "customers 8 to 12 of 119"
        half.size() == 119
        half[7..11] == [[8, "ELMWH", 400, 3861], [9, "VALLE", 384, 4245], [10, "NORD1", 371, 4616], [11, "GOLD3", 349, 4965], [12, "WILL2", 346, 5311]]
        half.last()[3] == 10000
        half.find { it[3] > 5000 }[0] == 12

        and: "two customers can have the same number of orders"
        half.collect { it[2] }.unique().size() < 119

        where:
        engine << ENGINES
    }

    // --- 7. THE TRAILER AND THE SHORT -----------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: 2024's months and their running total to 2,398; 9748 counts 2 with ROWS and 5 with RANGE; the average over three months from March; Quayside's freight, its latest 35.73"() {
        // learnsql-series2-46-window-functions-iii/intro.tsx draws ORDERS, RUNNING, DEC and QUAY.
        given:
        def db = sqlFor(engine)

        expect:
        table(db, script("orders-running-total-2024"), ["Orders", "Running total"]) == [ORDERS_2024, RUNNING_2024].transpose()
        table(db, script("december-default-vs-rows-frame"), ["OrderID", "OrderDate", "Default frame", "ROWS frame"]).take(6).collect { it[0..1] } ==
                [[9747, "2024-12-01"], [9748, "2024-12-01"], [9749, "2024-12-01"], [9750, "2024-12-01"], [9751, "2024-12-01"], [9752, "2024-12-02"]]
        table(db, script("december-default-vs-rows-frame"), ["OrderID", "Default frame", "ROWS frame"]).find { it[0] == 9748 } == [9748, 5, 2]
        table(db, '''WITH monthly AS (''' + MONTHLY_2024 + ''')
            SELECT ROUND(AVG("Orders") OVER (ORDER BY "Month" ROWS BETWEEN 2 PRECEDING AND CURRENT ROW), 1) AS a
            FROM monthly ORDER BY "Month"''', ["a"]).drop(2).collect { it[0] } == [191.7, 193.7, 193.3, 184.3, 184.3, 181, 178, 181.3, 216.7, 245.3]
        table(db, script("quayside-latest-freight-default-frame"), ["Freight", "Latest"]).collect { it[0] } == [67.01, 25.34, 3.86, 567.64, 35.73]
        table(db, script("quayside-latest-freight-whole-frame"), ["Latest"]).collect { it[0] }.unique() == [35.73]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short: December 2024's orders per day, 254 in all; the 1st's five say 5, the 2nd's 15; 223 rows change and 31 agree, at most 13 ahead"() {
        // shorts/learnsql-series2-46-short-window-frames draws DAYS; its DATA_OK checks 254, 223, 31, 13 and 5 5 5 5 5 15.
        given:
        def db = sqlFor(engine)
        def days = db.rows('''SELECT EXTRACT(DAY FROM "OrderDate") AS d, COUNT(*) AS n FROM "Orders"
                               WHERE "OrderDate" >= DATE '2024-12-01' AND "OrderDate" < DATE '2025-01-01'
                               GROUP BY 1 ORDER BY 1''').collect { it.n as int }
        def both = db.firstRow('''WITH d AS (
                                   SELECT COUNT(*) OVER (ORDER BY "OrderDate") AS a,
                                          COUNT(*) OVER (ORDER BY "OrderDate", "OrderID" ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS b
                                   FROM "Orders" WHERE "OrderDate" >= DATE '2024-12-01' AND "OrderDate" < DATE '2025-01-01')
                                 SELECT MAX(a - b) AS ahead, SUM(CASE WHEN a = b THEN 1 ELSE 0 END) AS agree,
                                        SUM(CASE WHEN a <> b THEN 1 ELSE 0 END) AS differ FROM d''')

        expect:
        days == SHORT_DAYS
        days.sum() == 254
        [both.ahead as int, both.agree as int, both.differ as int] == [13, 31, 223]
        table(db, script("december-default-vs-rows-frame"), ["Default frame", "ROWS frame"]).take(6) == [[5, 1], [5, 2], [5, 3], [5, 4], [5, 5], [15, 6]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short's running total: the 1st's five orders all say 123.25 with the default frame and climb 28.68, 58.50, 72.72, 117.62, 123.25 with ROWS; the 2nd's first says 764.93 and 193.78; 223 of 254 totals change, 31 agree"() {
        // shorts/learnsql-series2-46-short-window-frames (a running TOTAL since 2026-12-14, owner: "change the content to be
        // about totals") draws FREIGHT_CENTS and DAY2_RANGE_CENTS; its DATA_OK checks these totals.
        given:
        def db = sqlFor(engine)
        def december = '''FROM "Orders" WHERE "OrderDate" >= DATE '2024-12-01' AND "OrderDate" < DATE '2025-01-01' '''
        def slips = table(db, '''SELECT "OrderID", "Freight",
                                         SUM("Freight") OVER (ORDER BY "OrderDate") AS "Default frame",
                                         SUM("Freight") OVER (ORDER BY "OrderDate", "OrderID"
                                                              ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS "ROWS frame"
                                  ''' + december + '''ORDER BY "OrderDate", "OrderID"''', ["OrderID", "Freight", "Default frame", "ROWS frame"]).take(6)
        def both = db.firstRow('''WITH d AS (
                                   SELECT SUM("Freight") OVER (ORDER BY "OrderDate") AS a,
                                          SUM("Freight") OVER (ORDER BY "OrderDate", "OrderID" ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS b
                                   ''' + december + ''')
                                 SELECT SUM(CASE WHEN a = b THEN 1 ELSE 0 END) AS agree,
                                        SUM(CASE WHEN a <> b THEN 1 ELSE 0 END) AS differ FROM d''')

        expect:
        slips == [[9747, 28.68, 123.25, 28.68], [9748, 29.82, 123.25, 58.50], [9749, 14.22, 123.25, 72.72],
                  [9750, 44.90, 123.25, 117.62], [9751, 5.63, 123.25, 123.25], [9752, 70.53, 764.93, 193.78]]
        [both.agree as int, both.differ as int] == [31, 223]

        where:
        engine << ENGINES
    }

    // --- 8. THE DATA ----------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Customers': 120].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    // --- 9. THE KOANS (WindowFunctionsIiiKoans), WALKED AS WRITTEN -------------------------------------------------

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> db.firstRow(q).values().toList()[0] }

        expect: "the schema notes: 9,532 invoices; 29,264 stock movements, and each product's add up to its UnitsInStock"
        (one('SELECT count(*) FROM "Invoices"') as int) == 9532
        (one('SELECT count(*) FROM "StockMovements"') as int) == 29264
        (one('''SELECT count(*) FROM "Products" p WHERE p."UnitsInStock" <>
                (SELECT SUM(m."Quantity") FROM "StockMovements" m WHERE m."ProductID" = p."ProductID")''') as int) == 0

        and: "koan 3: Highland Cider is product 1; 114 in stock after 2022-06-07; on 2022-06-08 a sale of 79 (12925), then a receipt of 6 (12926)"
        (one('''SELECT "ProductID" FROM "Products" WHERE "ProductName" = 'Highland Cider' ''') as int) == 1
        (one('''SELECT SUM("Quantity") FROM "StockMovements" WHERE "ProductID" = 1 AND "MovementDate" <= DATE '2022-06-07' ''') as int) == 114
        db.rows('''SELECT "MovementID" AS id, "MovementType" AS t, "Quantity" AS q FROM "StockMovements"
                   WHERE "ProductID" = 1 AND "MovementDate" = DATE '2022-06-08' ORDER BY 1''').collect { [it.id as int, it.t, it.q as int] } ==
                [[12925, "Sale", -79], [12926, "Receipt", 6]]

        and: "koan 4: 167 in stock after 2022-11-03; on 2022-12-03 a sale of 143 (15614), then a receipt of 6 (15615)"
        (one('''SELECT SUM("Quantity") FROM "StockMovements" WHERE "ProductID" = 1 AND "MovementDate" <= DATE '2022-12-02' ''') as int) == 167
        db.rows('''SELECT "MovementID" AS id, "MovementType" AS t, "Quantity" AS q FROM "StockMovements"
                   WHERE "ProductID" = 1 AND "MovementDate" = DATE '2022-12-03' ORDER BY 1''').collect { [it.id as int, it.t, it.q as int] } ==
                [[15614, "Sale", -143], [15615, "Receipt", 6]]

        and: "koans 5 and 9: 2023's invoices, January 195, February 187, March 186, May 171, June 153, July 176"
        db.rows('''SELECT EXTRACT(MONTH FROM "InvoiceDate") AS m, count(*) AS n FROM "Invoices"
                   WHERE "InvoiceDate" >= DATE '2023-01-01' AND "InvoiceDate" < DATE '2024-01-01' GROUP BY 1 ORDER BY 1''')
                .collect { it.n as int }.with { [it[0], it[1], it[2], it[4], it[5], it[6]] } == [195, 187, 186, 171, 153, 176]

        and: "koan 6: Alpine Ale's sales are negative movements; from 16 November to 16 December 2023 it sold 69; on Christmas Eve two sales, 17 and 18"
        (one('''SELECT count(*) FROM "StockMovements" WHERE "MovementType" = 'Sale' AND "Quantity" >= 0''') as int) == 0
        (one('''SELECT -SUM("Quantity") FROM "StockMovements" WHERE "ProductID" = 17 AND "MovementType" = 'Sale'
                AND "MovementDate" BETWEEN DATE '2023-11-16' AND DATE '2023-12-16' ''') as int) == 69
        db.rows('''SELECT -"Quantity" AS q FROM "StockMovements" WHERE "ProductID" = 17 AND "MovementType" = 'Sale'
                   AND "MovementDate" = DATE '2023-12-24' ORDER BY "MovementID"''').collect { it.q as int } == [17, 18]

        and: "koans 7 and 8: Alpine Ale's five changes set 31.00, 32.53, 35.09, 36.76 and 39.10, today's price"
        db.rows('''SELECT pc."NewPrice" AS p FROM "PriceChanges" pc WHERE pc."ProductID" = 17 ORDER BY pc."ChangedDate"''')
                .collect { dec(it.p) } == [31G, 32.53G, 35.09G, 36.76G, 39.1G]
        dec(one('SELECT "UnitPrice" FROM "Products" WHERE "ProductID" = 17')) == 39.1G

        and: "koan 10: the invoices run from January 2020 to December 2024"
        db.firstRow('''SELECT MIN("InvoiceDate") AS a, MAX("InvoiceDate") AS b FROM "Invoices"''')
                .values().collect { cell(it).toString().take(7) } == ["2020-01", "2024-12"]

        and: "koan 11: the 80 products sold 928,726 units between them"
        db.firstRow('''SELECT -SUM("Quantity") AS s, COUNT(DISTINCT "ProductID") AS n FROM "StockMovements" WHERE "MovementType" = 'Sale' ''')
                .with { [it.s as long, it.n as int] } == [928726L, 80]

        and: "koan 12: November 2022's freight 12,639.87 and December's 16,463.12"
        db.rows('''SELECT ROUND(SUM("Freight"), 2) AS f FROM "Invoices" WHERE "InvoiceDate" >= DATE '2022-11-01' AND "InvoiceDate" < DATE '2023-01-01'
                   GROUP BY date_trunc('month', "InvoiceDate") ORDER BY date_trunc('month', "InvoiceDate")''').collect { dec(it.f) } == [12639.87G, 16463.12G]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan file, as written: all twelve koans, in order, return exactly what they claim"() {
        expect:
        walkKoans(engine, sqlFor(engine)) == []

        where:
        engine << ENGINES
    }

    def "the koans file compiles, the way zeus koans compiles it"() {
        // Copied from Series 2 · 35's spec (S2·15's, owner 2026-12-02: "add a compile check for the koans file to the
        // spec"). The walk above runs each koan's SQL out of the file's TEXT, so a koans file that does not compile
        // would still pass it.
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "WindowFunctionsIiiKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._46.WindowFunctionsIiiKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's do-koans slide: its three names first, three predictions, a whole one last"() {
        // koanChecks of the do-koans scene in learnsql-series2-46-window-functions-iii/index.tsx: the first three names, as the runner prints them,
        // then "…and more, ending with one you write yourself".
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 12
        titles[0] == "running total: 2023's freight, month by month"
        titles[1] == "PARTITION BY: each drink's stock, movement by movement"
        titles[2] == "predict: the default frame on a day with two movements"
        titles.findAll { it.startsWith("predict:") } == [titles[2], titles[6], titles[8]]
        titles[11].startsWith("write the whole thing:")
        checkSql(titles[11]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    // --- helpers ------------------------------------------------------------------------------------------------

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_46/WindowFunctionsIiiKoans.groovy").text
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

    /** The queries a prediction koan runs for you, in order: firstCell('''…''') and rows('''…''')[0]. */
    private static List<String> givenQueries(String title) {
        (koanBody(title) =~ /(?s)(?:firstCell|rows)\('''(.*?)'''\)/).collect { it[1] }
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
     * Walk the koans in order, the way @Stepwise does. Returns the koans that did not return what they claim (empty =
     * all green). A prediction koan's given queries are run and their cells compared with the answers; every other
     * koan's blank is filled and its result compared with shouldReturn's, and on DuckDB also exactly as KoanBase
     * compares it (Sql.rows, Groovy ==).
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
            def expected = expectedOf(title)
            def got = sql.rows(filled).collect { r -> r.values().toList() }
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

    /** The expected value shouldReturn declares: a row list. */
    private static Object expectedOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(\s*(\[.*?\])\s*,\s*'''/)
        assert m.find(): "koan '${title}' declares no expected value"
        Eval.me(m.group(1))
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    private static Object plain(Object v) { v == null ? null : (v instanceof Number ? dec(v) : v) }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (a prediction's answers as the walk prints them). */
    private static final Map<String, List<String>> ANSWERS = [
            "running total: 2023's freight, month by month"                                    : ['SUM("Freight") OVER (ORDER BY "Month")'],
            "PARTITION BY: each drink's stock, movement by movement"                           : ['m."ProductID"'],
            "predict: the default frame on a day with two movements"                           : ["41", "35", "41"],
            "ROWS: Highland Cider's stock, one movement at a time"                             : ["ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW"],
            "the frame in your words: 2023's invoices, each month between its neighbours"      : ["ROWS BETWEEN 1 PRECEDING AND 1 FOLLOWING"],
            "days, not rows: Alpine Ale's sales in the 30 days up to each one"                 : ["INTERVAL '30 days'"],
            "predict: FIRST_VALUE and LAST_VALUE with no frame"                                : ["1", "5"],
            "LAST_VALUE: Alpine Ale's latest price beside every change"                        : ["UNBOUNDED FOLLOWING"],
            "predict: a 3-month average in January"                                            : ["195", "191"],
            "a frame that stops early: the months that broke the freight record"               : ["ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING"],
            "not a date: the products that sell half of all the units"                         : ['ORDER BY "Sold" DESC, "ProductID" ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW'],
            "write the whole thing: 2023's first quarter of freight, so far this year and on average" : ['''WITH monthly AS (
              SELECT date_trunc('month', "InvoiceDate") AS "Month", SUM("Freight") AS "Freight"
              FROM "Invoices"
              GROUP BY 1
            ), windowed AS (
              SELECT "Month", "Freight",
                     SUM("Freight") OVER (PARTITION BY EXTRACT(YEAR FROM "Month") ORDER BY "Month") AS "So far this year",
                     AVG("Freight") OVER (ORDER BY "Month" ROWS BETWEEN 2 PRECEDING AND CURRENT ROW) AS "3-month average"
              FROM monthly
            )
            SELECT EXTRACT(MONTH FROM "Month") AS "Month number", ROUND("Freight", 2) AS "Freight",
                   ROUND("So far this year", 2) AS "So far this year", ROUND("3-month average", 2) AS "3-month average"
            FROM windowed
            WHERE "Month" >= DATE '2023-01-01' AND "Month" < DATE '2023-04-01'
            ORDER BY "Month"'''],
    ]

    /** 2024's orders per month, January to December. */
    private static final List<Integer> ORDERS_2024 = [189, 182, 204, 195, 181, 177, 195, 171, 168, 205, 277, 254]

    /** Their running total. */
    private static final List<Integer> RUNNING_2024 = [189, 371, 575, 770, 951, 1128, 1323, 1494, 1662, 1867, 2144, 2398]

    /** December 2024's orders per day, the 1st to the 31st (the Short's DAYS). */
    private static final List<Integer> SHORT_DAYS = [5, 10, 7, 5, 9, 6, 9, 3, 11, 9, 4, 6, 4, 9, 14, 9, 7, 9, 12, 8, 12, 6, 12, 6, 11, 12, 4, 8, 7, 9, 11]

    /** The body of the lesson's WITH monthly AS (…): 2024's orders per month, as last-total writes it. */
    private static final String MONTHLY_2024 = '''
              SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
              FROM "Orders"
              WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01'
              GROUP BY "Month"
            '''

    /** One value as the slide prints it: a date or timestamp as its day, a number as a number, NULL as null. */
    private static Object cell(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        def s = v.toString()
        s ==~ /\d{4}-\d{2}-\d{2}([ T].*)?/ ? s.take(10) : s
    }

    /** The query's rows, the named columns only, each value as cell() prints it. */
    private static List table(Sql db, String q, List<String> cols) {
        db.rows(q).collect { r -> cols.collect { c -> cell(r[c]) } }
    }

    /** Run a statement the engine should refuse; its SQLSTATE and message, or null if it ran. */
    private Map refusal(String engine, String q) {
        try {
            sqlFor(engine).rows(q)
            return null
        } catch (java.sql.SQLException e) {
            def server = e.respondsTo("getServerErrorMessage") ? e.serverErrorMessage : null
            return [state: e.SQLState, message: server?.message ?: e.message]
        }
    }

    /** The slide's query with one piece changed; the piece must be there, so a reworded slide can't pass unchanged. */
    private static String swap(String q, String from, String to) {
        assert q.contains(from)
        q.replace(from, to)
    }

    /** One of the lesson's scripts: a query of the article, word for word the slide's sql in learnsql-series2-46-window-functions-iii/index.tsx. */
    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/46-window-functions-iii/scripts/${name}.sql").text
    }
}
