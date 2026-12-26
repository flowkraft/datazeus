package datazeus.learnsql.series2._60

import datazeus._internal.KoanHint
import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

import java.math.RoundingMode

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 60   THE PROJECT                     ║
 * ║                       A Real Business Case, End to End                   ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * THERE IS NO SCAFFOLDING HERE. In nine koans the `___` is the whole query: you read the
 * question, you write the SQL, and the koan checks the rows it returns. Koans 4 and 8 are
 * predictions: their query is written, and you replace each `___` with your answer BEFORE you
 * run anything. Then run
 *
 *     zeus.bat koans learnsql series2 _60  (Windows)   ./zeus.sh koans learnsql series2 _60  (macOS/Linux)
 *
 * WORK IN CLOUDBEAVER FIRST. Open the PostgreSQL connection, run
 *
 *     SET search_path TO northwind_co_s;
 *
 * and build each query there, one step at a time, until its rows are the ones the koan asks
 * for. Then paste it over the `___`. Every koan returns the SAME rows on CloudBeaver's
 * PostgreSQL as on the DuckDB the koans run on. KEEP THE DOUBLE QUOTES on every column name,
 * spelled as the schema spells them: DuckDB forgives a wrong capital letter and PostgreSQL does
 * not.
 *
 * Nothing here writes: every koan is a SELECT, koan 8's look at the lesson's fix included.
 *
 * ── THE QUESTION: THE SAME CASE, FROM THE SUPPLIER SIDE ─────────────────────
 *
 * The lesson followed the money from the orders to the courier. Here you follow it to the
 * SUPPLIERS: whose goods sit in the orders that were shipped and never invoiced, how much, and
 * is any supplier the cause? Same orders, other tables: "Order Details", "Products" and
 * "Suppliers", and "CourierConfirmations" for the courier's word.
 *
 * "Shipped, never invoiced", in every year, not only 2024 (the lesson's 178, and 10 older):
 *     "Orders"."Status" = 'Shipped', and no row in "Invoices" with the order's "OrderID".
 * Read "Status", not "ShippedDate": the ship date is what the outage lost, and the column the
 * lesson's fix fills in.
 *
 * The value of an order line, as in every lesson of the series:
 *     "UnitPrice" * "Quantity" * (1 - "Discount")
 *
 * EACH STEP HAS A WRONG ANSWER THAT LOOKS RIGHT: a count of lines read as a count of orders, a
 * share that comes out 0, a join that counts an order twice. The koan tells them apart.
 *
 * ELEVEN KOANS, IN THE ORDER THE CASE IS SOLVED:
 *   1  one row per what? · 2  a share, not a count · 3  the money, per supplier: the five largest
 *   4  predict: the orders, and their ship dates · 5  is any supplier the cause? the highest shares
 *   6  a window: each supplier's part of the whole · 7  the courier's word: EXISTS, not a join
 *   8  predict: the fix, read before it runs · 9  ROLLUP: the money never invoiced, per year
 *   10  write the whole thing: the supplier report
 *   11  the habit: the joins kept every customer
 *
 * HOW A KOAN CHECKS YOUR ROWS. Your column names are yours to choose; the koan reads the
 * values. A number is compared at the precision the koan states (a share to one or two decimals,
 * money to the cent), so an unrounded 1.93415 passes where 1.93 is asked. The rows may come in any
 * order, but they must be exactly the rows asked for, with the columns in the order asked for.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Orders" — 10,000 rows. "OrderID", "CustomerID", "OrderDate", "ShippedDate", "Status"
 *     ('Open', 'Shipped' or 'Cancelled').
 *   "Invoices" — 9,532 rows, one per invoiced order. "OrderID".
 *   "Order Details" — 25,233 rows, one per product on an order. "OrderID", "ProductID",
 *     "UnitPrice", "Quantity", "Discount".
 *   "Products" — 80 rows. "ProductID", "SupplierID".
 *   "Suppliers" — 20 rows. "SupplierID", "CompanyName".
 *   "CourierConfirmations" — 189 rows over 172 orders: some orders were confirmed twice or three
 *     times. "ConfirmationID", "OrderID", "DeliveredDate", "ReceivedDate".
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class ProjectARealBusinessQuestionKoans extends NorthwindCoKoanBase {

    // 1) ONE ROW PER WHAT? THE ORDERS AND THEIR LINES. Decide the grain before anything else.
    //    THE QUESTION: the shipped orders that were never invoiced — how many ORDERS are they,
    //    and how many ORDER LINES do they have?
    //      · one row, two columns: the number of orders, then the number of lines
    //    (After the join to "Order Details" there is one row per LINE: count the orders with
    //    COUNT(DISTINCT …). 188 orders.)
    def "one row per what? the orders and their lines"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[[460, 460]],
             'both are 460: COUNT(*) after the join counts LINES. Count the orders with COUNT(DISTINCT o.\"OrderID\").'],
            [[[188, 188]],
             'both are 188: the lines are counted before the join, or as orders. Join \"Order Details\" and count its rows.'],
            [[[9720, 24536]],
             '9,720 is every shipped order. Keep only the ones with no invoice: NOT EXISTS.'],
        ]

        expect:
        shouldAnswer([[188, 460]], known, '''
            ___
        ''')
    }

    // 2) A SHARE, NOT A COUNT. Of all the SHIPPED orders, what share was never invoiced?
    //      · one value: a percentage, to two decimals (1.25 means 1.25 %)
    //    CAREFUL: two counts are two whole numbers, and a whole number divided by a bigger one
    //    is 0 on PostgreSQL — and here, where the koans run DuckDB the PostgreSQL way. Make one
    //    side a decimal first: 100.0 * …
    //    (9,720 orders were shipped; 188 of them were never invoiced.)
    def "a share, not a count: shipped and never invoiced"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[[0]],
             '0: a whole number divided by a bigger whole number is 0. Write 100.0 * … so the division keeps its decimals.'],
            [[[1]],
             '1: 100 * 188 is 18,800, and 18,800 / 9,720 in whole numbers is 1. Write 100.0 * … so the division keeps its decimals.'],
            [[[1.88]],
             '1.88 is 188 out of all 10,000 orders. The question is a share of the SHIPPED orders: 9,720.'],
            [[[1.9]],
             '1.9 is the right share at one decimal; the koan asks for two.'],
        ]

        expect:
        shouldAnswer([[1.93]], known, '''
            ___
        ''')
    }

    // 3) THE MONEY, PER SUPPLIER: THE FIVE LARGEST. Whose goods sit in those 188 orders?
    //    THE QUESTION: for each supplier, the value of its goods in the shipped orders that were
    //    never invoiced; keep the five with the most.
    //      · columns: the supplier's "CompanyName", then the value, to the cent
    //      · five rows
    //    ("Products"."SupplierID" says whose goods a line holds. Baltic Producers is first, with
    //    32,059.16; all 20 suppliers have goods in those orders.)
    def "the money, per supplier: the five largest"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[["Bramble Dairy", 33810.98], ["Baltic Producers", 33663.86], ["Saffron Farms", 31975.12], ["Harbor Brewery", 27487.64], ["Nordic Fisheries", 26384.36]],
             'each value a little high: the discount is missing. A line is worth UnitPrice * Quantity * (1 - Discount).'],
            [[["Dune Orchards", 532.80], ["Baltic Mills", 2750.62], ["Quayside Kitchens", 4214.44], ["Kestrel Producers", 5372.03], ["Olive Producers", 6597.24]],
             'the five SMALLEST: ORDER BY … DESC puts the largest first.'],
        ]

        expect:
        shouldAnswer([["Baltic Producers", 32059.16], ["Bramble Dairy", 31621.51], ["Saffron Farms", 30364.53],
                      ["Harbor Brewery", 25767.17], ["Nordic Fisheries", 25025.94]], known, '''
            ___
        ''')
    }

    // 4) PREDICT: THE ORDERS, AND THEIR SHIP DATES. The lesson's trap: ask for a ship date and
    //    no invoice, and you get zero. COUNT(*) counts rows; COUNT of a column counts only the
    //    rows where that column is not NULL. The query below counts koan 1's orders both ways.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · what does COUNT(*) return?
    //      · and COUNT(o."ShippedDate")?
    def "predict: the orders, and their ship dates"() {
        given: "the shipped, never-invoiced orders, counted two ways"
        def r = rows('''
            SELECT COUNT(*), COUNT(o."ShippedDate")
            FROM "Orders" o
            WHERE o."Status" = 'Shipped'
              AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
        ''')[0]

        expect:
        r[0] == ___
        r[1] == ___
    }

    // 5) IS ANY SUPPLIER THE CAUSE? A total favours the big suppliers; a share does not.
    //    THE QUESTION: for each supplier, the value of its goods in the shipped orders that were
    //    never invoiced, as a share of the value of its goods in ALL its shipped orders; keep the
    //    three highest shares.
    //      · columns: "CompanyName", then the share, a percentage to one decimal
    //      · three rows
    //    (A CASE inside the SUM keeps only the never-invoiced lines, over the same shipped rows.
    //    The highest is Quayside Kitchens, 2.7 %; the lowest, Dune Orchards, 0.3 %. Every
    //    supplier lost a little and none a lot: the cause is not on the supplier side.)
    def "is any supplier the cause? the highest shares"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[["Quayside Kitchens", 2.6], ["Meadow Dairy", 2.5], ["Bramble Dairy", 2.4]],
             'the right three, each a little low: that share is over ALL its orders. Divide by the value of its SHIPPED orders only.'],
            [[["Baltic Producers", 11.6], ["Bramble Dairy", 11.5], ["Saffron Farms", 11.0]],
             'those are each supplier\'s part of the 275,698.44 never invoiced: the biggest suppliers win. The question is each supplier\'s OWN share: never-invoiced value over its shipped value.'],
            [[["Baltic Mills", 6.2], ["Meadow Dairy", 5.8], ["Quayside Kitchens", 5.5]],
             'the open and cancelled orders are in: they have no invoice either, so they count as never invoiced. Keep only the SHIPPED orders: \"Status\" = \'Shipped\'.'],
        ]

        expect:
        shouldAnswer([["Quayside Kitchens", 2.7], ["Meadow Dairy", 2.6], ["Bramble Dairy", 2.5]], known, '''
            ___
        ''')
    }

    // 6) A WINDOW: EACH SUPPLIER'S PART OF ALL THE MONEY NEVER INVOICED. Koan 3's five, with one
    //    more column: the supplier's value as a percentage of ALL the never-invoiced value, every
    //    supplier's together.
    //      · columns: "CompanyName", the value to the cent, the percentage to one decimal
    //      · five rows, the same five as koan 3
    //    (The total of all suppliers is a window SUM over the grouped rows, with an empty OVER:
    //    every row sees all 20 suppliers' values. Baltic Producers holds 11.6 %.)
    def "a window: each supplier's part of the whole"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[["Baltic Producers", 32059.16, 0.2], ["Bramble Dairy", 31621.51, 0.2], ["Saffron Farms", 30364.53, 0.2], ["Harbor Brewery", 25767.17, 0.2], ["Nordic Fisheries", 25025.94, 0.2]],
             '0.2 each: that is a part of the value of EVERY shipped order. The whole here is the never-invoiced value, every supplier\'s together.'],
            [[["Baltic Producers", 32059.16, 22.1], ["Bramble Dairy", 31621.51, 21.8], ["Saffron Farms", 30364.53, 21.0], ["Harbor Brewery", 25767.17, 17.8], ["Nordic Fisheries", 25025.94, 17.3]],
             'the five shares add up to 100: the whole is only these five. Take the share over all 20 suppliers, then keep five.'],
        ]

        expect:
        shouldAnswer([["Baltic Producers", 32059.16, 11.6], ["Bramble Dairy", 31621.51, 11.5],
                      ["Saffron Farms", 30364.53, 11.0], ["Harbor Brewery", 25767.17, 9.3],
                      ["Nordic Fisheries", 25025.94, 9.1]], known, '''
            ___
        ''')
    }

    // 7) THE COURIER'S WORD, PER SUPPLIER. Of each supplier's goods in the never-invoiced orders,
    //    how much sits in orders the courier CONFIRMED (the order has a row in
    //    "CourierConfirmations")? Keep the three with the most.
    //      · columns: "CompanyName", then the confirmed value, to the cent
    //      · three rows
    //    CAREFUL: some orders were confirmed twice or three times. JOIN "CourierConfirmations" and
    //    those orders' lines are counted twice or three times. Ask whether a confirmation EXISTS.
    //    (Bramble Dairy is first now, with 26,914.81: Baltic Producers has more goods in those
    //    orders, but less of it confirmed.)
    def "the courier's word, per supplier: EXISTS, not a join"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[["Harbor Brewery", 31448.17], ["Saffron Farms", 27940.74], ["Baltic Producers", 27492.68]],
             'Harbor Brewery first, with more than it has in those orders: the JOIN counted the orders confirmed twice or three times. Ask whether a confirmation EXISTS.'],
            [[["Baltic Producers", 5407.73], ["Bramble Dairy", 4706.70], ["Saffron Farms", 4180.70]],
             'small values: NOT EXISTS keeps the orders the courier did NOT confirm. The question asks for the confirmed ones.'],
        ]

        expect:
        shouldAnswer([["Bramble Dairy", 26914.81], ["Baltic Producers", 26651.43], ["Saffron Farms", 26183.83]], known, '''
            ___
        ''')
    }

    // 8) PREDICT: THE FIX, READ BEFORE IT RUNS. The lesson's fix is one transaction in two
    //    parts. Part 1 gives each confirmed order with no ship date the "DeliveredDate" of its
    //    first confirmation. Part 2 then inserts an invoice for every order that HAS a ship date
    //    and no invoice. Here both parts are only read, as counts: nothing is written.
    //    The facts: 189 confirmations over 172 orders. Of those 172 orders, eight already have a
    //    ship date and an invoice; the others have neither.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows of one_per_order have rn = 1?
    //      · how many orders would part 1 give a ship date?
    //      · and if part 2 ran FIRST, before part 1, how many invoices would it insert?
    def "predict: the fix, read before it runs"() {
        given: "the fix's two parts, as counts"
        def r = rows('''
            WITH one_per_order AS (
              SELECT "OrderID", "DeliveredDate",
                     ROW_NUMBER() OVER (PARTITION BY "OrderID"
                                        ORDER BY "ReceivedDate", "ConfirmationID") AS rn
              FROM "CourierConfirmations"
            )
            SELECT (SELECT COUNT(*) FROM one_per_order WHERE rn = 1),
                   (SELECT COUNT(*) FROM one_per_order c
                    JOIN "Orders" o ON o."OrderID" = c."OrderID"
                    WHERE c.rn = 1 AND o."ShippedDate" IS NULL),
                   (SELECT COUNT(*) FROM "Orders" o
                    WHERE o."ShippedDate" IS NOT NULL
                      AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID"))
        ''')[0]

        expect:
        r[0] == ___
        r[1] == ___
        r[2] == ___
    }

    // 9) ROLLUP: THE MONEY NEVER INVOICED, PER YEAR, AND THE TOTAL. The lesson's closing table
    //    ended on a ROLLUP row. Here: the shipped orders that were never invoiced, per year of
    //    "OrderDate", and one more row for all the years together.
    //      · columns: the year, the number of ORDERS, the value to the cent
    //      · six rows: one per year, 2020 to 2024, and the total row, where the year is NULL
    //    (2024's row is the lesson's: 178 orders, 257,319.65. The total row is koan 1's orders.)
    def "ROLLUP: the money never invoiced, per year"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[[2020, 10, 5350.21], [2021, 7, 3015.92], [2022, 10, 7303.96], [2023, 4, 2708.70], [2024, 429, 257319.65], [null, 460, 275698.44]],
             'the orders column counts LINES: an order with three lines is counted three times. Count the orders with COUNT(DISTINCT …).'],
            [[[null, 188, 275698.44], [null, 188, 275698.44]],
             'one NULL year, then the total: that is the year of \"ShippedDate\", and none of these orders has one. Take the year of \"OrderDate\".'],
            [[[2020, 3, 5852.48], [2021, 2, 3151.53], [2022, 3, 7803.95], [2023, 2, 2924.86], [2024, 178, 272140.05], [null, 188, 291872.87]],
             'each value a little high: the discount is missing. A line is worth UnitPrice * Quantity * (1 - Discount).'],
            [[[2020, 3, 5350.21], [2021, 2, 3015.92], [2022, 3, 7303.96], [2023, 2, 2708.70], [2024, 178, 257319.65]],
             'the five years are right, and the total row is missing: GROUP BY ROLLUP (…) adds the row for all the years together.'],
        ]

        expect:
        shouldAnswer([[2020, 3, 5350.21], [2021, 2, 3015.92], [2022, 3, 7303.96], [2023, 2, 2708.70],
                      [2024, 178, 257319.65], [null, 188, 275698.44]], known, '''
            ___
        ''')
    }

    // 10) The whole thing — no scaffolding.
    //    THE QUESTION: the supplier report. For the five suppliers with the most value in the
    //    shipped orders that were never invoiced:
    //      · columns: "CompanyName"; the number of those ORDERS that hold its goods; the value, to
    //        the cent; its percentage of all the never-invoiced value, to one decimal; the value in
    //        orders the courier confirmed, to the cent
    //      · five rows
    //    Every step is one you have written above. Name them with WITH, check each one's rows in
    //    CloudBeaver, then put them together.
    //    (Baltic Producers: 43 orders, 32,059.16, 11.6 %, 26,651.43 confirmed.)
    def "write the whole thing: the supplier report"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[["Baltic Producers", 46, 32059.16, 11.6, 26651.43], ["Bramble Dairy", 46, 31621.51, 11.5, 26914.81], ["Saffron Farms", 51, 30364.53, 11.0, 26183.83], ["Harbor Brewery", 47, 25767.17, 9.3, 25119.66], ["Nordic Fisheries", 42, 25025.94, 9.1, 22421.68]],
             'the orders column counts LINES: an order with two of the supplier\'s products is counted twice. COUNT(DISTINCT \"OrderID\").'],
            [[["Baltic Producers", 43, 32059.16, 11.6, 27492.68], ["Bramble Dairy", 44, 31621.51, 11.5, 27363.22], ["Saffron Farms", 45, 30364.53, 11.0, 27940.74], ["Harbor Brewery", 47, 25767.17, 9.3, 31448.17], ["Nordic Fisheries", 40, 25025.94, 9.1, 25222.69]],
             'the confirmed column is too high, Harbor Brewery\'s above its own value: koan 7\'s JOIN again. Ask whether a confirmation EXISTS.'],
        ]

        expect:
        shouldAnswer([["Baltic Producers", 43, 32059.16, 11.6, 26651.43],
                      ["Bramble Dairy", 44, 31621.51, 11.5, 26914.81],
                      ["Saffron Farms", 45, 30364.53, 11.0, 26183.83],
                      ["Harbor Brewery", 47, 25767.17, 9.3, 25119.66],
                      ["Nordic Fisheries", 40, 25025.94, 9.1, 22421.68]], known, '''
            ___
        ''')
    }

    // 11) THE HABIT, NOT THE QUERY. After every join, ask: did the number of the thing I am
    //    reporting on change? Here the joins to the lines make one row per LINE on purpose, so
    //    count the customers, DISTINCT, before the joins and after: if a join lost a customer,
    //    the second count is smaller.
    //    THE QUESTION: how many distinct customers placed the shipped, never-invoiced orders —
    //    counted on "Orders" alone, and counted again after the joins to "Order Details",
    //    "Products" and "Suppliers"?
    //      · one row, two columns: the count before the joins, then the count after
    //    (They agree, 51 and 51: these joins lost no customer. A count of the rows after the joins
    //    would not tell you that: there are 460, one per line.)
    def "the habit: the joins kept every customer"() {
        given: "the likely wrong answers, each with the hint that names its mistake"
        def known = [
            [[[51, 460]],
             '460 is the number of LINES after the joins. Count the distinct customers after the joins, as before them.'],
            [[[120, 51]],
             '120 is every customer in the table. Before the joins means the customers of the never-invoiced orders.'],
        ]

        expect:
        shouldAnswer([[51, 51]], known, '''
            ___
        ''')
    }

    /**
     * THE AUTHOR'S CHECK: your rows against the koan's, read the way a reviewer reads a result.
     * Your column names are free; each number is compared at the precision the koan's own value
     * is written with (11.6 → one decimal, 32059.16 → the cent, 188 → a whole number), so an
     * unrounded answer that rounds to it passes; the rows may come in any order. `known` pairs a
     * likely wrong result with a hint that names the mistake. The SQL comes LAST, so the line the
     * koan runner names is the call's, and the blank under it is the line it shows.
     */
    protected boolean shouldAnswer(List expected, String sql) {
        return shouldAnswer(expected, [], sql)
    }

    protected boolean shouldAnswer(List expected, List known, String sql) {
        if (sql == null || sql.trim().isEmpty() || sql.contains("___")) {
            return shouldReturn(expected, sql) // its hint: write the query first
        }
        List actual
        try {
            actual = rows(sql)
        } catch (Exception e) {
            return shouldReturn(expected, sql) // its hint: the database's error and the query you ran
        }
        int cols = expected[0].size()
        if (actual.isEmpty()) {
            throw new KoanHint("your query returned no rows,\nbut it should return ${shape(expected)}")
        }
        if (actual.any { it.size() != cols }) {
            throw new KoanHint("your query returned ${actual[0].size()} column${actual[0].size() == 1 ? '' : 's'} a row,\n" +
                    "but it should return ${cols}: ${shape(expected)}")
        }
        List want = normalised(expected, expected[0])
        List got = normalised(actual, expected[0])
        if (got == want) return true
        String pointed = known.find { pair -> normalised(pair[0] as List, expected[0]) == got }?.getAt(1)
        throw new KoanHint("your query returned ${shape(actual)},\nbut it should return ${shape(expected)}" +
                (pointed ? "\n" + pointed : ""))
    }

    /** Every cell at the koan's precision, every row as text, the rows sorted. */
    private static List normalised(List rs, List model) {
        rs.collect { List r -> (0..<r.size()).collect { int i -> cell(r[i], model[i]) } }
          .sort { it.toString() }
    }

    private static Object cell(Object v, Object model) {
        if (v instanceof Number && model instanceof Number) {
            int scale = (model instanceof BigDecimal) ? Math.max(0, (model as BigDecimal).scale()) : 0
            return new BigDecimal(v.toString()).setScale(scale, RoundingMode.HALF_UP).toPlainString()
        }
        return v == null ? "NULL" : v.toString().trim()
    }

    private static String shape(List rs) {
        "${rs.size()} row${rs.size() == 1 ? '' : 's'} (first: ${rs[0]})"
    }
}
