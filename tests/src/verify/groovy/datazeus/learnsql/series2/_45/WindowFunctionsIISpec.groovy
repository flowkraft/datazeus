package datazeus.learnsql.series2._45

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _45 "Window Functions II" (LAG, LEAD, FIRST_VALUE,
 * LAST_VALUE, month over month), the first of the two lessons the old _45 was split into on 2026-12-11 (owner: "yes
 * make the split into two videos with all the changes"); the running totals and the frames are _46's, WindowFunctionsIIISpec.
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against `_dataset_info`
 * before any assertion (NorthwindCoGateSpec).
 *
 * ── WHAT IT ASSERTS: EVERY FIGURE THE VIDEO SAYS OR SHOWS (checkpoint 8's "every spoken figure asserted by the spec") ─
 * One section per slide, in the video's order. Each runs the slide's own query, VERBATIM (SLIDE below: the sql,
 * sqlBeforeTurn and practice steps of learnsql-series2-45-window-functions-ii/index.tsx), and checks the rows the slide
 * prints and every figure the two characters say about them. Slides that draw their own table (four-looks,
 * how-many-back, growth-percent) get the query that makes that table. Then the trailer (intro.tsx) and the Short
 * (learnsql-series2-45-short-month-over-month).
 *
 * The KOANS were split on 2026-12-14 (owner: "yes split them and run both checklists"): WindowFunctionsIiKoans (_45) is walked
 * here as written, on both engines, with the facts its comments lean on. The ARTICLE's scripts/ were split the same day
 * (each lesson's own folder); this spec does not read them: the slides' SQL is held here.
 *
 * ── THE PROMISES THIS LESSON KEEPS, ASSERTED AGAINST THE LESSONS THAT MADE THEM ────────────────────────────────────
 * Series 2 · 25 put each of Quayside Wholefoods' 2024 orders beside the one before with a correlated subquery and
 * said "LAG does this in one pass": previous-order-lag gives the same five pairs. Series 2 · 30 joined the monthly
 * counts to themselves, so each month met the month before, and said LAG does it without the second copy:
 * month-and-year gives the same pairs. Series 2 · 35's window was the whole team (Anna Jansen's, four people):
 * remember-fold. Series 2 · 40 closed on Leo's wish, a running total of the orders month by month: window-moves.
 *
 * ── NOTHING HERE CREATES ANYTHING ─────────────────────────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class WindowFunctionsIISpec extends NorthwindCoGateSpec {

    // --- 1. FIRST, LET'S REMEMBER -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] remember-fold: Anna Jansen's team is four people, the other team five; COUNT OVER writes the team's size on every row, GROUP BY folds each team into one"() {
        given:
        def db = sqlFor(engine)
        def team = { String first, String last ->
            db.rows("""SELECT e."FirstName" || ' ' || e."LastName" AS "Name",
                              COUNT(*) OVER (PARTITION BY e."ReportsTo") AS "Team"
                       FROM "Employees" e
                       WHERE e."ReportsTo" = (SELECT m."ReportsTo" FROM "Employees" m
                                              WHERE m."FirstName" = '${first}' AND m."LastName" = '${last}')""".toString())
                    .collect { [it.Name, it.Team as int] }
        }
        def anna = team("Anna", "Jansen")
        def ravi = team("Ravi", "Keller")

        expect: "the two teams FoldWindow draws, in 2·35's the-window"
        anna*.getAt(0).sort() == ["Anna Eriksen", "Anna Jansen", "Hugo Vargas", "Maya Lindqvist"]
        anna*.getAt(1).unique() == [4]
        ravi*.getAt(0).sort() == ["Lukas Bauer", "Lukas Young", "Ravi Keller", "Sven Keller", "Umberto Jansen"]
        ravi*.getAt(1).unique() == [5]

        and: "GROUP BY: one row per team, the same counts, the names gone"
        db.rows('''SELECT COUNT(*) AS n FROM "Employees"
                   WHERE "ReportsTo" IN (SELECT "ReportsTo" FROM "Employees"
                                         WHERE ("FirstName" = 'Anna' AND "LastName" = 'Jansen')
                                            OR ("FirstName" = 'Ravi' AND "LastName" = 'Keller'))
                   GROUP BY "ReportsTo" ORDER BY n''').collect { it.n as int } == [4, 5]
        (db.firstRow('SELECT COUNT(*) AS n FROM "Employees"').n as int) == 29

        where:
        engine << ENGINES
    }

    // --- 2. GROUP BY OR A WINDOW? -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] gut-practice: each customer's average freight is 119 rows for 119 customers; each order beside it is 10,000 rows"() {
        given:
        def db = sqlFor(engine)
        def perCustomer = table(db, SLIDE["gut-practice-0"], ["CustomerID", "Average freight"])
        def perOrder = table(db, SLIDE["gut-practice-1"], ["CustomerID", "OrderID", "Freight", "Average freight"])
        def avg = perCustomer.collectEntries { [(it[0]): it[1]] }

        expect: "the first 5 of 119 rows"
        perCustomer.size() == 119
        perCustomer.take(5) == [["ALPI1", 68.59], ["ALPI2", 67.62], ["ALPI3", 67.13], ["ALPIN", 159.75], ["AMBE1", 42.55]]
        (db.firstRow('SELECT COUNT(DISTINCT "CustomerID") AS n FROM "Orders"').n as int) == 119

        and: "the first 5 of 10,000 rows: every order stays, with its customer's average beside it"
        perOrder.size() == 10000
        perOrder.take(5) == [["ALPI1", 13, 48.58, 68.59], ["ALPI1", 129, 121.71, 68.59], ["ALPI1", 157, 18.32, 68.59],
                             ["ALPI1", 216, 45.97, 68.59], ["ALPI1", 330, 33.57, 68.59]]
        perOrder.every { it[3] == avg[it[0]] }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] both-ways: the averages joined back give exactly the window function's 10,000 rows; the join reads Orders twice, the window once"() {
        given:
        def db = sqlFor(engine)
        def cols = ["CustomerID", "OrderID", "Freight", "Average freight"]
        def joined = table(db, SLIDE["both-ways"], cols)
        def window = table(db, SLIDE["both-ways-before"], cols)

        expect:
        joined.size() == 10000
        joined == window
        joined.take(5) == [["ALPI1", 13, 48.58, 68.59], ["ALPI1", 129, 121.71, 68.59], ["ALPI1", 157, 18.32, 68.59],
                           ["ALPI1", 216, 45.97, 68.59], ["ALPI1", 330, 33.57, 68.59]]

        and: "1 read of the Orders table on the left, 2 on the right (the slide's two counters)"
        SLIDE["both-ways-before"].count('"Orders"') == 1
        SLIDE["both-ways"].count('"Orders"') == 2

        where:
        engine << ENGINES
    }

    // --- 3. UP, DOWN, FIRST, LAST -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] four-looks: Quayside's five orders of 2024; on the third (8 May) LAG is 17 February, LEAD 19 May, FIRST_VALUE 11 February, LAST_VALUE 3 July; NULL at both ends"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''SELECT "OrderID", "OrderDate",
                   LAG("OrderDate") OVER (PARTITION BY "CustomerID" ORDER BY "OrderDate", "OrderID") AS "Before",
                   LEAD("OrderDate") OVER (PARTITION BY "CustomerID" ORDER BY "OrderDate", "OrderID") AS "After",
                   FIRST_VALUE("OrderDate") OVER (PARTITION BY "CustomerID" ORDER BY "OrderDate", "OrderID") AS "First",
                   LAST_VALUE("OrderDate") OVER (PARTITION BY "CustomerID" ORDER BY "OrderDate", "OrderID"
                                                 ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS "Last"
            FROM "Orders"
            WHERE "CustomerID" = 'QUAY3' AND "OrderDate" >= DATE '2024-01-01'
            ORDER BY "OrderDate", "OrderID"''', ["OrderID", "OrderDate", "Before", "After", "First", "Last"])

        expect:
        rows == [[7848, "2024-02-11", null, "2024-02-17", "2024-02-11", "2024-07-03"],
                 [7887, "2024-02-17", "2024-02-11", "2024-05-08", "2024-02-11", "2024-07-03"],
                 [8415, "2024-05-08", "2024-02-17", "2024-05-19", "2024-02-11", "2024-07-03"],
                 [8472, "2024-05-19", "2024-05-08", "2024-07-03", "2024-02-11", "2024-07-03"],
                 [8742, "2024-07-03", "2024-05-19", null, "2024-02-11", "2024-07-03"]]
        db.firstRow('''SELECT "CompanyName" AS n FROM "Customers" WHERE "CustomerID" = 'QUAY3' ''').n == "Quayside Wholefoods"

        and: "outside the window: the 2024 order just above, another customer's (QUAY1 9798), and the one just below (QUAY4 7614)"
        table(db, '''WITH y AS (
                       SELECT "CustomerID", "OrderID", "OrderDate",
                              ROW_NUMBER() OVER (ORDER BY "CustomerID", "OrderDate", "OrderID") AS n
                       FROM "Orders" WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01')
                     SELECT "CustomerID", "OrderID", "OrderDate" FROM y
                     WHERE n BETWEEN (SELECT MIN(n) FROM y WHERE "CustomerID" = 'QUAY3') - 1
                                 AND (SELECT MAX(n) FROM y WHERE "CustomerID" = 'QUAY3') + 1
                     ORDER BY n''', ["CustomerID", "OrderID", "OrderDate"]).with { [it.first(), it.last(), it.size()] } ==
                [["QUAY1", 9798, "2024-12-08"], ["QUAY4", 7614, "2024-01-03"], 7]

        where:
        engine << ENGINES
    }

    // --- 4. LAG: THE ORDER BEFORE, AND THE WHERE THAT RUNS FIRST ------------------------------------------------

    @Unroll
    def "[#engine] previous-order-where: on the right the year in the WHERE leaves 7848 with none; on the left the EXISTS lesson's subquery finds 3 December 2023; 7887 and 8415 agree"() {
        given:
        def db = sqlFor(engine)
        def cols = ["OrderID", "OrderDate", "Previous order"]
        def right = table(db, SLIDE["previous-order-where"], cols)
        def left = table(db, SLIDE["previous-order-where-before"], cols)

        expect: "the first 3 of 5 rows, as shown"
        right.size() == 5
        left.size() == 5
        right.take(3) == [[7848, "2024-02-11", null], [7887, "2024-02-17", "2024-02-11"], [8415, "2024-05-08", "2024-02-17"]]
        left.take(3) == [[7848, "2024-02-11", "2023-12-03"], [7887, "2024-02-17", "2024-02-11"], [8415, "2024-05-08", "2024-02-17"]]
        right[1..2] == left[1..2]
        right[0][2] == null && left[0][2] == "2023-12-03"

        and: "the order of 3 December 2023 is Quayside's, the one the WHERE took away"
        day(db.firstRow('''SELECT MAX("OrderDate") AS d FROM "Orders"
                           WHERE "CustomerID" = 'QUAY3' AND "OrderDate" < DATE '2024-01-01' ''').d) == "2023-12-03"

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] previous-order-lag: LAG in a WITH step, the year outside; 7848 beside 3 December 2023, and the two sides match on all five rows (2·25 kept)"() {
        given:
        def db = sqlFor(engine)
        def cols = ["OrderID", "OrderDate", "Previous order"]
        def lag = table(db, SLIDE["previous-order-lag"], cols)
        def subquery = table(db, SLIDE["previous-order-lag-before"], cols)

        expect:
        lag == [[7848, "2024-02-11", "2023-12-03"], [7887, "2024-02-17", "2024-02-11"], [8415, "2024-05-08", "2024-02-17"],
                [8472, "2024-05-19", "2024-05-08"], [8742, "2024-07-03", "2024-05-19"]]
        subquery == lag

        and: "no two Quayside orders share a date, so the latest date before is the row before"
        db.firstRow('''SELECT COUNT(*) AS n, COUNT(DISTINCT "OrderDate") AS d FROM "Orders" WHERE "CustomerID" = 'QUAY3' ''')
                .with { [it.n as int, it.d as int] }.unique().size() == 1

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] days-since: Quayside's gaps are 70 days, then 6, then 81, then 11 and 45; twice more than two months"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, SLIDE["days-since"], ["OrderID", "OrderDate", "Days since"])

        expect: "all 5 rows"
        rows == [[7848, "2024-02-11", 70], [7887, "2024-02-17", 6], [8415, "2024-05-08", 81], [8472, "2024-05-19", 11], [8742, "2024-07-03", 45]]
        rows.collect { it[2] }.findAll { it > 62 } == [70, 81]

        where:
        engine << ENGINES
    }

    // --- 5. PRACTICE: PRICE CHANGES -----------------------------------------------------------------------------

    @Unroll
    def "[#engine] new-practice: 255 price changes; product 1 changed three times, 6.15 to 7.27, still today's price; product 4 got cheaper twice"() {
        given:
        def db = sqlFor(engine)
        def all = table(db, SLIDE["new-practice-0"], ["ProductID", "ChangedDate", "OldPrice", "NewPrice"])
        def valid = table(db, SLIDE["new-practice-1"], ["ProductID", "ChangedDate", "NewPrice", "Valid until"])
        def first = table(db, SLIDE["new-practice-2"], ["ProductID", "ChangedDate", "NewPrice", "First price"])
        def lagged = db.rows(SLIDE["new-practice-3"]).collect { [it.ProductID as int, day(it.ChangedDate), cell(it.NewPrice), money(it.Change)] }
        def simple = db.rows(SLIDE["new-practice-4"]).collect { [it.ProductID as int, day(it.ChangedDate), cell(it.OldPrice), cell(it.NewPrice), money(it.Change)] }

        expect: "the table, the first 6 of 255 rows"
        all.size() == 255
        all.take(6) == [[1, "2021-06-02", 6.15, 6.55], [1, "2022-03-21", 6.55, 6.93], [1, "2022-09-11", 6.93, 7.27],
                        [2, "2020-08-28", 16.15, 17.14], [2, "2023-05-03", 17.14, 17.86], [2, "2024-07-25", 17.86, 18.48]]
        all.count { it[0] == 1 } == 3

        and: "LEAD: until when each price was valid; product 1's last price has a NULL, and 7.27 is its price today"
        valid.take(6) == [[1, "2021-06-02", 6.55, "2022-03-21"], [1, "2022-03-21", 6.93, "2022-09-11"], [1, "2022-09-11", 7.27, null],
                          [2, "2020-08-28", 17.14, "2023-05-03"], [2, "2023-05-03", 17.86, "2024-07-25"], [2, "2024-07-25", 18.48, null]]
        cell(db.firstRow('SELECT "UnitPrice" AS p FROM "Products" WHERE "ProductID" = 1').p) == 7.27

        and: "FIRST_VALUE of the old price: product 1 started at 6.15"
        first.take(6) == [[1, "2021-06-02", 6.55, 6.15], [1, "2022-03-21", 6.93, 6.15], [1, "2022-09-11", 7.27, 6.15],
                          [2, "2020-08-28", 17.14, 16.15], [2, "2023-05-03", 17.86, 16.15], [2, "2024-07-25", 18.48, 16.15]]

        and: "LAG and subtract, 5 of the 255 rows: product 4; nothing on its first change"
        lagged.findAll { it[0] == 4 } == [[4, "2020-07-26", 42.13, null], [4, "2021-05-19", 44.25, 2.12], [4, "2021-08-31", 42.91, -1.34],
                                          [4, "2021-09-03", 40.24, -2.67], [4, "2023-05-20", 43.12, 2.88]]

        and: "the old price is on every row: a simple subtraction, the same changes, and one more on the first; product 4 got cheaper twice"
        simple.findAll { it[0] == 4 } == [[4, "2020-07-26", 40.06, 42.13, 2.07], [4, "2021-05-19", 42.13, 44.25, 2.12], [4, "2021-08-31", 44.25, 42.91, -1.34],
                                          [4, "2021-09-03", 42.91, 40.24, -2.67], [4, "2023-05-20", 40.24, 43.12, 2.88]]
        [simple, lagged].transpose().every { p -> p[1][3] == null || p[0][4] == p[1][3] }
        simple.findAll { it[0] == 4 && it[4] < 0 }.size() == 2

        where:
        engine << ENGINES
    }

    // --- 6. HOW MANY ROWS BACK, OR AHEAD? -----------------------------------------------------------------------

    @Unroll
    def "[#engine] how-many-back: October beside September is 1 row back, this December beside last December 12; Sunday beside last Sunday 7; the first month, January 2020, has NULL, or 0"() {
        given:
        def db = sqlFor(engine)
        def months = table(db, '''WITH monthly AS (
                                    SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
                                    FROM "Orders" GROUP BY "Month")
                                  SELECT "Month", "Orders",
                                         LAG("Orders") OVER (ORDER BY "Month") AS "One back",
                                         LAG("Orders", 12) OVER (ORDER BY "Month") AS "Twelve back"
                                  FROM monthly ORDER BY "Month"''', ["Month", "Orders", "One back", "Twelve back"])
        def days = table(db, '''WITH daily AS (
                                  SELECT "OrderDate" AS "Day", COUNT(*) AS "Orders",
                                         EXTRACT(ISODOW FROM "OrderDate") AS "Weekday"
                                  FROM "Orders" GROUP BY "OrderDate")
                                SELECT "Day", "Orders", "Weekday", LAG("Orders", 7) OVER (ORDER BY "Day") AS "Seven back"
                                FROM daily ORDER BY "Day"''', ["Day", "Orders", "Weekday", "Seven back"])
        def m = { String d -> months.find { it[0] == d } }

        expect: "the month table, December 2023 to December 2024"
        months.findAll { it[0] >= "2023-12-01" }.collect { it[1] } == [234] + ORDERS_2024
        m("2024-10-01")[2] == 168 && m("2024-09-01")[1] == 168
        m("2024-12-01")[3] == 234 && m("2023-12-01")[1] == 234

        and: "the day table, 8 to 15 December 2024: two Sundays, 7 rows apart"
        def week = days.findAll { it[0] >= "2024-12-08" && it[0] <= "2024-12-15" }
        week.collect { it[0] } == (8..15).collect { String.format("2024-12-%02d", it) }
        week.collect { it[1] } == [3, 11, 9, 4, 6, 4, 9, 14]
        week.first()[2] == 7 && week.last()[2] == 7
        week.last()[3] == 3

        and: "our first month: LAG gives NULL, LAG(…, 1, 0) gives 0"
        months.take(4).collect { it[0, 1] } == [["2020-01-01", 138], ["2020-02-01", 128], ["2020-03-01", 126], ["2020-04-01", 129]]
        months.take(4).collect { it[2] } == [null, 138, 128, 126]
        table(db, '''WITH monthly AS (
                       SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders" FROM "Orders" GROUP BY "Month")
                     SELECT LAG("Orders", 1, 0) OVER (ORDER BY "Month") AS "Before" FROM monthly ORDER BY "Month" LIMIT 4''', ["Before"])
                .collect { it[0] } == [0, 138, 128, 126]

        where:
        engine << ENGINES
    }

    // --- 7. HOW MUCH DID WE GROW? -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] growth-percent: December 254 beside November 277; 254 minus 277 is minus 23; divided by 277, times 100, minus 8.3; PostgreSQL's whole numbers would say minus 8"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, '''WITH monthly AS (
                                  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
                                  FROM "Orders" GROUP BY "Month"
                                ), compared AS (
                                  SELECT "Month", "Orders", LAG("Orders") OVER (ORDER BY "Month") AS "Month before"
                                  FROM monthly)
                                SELECT "Month", "Orders", "Month before", "Orders" - "Month before" AS "Difference",
                                       ROUND(100.0 * ("Orders" - "Month before") / "Month before", 1) AS "Growth %"
                                FROM compared
                                WHERE "Month" >= DATE '2024-09-01' AND "Month" < DATE '2025-01-01'
                                ORDER BY "Month"''', ["Month", "Orders", "Month before", "Difference", "Growth %"])

        expect: "the slide's four months and their growth"
        rows == [["2024-09-01", 168, 171, -3, -1.8], ["2024-10-01", 205, 168, 37, 22], ["2024-11-01", 277, 205, 72, 35.1],
                 ["2024-12-01", 254, 277, -23, -8.3]]

        and: "Leo's sums, said out loud"
        254 - 277 == -23
        (-23 * 100.0 / 277).setScale(1, BigDecimal.ROUND_HALF_UP) == -8.3

        and: "100.0, with the point: PostgreSQL divides two whole numbers into a whole number"
        engine != "postgres" || (db.firstRow('SELECT 100 * (254 - 277) / 277 AS g').g as int) == -8

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] month-and-year: January's 189 beside that December's 234; December 8.3 percent down on November and 8.5 up on last December; November 277 (2·30 kept)"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, SLIDE["month-and-year"], ["Month", "Orders", "Month before", "Year before", "Month %", "Year %"])
        def selfJoin = table(db, '''WITH monthly AS (
                                      SELECT date_trunc('month', "OrderDate") AS m, COUNT(*) AS n FROM "Orders" GROUP BY 1)
                                    SELECT cur.m AS m, cur.n AS n, prev.n AS before
                                    FROM monthly cur JOIN monthly prev ON prev.m = cur.m - INTERVAL '1 month'
                                    WHERE cur.m >= DATE '2024-01-01' ORDER BY cur.m''', ["m", "n", "before"])

        expect: "3 of the 12 rows: January, November, December"
        rows.size() == 12
        [rows[0], rows[10], rows[11]] == [["2024-01-01", 189, 234, 191, -19.2, -1],
                                          ["2024-11-01", 277, 205, 221, 35.1, 25.3],
                                          ["2024-12-01", 254, 277, 234, -8.3, 8.5]]
        rows.collect { it[1] } == ORDERS_2024

        and: "the self-joins lesson's pairs, from the second copy, are LAG's pairs"
        selfJoin == rows.collect { it[0..2] }

        where:
        engine << ENGINES
    }

    // --- 8. ONE ROW BACK, NOT ONE MONTH -------------------------------------------------------------------------

    @Unroll
    def "[#engine] austria-lag: on Austria's rows August 2024's month before is February; no orders from March to July; on the month spine it is July, with 0"() {
        given:
        def db = sqlFor(engine)
        def cols = ["Month", "Orders", "Month before", "Orders before"]
        def wrong = table(db, SLIDE["austria-lag-before"], cols)
        def spine = table(db, SLIDE["austria-lag"], cols)

        expect: "his query: the first 3 of 6 rows"
        wrong.size() == 6
        wrong.take(3) == [["2024-02-01", 1, "2023-12-01", 2], ["2024-08-01", 1, "2024-02-01", 1], ["2024-09-01", 1, "2024-08-01", 1]]

        and: "the month spine: rows 7 to 9 of 12"
        spine.size() == 12
        spine[6..8] == [["2024-07-01", 0, "2024-06-01", 0], ["2024-08-01", 1, "2024-07-01", 0], ["2024-09-01", 1, "2024-08-01", 1]]
        spine.collect { it[1] } == AUSTRIA_2024
        spine[2..6].every { it[1] == 0 }

        where:
        engine << ENGINES
    }

    // --- 9. A RUNNING TOTAL, MONTH BY MONTH (2·40's hand-over) ---------------------------------------------------

    @Unroll
    def "[#engine] window-moves: the running total ends December on 2,398, every order of 2024; without the ORDER BY every month says 2,398"() {
        given:
        def db = sqlFor(engine)
        def rows = table(db, SLIDE["window-moves"], ["Month", "Orders", "Running total"])
        def whole = table(db, swap(SLIDE["window-moves"], 'SUM("Orders") OVER (ORDER BY "Month")', 'SUM("Orders") OVER ()'),
                          ["Month", "Orders", "Running total"])

        expect: "the last 3 of 12 rows"
        rows.size() == 12
        rows.drop(9) == [["2024-10-01", 205, 1867], ["2024-11-01", 277, 2144], ["2024-12-01", 254, 2398]]
        rows.collect { it[2] } == RUNNING_2024
        (db.firstRow('''SELECT COUNT(*) AS n FROM "Orders"
                        WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01' ''').n as int) == 2398

        and: "OVER (): each month looks at the whole year"
        whole.collect { it[2] }.unique() == [2398]

        where:
        engine << ENGINES
    }

    // --- 10. THE TRAILER AND THE SHORT --------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: Quayside's five hop back, 7848 to nothing until the year is filtered after; 254 beside 277 is -8.3 %, beside 234 +8.5 %; Austria's August hops to February, then to July's 0"() {
        // learnsql-series2-45-window-functions-ii/intro.tsx draws QUAY, YEAR (December 2023 .. December 2024) and AUSTRIA.
        given:
        def db = sqlFor(engine)
        def year = table(db, SLIDE["month-and-year"], ["Month", "Orders", "Month before", "Year before", "Month %", "Year %"])

        expect:
        table(db, SLIDE["previous-order-where"], ["OrderID", "Previous order"])[0] == [7848, null]
        table(db, SLIDE["previous-order-lag"], ["OrderID", "OrderDate"]) ==
                [[7848, "2024-02-11"], [7887, "2024-02-17"], [8415, "2024-05-08"], [8472, "2024-05-19"], [8742, "2024-07-03"]]
        [234] + year.collect { it[1] } == [234, 189, 182, 204, 195, 181, 177, 195, 171, 168, 205, 277, 254]
        year[11][2..5] == [277, 234, -8.3, 8.5]
        table(db, SLIDE["austria-lag"], ["Orders"]).collect { it[0] } == AUSTRIA_2024
        table(db, SLIDE["austria-lag-before"], ["Month", "Month before"])[1] == ["2024-08-01", "2024-02-01"]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short: June to December 2024, 177 .. 254; growth 10.2, -12.3, -1.8, 22, 35.1, -8.3; December +8.5 % on December 2023's 234"() {
        // shorts/learnsql-series2-45-short-month-over-month draws MONTHS and ORDERS; its DATA_OK checks the growth.
        given:
        def db = sqlFor(engine)
        def year = table(db, SLIDE["month-and-year"], ["Month", "Orders", "Month before", "Year before", "Month %", "Year %"])

        expect:
        year.drop(5).collect { it[1] } == [177, 195, 171, 168, 205, 277, 254]
        year.drop(6).collect { it[4] } == [10.2, -12.3, -1.8, 22, 35.1, -8.3]
        year[11][3] == 234 && year[11][5] == 8.5

        where:
        engine << ENGINES
    }

    // --- 11. THE DATA ---------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Customers': 120, 'Employees': 29, 'Products': 80, 'PriceChanges': 255].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    // --- 12. THE KOANS (WindowFunctionsIiKoans), WALKED AS WRITTEN -------------------------------------------------

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> db.firstRow(q).values().toList()[0] }

        expect: "the schema notes: 9,532 invoices; 255 price changes from 2020-03-05 to 2024-11-04, never two for a product on one day, at least one for each of the 80"
        (one('SELECT count(*) FROM "Invoices"') as int) == 9532
        def pc = db.firstRow('SELECT MIN("ChangedDate") AS a, MAX("ChangedDate") AS b, count(*) AS n, count(DISTINCT "ProductID") AS p FROM "PriceChanges"')
        [day(pc.a), day(pc.b), pc.n as int, pc.p as int] == ["2020-03-05", "2024-11-04", 255, 80]
        (one('''SELECT count(*) FROM (SELECT "ProductID", "ChangedDate" FROM "PriceChanges" GROUP BY 1, 2 HAVING count(*) > 1) x''') as int) == 0

        and: "koans 1, 5, 8, 9: Alpine Ale is a drink; it changed price three times in 2021, once in 2023 and 2024; its latest, 39.10, is today's price"
        (one('''SELECT "CategoryID" FROM "Products" WHERE "ProductName" = 'Alpine Ale' ''') as int) == 1
        db.rows('''SELECT EXTRACT(YEAR FROM pc."ChangedDate") AS y, count(*) AS n FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID"
                   WHERE p."ProductName" = 'Alpine Ale' GROUP BY 1 ORDER BY 1''').collect { [it.y as int, it.n as int] } == [[2021, 3], [2023, 1], [2024, 1]]
        dec(one('''SELECT "UnitPrice" FROM "Products" WHERE "ProductName" = 'Alpine Ale' ''')) == 39.1G

        and: "koan 4: 2024 has 44 price changes by 35 products, 3 of which had never changed price before 2024"
        db.firstRow('''SELECT count(*) AS n, count(DISTINCT "ProductID") AS p FROM "PriceChanges" WHERE "ChangedDate" >= DATE '2024-01-01' ''')
                .with { [it.n as int, it.p as int] } == [44, 35]
        (one('''SELECT count(DISTINCT "ProductID") FROM "PriceChanges" c WHERE "ChangedDate" >= DATE '2024-01-01'
                AND NOT EXISTS (SELECT 1 FROM "PriceChanges" b WHERE b."ProductID" = c."ProductID" AND b."ChangedDate" < DATE '2024-01-01')''') as int) == 3

        and: "koan 7: every month from January 2020 to December 2024 has invoices"
        (one('''SELECT count(*) FROM (SELECT DISTINCT date_trunc('month', "InvoiceDate") FROM "Invoices") m''') as int) == 60
        day(one('SELECT MIN("InvoiceDate") FROM "Invoices"')).startsWith("2020-01") && day(one('SELECT MAX("InvoiceDate") FROM "Invoices"')).startsWith("2024-12")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan file, as written: all ten koans, in order, return exactly what they claim"() {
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
        def koans = loader.parseClass(koansSource(), "WindowFunctionsIiKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._45.WindowFunctionsIiKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's do-koans slide: its three names first, three predictions, a whole one last"() {
        // koanChecks of the do-koans scene in learnsql-series2-45-window-functions-ii/index.tsx: the first three names, as the runner prints them,
        // then "…and more, ending with one you write yourself".
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "LAG: Alpine Ale's price changes, each beside the price before"
        titles[1] == "predict: one NULL per product"
        titles[2] == "filter outside: the drinks' 2024 price changes, days since the one before"
        titles.findAll { it.startsWith("predict:") } == [titles[1], titles[3], titles[7]]
        titles[9].startsWith("write the whole thing:")
        checkSql(titles[9]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    // --- helpers ------------------------------------------------------------------------------------------------

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_45/WindowFunctionsIiKoans.groovy").text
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
            "LAG: Alpine Ale's price changes, each beside the price before"                    : ['pc."NewPrice"'],
            "predict: one NULL per product"                                                    : ["80", "175"],
            "filter outside: the drinks' 2024 price changes, days since the one before"        : ['"ChangedDate" >= DATE \'2024-01-01\''],
            "predict: where the year filter goes"                                              : ["9", "41"],
            "LEAD: how long each Alpine Ale price lasted"                                      : ['pc."ChangedDate"'],
            "month over month: 2023's invoices"                                                : ['100.0 * ("Invoices" - "Month before") / "Month before"'],
            "twelve rows back: 2023's invoices beside the same month a year before"            : ["12"],
            "predict: the row before is not the year before"                                   : ["2021", "3"],
            "every year, even empty: Alpine Ale's price changes per year"                      : ["LEFT JOIN"],
            "write the whole thing: 2023's first quarter of freight, beside the month before"  : ['''WITH monthly AS (
              SELECT date_trunc('month', "InvoiceDate") AS "Month", SUM("Freight") AS "Freight"
              FROM "Invoices"
              GROUP BY 1
            ), with_before AS (
              SELECT "Month", "Freight", LAG("Freight") OVER (ORDER BY "Month") AS "Month before"
              FROM monthly
            )
            SELECT EXTRACT(MONTH FROM "Month") AS "Month number", ROUND("Freight", 2) AS "Freight",
                   ROUND("Month before", 2) AS "Month before",
                   ROUND(100.0 * ("Freight" - "Month before") / "Month before", 1) AS "Change %"
            FROM with_before
            WHERE "Month" >= DATE '2023-01-01' AND "Month" < DATE '2023-04-01'
            ORDER BY "Month"'''],
    ]

    /** 2024's orders per month, January to December. */
    private static final List<Integer> ORDERS_2024 = [189, 182, 204, 195, 181, 177, 195, 171, 168, 205, 277, 254]

    /** Their running total. */
    private static final List<Integer> RUNNING_2024 = [189, 371, 575, 770, 951, 1128, 1323, 1494, 1662, 1867, 2144, 2398]

    /** Austria's orders per month in 2024, January to December (the spine, and the trailer's strip). */
    private static final List<Integer> AUSTRIA_2024 = [0, 1, 0, 0, 0, 0, 0, 1, 1, 4, 2, 1]

    /** A date or a timestamp, as its day: both engines print it the same way. */
    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    /** One value as the slide prints it: a date or timestamp as its day, a number as a number, NULL as null. */
    private static Object cell(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        def s = v.toString()
        s ==~ /\d{4}-\d{2}-\d{2}([ T].*)?/ ? s.take(10) : s
    }

    /** A price difference, to the cent (a subtraction of two prices can carry a binary tail). */
    private static BigDecimal money(Object v) { v == null ? null : new BigDecimal(v.toString()).setScale(2, BigDecimal.ROUND_HALF_UP) }

    /** The query's rows, the named columns only, each value as cell() prints it. */
    private static List table(Sql db, String q, List<String> cols) {
        db.rows(q).collect { r -> cols.collect { c -> cell(r[c]) } }
    }

    /** The slide's query with one piece changed; the piece must be there, so a reworded slide can't pass unchanged. */
    private static String swap(String q, String from, String to) {
        assert q.contains(from)
        q.replace(from, to)
    }

    /** The slides' SQL, VERBATIM from the lesson's index.tsx (each slide's sql, and the practice steps in order: -0, -1, …;
     *  "-before" is the step a slide shows first). Leading spaces are the file's indentation only. */
    private static final Map<String, String> SLIDE = [
        "gut-practice-0": '''
            SELECT "CustomerID",
                   ROUND(AVG("Freight"), 2) AS "Average freight"
            FROM "Orders"
            GROUP BY "CustomerID"
            ORDER BY "CustomerID";''',
        "gut-practice-1": '''
            SELECT "CustomerID", "OrderID", "Freight",
                   ROUND(AVG("Freight") OVER (
                     PARTITION BY "CustomerID"
                   ), 2) AS "Average freight"
            FROM "Orders"
            ORDER BY "CustomerID", "OrderID";''',
        "both-ways": '''
            SELECT o."CustomerID", o."OrderID", o."Freight",
                   a."Average freight"
            FROM "Orders" o
            JOIN (SELECT "CustomerID",
                         ROUND(AVG("Freight"), 2) AS "Average freight"
                  FROM "Orders"
                  GROUP BY "CustomerID") a
              ON a."CustomerID" = o."CustomerID"
            ORDER BY o."CustomerID", o."OrderID";''',
        "both-ways-before": '''
            SELECT "CustomerID", "OrderID", "Freight",
                   ROUND(AVG("Freight") OVER (
                     PARTITION BY "CustomerID"
                   ), 2) AS "Average freight"
            FROM "Orders"
            ORDER BY "CustomerID", "OrderID";''',
        "previous-order-where": '''
            SELECT "OrderID", "OrderDate",
                   LAG("OrderDate") OVER (ORDER BY "OrderDate", "OrderID")
                     AS "Previous order"
            FROM "Orders"
            WHERE "CustomerID" = 'QUAY3'
              AND "OrderDate" >= DATE '2024-01-01'
            ORDER BY "OrderDate", "OrderID";''',
        "previous-order-where-before": '''
            SELECT o."OrderID", o."OrderDate",
              (SELECT MAX(p."OrderDate") FROM "Orders" p
                WHERE p."CustomerID" = o."CustomerID"
                  AND p."OrderDate" < o."OrderDate") AS "Previous order"
            FROM "Orders" o WHERE o."CustomerID" = 'QUAY3'
              AND o."OrderDate" >= DATE '2024-01-01'
            ORDER BY o."OrderDate";''',
        "previous-order-lag": '''
            WITH quay AS (
              SELECT "OrderID", "OrderDate",
                     LAG("OrderDate") OVER (ORDER BY "OrderDate", "OrderID")
                       AS "Previous order"
              FROM "Orders"
              WHERE "CustomerID" = 'QUAY3'
            )
            SELECT * FROM quay
            WHERE "OrderDate" >= DATE '2024-01-01'
            ORDER BY "OrderDate", "OrderID";''',
        "previous-order-lag-before": '''
            SELECT o."OrderID", o."OrderDate",
              (SELECT MAX(p."OrderDate") FROM "Orders" p
                WHERE p."CustomerID" = o."CustomerID"
                  AND p."OrderDate" < o."OrderDate") AS "Previous order"
            FROM "Orders" o WHERE o."CustomerID" = 'QUAY3'
              AND o."OrderDate" >= DATE '2024-01-01'
            ORDER BY o."OrderDate";''',
        "days-since": '''
            WITH quay AS (
              SELECT "OrderID", "OrderDate",
                     LAG("OrderDate") OVER (ORDER BY "OrderDate", "OrderID") AS "Previous order"
              FROM "Orders"
              WHERE "CustomerID" = 'QUAY3'
            )
            SELECT "OrderID", "OrderDate",
                   CAST("OrderDate" AS DATE) - CAST("Previous order" AS DATE) AS "Days since"
            FROM quay
            WHERE "OrderDate" >= DATE '2024-01-01'
            ORDER BY "OrderDate", "OrderID";''',
        "new-practice-0": '''
            SELECT "ProductID", "ChangedDate",
                   "OldPrice", "NewPrice"
            FROM "PriceChanges"
            ORDER BY "ProductID", "ChangedDate";''',
        "new-practice-1": '''
            SELECT "ProductID", "ChangedDate", "NewPrice",
                   LEAD("ChangedDate") OVER (
                     PARTITION BY "ProductID"
                     ORDER BY "ChangedDate"
                   ) AS "Valid until"
            FROM "PriceChanges"
            ORDER BY "ProductID", "ChangedDate";''',
        "new-practice-2": '''
            SELECT "ProductID", "ChangedDate", "NewPrice",
                   FIRST_VALUE("OldPrice") OVER (
                     PARTITION BY "ProductID"
                     ORDER BY "ChangedDate"
                   ) AS "First price"
            FROM "PriceChanges"
            ORDER BY "ProductID", "ChangedDate";''',
        "new-practice-3": '''
            SELECT "ProductID", "ChangedDate", "NewPrice",
                   "NewPrice" - LAG("NewPrice") OVER (
                     PARTITION BY "ProductID"
                     ORDER BY "ChangedDate"
                   ) AS "Change"
            FROM "PriceChanges"
            ORDER BY "ProductID", "ChangedDate";''',
        "new-practice-4": '''
            SELECT "ProductID", "ChangedDate",
                   "OldPrice", "NewPrice",
                   "NewPrice" - "OldPrice" AS "Change"
            FROM "PriceChanges"
            ORDER BY "ProductID", "ChangedDate";''',
        "month-and-year": '''
            WITH monthly AS (
              SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
              FROM "Orders"
              GROUP BY "Month"
            ), compared AS (
              SELECT "Month", "Orders",
                     LAG("Orders", 1) OVER (ORDER BY "Month") AS "Month before",
                     LAG("Orders", 12) OVER (ORDER BY "Month") AS "Year before"
              FROM monthly
            )
            SELECT "Month", "Orders", "Month before", "Year before",
                   ROUND(100.0 * ("Orders" - "Month before") / "Month before", 1) AS "Month %",
                   ROUND(100.0 * ("Orders" - "Year before") / "Year before", 1) AS "Year %"
            FROM compared
            WHERE "Month" >= DATE '2024-01-01'
            ORDER BY "Month";''',
        "austria-lag": '''
            WITH austria AS (
              SELECT o."OrderID", o."OrderDate"
              FROM "Orders" o JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
              WHERE c."Country" = 'Austria'
            ), monthly AS (
              SELECT s.month AS "Month", COUNT(a."OrderID") AS "Orders"
              FROM generate_series(TIMESTAMP '2024-01-01', TIMESTAMP '2024-12-01',
                                   INTERVAL '1 month') AS s(month)
              LEFT JOIN austria a ON date_trunc('month', a."OrderDate") = s.month
              GROUP BY s.month
            )
            SELECT "Month", "Orders",
                   LAG("Month") OVER (ORDER BY "Month") AS "Month before",
                   LAG("Orders") OVER (ORDER BY "Month") AS "Orders before"
            FROM monthly
            ORDER BY "Month";''',
        "austria-lag-before": '''
            WITH monthly AS (
              SELECT date_trunc('month', o."OrderDate") AS "Month", COUNT(*) AS "Orders"
              FROM "Orders" o
              JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
              WHERE c."Country" = 'Austria'
              GROUP BY "Month"
            ), with_before AS (
              SELECT "Month", "Orders",
                     LAG("Month") OVER (ORDER BY "Month") AS "Month before",
                     LAG("Orders") OVER (ORDER BY "Month") AS "Orders before"
              FROM monthly
            )
            SELECT * FROM with_before
            WHERE "Month" >= DATE '2024-01-01'
            ORDER BY "Month";''',
        "window-moves": '''
            WITH monthly AS (
              SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
              FROM "Orders"
              WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01'
              GROUP BY "Month"
            )
            SELECT "Month", "Orders",
                   SUM("Orders") OVER (ORDER BY "Month") AS "Running total"
            FROM monthly
            ORDER BY "Month";'''
    ].asImmutable()
}
