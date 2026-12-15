package datazeus.learnsql.series2._35

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _35
 * "Window Functions I — ROW_NUMBER, RANK & Latest-per-Group".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer, the short and the koans put in front of a learner is asserted here. The lesson's
 * scripts, and the sections that run them:
 *
 *    team-sizes-group-by, team-sizes-window                                     §1 GROUP BY folds, OVER keeps
 *    quayside-wholefoods-orders-numbered, row-number-in-where-fails,
 *    latest-order-per-customer                                                  §2 the latest order per customer
 *    latest-order-distinct-on, latest-order-lateral (article)                   §2 the two shortcuts
 *    latest-date-joined-back, latest-order-row-number-count                     §3 two orders on the last day
 *    order-101-status-history, latest-status-one-sort-key,
 *    latest-status-per-order                                                    §4 the same minute, a second key
 *    latest-status-max-per-column (article)                                     §4 why not GROUP BY with MAX
 *    switzerland-ranked-three-ways, top-three-per-country-two-ways              §5 three ways to rank a tie
 *    share-of-country-orders                                                    §6 a row beside its group's total
 *    courier-confirmations-one-per-order                                        §7 the duplicates
 *    latest-order-highest-order-id, latest-status-highest-change-id,
 *    courier-confirmations-copies-numbered, courier-confirmations-copies-lowest-id,
 *    latest-shipped-highest-order-id, latest-shipped-numbered                    §7b Leo's challenge
 *
 * §8 asserts the trailer's rows and numbers, §9 the data facts the lesson and the KOANS' comments
 * lean on, and §10 walks the koans file itself, as written, on both engines, in order — the predictions
 * with their answers — plus, on DuckDB, the comparison exactly as KoanBase makes it (Sql.rows, Groovy ==).
 *
 * ── THE NUMBERS OTHER LESSONS OWN ARE READ FROM THEIR DATA ─────────────────────────────────────
 * Quayside Wholefoods is Series 2 · 20's customer and Yarrow Supermarket, the one customer with no order,
 * is Series 2 · 25's; Anna Jansen's team and Maya Bauer at the top are Series 2 · 30's org chart.
 *
 * ── NOTHING HERE CREATES ANYTHING ──────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class WindowFunctionsISpec extends NorthwindCoGateSpec {

    // --- 1. GROUP BY FOLDS, OVER KEEPS ------------------------------------------------------------------------

    @Unroll
    def "[#engine] group-by-folds: 15 rows, one per manager and one for the NULL ReportsTo; the first 3 and the last as shown"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("team-sizes-group-by")).collect { [it.ReportsTo == null ? null : it.ReportsTo as int, it["Team size"] as int] }

        expect:
        rows.size() == 15
        rows.findAll { it[0] != null }.take(3) == [[1, 4], [2, 5], [3, 4]]
        rows.find { it[0] == null } == [null, 1]
        rows.last() == [null, 1]
        rows.sum { it[1] } == 29

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] joined-back: the GROUP BY joined back to the people gives 28 rows, not 29; Maya Bauer (EmployeeID 1, ReportsTo NULL) drops out, the rows start at 2"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("team-sizes-joined-back"))
                .collect { [it.EmployeeID as int, it.Employee, it.ReportsTo as int, it["Team size"] as int] }
        def employees = db.firstRow('''SELECT COUNT(*) AS n FROM "Employees"''').n as int
        def first = db.firstRow('''SELECT "FirstName" || ' ' || "LastName" AS n, "ReportsTo" AS r FROM "Employees" WHERE "EmployeeID" = 1''')

        expect:
        rows.size() == 28
        employees == 29
        rows.take(3) == [[2, "Anna Jansen", 1, 4], [3, "Hugo Vargas", 1, 4], [4, "Ravi Keller", 2, 5]]
        !rows.any { it[0] == 1 }
        first.n == "Maya Bauer"
        first.r == null

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] team-sizes: 29 rows, every employee kept; Ravi Keller's team is 5 (under Anna Jansen), Maya Bauer a team of 1"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("team-sizes-window"))
                .collect { [it.Employee, it.ReportsTo == null ? null : it.ReportsTo as int, it["Team size"] as int] }

        expect:
        rows.size() == 29
        rows.take(4) == [["Maya Bauer", null, 1], ["Anna Jansen", 1, 4], ["Hugo Vargas", 1, 4], ["Ravi Keller", 2, 5]]
        db.firstRow('''SELECT "FirstName" || ' ' || "LastName" AS n FROM "Employees" WHERE "EmployeeID" = 2''').n == "Anna Jansen"

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-window: the same 29 rows sorted by manager; manager 1 is Maya Bauer, her four share one window and each says 4; Ravi Keller (manager 2) says 5; the first nine are the animation's two teams"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("team-sizes-by-manager"))
                .collect { [it.Employee, it.ReportsTo == null ? null : it.ReportsTo as int, it["Team size"] as int] }

        expect:
        rows.size() == 29
        rows.take(5) == [["Anna Jansen", 1, 4], ["Hugo Vargas", 1, 4], ["Anna Eriksen", 1, 4], ["Maya Lindqvist", 1, 4], ["Ravi Keller", 2, 5]]
        rows.take(9).drop(5) == [["Sven Keller", 2, 5], ["Lukas Young", 2, 5], ["Umberto Jansen", 2, 5], ["Lukas Bauer", 2, 5]]
        rows.count { it[1] == 1 } == 4
        rows.count { it[1] == 2 } == 5
        db.firstRow('''SELECT "FirstName" || ' ' || "LastName" AS n FROM "Employees" WHERE "EmployeeID" = 1''').n == "Maya Bauer"

        where:
        engine << ENGINES
    }

    // --- 2. THE LATEST ORDER PER CUSTOMER -----------------------------------------------------------------------

    @Unroll
    def "[#engine] number-orders: Quayside Wholefoods (QUAY3) newest first — 8742 on 2024-07-03 is number 1, then 8472, 8415"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("quayside-wholefoods-orders-numbered"))
                .collect { [it.CompanyName, it.OrderID as int, day(it.OrderDate), it.rn as int] }

        expect:
        rows.take(3) == [["Quayside Wholefoods", 8742, "2024-07-03", 1], ["Quayside Wholefoods", 8472, "2024-05-19", 2],
                         ["Quayside Wholefoods", 8415, "2024-05-08", 3]]
        rows.collect { it[3] } == (1..rows.size()).toList()

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] number-orders, Leo's try without OVER: the join sorted by the same two keys lists the same orders in the same order, without the number"() {
        given:
        def db = sqlFor(engine)
        def numbered = db.rows(script("quayside-wholefoods-orders-numbered")).collect { it.OrderID as int }
        def sorted = db.rows(script("quayside-wholefoods-orders-sorted"))

        expect:
        sorted.collect { it.OrderID as int } == numbered
        sorted.take(3).collect { [it.CompanyName, it.OrderID as int, day(it.OrderDate)] } ==
                [["Quayside Wholefoods", 8742, "2024-07-03"], ["Quayside Wholefoods", 8472, "2024-05-19"], ["Quayside Wholefoods", 8415, "2024-05-08"]]
        sorted.first().keySet().size() == 3

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] where-trap: ROW_NUMBER in the WHERE is refused by both engines; PostgreSQL 42P20 at ROW_NUMBER"() {
        given:
        def text = script("row-number-in-where-fails")
        def err = refusal(engine, text)

        expect:
        err != null
        engine == "postgres" ? (err.state == "42P20" && err.message == "window functions are not allowed in WHERE"
                && err.position == text.indexOf("ROW_NUMBER") + 1)
                : err.message.contains("WHERE clause cannot contain window functions")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] latest-order: 119 rows, one per customer that ordered (of 120; Yarrow Supermarket never did); Alpine Fine Foods' 9959 first"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("latest-order-per-customer")).collect { [it.CompanyName, it.OrderID as int, day(it.OrderDate)] }

        expect:
        rows.size() == 119
        rows.take(3) == [["Alpine Fine Foods", 9959, "2024-12-26"], ["Alpine Kitchen", 9975, "2024-12-29"], ["Alpine Provisions", 9995, "2024-12-31"]]
        (db.firstRow('SELECT count(*) AS n FROM "Customers"').n as int) == 120
        db.rows('''SELECT c."CompanyName" AS n FROM "Customers" c
                   WHERE NOT EXISTS (SELECT 1 FROM "Orders" o WHERE o."CustomerID" = c."CustomerID")''')*.n == ["Yarrow Supermarket"]

        and: "the article: DISTINCT ON keeps the same 119 orders, on both engines"
        (db.firstRow('''SELECT COUNT(*) AS n FROM (
                          SELECT DISTINCT ON (o."CustomerID") o."CustomerID", o."OrderID"
                          FROM "Orders" o ORDER BY o."CustomerID", o."OrderDate" DESC, o."OrderID" DESC) d
                        JOIN (SELECT "CustomerID", "OrderID" FROM (
                                SELECT "CustomerID", "OrderID", ROW_NUMBER() OVER (PARTITION BY "CustomerID"
                                       ORDER BY "OrderDate" DESC, "OrderID" DESC) AS rn FROM "Orders") x
                              WHERE rn = 1) w
                          ON w."CustomerID" = d."CustomerID" AND w."OrderID" = d."OrderID"''').n as int) == 119

        where:
        engine << ENGINES
    }

    def "the article's QUALIFY line: DuckDB keeps 119 rows without the WITH step, PostgreSQL refuses the clause"() {
        given:
        def q = '''SELECT "CustomerID", "OrderID" FROM "Orders"
                   QUALIFY ROW_NUMBER() OVER (PARTITION BY "CustomerID" ORDER BY "OrderDate" DESC, "OrderID" DESC) = 1'''

        expect:
        sqlFor("duckdb").rows(q).size() == 119
        refusal("postgres", q)?.state == "42601"
    }

    @Unroll
    def "[#engine] the article's shortcuts: DISTINCT ON and LATERAL keep the same 119 orders; LEFT JOIN LATERAL keeps Yarrow, 120"() {
        given:
        def db = sqlFor(engine)
        def latest = db.rows(script("latest-order-per-customer")).collect { [it.CompanyName, it.OrderID as int] } as Set
        def distinctOn = db.rows(script("latest-order-distinct-on")).collect { [it.CustomerID, it.OrderID as int, day(it.OrderDate)] }
        def lateral = db.rows(script("latest-order-lateral")).collect { [it.CompanyName, it.OrderID as int, day(it.OrderDate)] }

        expect: "DISTINCT ON, in CustomerID order: the first three as the article shows"
        distinctOn.size() == 119
        distinctOn.take(3) == [["ALPI1", 9874, "2024-12-18"], ["ALPI2", 9995, "2024-12-31"], ["ALPI3", 9975, "2024-12-29"]]
        distinctOn.collect { it[1] } as Set == latest.collect { it[1] } as Set

        and: "LATERAL: the same rows as the WITH step, the first three as the article shows"
        lateral.size() == 119
        lateral.take(3) == [["Alpine Fine Foods", 9959, "2024-12-26"], ["Alpine Kitchen", 9975, "2024-12-29"], ["Alpine Provisions", 9995, "2024-12-31"]]
        lateral.collect { [it[0], it[1]] } as Set == latest

        and: "LEFT JOIN LATERAL ... ON true: 120 rows, Yarrow Supermarket's order NULL"
        db.rows('''SELECT c."CompanyName" AS n, o."OrderID" AS id FROM "Customers" c
                   LEFT JOIN LATERAL (SELECT x."OrderID" FROM "Orders" x WHERE x."CustomerID" = c."CustomerID"
                                      ORDER BY x."OrderDate" DESC, x."OrderID" DESC LIMIT 1) o ON true''')
                .with { rows -> [rows.size(), rows.findAll { it.id == null }*.n] } == [120, ["Yarrow Supermarket"]]

        and: "the article's 'neither can HAVING'"
        refusal(engine, '''SELECT "CustomerID", COUNT(*) FROM "Orders" GROUP BY "CustomerID"
                           HAVING ROW_NUMBER() OVER (ORDER BY COUNT(*) DESC) = 1''') != null

        where:
        engine << ENGINES
    }

    // --- 3. TWO ORDERS ON THE LAST DAY --------------------------------------------------------------------------

    @Unroll
    def "[#engine] same-day: joined back to the latest date 125 rows, ROW_NUMBER 119; five customers tied, Golden Pantry three on 2024-12-31"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow(script("latest-date-joined-back")).Rows as int) == 125
        (db.firstRow(script("latest-order-row-number-count")).Rows as int) == 119

        and: "five customers ordered more than once on their last day: 2 + 1 + 1 + 1 + 1 extra rows = 6"
        def tied = db.rows('''SELECT c."CompanyName" AS n, l."Latest" AS d, COUNT(*) AS k
                              FROM "Orders" o
                              JOIN (SELECT "CustomerID", MAX("OrderDate") AS "Latest" FROM "Orders" GROUP BY "CustomerID") l
                                ON l."CustomerID" = o."CustomerID" AND o."OrderDate" = l."Latest"
                              JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
                              GROUP BY c."CompanyName", l."Latest" HAVING COUNT(*) > 1
                              ORDER BY k DESC, n''').collect { [it.n, day(it.d), it.k as int] }
        tied.size() == 5
        tied[0] == ["Golden Pantry", "2024-12-31", 3]
        tied.sum { it[2] - 1 } == 125 - 119

        where:
        engine << ENGINES
    }

    // --- 4. THE SAME MINUTE, A SECOND KEY -----------------------------------------------------------------------

    @Unroll
    def "[#engine] latest-status, same-instant: 19,897 rows for 10,000 orders; order 101 Open and Shipped at 08:49; 263 orders like it, 10,263 joined back"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.firstRow('SELECT COUNT(*) AS n, COUNT(DISTINCT "OrderID") AS o FROM "OrderStatusHistory"').with { [it.n as int, it.o as int] } == [19897, 10000]
        db.rows(script("order-101-status-history")).collect { [it.StatusChangeID as int, it.OrderID as int, it.Status, minute(it.ChangedAt)] } ==
                [[201, 101, "Open", "2020-01-28 08:49"], [202, 101, "Shipped", "2020-01-28 08:49"]]

        and: "263 orders have more than one row at their latest minute; joined back, 10,263 rows"
        (db.firstRow('''SELECT COUNT(*) AS n FROM (
                          SELECT h."OrderID" FROM "OrderStatusHistory" h
                          JOIN (SELECT "OrderID", MAX("ChangedAt") AS m FROM "OrderStatusHistory" GROUP BY "OrderID") l
                            ON l."OrderID" = h."OrderID" AND h."ChangedAt" = l.m
                          GROUP BY h."OrderID" HAVING COUNT(*) > 1) t''').n as int) == 263
        (db.firstRow('''SELECT COUNT(*) AS n FROM "OrderStatusHistory" h
                        JOIN (SELECT "OrderID", MAX("ChangedAt") AS m FROM "OrderStatusHistory" GROUP BY "OrderID") l
                          ON l."OrderID" = h."OrderID" AND h."ChangedAt" = l.m''').n as int) == 10263

        and: "the one-key script still gives one row per order: 10,000 (which row is the engine's pick)"
        db.rows(script("latest-status-one-sort-key")).sum { it.Orders as int } == 10000

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] status-fixed: Shipped 9720, Cancelled 175, Open 105; 176 ever cancelled — order 9720 was cancelled, opened again and shipped"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("latest-status-per-order")).collect { [it.Status, it.Orders as int] } ==
                [["Shipped", 9720], ["Cancelled", 175], ["Open", 105]]
        (db.firstRow('''SELECT COUNT(DISTINCT "OrderID") AS n FROM "OrderStatusHistory" WHERE "Status" = 'Cancelled' ''').n as int) == 176

        and: "the one order with a cancelled row whose latest row is not Cancelled (the article names it)"
        db.rows('''WITH n AS (
                     SELECT "OrderID", "Status", ROW_NUMBER() OVER (PARTITION BY "OrderID"
                            ORDER BY "ChangedAt" DESC, "StatusChangeID" DESC) AS rn
                     FROM "OrderStatusHistory")
                   SELECT "OrderID" AS id, "Status" AS s FROM n
                   WHERE rn = 1 AND "Status" <> 'Cancelled'
                     AND "OrderID" IN (SELECT "OrderID" FROM "OrderStatusHistory" WHERE "Status" = 'Cancelled')''')
                .collect { [it.id as int, it.s] } == [[9720, "Shipped"]]
        db.rows('''SELECT "Status" AS s, "ChangedAt" AS t FROM "OrderStatusHistory" WHERE "OrderID" = 9720 ORDER BY "StatusChangeID"''')
                .collect { [it.s, day(it.t)] } ==
                [["Open", "2024-11-28"], ["Cancelled", "2024-11-29"], ["Open", "2024-11-30"], ["Shipped", "2024-12-15"]]
        db.firstRow('''SELECT c."CompanyName" AS n FROM "Orders" o JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
                       WHERE o."OrderID" = 9720''').n == "Juniper Trading"

        and: "the article: GROUP BY with MAX of the status reads all 175 cancelled orders as Open (Shipped 9720, Open 280)"
        db.rows(script("latest-status-max-per-column")).collect { [it.Status, it.Orders as int] } == [["Shipped", 9720], ["Open", 280]]
        (db.firstRow('''SELECT COUNT(DISTINCT "OrderID") AS n FROM "OrderStatusHistory" c
                        WHERE "Status" = 'Cancelled' AND EXISTS (SELECT 1 FROM "OrderStatusHistory" o
                              WHERE o."OrderID" = c."OrderID" AND o."Status" = 'Open')''').n as int) == 176

        and: "the article: within an order, a higher StatusChangeID is never an earlier change"
        (db.firstRow('''SELECT COUNT(*) AS n FROM "OrderStatusHistory" a JOIN "OrderStatusHistory" b
                        ON b."OrderID" = a."OrderID" AND b."StatusChangeID" > a."StatusChangeID"
                        WHERE b."ChangedAt" < a."ChangedAt"''').n as int) == 0

        where:
        engine << ENGINES
    }

    // --- 5. THREE WAYS TO RANK A TIE ----------------------------------------------------------------------------

    @Unroll
    def "[#engine] ranks: Switzerland, seven customers, three on 7 orders — 3 4 5 / 3 3 3 then 6 / 3 3 3 then 4; the slide shows the first 6"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("switzerland-ranked-three-ways"))
                .collect { [it.CompanyName, it.Orders as int, it["Row number"] as int, it.Rank as int, it["Dense rank"] as int] }

        expect:
        rows.size() == 7
        rows.take(6) == [["Quayside Supermarket", 31, 1, 1, 1], ["Lakeside Grocers", 10, 2, 2, 2], ["Kestrel Fine Foods", 7, 3, 3, 3],
                         ["Saffron Pantry", 7, 4, 3, 3], ["Zenith Traders", 7, 5, 3, 3], ["Quayside Stores", 3, 6, 6, 4]]
        rows[6] == ["Willow Wholefoods", 1, 7, 7, 5]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] top-three: 62 by ROW_NUMBER, 64 by RANK; the two are Saffron Pantry and Zenith Traders"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.firstRow(script("top-three-per-country-two-ways")).with { [it["By row number"] as int, it["By rank"] as int] } == [62, 64]
        db.rows('''WITH per_customer AS (
                     SELECT c."Country", c."CompanyName", COUNT(*) AS "Orders"
                     FROM "Customers" c JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
                     GROUP BY c."Country", c."CustomerID", c."CompanyName"),
                   r AS (SELECT "CompanyName", ROW_NUMBER() OVER (PARTITION BY "Country" ORDER BY "Orders" DESC, "CompanyName") AS rn,
                                RANK() OVER (PARTITION BY "Country" ORDER BY "Orders" DESC) AS rk FROM per_customer)
                   SELECT "CompanyName" AS n FROM r WHERE rk <= 3 AND rn > 3 ORDER BY 1''')*.n == ["Saffron Pantry", "Zenith Traders"]

        where:
        engine << ENGINES
    }

    // --- 6. A ROW BESIDE ITS GROUP'S TOTAL ----------------------------------------------------------------------

    @Unroll
    def "[#engine] share-of-country: Switzerland 66 orders beside every Swiss customer; Quayside Supermarket 31 = 47 %"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("share-of-country-orders"))
                .collect { [it.CompanyName, it.Orders as int, it["Country orders"] as int, dec(it["Share %"])] }

        expect:
        rows.size() == 7
        rows.take(3) == [["Quayside Supermarket", 31, 66, 47G], ["Lakeside Grocers", 10, 66, 15.2G], ["Kestrel Fine Foods", 7, 66, 10.6G]]
        rows.every { it[2] == 66 }
        rows.sum { it[1] } == 66

        and: "the article: without the 100.0, PostgreSQL divides two whole numbers to a whole number"
        engine != "postgres" || (db.firstRow('SELECT 31 / 66 AS d').d as int) == 0

        where:
        engine << ENGINES
    }

    // --- 7. THE DUPLICATES --------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] duplicates: the courier's file, 189 rows for 172 orders; rn = 1 keeps 172, rn > 1 are the 17 extra copies"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow(script("courier-confirmations-one-per-order")).Rows as int) == 172
        (db.firstRow(script("courier-confirmations-all-rows")).Rows as int) == 189
        db.firstRow('SELECT COUNT(*) AS n, COUNT(DISTINCT "OrderID") AS o FROM "CourierConfirmations"').with { [it.n as int, it.o as int] } == [189, 172]
        (db.firstRow('''WITH n AS (SELECT ROW_NUMBER() OVER (PARTITION BY "OrderID" ORDER BY "ReceivedDate", "ConfirmationID") AS rn
                                   FROM "CourierConfirmations")
                        SELECT COUNT(*) AS n FROM n WHERE rn > 1''').n as int) == 17

        and: "the article: 11 orders came twice and 3 three times"
        db.rows('''SELECT k, COUNT(*) AS n FROM (SELECT COUNT(*) AS k FROM "CourierConfirmations" GROUP BY "OrderID") t
                   WHERE k > 1 GROUP BY k ORDER BY k''').collect { [it.k as int, it.n as int] } == [[2, 11], [3, 3]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] count-or-number: COUNT DISTINCT gives the same 172 without a window; numbered, order 8000 is 1 on 2024-12-16 and 2 on 2024-12-18, then 8006; 17 rows above 1"() {
        given:
        def db = sqlFor(engine)
        def numbered = db.rows(script("courier-confirmations-numbered"))

        expect:
        (db.firstRow(script("courier-confirmations-distinct-orders")).Orders as int) == 172
        numbered.size() == 189
        numbered.take(3).collect { [it.OrderID as int, day(it.ReceivedDate), it.rn as int] } ==
                [[8000, "2024-12-16", 1], [8000, "2024-12-18", 2], [8006, "2024-12-16", 1]]
        numbered.count { (it.rn as int) > 1 } == 17

        where:
        engine << ENGINES
    }

    // --- 7b. LEO'S CHALLENGE: THE SAME ROWS BY ID, AND THE ORDER THE IDS DON'T FOLLOW --------------------------
    // The video's five slides after count-or-number (2026-12-15). Each pair's right side is a script; its left side is the
    // lesson's earlier query (latest-order-per-customer, latest-status-per-order) or the copies' numbering, as on screen.

    @Unroll
    def "[#engine] latest-order-by-id: each customer's highest order ID keeps the same 119 rows as number one per customer; the first 3 as shown"() {
        given:
        def db = sqlFor(engine)
        def byId = db.rows(script("latest-order-highest-order-id")).collect { [it.CompanyName, it.OrderID as int, day(it.OrderDate)] }
        def numbered = db.rows(script("latest-order-per-customer")).collect { [it.CompanyName, it.OrderID as int, day(it.OrderDate)] }

        expect:
        byId.size() == 119
        (byId as Set) == (numbered as Set)
        byId.take(3) == [["Alpine Fine Foods", 9959, "2024-12-26"], ["Alpine Kitchen", 9975, "2024-12-29"], ["Alpine Provisions", 9995, "2024-12-31"]]

        and: "her last line on latest-shipped: a later order always got a higher order ID, in the whole table"
        (db.firstRow(inversions('"Orders"', '"OrderID"', '"OrderDate"')).n as int) == 0

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] latest-status-by-id: each order's highest status change ID is the same 10,000 rows as number one per order: Shipped 9720, Cancelled 175, Open 105"() {
        given:
        def db = sqlFor(engine)
        def numberOne = db.rows('''SELECT "StatusChangeID" FROM (SELECT "StatusChangeID", ROW_NUMBER() OVER (PARTITION BY "OrderID"
                                     ORDER BY "ChangedAt" DESC, "StatusChangeID" DESC) AS rn FROM "OrderStatusHistory") n WHERE rn = 1''')
                .collect { it.StatusChangeID as int } as Set
        def highest = db.rows('SELECT MAX("StatusChangeID") AS id FROM "OrderStatusHistory" GROUP BY "OrderID"').collect { it.id as int } as Set

        expect:
        db.rows(script("latest-status-highest-change-id")).collect { [it.Status, it.Orders as int] } ==
                [["Shipped", 9720], ["Cancelled", 175], ["Open", 105]]
        numberOne.size() == 10000
        numberOne == highest

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] copies-by-id: every row but each order's lowest confirmation ID is the same 17 copies as rn > 1; the first 3 are orders 8000, 8088 and 8204, copied on 2024-12-18"() {
        given:
        def db = sqlFor(engine)
        def row = { [it.ConfirmationID as int, it.OrderID as int, day(it.ReceivedDate)] }
        def numbered = db.rows(script("courier-confirmations-copies-numbered")).collect(row)
        def lowest = db.rows(script("courier-confirmations-copies-lowest-id")).collect(row)

        expect:
        numbered.size() == 17
        numbered == lowest
        numbered.take(3) == [[188, 8000, "2024-12-18"], [178, 8088, "2024-12-18"], [173, 8204, "2024-12-18"]]

        and: "her last line on latest-shipped: within an order, a later copy always got a higher confirmation ID"
        (db.firstRow('''SELECT COUNT(*) AS n FROM "CourierConfirmations" a JOIN "CourierConfirmations" b
                        ON b."OrderID" = a."OrderID" AND b."ReceivedDate" > a."ReceivedDate"
                        WHERE b."ConfirmationID" < a."ConfirmationID"''').n as int) == 0

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] latest-shipped: the highest shipped order ID and number one by ship date, 119 rows each, 8 customers differ; Dune Provisions 9940 (27 Dec) or 9925 (29 Dec, ordered two days earlier); the latest ship date joined back 123 rows"() {
        given:
        def db = sqlFor(engine)
        def row = { [it.CompanyName, it.OrderID as int, day(it.ShippedDate)] }
        def byId = db.rows(script("latest-shipped-highest-order-id")).collect(row)
        def byDate = db.rows(script("latest-shipped-numbered")).collect(row)
        def joinedBack = '''SELECT o."CustomerID" FROM "Orders" o
                            JOIN (SELECT "CustomerID", MAX("ShippedDate") AS "Latest" FROM "Orders" GROUP BY "CustomerID") l
                              ON l."CustomerID" = o."CustomerID" AND o."ShippedDate" = l."Latest"'''

        expect:
        byId.size() == 119
        byDate.size() == 119
        ((byDate as Set) - (byId as Set)).size() == 8
        byId.find { it[0] == "Dune Provisions" } == ["Dune Provisions", 9940, "2024-12-27"]
        byDate.find { it[0] == "Dune Provisions" } == ["Dune Provisions", 9925, "2024-12-29"]
        db.rows('SELECT "OrderID", "OrderDate" FROM "Orders" WHERE "OrderID" IN (9925, 9940) ORDER BY "OrderID"')
                .collect { [it.OrderID as int, day(it.OrderDate)] } == [[9925, "2024-12-23"], [9940, "2024-12-25"]]

        and: "her: 123 rows for 119, because 3 customers shipped more than one order on their last day"
        (db.firstRow('SELECT COUNT(*) AS n FROM (' + joinedBack + ') j').n as int) == 123
        (db.firstRow('SELECT COUNT(*) AS n FROM (SELECT "CustomerID" FROM (' + joinedBack + ') j GROUP BY "CustomerID" HAVING COUNT(*) > 1) t').n as int) == 3

        and: "9,532 of the 10,000 orders shipped, and every customer that ordered has a shipped one"
        db.firstRow('SELECT COUNT("ShippedDate") AS s, COUNT(*) AS n, COUNT(DISTINCT CASE WHEN "ShippedDate" IS NOT NULL THEN "CustomerID" END) AS c FROM "Orders"')
                .with { [it.s as int, it.n as int, it.c as int] } == [9532, 10000, 119]

        and: "her last line: order IDs follow the date an order came in, not the date it shipped"
        (db.firstRow(inversions('"Orders"', '"OrderID"', '"ShippedDate"')).n as int) > 0

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the article on latest-shipped's WHERE: without it, PostgreSQL sorts the 468 unshipped orders first in a DESC sort and 69 customers get an unshipped number one, DuckDB sorts them last; NULLS LAST keeps them out on both"() {
        given:
        def db = sqlFor(engine)
        def unshippedFirst = { String order -> db.firstRow('SELECT COUNT(*) AS n FROM (SELECT "ShippedDate", ROW_NUMBER() OVER (PARTITION BY "CustomerID" ORDER BY ' +
                order + ', "OrderID" DESC) AS rn FROM "Orders") t WHERE rn = 1 AND "ShippedDate" IS NULL').n as int }

        expect:
        (db.firstRow('SELECT COUNT(*) AS n FROM "Orders" WHERE "ShippedDate" IS NULL').n as int) == 468
        unshippedFirst('"ShippedDate" DESC') == (engine == "postgres" ? 69 : 0)
        unshippedFirst('"ShippedDate" DESC NULLS LAST') == 0

        where:
        engine << ENGINES
    }

    // --- 8. THE TRAILER -----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: Anna Jansen's five; Quayside Wholefoods' four latest; order 101's two rows; the Swiss ranks"() {
        // learnsql-series2-35-window-functions-i/intro.tsx draws these (TEAM, QUAY, the tie's rows, SWISS).
        given:
        def db = sqlFor(engine)

        expect:
        db.rows('''SELECT "FirstName" || ' ' || "LastName" AS n FROM "Employees" WHERE "ReportsTo" = 2 ORDER BY "EmployeeID"''')*.n ==
                ["Ravi Keller", "Sven Keller", "Lukas Young", "Umberto Jansen", "Lukas Bauer"]
        db.rows('''SELECT "OrderID" AS id, "OrderDate" AS d FROM "Orders" WHERE "CustomerID" = 'QUAY3'
                   ORDER BY "OrderDate" DESC, "OrderID" DESC LIMIT 4''').collect { [it.id as int, day(it.d)] } ==
                [[8742, "2024-07-03"], [8472, "2024-05-19"], [8415, "2024-05-08"], [7887, "2024-02-17"]]
        db.rows(script("switzerland-ranked-three-ways")).drop(1).take(5)
                .collect { [it.CompanyName, it.Orders as int, it["Row number"] as int, it.Rank as int, it["Dense rank"] as int] } ==
                [["Lakeside Grocers", 10, 2, 2, 2], ["Kestrel Fine Foods", 7, 3, 3, 3], ["Saffron Pantry", 7, 4, 3, 3],
                 ["Zenith Traders", 7, 5, 3, 3], ["Quayside Stores", 3, 6, 6, 4]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short: Maya Bauer's four (ReportsTo 1) and Anna Eriksen's two (ReportsTo 13); COUNT OVER writes 4 and 2 on every row, ROW_NUMBER 1-4 and 1-2; GROUP BY folds them into [1, 4] and [13, 2]"() {
        // shorts/learnsql-series2-35-short-windows/index.tsx draws these rows (ROWS, TEAM_SIZE, placeInTeam), in this order.
        given:
        def db = sqlFor(engine)
        def rows = db.rows('''
            SELECT "FirstName" || ' ' || "LastName" AS n, "ReportsTo" AS r,
                   COUNT(*) OVER (PARTITION BY "ReportsTo") AS c,
                   ROW_NUMBER() OVER (PARTITION BY "ReportsTo" ORDER BY "EmployeeID") AS rn
            FROM "Employees"
            ORDER BY "ReportsTo", "EmployeeID"''')
                .findAll { it.r != null && (it.r as int) in [1, 13] }
                .collect { [it.n, it.r as int, it.c as int, it.rn as int] }
        def folded = db.rows('''SELECT "ReportsTo" AS r, COUNT(*) AS c FROM "Employees"
                                 WHERE "ReportsTo" IN (1, 13) GROUP BY "ReportsTo" ORDER BY "ReportsTo"''')
                .collect { [it.r as int, it.c as int] }

        expect:
        rows == [["Anna Jansen", 1, 4, 1], ["Hugo Vargas", 1, 4, 2], ["Anna Eriksen", 1, 4, 3], ["Maya Lindqvist", 1, 4, 4],
                 ["Vera Olsen", 13, 2, 1], ["Rosa Vargas", 13, 2, 2]]
        folded == [[1, 4], [13, 2]]
        db.firstRow('''SELECT "FirstName" || ' ' || "LastName" AS n FROM "Employees" WHERE "EmployeeID" = 1''').n == "Maya Bauer"
        db.firstRow('''SELECT "FirstName" || ' ' || "LastName" AS n FROM "Employees" WHERE "EmployeeID" = 13''').n == "Anna Eriksen"

        where:
        engine << ENGINES
    }

    // --- 9. THE DATA FACTS, AND WHAT THE KOANS STAND ON ---------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Customers': 120, 'Employees': 29, 'Products': 80, 'Categories': 8, 'Suppliers': 20,
         'PriceChanges': 255, 'StockMovements': 29264, 'OrderStatusHistory': 19897, 'CourierConfirmations': 189].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> db.firstRow(q).values().toList()[0] }

        expect: "koan 1: Italy and Switzerland have three suppliers each, no country more; 20 suppliers"
        db.rows('''SELECT "Country" AS c, count(*) AS n FROM "Suppliers" GROUP BY "Country" ORDER BY n DESC, c LIMIT 3''')
                .collect { [it.c, it.n as int] }.take(2) == [["Italy", 3], ["Switzerland", 3]]
        (one('''SELECT max(n) FROM (SELECT count(*) AS n FROM "Suppliers" GROUP BY "Country") x''') as int) == 3

        and: "koans 2, 5, 7: 8 categories of ten products; Alpine Ale is a drink; ten Dairy products"
        db.rows('''SELECT "CategoryID" AS c, count(*) AS n FROM "Products" GROUP BY "CategoryID"''').every { (it.n as int) == 10 }
        (one('''SELECT "CategoryID" FROM "Products" WHERE "ProductName" = 'Alpine Ale' ''') as int) == 1
        db.rows('''SELECT "CategoryID" AS id, "CategoryName" AS n FROM "Categories" WHERE "CategoryID" IN (1, 4, 8) ORDER BY 1''')*.n ==
                ["Beverages", "Dairy Products", "Seafood"]

        and: "koan 3: no product changed price twice on one day; each product's latest change set today's UnitPrice"
        (one('''SELECT count(*) FROM (SELECT "ProductID", "ChangedDate" FROM "PriceChanges" GROUP BY 1, 2 HAVING count(*) > 1) x''') as int) == 0
        (one('''WITH n AS (SELECT "ProductID", "NewPrice", ROW_NUMBER() OVER (PARTITION BY "ProductID" ORDER BY "ChangedDate" DESC) AS rn
                           FROM "PriceChanges")
                SELECT count(*) FROM n JOIN "Products" p ON p."ProductID" = n."ProductID" WHERE rn = 1 AND n."NewPrice" = p."UnitPrice"''') as int) == 80

        and: "koan 4: Seafood's average is 22.00"
        dec(one('''SELECT ROUND(AVG("UnitPrice"), 2) FROM "Products" WHERE "CategoryID" = 8''')) == 22G

        and: "koans 6 and 7: Alpine Butter and Heritage Gouda tie at 43.12, second in Dairy; no other two products in a category share a price"
        db.rows('''SELECT "CategoryID" AS c, "UnitPrice" AS p, count(*) AS n FROM "Products" GROUP BY 1, 2 HAVING count(*) > 1''')
                .collect { [it.c as int, dec(it.p), it.n as int] } == [[4, 43.12G, 2]]
        db.rows('''SELECT "ProductName" AS n FROM "Products" WHERE "CategoryID" = 4 AND "UnitPrice" = 43.12 ORDER BY 1''')*.n ==
                ["Alpine Butter", "Heritage Gouda"]
        (one('''SELECT count(*) FROM "Products" WHERE "CategoryID" = 4 AND "UnitPrice" > 43.12''') as int) == 1

        and: "koan 8: Rustic Toffee holds 104 of its category's 504 units"
        db.firstRow('''SELECT p."UnitsInStock" AS u, (SELECT SUM(q."UnitsInStock") FROM "Products" q WHERE q."CategoryID" = p."CategoryID") AS t
                       FROM "Products" p WHERE p."ProductName" = 'Rustic Toffee' ''').with { [it.u as int, it.t as int] } == [104, 504]

        and: "koan 9: all 80 products have moved; on its latest day 73 products moved once, 6 twice and 1 five times (90 rows joined back)"
        (one('SELECT count(DISTINCT "ProductID") FROM "StockMovements"') as int) == 80
        db.rows('''SELECT n, count(*) AS products FROM (SELECT "ProductID", count(*) AS n FROM "StockMovements" m
                WHERE "MovementDate" = (SELECT MAX("MovementDate") FROM "StockMovements" x WHERE x."ProductID" = m."ProductID")
                GROUP BY 1) t GROUP BY n ORDER BY n''').collect { [it.n as int, it.products as int] } == [[1, 73], [2, 6], [5, 1]]

        and: "koan 11: no category's most expensive product is tied today"
        (one('''SELECT count(*) FROM (SELECT p."CategoryID" FROM "Products" p
                WHERE p."UnitPrice" = (SELECT MAX(q."UnitPrice") FROM "Products" q WHERE q."CategoryID" = p."CategoryID")
                GROUP BY p."CategoryID" HAVING count(*) > 1) t''') as int) == 0

        where:
        engine << ENGINES
    }

    // --- 10. THE KOAN FILE ITSELF, WALKED AS WRITTEN ------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all eleven koans, in order, return exactly what they claim"() {
        expect:
        walkKoans(engine, sqlFor(engine)) == []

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
        def koans = loader.parseClass(koansSource(), "WindowFunctionsIKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._35.WindowFunctionsIKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: eleven koans, its three names, four predictions, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 11
        titles[0] == "window function: suppliers beside their country's count"
        titles[1] == "predict: GROUP BY or OVER"
        titles[2] == "ROW_NUMBER: the latest price change of each drink"
        titles.findAll { it.startsWith("predict:") } == [titles[1], titles[4], titles[6], titles[8]]
        checkSql(titles[10]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
        !koansSource().contains("QUALIFY ROW_NUMBER")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 96   Col : 61") and animFill (ANSWER PARTITION BY "Country") hard-code koan 1's blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[95] == '            SELECT "CompanyName", "Country", COUNT(*) OVER (___) AS "In country"'
        lines[95].indexOf("___") == 60
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/35-window-functions-i/scripts/${name}.sql").text
    }

    /** The days on which some row has a lower ID than a row of an earlier day, as `n`: 0 when the IDs follow the dates. */
    private static String inversions(String table, String id, String date) {
        """WITH g AS (SELECT CAST(${date} AS date) AS d, MIN(${id}) AS lo, MAX(${id}) AS hi FROM ${table}
                      WHERE ${date} IS NOT NULL GROUP BY CAST(${date} AS date))
           SELECT COUNT(*) AS n FROM g a WHERE a.lo < (SELECT MAX(b.hi) FROM g b WHERE b.d < a.d)""".toString()
    }

    /** A date or a timestamp, as its day: both engines print it the same way. */
    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    /** A timestamp to the minute, whichever type the driver hands back. */
    private static String minute(Object v) { v == null ? null : v.toString().replace('T', ' ').take(16) }

    /** Run a statement the engine should refuse; its SQLSTATE, message and (PostgreSQL) position, or null if it ran. */
    private Map refusal(String engine, String q) {
        try {
            sqlFor(engine).rows(q)
            return null
        } catch (SQLException e) {
            def server = e.respondsTo("getServerErrorMessage") ? e.serverErrorMessage : null
            return [state: e.SQLState, message: server?.message ?: e.message, position: server?.position]
        }
    }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_35/WindowFunctionsIKoans.groovy").text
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
     * Walk the eleven koans in order, the way @Stepwise does. Returns the koans that did not return what
     * they claim (empty = all green). A prediction koan's given queries are run and their cells compared
     * with the answers; every other koan's blank is filled and its result compared with shouldReturn's.
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        ANSWERS.each { title, answers ->
            if (title.startsWith("predict:")) {
                // every cell of every given query, in order, by position (PostgreSQL names two COUNTs alike)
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

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s235-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "window function: suppliers beside their country's count"           : ['PARTITION BY "Country"'],
            "predict: GROUP BY or OVER"                                         : ["8", "80", "10"],
            "ROW_NUMBER: the latest price change of each drink"                 : ['PARTITION BY pc."ProductID" ORDER BY pc."ChangedDate" DESC, pc."PriceChangeID" DESC'],
            "filter outside: the seafood above its category's average"          : ['"UnitPrice" > "Category average"'],
            "predict: where the WHERE goes"                                     : ["10", "80"],
            "a tie placed together, the next place skipped"                     : ["RANK"],
            "predict: the top two and the top three, three ways"                : ["16", "17", "24", "25"],
            "SUM OVER: each product's share of its category's stock"            : ['PARTITION BY "CategoryID"', 'PARTITION BY "CategoryID"'],
            "predict: the latest day of each product's stock movements"         : ["90", "80"],
            "ROW_NUMBER: the copies in a stock count sent twice"                : ['PARTITION BY "ProductID", "Counted"'],
            "write the whole thing: each category's most expensive product"     : ['''WITH ranked AS (
              SELECT c."CategoryName", p."ProductName", p."UnitPrice",
                     RANK() OVER (PARTITION BY p."CategoryID" ORDER BY p."UnitPrice" DESC) AS rk
              FROM "Products" p
              JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
            )
            SELECT "CategoryName", "ProductName", "UnitPrice"
            FROM ranked
            WHERE rk = 1
            ORDER BY "CategoryName"'''],
    ]

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
