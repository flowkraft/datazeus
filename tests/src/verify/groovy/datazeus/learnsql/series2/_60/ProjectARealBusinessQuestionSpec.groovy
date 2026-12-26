package datazeus.learnsql.series2._60

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

import java.math.RoundingMode
import java.sql.SQLException
import java.time.LocalDate

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _60
 * "SQL Project: Subqueries, CTEs, Window Functions — A Real Business Case, End to End" (the project).
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer and the koans put in front of a learner is asserted here. The lesson's scripts are the article's
 * twelve sql blocks, word for word and in the article's order (§1), and each returns the result card the article
 * shows under it. The scripts, and the sections that run them:
 *
 *    ordered-and-invoiced-per-year                                 §4 the-gap: ordered, invoiced and the gap per year
 *    why-no-invoice                                                §5 why-no-invoice: the 323 orders of 2024 with no invoice
 *    the-2024-gap-to-the-cent                                      §6 the-cent: the whole gap, to the cent
 *    the-2024-gap-summed-first (the article's own)                 §6 where the engines differ
 *    the-outage-and-the-courier                                    §7 delivered: 177, and 164 by INTERSECT
 *    confirmed-or-not                                              §7 confirmed-or-not: the same 164 by EXISTS, and the money
 *    the-deadline-for-the-13                                       §8 the-deadline: claim by 2025-03-08
 *    count-before-you-send                                         §9 the-check: 164, 164, 49
 *    record-ship-dates, record-invoices                            §10 the fix: 164 updated, 164 inserted; again, 0 and 0
 *    after-the-commit, ready-to-send                               §11 after the fix: the 13 left, the 164 ready to send
 *
 * §2 asserts the story so far (the-ask, story-so-far), §3 the five tables, §9 the recommendation's money too, §11
 * what the DataPallas screens show (dp-*) too, §12 the trailer's and the Short's numbers, §13 the data facts the
 * KOANS' comments lean on, and §14 walks the koans file itself, as written, on both engines, in order — every blank
 * filled with the intended answer and checked the way the koans' own shouldAnswer checks it, and each prediction's
 * answers compared with what its query returns — plus the compile check.
 *
 * ── THE ENGINES DIFFER IN ONE PLACE, AND THE ARTICLE SAYS SO ──────────────────────────────────────
 * A UNION ALL of a DECIMAL(38,8) sum and a DECIMAL(38,2) amount is DECIMAL(38,2) on DuckDB: each row is
 * rounded to the cent before the total is taken. The closing table (the-cent's card, the article's whole query)
 * carries one row per order and comes to 438,199.86 on both; summed per row kind FIRST (the article's script) it
 * comes to 438,199.85 on DuckDB and 438,199.86 on PostgreSQL, and a CAST of the amount to DECIMAL(38, 8) gives .86
 * on both: §6.
 *
 * ── THE PROMISES THIS LESSON KEEPS ARE ASSERTED AGAINST THE LESSONS THAT MADE THEM ─────────────────
 * Series 2 · 58 closed on "Next lesson: the project." (§1). Series 2 · 00 printed the manager's two
 * totals, 3,628,572.55 ordered and 3,190,372.69 invoiced, and called it our mystery: §4 runs that lesson's
 * own script and checks it is this lesson's 2024 row. Series 2 · 48 found the 164: §7 runs its script and checks
 * they are this lesson's 164.
 *
 * ── THE FIX RUNS INSIDE A TRANSACTION THAT IS ROLLED BACK ─────────────────────────────────────────
 * record-ship-dates (an UPDATE, opened by its BEGIN) and record-invoices (an INSERT, which the video COMMITs) run
 * here on the engine's one connection as written, but without the COMMIT, and then ROLLBACK (§10; in §11 the
 * after-the-commit and ready-to-send scripts run inside that same transaction, after the fix). Each of those tests
 * reads, before and after, that the data is as the lessons measured it: 9,532 invoices, the last one 9532, and the
 * 188 shipped orders never invoiced all still without a ship date. Every other statement is a SELECT.
 */
class ProjectARealBusinessQuestionSpec extends NorthwindCoGateSpec {

    // --- 1. THE ARTICLE'S QUERIES ARE THE SCRIPTS; THE LESSONS BEFORE ---------------------------------------------

    def "the lesson opens on the median lesson's last line, and on the subqueries lesson's mystery"() {
        expect:
        new File("../courses/learnsql/series2-intermediate/58-median-and-percentiles/58-median-and-percentiles.mdx").text
                .contains("**Next lesson: the project.**")
        new File("../courses/learnsql/series2-intermediate/00-subqueries/00-subqueries.mdx").text.with {
            it.contains("**That is our mystery.**") &&
                    it.contains('<ResultCard spec={{"columns":["Ordered 2024","Invoiced 2024"],"rows":[["3628572.55","3190372.69"]]}} />')
        }
    }

    def "the article's twelve sql blocks are the lesson's twelve scripts, in order, as a student copies them"() {
        expect:
        articleSqlBlocks().collect { lf(it) } == SCRIPTS.collect { lf(script(it)) }
        (new File(SCRIPTS_DIR).list().findAll { it.endsWith(".sql") } as List).sort() == SCRIPTS.collect { it + ".sql" }.sort()

        and: "after-the-commit is the second check's query, run again; the fix opens with BEGIN and ends with COMMIT"
        script("after-the-commit") == script("confirmed-or-not")
        statements(script("record-ship-dates")).first() == "BEGIN"
        statements(script("record-invoices")).last() == "COMMIT"
    }

    // --- 2. THE ASK AND THE STORY SO FAR --------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-ask: the manager's question, by the per-year script — 2024's orders up 10 per cent on 2023, its invoices down"() {
        given:
        def years = norm(rowsOf(sqlFor(engine), script("ordered-and-invoiced-per-year")))
        def y2023 = years.find { it[0] == 2023G }, y2024 = years.find { it[0] == 2024G }

        expect:
        pct(y2024[1], y2023[1]).intValue() == 10
        y2024[2] < y2023[2]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] story-so-far: 178 shipped orders of 2024 never invoiced, 257,319.65 (over 257,000) = 177 in the outage (Speedy Express, placed 4 March to 30 August, no ship date; 256,894.67) + 1 in October (424.98)"() {
        given:
        def db = sqlFor(engine)

        expect:
        texts(rowsOf(db, Y2024_NEVER_INVOICED)) == texts(Y2024_SPLIT)
        177 + 1 == 178 && 256894.67G + 424.98G == 257319.65G
        over(257319.65G, 257000G, 1000G)

        where:
        engine << ENGINES
    }

    // --- 3. THE FIVE TABLES ---------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-tables: Status is Shipped, Open or Cancelled; one invoice row per invoiced order (9,532 for 9,532); 189 confirmations for 172 orders, 11 twice and 3 three times; all 120 customers have an email"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, '''SELECT "Status", COUNT(*) FROM "Orders" GROUP BY "Status" ORDER BY "Status"''')) ==
                norm([["Cancelled", 175], ["Open", 105], ["Shipped", 9720]])
        norm(rowsOf(db, 'SELECT COUNT(*), COUNT(DISTINCT "OrderID") FROM "Invoices"')) == norm([[9532, 9532]])
        norm(rowsOf(db, 'SELECT COUNT(*), COUNT(DISTINCT "OrderID") FROM "CourierConfirmations"')) == norm([[189, 172]])
        norm(rowsOf(db, '''SELECT n, COUNT(*) FROM (SELECT "OrderID", COUNT(*) AS n FROM "CourierConfirmations" GROUP BY "OrderID") x
                           GROUP BY n ORDER BY n''')) == norm([[1, 158], [2, 11], [3, 3]])
        norm(rowsOf(db, 'SELECT COUNT(*), COUNT("Email") FROM "Customers"')) == norm([[120, 120]])

        where:
        engine << ENGINES
    }

    // --- 4. THE GAP, PER YEAR -------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-gap: the card, per year; 2023's gap 36,829.30 (almost 37,000); 2024 ordered 3,628,572.55 (about 3.6 million) and invoiced 3,190,372.69 (just under 3.2 million), the subqueries lesson's two totals; the gap 438,199.86 (over 438,000), 11.9 times 2023's (twelve times)"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("ordered-and-invoiced-per-year"))) == norm(PER_YEAR)
        norm(rowsOf(db, script00("ordered-and-invoiced-2024"))) == norm([[3628572.55, 3190372.69]])
        3628572.55G - 3190372.69G == 438199.86G
        (438199.86G / 36829.30G).setScale(1, RoundingMode.HALF_UP) == 11.9G

        and: "as the video says them"
        almost(36829.30G, 37000G, 1000G)
        about(3628572.55G, 3600000G, 100000G) && almost(3190372.69G, 3200000G, 100000G)
        over(438199.86G, 438000G, 1000G) && about(438199.86G / 36829.30G, 12G, 1G)

        where:
        engine << ENGINES
    }

    // --- 5. WHY NO INVOICE ----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] why-no-invoice: the card — 323 orders, 177 the outage and 146 not; the 62 placed in December (12-15 to 12-31) and the 43 placed January to September (01-03 to 09-25) all still Open, no ship date, no invoice"() {
        given:
        def db = sqlFor(engine)
        def card = norm(rowsOf(db, script("why-no-invoice")))

        expect:
        card == norm(WHY_NO_INVOICE)
        card.sum { it[1] } == 323G && card.findAll { it[0] != "the outage" }.sum { it[1] } == 146G
        texts(rowsOf(db, '''SELECT CASE WHEN o."OrderDate" >= DATE '2024-12-01' THEN 'december' ELSE 'before' END, COUNT(*),
                   CAST(MIN(o."OrderDate") AS DATE), CAST(MAX(o."OrderDate") AS DATE), COUNT(o."ShippedDate"),
                   SUM(CASE WHEN EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID") THEN 1 ELSE 0 END)
                   FROM "Orders" o WHERE o."Status" = 'Open' GROUP BY 1 ORDER BY 1''')) ==
                [["before", "43", "2024-01-03", "2024-09-25", "0", "0"], ["december", "62", "2024-12-15", "2024-12-31", "0", "0"]]

        where:
        engine << ENGINES
    }

    // --- 6. THE GAP, TO THE CENT; WHERE THE ENGINES DIFFER --------------------------------------------------------

    @Unroll
    def "[#engine] the-cent: the card — seven rows and the ROLLUP total 438,199.86, the-gap's 2024 gap to the cent; 28 orders of December 2023 invoiced in January 2024 (-33,494.31); -1.07 from 2,075 orders whose invoices round each line; the outage 58.6 %"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("the-2024-gap-to-the-cent"))) == norm(CLOSING_TABLE)
        CLOSING_TABLE.last()[2] == PER_YEAR.last()[3]
        CLOSING_TABLE[0..6].sum { it[1] as int } == 351
        texts(rowsOf(db, '''SELECT COUNT(*), CAST(MIN(o."OrderDate") AS DATE), CAST(MAX(o."OrderDate") AS DATE),
                   CAST(MIN(i."InvoiceDate") AS DATE), CAST(MAX(i."InvoiceDate") AS DATE), -SUM(i."Amount")
                   FROM "Invoices" i JOIN "Orders" o ON o."OrderID" = i."OrderID"
                   WHERE i."InvoiceDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2024-01-01' ''')) ==
                [["28", "2023-12-26", "2023-12-31", "2024-01-01", "2024-01-18", "-33494.31"]]
        norm(rowsOf(db, '''WITH ov AS (SELECT o."OrderID", SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS v
                   FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                   WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' GROUP BY o."OrderID")
                   SELECT COUNT(*), ROUND(SUM(ov.v), 2), SUM(i."Amount") FROM ov JOIN "Invoices" i ON i."OrderID" = ov."OrderID"''')) ==
                norm([[2075, 3156877.31, 3156878.38]])
        3156877.31G - 3156878.38G == -1.07G
        (100 * 256894.67G / 438199.86G).setScale(1, RoundingMode.HALF_UP) == 58.6G

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the article's summed-first table: the card's row for this engine (DuckDB 438,199.85, PostgreSQL 438,199.86); its seven rows are the closing table's, which add up to 438,199.85; the CAST gives .86 on both"() {
        given:
        def db = sqlFor(engine)
        def first = script("the-2024-gap-summed-first")
        def rows = norm(rowsOf(db, first))

        expect:
        rows.last()[0] == "the 2024 gap" && rows.last()[2] == SUMMED_FIRST.find { it[0] == ENGINE_NAMES[engine] }[1]
        rows[0..6] == norm(CLOSING_TABLE[0..6])
        CLOSING_TABLE[0..6].sum { it[2] as BigDecimal } == 438199.85G
        first.count('-SUM(i."Amount")') == 1
        dec(rowsOf(db, first.replace('-SUM(i."Amount")', '-SUM(CAST(i."Amount" AS DECIMAL(38, 8)))')).find { it[0] == "the 2024 gap" }[2]) == 438199.86G

        where:
        engine << ENGINES
    }

    // --- 7. BEFORE WE ASK FOR MONEY: THE 164, TWO WAYS ------------------------------------------------------------

    @Unroll
    def "[#engine] delivered: the card — 177 outage orders, 164 of them also in the courier's file, the set operations lesson's 164; asked by the ship date instead of Status, shipped and never invoiced is 0"() {
        given:
        def db = sqlFor(engine)
        def lesson48 = rowsOf(db, script48("lost-orders-intersect-confirmations")).collect { it[0] as int }

        expect:
        norm(rowsOf(db, script("the-outage-and-the-courier"))) == norm([[177, 164]])
        rowsOf(db, NEVER_INVOICED + OUTAGE + 'SELECT "OrderID" FROM outage INTERSECT SELECT "OrderID" FROM "CourierConfirmations" ORDER BY 1')
                .collect { it[0] as int } == lesson48
        lesson48.size() == 164
        (cellsOf(db, '''SELECT COUNT(*) FROM "Orders" o WHERE o."ShippedDate" IS NOT NULL
                         AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")''')[0] as int) == 0

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] confirmed-or-not: the card — 164 confirmed, 242,383.04 (over 242,000), 13 never, 14,511.63 (about 14,500): the outage's 177 and 256,894.67; a plain join gives 445 rows and 268,202.20 (over 268,000), 25,819.16 too much (almost 26,000)"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("confirmed-or-not"))) == norm(CONFIRMED_OR_NOT)
        164 + 13 == 177 && 242383.04G + 14511.63G == 256894.67G
        norm(rowsOf(db, NEVER_INVOICED + OUTAGE + '''SELECT COUNT(*), ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2)
                   FROM outage x JOIN "CourierConfirmations" c ON c."OrderID" = x."OrderID" JOIN "Order Details" d ON d."OrderID" = x."OrderID"''')) ==
                norm([[445, 268202.20]])
        268202.20G - 242383.04G == 25819.16G

        and: "as the video says them"
        over(242383.04G, 242000G, 1000G) && about(14511.63G, 14500G, 500G)
        over(268202.20G, 268000G, 1000G) && almost(25819.16G, 26000G, 1000G)

        where:
        engine << ENGINES
    }

    // --- 8. THE DEADLINE FOR THE 13 -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-deadline: the card — 13 never confirmed, the earliest placed 2024-03-08; plus twelve months, claim by 2025-03-08"() {
        expect:
        texts(rowsOf(sqlFor(engine), script("the-deadline-for-the-13"))) == texts(DEADLINE)
        LocalDate.parse(DEADLINE[0][1] as String).plusMonths(12).toString() == DEADLINE[0][2]

        where:
        engine << ENGINES
    }

    // --- 9. COUNT BEFORE YOU SEND; THE RECOMMENDATION -------------------------------------------------------------

    @Unroll
    def "[#engine] the-check: the card — 164 orders before the joins, 164 after, 49 customers"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("count-before-you-send"))) == norm([[164, 164, 49]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] recommendation: the 164's 242,383.04 of goods, billed as the invoices bill them (each line rounded to the cent) 242,383.13, plus 10,814.87 of freight: 253,198.00 (about 253,000)"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, NEVER_INVOICED + OUTAGE + '''
                   , confirmed AS (SELECT "OrderID" FROM outage INTERSECT SELECT "OrderID" FROM "CourierConfirmations")
                   SELECT (SELECT SUM(ROUND(d."UnitPrice" * d."Quantity" * (1 - d."Discount"), 2))
                           FROM confirmed c JOIN "Order Details" d ON d."OrderID" = c."OrderID"),
                          (SELECT SUM(o."Freight") FROM confirmed c JOIN "Orders" o ON o."OrderID" = c."OrderID")''')) ==
                norm([[242383.13, 10814.87]])
        242383.13G + 10814.87G == 253198.00G
        about(253198.00G, 253000G, 1000G)

        where:
        engine << ENGINES
    }

    // --- 10. THE FIX, IN ONE TRANSACTION, ROLLED BACK -------------------------------------------------------------

    @Unroll
    def "[#engine] record-ship-dates and record-invoices, in one transaction rolled back: 164 rows updated, 164 inserted as InvoiceIDs 9533 to 9696, each its lines rounded to the cent and its freight; run again, 0 and 0; after the ROLLBACK, 9,532 invoices and the 188 still with no ship date"() {
        given:
        def db = sqlFor(engine)
        def before = untouched(db)
        def out = run(engine, [script("record-ship-dates"), without("record-invoices", "COMMIT"),
                               without("record-ship-dates", "BEGIN"), without("record-invoices", "COMMIT"), '''
SELECT MIN("InvoiceID"), MAX("InvoiceID"), COUNT(*), SUM("Amount"), SUM("Freight") FROM "Invoices" WHERE "InvoiceID" > 9532;
SELECT COUNT(*) FROM "Invoices" i
JOIN "Orders" o ON o."OrderID" = i."OrderID"
JOIN (SELECT "OrderID", SUM(ROUND("UnitPrice" * "Quantity" * (1 - "Discount"), 2)) AS per_line FROM "Order Details" GROUP BY "OrderID") s
  ON s."OrderID" = i."OrderID"
WHERE i."InvoiceID" > 9532 AND i."Amount" = s.per_line AND i."Freight" = o."Freight" AND i."InvoiceDate" = CAST(o."ShippedDate" AS DATE);'''].join("\n"))

        expect:
        before == UNTOUCHED
        writes(out) == [164, 164, 0, 0]
        norm(selects(out)[0]) == norm([[9533, 9696, 164, 242383.13, 10814.87]])
        (selects(out)[1][0][0] as int) == 164
        untouched(db) == UNTOUCHED

        where:
        engine << ENGINES
    }

    // --- 11. AFTER THE FIX: THE 13 LEFT, THE 164 READY TO SEND, THE DATAPALLAS SCREENS ----------------------------

    @Unroll
    def "[#engine] after-the-commit and ready-to-send, after the fix (rolled back): the card, only the 13 never confirmed left (14,511.63); 164 rows of 13 columns, the card's first three; dp-*: INV-09533 is Juniper Trading's, four lines, 1,196.71 + 48.23 = 1,244.94 (about 1,245); 164 invoices for 49 customers"() {
        given:
        def db = sqlFor(engine)
        def before = untouched(db)
        def out = run(engine, [script("record-ship-dates"), without("record-invoices", "COMMIT"),
                               script("after-the-commit"), script("ready-to-send"), '''
SELECT COUNT(*), SUM(ROUND(d."UnitPrice" * d."Quantity" * (1 - d."Discount"), 2)), MAX(i."Amount" + i."Freight")
FROM "Invoices" i JOIN "Order Details" d ON d."OrderID" = i."OrderID" WHERE i."InvoiceID" = 9533;
SELECT COUNT(*), COUNT(DISTINCT o."CustomerID") FROM "Invoices" i JOIN "Orders" o ON o."OrderID" = i."OrderID"
WHERE i."InvoiceID" BETWEEN 9533 AND 9696;'''].join("\n"))
        def ready = out.findAll { it.rows != null }[1]
        def col = { String name -> ready.cols.indexOf(name) }

        expect:
        before == UNTOUCHED
        norm(selects(out)[0]) == norm(AFTER_THE_COMMIT)
        ready.rows.size() == 164 && ready.cols.size() == 13
        norm(ready.rows.take(3).collect { r -> READY_COLUMNS.collect { r[col(it)] } }) == norm(READY_TO_SEND)

        and: "dp-datasource-test and dp-invoice: INV-09533, 11 Mar 2024, Juniper Trading, David Dubois; four lines, each rounded, plus the freight"
        day(ready.rows[0][col("InvoiceDate")]) == "2024-03-11" && ready.rows[0][col("ContactName")] == "David Dubois"
        norm(selects(out)[2]) == norm([[4, 1196.71, 1244.94]])
        1196.71G + 48.23G == 1244.94G && about(1244.94G, 1245G, 1G)

        and: "dp-email-message: 164 invoices for 49 customers"
        norm(selects(out)[3]) == norm([[164, 49]])
        untouched(db) == UNTOUCHED

        where:
        engine << ENGINES
    }

    // --- 12. THE TRAILER --------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: ordered and invoiced 2021 to 2024, 2024's orders +10.6 % and invoices -1.7 %, the gap 438,199.86 (over four hundred thousand, gone); 178 shipped, never invoiced = 177 in the outage + 1 in October; 164 delivered, 242,383.04; 13 never confirmed, 14,511.63, by 2025-03-08"() {
        given:
        def db = sqlFor(engine)
        def years = norm(rowsOf(db, script("ordered-and-invoiced-per-year")))

        expect: "beat 1, intro.tsx YEARS: the two lines, 2024's changes on 2023, the gap"
        years.findAll { it[0] >= 2021G }.collect { it[0..2] } == norm(TRAILER_YEARS)
        pct(years[4][1], years[3][1]) == 10.6G && pct(years[4][2], years[3][2]) == -1.7G
        years[4][3] == 438199.86G && over(438199.86G, 400000G, 100000G)

        and: "beats 2 and 3: the 177 parcels in the outage and October's one; the courier's file, 164 and 13; the deadline"
        texts(rowsOf(db, Y2024_NEVER_INVOICED)).collect { it[0..2] } == [["the outage", "177", "256894.67"], ["not the outage", "1", "424.98"]]
        norm(rowsOf(db, script("confirmed-or-not"))) == norm(CONFIRMED_OR_NOT)
        texts(rowsOf(db, script("the-deadline-for-the-13")))[0][2] == "2025-03-08"

        and: "what the trailer shows (intro.tsx) and says (build-episode-intro-vo.ts), when the video sits beside this repo"
        !INTRO.exists() || TRAILER_SHOWS.every { INTRO.getText("UTF-8").contains(it) }
        !INTRO.exists() || (INTRO.getText("UTF-8") =~ /const NEVER = new Set\(\[([^\]]*)\]\)/)[0][1].split(",").size() == 13
        !INTRO_VO.exists() || TRAILER_SAYS.every { INTRO_VO.getText("UTF-8").contains(it) }

        where:
        engine << ENGINES
    }

    // --- 12b. THE SHORT ---------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the Short: the obvious query as written returns 0, the same query on the Status 188; all 188 have no ship date; 275,698.44 = 177 + 11"() {
        given:
        def db = sqlFor(engine)
        def tail = ''' AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")'''

        expect: "shorts/learnsql-series2-60-short-the-case: SQL_HEAD + SQL_SHIP + SQL_TAIL, then SQL_STATUS in place of SQL_SHIP"
        (cellsOf(db, '''SELECT COUNT(*) FROM "Orders" o WHERE o."ShippedDate" IS NOT NULL''' + tail)[0] as int) == 0
        (cellsOf(db, '''SELECT COUNT(*) FROM "Orders" o WHERE o."Status" = 'Shipped' ''' + tail)[0] as int) == 188
        (cellsOf(db, '''SELECT COUNT(*) FROM "Orders" o WHERE o."Status" = 'Shipped' AND o."ShippedDate" IS NOT NULL''' + tail)[0] as int) == 0
        norm(rowsOf(db, SHIPPED_NEVER_INVOICED)) == norm([[188, 275698.44]])
        177 + 11 == 188

        where:
        engine << ENGINES
    }

    // --- 13. THE DATA FACTS, AND WHAT THE KOANS STAND ON ---------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Order Details': 25233, 'Customers': 120, 'Products': 80, 'Suppliers': 20, 'Shippers': 4, 'Invoices': 9532,
         'CourierConfirmations': 189, 'OrderStatusHistory': 19897].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true, and each pointed hint is what its wrong answer returns"() {
        given:
        def db = sqlFor(engine)

        expect: "the schema notes: every product has a supplier; 9,720 shipped orders; 189 confirmations over 172 orders"
        (cellsOf(db, 'SELECT COUNT(*) FROM "Products" p JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"')[0] as int) == 80
        (cellsOf(db, '''SELECT COUNT(*) FROM "Orders" WHERE "Status" = 'Shipped\'''')[0] as int) == 9720

        and: "koan 1: 188 orders, 460 lines, all 20 suppliers"
        norm(rowsOf(db, NEVER_INVOICED + '''SELECT COUNT(DISTINCT n."OrderID"), COUNT(*), COUNT(DISTINCT p."SupplierID")
                   FROM never_invoiced n JOIN "Order Details" d ON d."OrderID" = n."OrderID"
                   JOIN "Products" p ON p."ProductID" = d."ProductID"''')) == norm([[188, 460, 20]])

        and: "koan 4, a prediction: the never-invoiced orders have no ship date at all — COUNT(*) 188, COUNT of the ship date 0"
        norm(rowsOf(db, '''SELECT COUNT(*), COUNT(o."ShippedDate") FROM "Orders" o WHERE o."Status" = 'Shipped'
                   AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")''')) == norm([[188, 0]])

        and: "koan 5: the highest share is Quayside Kitchens' 2.7, the lowest Dune Orchards' 0.3; over ALL orders the three read 2.6, 2.5, 2.4"
        norm(rowsOf(db, SHARES + 'SELECT "CompanyName", ROUND(share, 1) FROM shares ORDER BY share DESC')).with {
            it.first() == norm([["Quayside Kitchens", 2.7]])[0] && it.last() == norm([["Dune Orchards", 0.3]])[0] && it.size() == 20
        }
        norm(rowsOf(db, SHARES.replace('''WHERE o."Status" = 'Shipped\'''', '') +
                'SELECT "CompanyName", ROUND(share, 1) FROM shares ORDER BY share DESC LIMIT 3')) ==
                norm([["Quayside Kitchens", 2.6], ["Meadow Dairy", 2.5], ["Bramble Dairy", 2.4]])
        and: "koan 5's other hint: without the Status filter the open and cancelled orders count as never invoiced, Baltic Mills first"
        norm(rowsOf(db, SHARES.replace('''WHERE o."Status" = 'Shipped\'''', '').replace(''' AND o2."Status" = 'Shipped\'''', '') +
                'SELECT "CompanyName", ROUND(share, 1) FROM shares ORDER BY share DESC LIMIT 3')) ==
                norm([["Baltic Mills", 6.2], ["Meadow Dairy", 5.8], ["Quayside Kitchens", 5.5]])

        and: "koan 7: a JOIN to the confirmations puts Harbor Brewery first, with more than it has in those orders (25,767.17)"
        norm(rowsOf(db, NEVER_INVOICED + '''SELECT s."CompanyName", ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2)
                   FROM never_invoiced n JOIN "Order Details" d ON d."OrderID" = n."OrderID"
                   JOIN "Products" p ON p."ProductID" = d."ProductID" JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
                   JOIN "CourierConfirmations" c ON c."OrderID" = n."OrderID"
                   GROUP BY s."CompanyName" ORDER BY 2 DESC LIMIT 3''')) ==
                norm([["Harbor Brewery", 31448.17], ["Saffron Farms", 27940.74], ["Baltic Producers", 27492.68]])

        and: "koan 8, a prediction: 189 confirmations over 172 orders; of the 172, eight have a ship date and an invoice, the other 164 neither"
        norm(rowsOf(db, '''SELECT COUNT(*), COUNT(DISTINCT c."OrderID"),
                   COUNT(DISTINCT CASE WHEN o."ShippedDate" IS NOT NULL
                        AND EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = c."OrderID") THEN c."OrderID" END),
                   COUNT(DISTINCT CASE WHEN o."ShippedDate" IS NULL
                        AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = c."OrderID") THEN c."OrderID" END)
                   FROM "CourierConfirmations" c JOIN "Orders" o ON o."OrderID" = c."OrderID"''')) == norm([[189, 172, 8, 164]])

        and: "koan 9: 2024's row is the lesson's 178 orders, 257,319.65 (the outage's 256,894.67 and the lapse's 424.98); each hint is its mistake's result"
        256894.67G + 424.98G == 257319.65G
        norm(rowsOf(db, ROLLUP_BY_YEAR.replace("COUNT(DISTINCT n.\"OrderID\")", "COUNT(*)"))) ==
                norm([[2020, 10, 5350.21], [2021, 7, 3015.92], [2022, 10, 7303.96], [2023, 4, 2708.70], [2024, 429, 257319.65], [null, 460, 275698.44]])
        norm(rowsOf(db, ROLLUP_BY_YEAR.replace('n."OrderDate"', 'n."ShippedDate"'))) == norm([[null, 188, 275698.44], [null, 188, 275698.44]])
        norm(rowsOf(db, ROLLUP_BY_YEAR.replace(' * (1 - d."Discount")', ''))) ==
                norm([[2020, 3, 5852.48], [2021, 2, 3151.53], [2022, 3, 7803.95], [2023, 2, 2924.86], [2024, 178, 272140.05], [null, 188, 291872.87]])
        norm(rowsOf(db, ROLLUP_BY_YEAR.replace('GROUP BY ROLLUP (EXTRACT(YEAR FROM n."OrderDate"))', 'GROUP BY EXTRACT(YEAR FROM n."OrderDate")'))) ==
                norm([[2020, 3, 5350.21], [2021, 2, 3015.92], [2022, 3, 7303.96], [2023, 2, 2708.70], [2024, 178, 257319.65]])

        and: "koan 11: 51 customers before the joins and after; 460 rows after"
        norm(rowsOf(db, NEVER_INVOICED + '''SELECT (SELECT COUNT(DISTINCT "CustomerID") FROM never_invoiced),
                   (SELECT COUNT(*) FROM never_invoiced n JOIN "Order Details" d ON d."OrderID" = n."OrderID"
                    JOIN "Products" p ON p."ProductID" = d."ProductID" JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID")''')) ==
                norm([[51, 460]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 2's wrong answers: whole numbers give 0 or 1, all 10,000 orders 1.88; the right share is 1.93"() {
        given:
        def db = sqlFor(engine)
        def ni = 'SUM(CASE WHEN NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID") THEN 1 ELSE 0 END)'

        expect:
        koansDivision(db) {
            [cellsOf(db, "SELECT ${ni} / COUNT(*) * 100 FROM \"Orders\" o WHERE o.\"Status\" = 'Shipped'".toString())[0] as int,
             cellsOf(db, "SELECT 100 * ${ni} / COUNT(*) FROM \"Orders\" o WHERE o.\"Status\" = 'Shipped'".toString())[0] as int]
        } == [0, 1]
        dec(cellsOf(db, "SELECT ROUND(100.0 * ${ni} / COUNT(*), 2) FROM \"Orders\" o WHERE o.\"Status\" = 'Shipped'".toString())[0]) == 1.93G
        (100.0G * 188 / 10000) == 1.88G

        where:
        engine << ENGINES
    }

    // --- 14. THE KOAN FILE ITSELF, WALKED AS WRITTEN ------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all eleven koans, in order, accept their intended answers"() {
        expect:
        walkKoans(engine, sqlFor(engine)) == []

        where:
        engine << ENGINES
    }

    def "the koans file compiles, the way zeus koans compiles it"() {
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "ProjectARealBusinessQuestionKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._60.ProjectARealBusinessQuestionKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: eleven koans, nine whole queries and two predictions, the habit last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 11
        titles.findAll { !isPrediction(it) }.every { checkSql(it).trim() == "___" }
        titles.findAll { isPrediction(it) } == ["predict: the orders, and their ship dates", "predict: the fix, read before it runs"]
        titles.findAll { isPrediction(it) }.every { t -> (koanBody(t) =~ /(?m)^\s+r\[\d\] == ___\s*$/).count == ANSWERS[t].size() }
        titles.last() == "the habit: the joins kept every customer"
        koansSource().contains("extends NorthwindCoKoanBase")
        koansSource().contains("SET search_path TO northwind_co_s;")

        and: "the slide's checklist (do-koans koanChecks) names koans 1-3 and the last one"
        titles[0] == "one row per what? the orders and their lines"
        titles[1] == "a share, not a count: shipped and never invoiced"
        titles[2] == "the money, per supplier: the five largest"
    }

    def "every koan but the predictions carries its hints, and passes them to the check"() {
        expect:
        (ANSWERS.keySet() as List).findAll { !isPrediction(it) }.every { koanBody(it).contains("def known = [") && koanBody(it).contains("], known, '''") }
    }

    def "the video's editor mock quotes koan 1's blank, on the line its caret names"() {
        // ED_CARET ("Ln : 99   Col : 13") and ED_CODE hard-code koan 1's blank and its call.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[98] == '            ___'
        lines[98].indexOf("___") == 12
        lines[97] == "        shouldAnswer([[188, 460]], known, '''"
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static final String NEVER_INVOICED = '''
        WITH never_invoiced AS (
          SELECT o."OrderID", o."OrderDate", o."CustomerID" FROM "Orders" o
          WHERE o."Status" = 'Shipped' AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
        )
    '''

    private static final String OUTAGE = '''
        , outage AS (SELECT * FROM never_invoiced WHERE "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31')
    '''

    /** Koan 4: each supplier's never-invoiced value as a % of its shipped value. */
    private static final String SHARES = '''
        WITH shipped AS (
          SELECT o."OrderID", CASE WHEN EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID") THEN 0 ELSE 1 END AS never
          FROM "Orders" o
          WHERE o."Status" = 'Shipped'
        ), shares AS (
          SELECT s."CompanyName", 100.0 * SUM(CASE WHEN n.never = 1 AND o2."Status" = 'Shipped'
                                                   THEN d."UnitPrice" * d."Quantity" * (1 - d."Discount") ELSE 0 END)
                                  / SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS share
          FROM shipped n
          JOIN "Orders" o2 ON o2."OrderID" = n."OrderID"
          JOIN "Order Details" d ON d."OrderID" = n."OrderID"
          JOIN "Products" p ON p."ProductID" = d."ProductID"
          JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
          GROUP BY s."CompanyName"
        )
    '''

    private static final List<List> PER_YEAR = [[2020, 2474139.21, 2401273.75, 72865.46], [2021, 2728699.14, 2650941.90, 77757.24],
        [2022, 2903360.34, 2839363.62, 63996.72], [2023, 3282259.91, 3245430.61, 36829.30], [2024, 3628572.55, 3190372.69, 438199.86]]

    private static final List<List> CLOSING_TABLE = [["the outage", 177, 256894.67], ["open: placed in December", 62, 91947.73],
        ["cancelled", 40, 62816.44], ["open: placed before November", 43, 59611.41], ["a lapse outside it", 1, 424.98],
        ["invoices round each line", 0, -1.07], ["Dec 2023 orders invoiced in 2024", 28, -33494.31], ["the 2024 gap", 351, 438199.86]]

    /** The article's result cards, each under its script (the video's result sets are the same rows). */
    private static final List<List> WHY_NO_INVOICE = [["the outage", 177], ["open: placed in December", 62],
        ["open: placed before November", 43], ["cancelled", 40], ["a lapse outside it", 1]]
    private static final List<List> SUMMED_FIRST = [["DuckDB", 438199.85], ["PostgreSQL", 438199.86]]
    private static final Map<String, String> ENGINE_NAMES = [duckdb: "DuckDB", postgres: "PostgreSQL"]
    private static final List<List> CONFIRMED_OR_NOT = [["confirmed", 164, 242383.04], ["never confirmed", 13, 14511.63]]
    private static final List<List> DEADLINE = [[13, "2024-03-08", "2025-03-08"]]
    private static final List<List> AFTER_THE_COMMIT = [["never confirmed", 13, 14511.63]]
    /** ready-to-send's card: "the first 3 of 164 rows, 6 of 13 columns". */
    private static final List<String> READY_COLUMNS = ["InvoiceID", "Amount", "Freight", "Shipper", "CompanyName", "Email"]
    private static final List<List> READY_TO_SEND = [
        [9533, 1196.71, 48.23, "Speedy Express", "Juniper Trading", "buying@junipertrading.example"],
        [9534, 793.98, 34.84, "Speedy Express", "Alpine Provisions", "buying@alpineprovisions.example"],
        [9535, 365.42, 8.22, "Speedy Express", "Upland Delicatessen", "buying@uplanddelicatessen.example"]]

    /** story-so-far: the shipped orders of 2024 never invoiced, in the outage's dates or not — orders, value, the first and
     *  last order date, the courier and how many couriers, how many have a ship date. */
    private static final String Y2024_NEVER_INVOICED = '''
        WITH y2024 AS (
          SELECT o."OrderID", o."OrderDate", o."ShippedDate", o."ShipVia" FROM "Orders" o
          WHERE o."Status" = 'Shipped' AND o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
            AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
        )
        SELECT CASE WHEN y."OrderDate" >= DATE '2024-03-04' AND y."OrderDate" < DATE '2024-08-31' THEN 'the outage'
                    ELSE 'not the outage' END,
               COUNT(DISTINCT y."OrderID"), ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2),
               CAST(MIN(y."OrderDate") AS DATE), CAST(MAX(y."OrderDate") AS DATE),
               MIN(s."CompanyName"), COUNT(DISTINCT s."CompanyName"), COUNT(y."ShippedDate")
        FROM y2024 y
        JOIN "Order Details" d ON d."OrderID" = y."OrderID"
        JOIN "Shippers" s ON s."ShipperID" = y."ShipVia"
        GROUP BY 1
        ORDER BY 2 DESC
    '''
    private static final List<List> Y2024_SPLIT = [
        ["the outage", 177, 256894.67, "2024-03-05", "2024-08-30", "Speedy Express", 1, 0],
        ["not the outage", 1, 424.98, "2024-10-29", "2024-10-29", "Speedy Express", 1, 0]]

    /** The Short's 188 and their money (it was the old lesson's shipped-never-invoiced script, word for word). */
    private static final String SHIPPED_NEVER_INVOICED = '''SELECT COUNT(DISTINCT o."OrderID") AS "Orders",
       ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Value"
FROM "Orders" o
JOIN "Order Details" d ON d."OrderID" = o."OrderID"
WHERE o."Status" = 'Shipped'
  AND NOT EXISTS (SELECT 1 FROM "Invoices" i
                  WHERE i."OrderID" = o."OrderID");
'''

    /** The trailer: beat 1's two lines (intro.tsx YEARS), the texts it shows, and Mnemosyne's four lines. */
    private static final List<List> TRAILER_YEARS = [[2021, 2728699.14, 2650941.90], [2022, 2903360.34, 2839363.62],
        [2023, 3282259.91, 3245430.61], [2024, 3628572.55, 3190372.69]]
    private static final List<String> TRAILER_SHOWS = ['["2021", 2728699.14, 2650941.9]', '["2022", 2903360.34, 2839363.62]',
        '["2023", 3282259.91, 3245430.61]', '["2024", 3628572.55, 3190372.69]', '>+10.6%<', '>-1.7%<', '>438,199.86<',
        '>2024: shipped, never invoiced<', '>177 in the outage<', '>Speedy Express, 4 March to 30 August<', '>1 in October<',
        'Array.from({ length: 177 }', '>164<', '>delivered<', '>242,383.04: invoice them<', '>13 never confirmed<',
        '>14,511.63: claim them<', '>by 2025-03-08<']
    private static final List<String> TRAILER_SAYS = [
        "Twenty twenty-four. Orders grew. Invoices fell. Over four hundred thousand, gone. Where did it go?",
        "A hundred and seventy-eight orders shipped, and never invoiced. A hundred and seventy-seven of them in the outage.",
        "The courier confirmed a hundred and sixty-four. Invoice them, now. The thirteen it never confirmed: claim them.",
        "From one business question to invoices, ready to send. That's the project."]
    /** The video lives in cli-remotion, beside reportburster.com: a standalone clone of DataZeus has none, so those checks skip. */
    private static final File INTRO = new File("../../../../cli-remotion/src/videos/rb/learnsql-series2-60-project-a-real-business-question/intro.tsx")
    private static final File INTRO_VO = new File("../../../../cli-remotion/src/scripts/build-episode-intro-vo.ts")

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/60-project-a-real-business-question/scripts/${name}.sql").text
    }

    private static String script00(String name) {
        new File("../courses/learnsql/series2-intermediate/00-subqueries/scripts/${name}.sql").text
    }

    private static String script48(String name) {
        new File("../courses/learnsql/series2-intermediate/48-set-operations/scripts/${name}.sql").text
    }

    /** The lesson's scripts: the article's sql blocks, in the article's order. */
    private static final String SCRIPTS_DIR = "../courses/learnsql/series2-intermediate/60-project-a-real-business-question/scripts"
    private static final List<String> SCRIPTS = ["ordered-and-invoiced-per-year", "why-no-invoice", "the-2024-gap-to-the-cent",
        "the-2024-gap-summed-first", "the-outage-and-the-courier", "confirmed-or-not", "the-deadline-for-the-13",
        "count-before-you-send", "record-ship-dates", "record-invoices", "after-the-commit", "ready-to-send"]
    private static final File ARTICLE = new File("../courses/learnsql/series2-intermediate/60-project-a-real-business-question/60-project-a-real-business-question.mdx")

    /** Every ```sql block of the article, its fence and highlight meta (```sql {10}, ```sql {8}#good) left out. */
    private static List<String> articleSqlBlocks() {
        (ARTICLE.getText("UTF-8").replace("\r\n", "\n") =~ /(?ms)^```sql[^\n]*\n(.*?)\n```$/).collect { it[1] as String }
    }

    private static String lf(String s) { s.replace("\r\n", "\n").trim() }

    /** A script's statements, its -- comment lines left out, split on the semicolon that ends a line. */
    private static List<String> statements(String text) {
        text.readLines().findAll { !it.trim().startsWith("--") }.join("\n")
            .split(/;\s*(\n|$)/).collect { it.trim() }.findAll { it }
    }

    /** A script without one of its statements (record-invoices without its COMMIT, the second run without BEGIN). */
    private static String without(String name, String statement) {
        statements(script(name)).findAll { it != statement }.collect { it + ";" }.join("\n")
    }

    /**
     * EVERY STATEMENT OF `text`, RUN LITERALLY, IN ORDER, ON THE ENGINE'S ONE CONNECTION (BEGIN, UPDATE, INSERT and all),
     * and a ROLLBACK after the last whatever happened (its error, when no transaction is open, is ignored). Each result:
     * [sql, cols, rows] for a statement that returns rows, [sql, count] for one that does not. (Series 2 · 55's run().)
     */
    private List run(String engine, String text) {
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
                        def cols = (1..n).collect { rs.metaData.getColumnLabel(it) }
                        def rows = []
                        while (rs.next()) rows << (1..n).collect { rs.getObject(it) }
                        out << [sql: s, cols: cols, rows: rows]
                    } else {
                        out << [sql: s, count: st.updateCount]
                    }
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

    /** The result sets, in order. */
    private static List selects(List out) { out.findAll { it.rows != null }.collect { it.rows } }

    /** The rows-affected counts of the INSERTs and UPDATEs (a WITH in front included), in order. */
    private static List<Integer> writes(List out) {
        out.findAll { it.rows == null && !(it.sql =~ /(?i)^(BEGIN|COMMIT|ROLLBACK|CREATE|DROP|TRUNCATE)\b/) }.collect { it.count as int }
    }

    /** What the fix changes, read before and after it: the invoices and the last InvoiceID; the shipped orders never
     *  invoiced, and how many of them have a ship date. */
    private static List untouched(Sql db) {
        cellsOf(db, '''SELECT (SELECT COUNT(*) FROM "Invoices"), (SELECT MAX("InvoiceID") FROM "Invoices"), COUNT(*), COUNT(o."ShippedDate")
                       FROM "Orders" o WHERE o."Status" = 'Shipped'
                         AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")''').collect { it as long }
    }

    private static final List<Long> UNTOUCHED = [9532L, 9532L, 188L, 0L]

    /** Every cell as text: a number as its plain digits, a date as its day. */
    private static List texts(List rows) {
        rows.collect { r -> (r as List).collect { v -> v == null ? null : (v instanceof Number ? dec(v).toPlainString() : v.toString()) } }
    }

    /** A date or a timestamp, as its day: both engines print it the same way. */
    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    /** The change from `was` to `now`, in per cent, to one decimal. */
    private static BigDecimal pct(Object now, Object was) {
        ((dec(now) / dec(was) - 1) * 100).setScale(1, RoundingMode.HALF_UP)
    }

    /** As the video says a figure: "over N" is N or more but under N + step; "almost N" and "just under N" are under N but
     *  over N - step; "about N" is N once rounded to the step. */
    private static boolean over(BigDecimal v, BigDecimal n, BigDecimal step) { v >= n && v < n + step }

    private static boolean almost(BigDecimal v, BigDecimal n, BigDecimal step) { v < n && v > n - step }

    private static boolean about(BigDecimal v, BigDecimal n, BigDecimal step) { (v / step).setScale(0, RoundingMode.HALF_UP) * step == n }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_60/ProjectARealBusinessQuestionKoans.groovy").text
    }

    private static String koanBody(String title) {
        def src = koansSource()
        int at = src.indexOf('def "' + title + '"()')
        assert at >= 0: "no koan titled '${title}' in the koans file — it was renamed or removed"
        int next = src.indexOf('\n    def "', at + 1)
        int helpers = src.indexOf('\n    /**', at + 1)
        int end = [next, helpers].findAll { it > 0 }.min() ?: src.length()
        src.substring(at, end)
    }

    /** Koan 9's right answer, which the spec's hint checks change one piece of at a time. */
    private static final String ROLLUP_BY_YEAR = '''
        WITH never_invoiced AS (
          SELECT o."OrderID", o."OrderDate", o."ShippedDate" FROM "Orders" o
          WHERE o."Status" = 'Shipped' AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
        )
        SELECT EXTRACT(YEAR FROM n."OrderDate"), COUNT(DISTINCT n."OrderID"),
               ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2)
        FROM never_invoiced n JOIN "Order Details" d ON d."OrderID" = n."OrderID"
        GROUP BY ROLLUP (EXTRACT(YEAR FROM n."OrderDate"))
        ORDER BY 1 NULLS LAST
    '''

    private static boolean isPrediction(String title) { title.startsWith("predict: ") }

    /** A prediction's written query: the one in rows('''…''')[0]. */
    private static String predictSql(String title) {
        def m = (koanBody(title) =~ /(?s)rows\('''(.*?)'''\)\[0\]/)
        assert m.find(): "prediction '${title}' has no rows('''…''')[0]"
        m.group(1)
    }

    /** The SQL handed to shouldAnswer — the one the learner writes. */
    private static String checkSql(String title) {
        def m = (koanBody(title) =~ /(?s)shouldAnswer\(.*?,\s*'''(.*?)'''\)/)
        assert m.find(): "koan '${title}' has no shouldAnswer(…, '''…''')"
        m.group(1)
    }

    /** The rows shouldAnswer expects: the list literal before `, known` or before the SQL. */
    private static List expectedOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldAnswer\((\[.*?\])\s*,\s*(?:known\s*,\s*)?'''/)
        assert m.find(): "koan '${title}' declares no expected rows"
        Eval.me(m.group(1)) as List
    }

    /**
     * Walk the eleven koans in order, the way @Stepwise does, with the koans' own DuckDB setting (whole-number
     * division on). Each blank is filled with its intended answer and the rows compared the way the koans'
     * shouldAnswer compares them: every number at the precision of the koan's own value, the rows in any order.
     * A prediction's written query runs as it is, and each of its cells is compared with its answer.
     * Returns the koans that did not accept their answer (empty = all green).
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        koansDivision(sql) {
            ANSWERS.each { title, answers ->
                if (isPrediction(title)) {
                    List cells = rowsOf(sql, predictSql(title))[0]
                    answers.eachWithIndex { String a, int i ->
                        if (dec(cells[i]) != dec(a)) failures << "${title} [${i}]: ${cells[i]} vs ${a}".toString()
                    }
                    return
                }
                String filled = checkSql(title).replace("___", answers[0])
                List expected = expectedOf(title)
                List got = rowsOf(sql, filled)
                if (koanNorm(got, expected[0]) != koanNorm(expected, expected[0])) {
                    failures << "${title}: ${got} vs ${expected}".toString()
                }
            }
        }
        failures
    }

    /** As ProjectARealBusinessQuestionKoans.normalised: each cell at the model's precision, as text; rows sorted. */
    private static List koanNorm(List rs, List model) {
        rs.collect { List r ->
            (0..<r.size()).collect { int i ->
                def v = r[i], m = model[i]
                (v instanceof Number && m instanceof Number) ?
                        new BigDecimal(v.toString()).setScale(m instanceof BigDecimal ? Math.max(0, (m as BigDecimal).scale()) : 0,
                                RoundingMode.HALF_UP).toPlainString() :
                        (v == null ? "NULL" : v.toString().trim())
            }
        }.sort { it.toString() }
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

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }

    /** Run `body` with the koans' DuckDB setting (NorthwindCoKoanBase: SET integer_division = true), then the
     *  setting off again, so the gate's DuckDB divides as the lesson's does for every other test. */
    private static Object koansDivision(Sql db, Closure body) {
        boolean duck = db.connection.metaData.databaseProductName.toLowerCase().contains("duckdb")
        if (duck) db.execute("SET integer_division = true")
        try {
            body.call()
        } finally {
            if (duck) db.execute("SET integer_division = false")
        }
    }

    /** THE INTENDED ANSWERS FOR EACH KOAN, in koan order: a written koan's whole query, or a prediction's answers.
     *  The kit's fill_koans.py reads them out of this text, so each is a plain string. */
    private static final Map<String, List<String>> ANSWERS = [
            "one row per what? the orders and their lines": ['''SELECT COUNT(DISTINCT o."OrderID") AS "Orders", COUNT(*) AS "Lines"
            FROM "Orders" o
            JOIN "Order Details" d ON d."OrderID" = o."OrderID"
            WHERE o."Status" = 'Shipped'
              AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")'''],
            "a share, not a count: shipped and never invoiced": ['''SELECT ROUND(100.0 * SUM(CASE WHEN NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
                                     THEN 1 ELSE 0 END) / COUNT(*), 2) AS "Never invoiced %"
            FROM "Orders" o
            WHERE o."Status" = 'Shipped\''''],
            "the money, per supplier: the five largest": ['''WITH never_invoiced AS (
              SELECT o."OrderID", o."CustomerID"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            )
            SELECT s."CompanyName", ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Value"
            FROM never_invoiced n
            JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            JOIN "Products" p ON p."ProductID" = d."ProductID"
            JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
            GROUP BY s."SupplierID", s."CompanyName"
            ORDER BY SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) DESC
            LIMIT 5'''],
            "predict: the orders, and their ship dates": ['188', '0'],
            "is any supplier the cause? the highest shares": ['''WITH shipped AS (
              SELECT o."OrderID",
                     CASE WHEN EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID") THEN 0 ELSE 1 END AS never
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
            )
            SELECT s."CompanyName",
                   ROUND(100.0 * SUM(CASE WHEN n.never = 1 THEN d."UnitPrice" * d."Quantity" * (1 - d."Discount") ELSE 0 END) / SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 1) AS "Share %"
            FROM shipped n
            JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            JOIN "Products" p ON p."ProductID" = d."ProductID"
            JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
            GROUP BY s."SupplierID", s."CompanyName"
            ORDER BY 100.0 * SUM(CASE WHEN n.never = 1 THEN d."UnitPrice" * d."Quantity" * (1 - d."Discount") ELSE 0 END) / SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) DESC
            LIMIT 3'''],
            "a window: each supplier's part of the whole": ['''WITH never_invoiced AS (
              SELECT o."OrderID", o."CustomerID"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            ), per_supplier AS (
              SELECT s."CompanyName", SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS v
              FROM never_invoiced n
              JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            JOIN "Products" p ON p."ProductID" = d."ProductID"
            JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
              GROUP BY s."SupplierID", s."CompanyName"
            )
            SELECT "CompanyName", ROUND(v, 2) AS "Value", ROUND(100 * v / SUM(v) OVER (), 1) AS "Of all %"
            FROM per_supplier
            ORDER BY v DESC
            LIMIT 5'''],
            "the courier's word, per supplier: EXISTS, not a join": ['''WITH never_invoiced AS (
              SELECT o."OrderID", o."CustomerID"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            )
            SELECT s."CompanyName", ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Confirmed"
            FROM never_invoiced n
            JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            JOIN "Products" p ON p."ProductID" = d."ProductID"
            JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
            WHERE EXISTS (SELECT 1 FROM "CourierConfirmations" c WHERE c."OrderID" = n."OrderID")
            GROUP BY s."SupplierID", s."CompanyName"
            ORDER BY SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) DESC
            LIMIT 3'''],
            "predict: the fix, read before it runs": ['172', '164', '0'],
            "ROLLUP: the money never invoiced, per year": ['''WITH never_invoiced AS (
              SELECT o."OrderID", o."OrderDate"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            )
            SELECT EXTRACT(YEAR FROM n."OrderDate") AS "Year", COUNT(DISTINCT n."OrderID") AS "Orders",
                   ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Value"
            FROM never_invoiced n
            JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            GROUP BY ROLLUP (EXTRACT(YEAR FROM n."OrderDate"))
            ORDER BY 1'''],
            "write the whole thing: the supplier report": ['''WITH never_invoiced AS (
              SELECT o."OrderID", o."CustomerID"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            ), lines AS (
              SELECT s."SupplierID", s."CompanyName", n."OrderID", d."UnitPrice" * d."Quantity" * (1 - d."Discount") AS v,
                     CASE WHEN EXISTS (SELECT 1 FROM "CourierConfirmations" c WHERE c."OrderID" = n."OrderID")
                          THEN 1 ELSE 0 END AS confirmed
              FROM never_invoiced n
              JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            JOIN "Products" p ON p."ProductID" = d."ProductID"
            JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
            ), per_supplier AS (
              SELECT "CompanyName", COUNT(DISTINCT "OrderID") AS orders, SUM(v) AS v, SUM(confirmed * v) AS confirmed
              FROM lines
              GROUP BY "SupplierID", "CompanyName"
            )
            SELECT "CompanyName", orders AS "Orders", ROUND(v, 2) AS "Value",
                   ROUND(100 * v / SUM(v) OVER (), 1) AS "Of all %", ROUND(confirmed, 2) AS "Confirmed"
            FROM per_supplier
            ORDER BY v DESC
            LIMIT 5'''],
            "the habit: the joins kept every customer": ['''WITH never_invoiced AS (
              SELECT o."OrderID", o."CustomerID"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            )
            SELECT (SELECT COUNT(DISTINCT "CustomerID") FROM never_invoiced) AS "Before",
                   (SELECT COUNT(DISTINCT n."CustomerID")
                    FROM never_invoiced n
                    JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            JOIN "Products" p ON p."ProductID" = d."ProductID"
            JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID") AS "After"'''],
    ]
}
