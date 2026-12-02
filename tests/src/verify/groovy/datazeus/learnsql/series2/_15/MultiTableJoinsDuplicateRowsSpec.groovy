package datazeus.learnsql.series2._15

import datazeus.support.NorthwindCoGateSpec
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _15
 * "Multi-Table JOINs & Grain — When a Join Silently Drops or Multiplies Your Rows".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer, the short and the koans put in front of a learner is asserted here. The lesson's
 * scripts, and the sections that run them:
 *
 *    dairy-units-left-then-inner, dairy-units-left-all-the-way,
 *    dairy-units-narrowed-first, dairy-products-without-may-sale              §1 a join that drops rows
 *    sales-and-freight-per-customer, freight-per-customer,
 *    quayside-orders-and-lines, company-freight-two-ways                        §2 a join that multiplies money
 *    sum-distinct-freight, orders-and-freight-values                           §3 SUM(DISTINCT) is wrong
 *    sales-and-freight-aggregated-first, heritage-butter-lines-and-customers   §4 the cure, and the bridge
 *    shipped-orders-without-invoice                                            §4b the case file
 *
 * §5 asserts the data facts the lesson leans on and every number the KOANS' comments state, and
 * §6 runs the koans file itself, as written, on both engines (ported from Series 1 · 50 §8), and
 * compiles it the way `zeus koans` does.
 *
 * ── THE CASE FILE (plan-academy-course-stories-artefacts.md §3.2.1, row 15; figures LOCKED in
 *    plan-academy-figures-northwind-co-s.md, column C) ─────────────────────────────────────────
 * The orders joined to their lines directly, then LEFT JOIN "Invoices", 2024 orders marked shipped
 * with no invoice: count(DISTINCT o."OrderID") = 178 orders, 257319.65 (owner 2026-12-02: "go, use
 * the direct join"; it was each order's value aggregated first). The prices live on the lines, so
 * the SUM adds each line once and needs no brackets; only the count needs DISTINCT — count(*) reads
 * 429, lines, not orders. The value is ROUNDed once, on the SUM (per order: 257319.74).
 *
 * THE YEAR IS PART OF THE QUESTION. Without it the report answers for all five years — 188 orders,
 * 275698.44 — and sweeps in 10 orders from 2020-2023 that belong to no case. Scoped to 2024 it
 * returns the SAME 178 orders the dates lesson ended on (the two sets are identical, EXCEPT both
 * ways), so the series' arc closes on one number instead of two. 177 of the 178 are Speedy Express
 * inside the outage window; the odd one out is order 9449, Speedy Express, placed 2024-10-29.
 *
 * ── THE EARN, AS ARITHMETIC ────────────────────────────────────────────────────────────────
 * May 2024, Quayside Wholefoods: 3.86 × 1 + 567.64 × 6 = 3409.70, against 571.50 over "Orders"
 * alone; number one moves from Baltic Supermarket (752.27) to Quayside Wholefoods, which is FIFTH
 * once each measure is summed at its own grain. Baltic Supermarket is not on the broken report at
 * all — sixth, on 1806.74 — so the fan-out does not merely reorder a report, it can push the right
 * answer off the page. And the broken row is self-refuting: 3409.70 of freight on 3102.87 of sales.
 * The company, all five years: 693052.88 against 2161332.75. SUM(DISTINCT) gives 566293.15 —
 * 126759.73 short — because 10000 orders have only 6960 different freight values.
 *
 * ── WHY MAY 2024 AND THE DAIRY PRODUCTS (measured 2026-09-17) ───────────────────────────────
 * Over all five years every product has sold, and over any whole month of 2024 60 to 69 of the 80
 * products sell — a result too long to read. One category in one month keeps the whole result on a
 * card: Dairy Products in May 2024, 7 of 10. Per customer the fan-out moves number one at BOTH
 * scales (five years: Quayside Traders joined, Yarrow Pantry alone; May 2024: Quayside Wholefoods
 * over Baltic Supermarket), so the month is chosen for the card — 120 customers are not a card —
 * and because May 2024 is already on screen from the Dairy half. Both asserted below.
 *
 * ── ORDER AND NAMES ────────────────────────────────────────────────────────────────────────
 * The Dairy product lists are ordered by "ProductName"; the ten names sort alike in byte order
 * (DuckDB) and PostgreSQL's collation — asserted by pinning the full list on both. The top-five
 * lists are ordered by money, all values different, and the sixth row differs from the fifth, so
 * LIMIT 5 cuts in the same place on both engines.
 */
class MultiTableJoinsDuplicateRowsSpec extends NorthwindCoGateSpec {

    static final List<String> DAIRY = ["Alpine Butter", "Classic Feta", "Coastal Parmesan", "Harvest Butter", "Heritage Butter",
                                       "Heritage Gouda", "Highland Yoghurt", "Island Cheddar", "Rustic Butter", "Smoked Feta"]

    // --- 1. A JOIN THAT DROPS ROWS ------------------------------------------------------------------

    @Unroll
    def "[#engine] LEFT JOIN then JOIN for May: 7 rows of the 10 Dairy products"() {
        given:
        def rows = sqlFor(engine).rows(script("dairy-units-left-then-inner"))

        expect: "seven-rows' card"
        rows.collect { [it.ProductName, it["May units"] as int] } ==
                [["Coastal Parmesan", 10], ["Harvest Butter", 408], ["Heritage Butter", 836], ["Heritage Gouda", 58],
                 ["Highland Yoghurt", 52], ["Rustic Butter", 471], ["Smoked Feta", 56]]

        and: "ten products went in: category 4 is Dairy Products"
        sqlFor(engine).firstRow('SELECT count(*) AS n FROM "Products" WHERE "CategoryID" = 4').n == 10
        sqlFor(engine).firstRow('SELECT "CategoryName" AS n FROM "Categories" WHERE "CategoryID" = 4').n == "Dairy Products"

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] LEFT all the way: 10 rows, Heritage Butter 47743, and the units add up to 109446 — May's real total is 1891"() {
        given:
        def rows = sqlFor(engine).rows(script("dairy-units-left-all-the-way"))

        expect: "looks-repaired's card, whole"
        rows.collect { [it.ProductName, it["May units"] as int] } ==
                [["Alpine Butter", 1819], ["Classic Feta", 2991], ["Coastal Parmesan", 1759], ["Harvest Butter", 20002],
                 ["Heritage Butter", 47743], ["Heritage Gouda", 1562], ["Highland Yoghurt", 2107], ["Island Cheddar", 3436],
                 ["Rustic Butter", 26813], ["Smoked Feta", 1214]]
        rows.collect { it["May units"] as int }.sum() == 109446

        and: "109446 is every Dairy unit ever sold — the May test in the ON did not filter a single line"
        sqlFor(engine).firstRow('''SELECT sum(d."Quantity") AS n FROM "Order Details" d
                                   JOIN "Products" p ON p."ProductID" = d."ProductID" WHERE p."CategoryID" = 4''').n as int == 109446

        and: "the product names sort alike on both engines"
        rows*.ProductName == DAIRY

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] narrowed first: 10 rows, 7 with May units, totalling 1891, and 3 without a May sale"() {
        given:
        def rows = sqlFor(engine).rows(script("dairy-units-narrowed-first"))
        def sold = rows.findAll { it["May units"] != null }

        expect: "ten-seven's card, whole"
        rows.collect { [it.ProductName, it["May units"] == null ? null : (it["May units"] as int)] } ==
                [["Alpine Butter", null], ["Classic Feta", null], ["Coastal Parmesan", 10], ["Harvest Butter", 408],
                 ["Heritage Butter", 836], ["Heritage Gouda", 58], ["Highland Yoghurt", 52], ["Island Cheddar", null],
                 ["Rustic Butter", 471], ["Smoked Feta", 56]]
        sold.size() == 7
        sold.collect { it["May units"] as int }.sum() == 1891

        and: "the hands-on: 3"
        (sqlFor(engine).firstRow(script("dairy-products-without-may-sale"))["No May sale"] as int) == 3

        and: "the same 7 products and units as the left-then-inner query"
        sold.collect { [it.ProductName, it["May units"] as int] } ==
                sqlFor(engine).rows(script("dairy-units-left-then-inner")).collect { [it.ProductName, it["May units"] as int] }

        and: "the article: of the three, Classic Feta is discontinued (last sold in March 2024); the other two are not"
        sqlFor(engine).rows('''SELECT "ProductName" AS n, "Discontinued" AS d FROM "Products"
                               WHERE "ProductName" IN ('Alpine Butter', 'Classic Feta', 'Island Cheddar') ORDER BY "ProductID"''')
                .collect { [it.n, it.d as boolean] } == [["Alpine Butter", false], ["Island Cheddar", false], ["Classic Feta", true]]

        where:
        engine << ENGINES
    }

    // --- 2. A JOIN THAT MULTIPLIES MONEY --------------------------------------------------------------

    @Unroll
    def "[#engine] May 2024 joined: Quayside Wholefoods first on 3409.7 — over Orders alone Baltic Supermarket leads on 752.27"() {
        given:
        def joined = sqlFor(engine).rows(script("sales-and-freight-per-customer"))
        def alone = sqlFor(engine).rows(script("freight-per-customer"))

        expect: "freight-top's card"
        joined.collect { [it.CompanyName, dec(it["Total sales"]), dec(it.Freight)] } == [
                ["Quayside Wholefoods", dec("3102.87"), dec("3409.7")],
                ["Nordic Foods", dec("11322.73"), dec("3295.76")],
                ["Golden Pantry", dec("18342.33"), dec("2414.54")],
                ["Emerald Grocers", dec("2744.71"), dec("1951.72")],
                ["Alpine Provisions", dec("15686.56"), dec("1814.54")]]

        and: "the article and the video: the top row is self-refuting — more freight than sales"
        dec(joined[0].Freight) > dec(joined[0]["Total sales"])

        and: "orders-alone-result's card: Quayside Wholefoods is fifth"
        alone.collect { [it.CompanyName, dec(it.Freight)] } == [
                ["Baltic Supermarket", dec("752.27")], ["Golden Pantry", dec("744.17")], ["Nordic Foods", dec("709.59")],
                ["Alpine Provisions", dec("610.83")], ["Quayside Wholefoods", dec("571.5")]]

        and: "'Baltic Supermarket was not on the first report at all' — sixth there, on 1806.74"
        def joined6 = sqlFor(engine).rows(script("sales-and-freight-per-customer").replace("LIMIT 5;", "LIMIT 6;"))
        [joined6[5].CompanyName, dec(joined6[5].Freight)] == ["Baltic Supermarket", dec("1806.74")]

        and: "LIMIT 5 cuts cleanly: the sixth row of each list is below the fifth"
        dec(joined6[5].Freight) < dec("1814.54")
        dec(sqlFor(engine).rows(script("freight-per-customer").replace("LIMIT 5;", "LIMIT 6;"))[5].Freight) < dec("571.5")

        and: "GROUP BY \"CompanyName\" is one group per customer: the 120 names are unique"
        sqlFor(engine).firstRow('SELECT count(*) AS n, count(DISTINCT "CompanyName") AS d FROM "Customers"').with { [it.n as int, it.d as int] } == [120, 120]

        and: "Quayside Wholefoods placed 2 orders in May 2024, Baltic Supermarket 5"
        sqlFor(engine).rows('''SELECT "CustomerID" AS c, count(*) AS n FROM "Orders"
                               WHERE "OrderDate" >= DATE '2024-05-01' AND "OrderDate" < DATE '2024-06-01'
                                 AND "CustomerID" IN ('QUAY3', 'BALT4') GROUP BY "CustomerID" ORDER BY "CustomerID"''')
                .collect { [it.c, it.n as int] } == [["BALT4", 5], ["QUAY3", 2]]
        sqlFor(engine).rows('''SELECT "CustomerID" AS c, "CompanyName" AS n FROM "Customers"
                               WHERE "CustomerID" IN ('QUAY3', 'BALT4') ORDER BY "CustomerID"''')
                .collect { [it.c, it.n] } == [["BALT4", "Baltic Supermarket"], ["QUAY3", "Quayside Wholefoods"]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] why: Quayside Wholefoods' May orders carry 3.86 and 567.64 on 1 and 6 lines — 3409.7"() {
        given:
        def rows = sqlFor(engine).rows(script("quayside-orders-and-lines"))

        expect: "why-multiplied's card"
        rows.collect { [it.OrderID as int, dec(it.Freight), it.Lines as int] } ==
                [[8415, dec("3.86"), 1], [8472, dec("567.64"), 6]]

        and: "the arithmetic Mnemosyne says: 7 lines, 3409.7, and the 571.5 it should have been"
        rows.collect { it.Lines as int }.sum() == 7
        rows.collect { new BigDecimal(it.Freight.toString()) * (it.Lines as int) }.sum().stripTrailingZeros() == dec("3409.7")
        rows.collect { new BigDecimal(it.Freight.toString()) }.sum().stripTrailingZeros() == dec("571.5")

        and: "the short's collapse beat: order 8472 alone, 567.64 on six lines, 3405.84 — almost the whole total"
        (new BigDecimal(rows[1].Freight.toString()) * (rows[1].Lines as int)).stripTrailingZeros() == dec("3405.84")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the company: 693052.88 over Orders, 2161332.75 after the join — 'more than three times'"() {
        given:
        def r = sqlFor(engine).firstRow(script("company-freight-two-ways"))

        expect:
        dec(r["Orders alone"]) == dec("693052.88")
        dec(r["After the join"]) == dec("2161332.75")
        (new BigDecimal("2161332.75") / new BigDecimal("693052.88")) > 3.1
        (new BigDecimal("2161332.75") / new BigDecimal("693052.88")) < 3.2

        and: "all five years: the whole table"
        sqlFor(engine).firstRow('SELECT min("OrderDate") AS a, max("OrderDate") AS b, count(*) AS n FROM "Orders"')
                .with { [it.a.toString().take(10), it.b.toString().take(10), it.n as int] } == ["2020-01-01", "2024-12-31", 10000]

        where:
        engine << ENGINES
    }

    // --- 3. SUM(DISTINCT) IS WRONG ---------------------------------------------------------------------

    @Unroll
    def "[#engine] SUM(DISTINCT) gives 566293.15 — 126759.73 short — because 10000 orders share 6960 freight values"() {
        expect: "distinct-is-wrong's card"
        dec(sqlFor(engine).firstRow(script("sum-distinct-freight"))["SUM(DISTINCT)"]) == dec("566293.15")
        new BigDecimal("693052.88") - new BigDecimal("566293.15") == new BigDecimal("126759.73")

        and: "freight-values' card"
        sqlFor(engine).firstRow(script("orders-and-freight-values")).with { [it.Orders as int, it["Freight values"] as int] } == [10000, 6960]

        and: "SUM(DISTINCT) over the orders alone is the same wrong number: the join is not what breaks it"
        dec(sqlFor(engine).firstRow('SELECT SUM(DISTINCT "Freight") AS s FROM "Orders"').s) == dec("566293.15")

        and: "the article: on May 2024 alone it is 140.41 short — 11678.76 against 11819.17 (181 orders, 178 values)"
        def may = sqlFor(engine).firstRow('''SELECT SUM(DISTINCT o."Freight") AS d FROM "Orders" o
                                             JOIN "Order Details" dd ON dd."OrderID" = o."OrderID"
                                             WHERE o."OrderDate" >= DATE '2024-05-01' AND o."OrderDate" < DATE '2024-06-01' ''')
        dec(may.d) == dec("11678.76")
        // Read the row first: inside .with { } on a GroovyRowResult, dec(...) would resolve against the row.
        def mayOrders = sqlFor(engine).firstRow('''SELECT SUM("Freight") AS s, count(*) AS n, count(DISTINCT "Freight") AS v FROM "Orders"
                                                   WHERE "OrderDate" >= DATE '2024-05-01' AND "OrderDate" < DATE '2024-06-01' ''')
        [dec(mayOrders.s), mayOrders.n as int, mayOrders.v as int] == [dec("11819.17"), 181, 178]

        where:
        engine << ENGINES
    }

    // --- 4. THE CURE, AND THE BRIDGE -------------------------------------------------------------------

    @Unroll
    def "[#engine] aggregated first: Baltic Supermarket first again on 752.27, and every sales total unchanged"() {
        given:
        def cure = sqlFor(engine).rows(script("sales-and-freight-aggregated-first"))
        def joined = sqlFor(engine).rows(script("sales-and-freight-per-customer").replace("LIMIT 5;", ""))
                .collectEntries { [(it.CompanyName): dec(it["Total sales"])] }

        expect: "cure-result's card"
        cure.collect { [it.CompanyName, dec(it["Total sales"]), dec(it.Freight)] } == [
                ["Baltic Supermarket", dec("9445.2"), dec("752.27")],
                ["Golden Pantry", dec("18342.33"), dec("744.17")],
                ["Nordic Foods", dec("11322.73"), dec("709.59")],
                ["Alpine Provisions", dec("15686.56"), dec("610.83")],
                ["Quayside Wholefoods", dec("3102.87"), dec("571.5")]]

        and: "'every sales total is exactly what it was' — the joined report's sales were never wrong"
        cure.every { joined[it.CompanyName] == dec(it["Total sales"]) }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the bridge: Heritage Butter on 779 lines, to 78 customers"() {
        expect:
        sqlFor(engine).firstRow(script("heritage-butter-lines-and-customers")).with { [it.Lines as int, it.Customers as int] } == [779, 78]
        sqlFor(engine).firstRow('SELECT "ProductName" AS n, "CategoryID" AS c FROM "Products" WHERE "ProductID" = 28')
                .with { [it.n, it.c as int] } == ["Heritage Butter", 4]

        and: "a product appears at most once per order, so 779 lines are 779 orders"
        sqlFor(engine).firstRow('''SELECT count(*) AS n, count(DISTINCT "OrderID") AS o FROM "Order Details" WHERE "ProductID" = 28''')
                .with { [it.n as int, it.o as int] } == [779, 779]

        where:
        engine << ENGINES
    }

    // --- 4b. THE CASE FILE: SHIPPED ORDERS WITH NO INVOICE, AND HOW MUCH ------------------------------

    @Unroll
    def "[#engine] case file: 178 orders of 2024 shipped with no invoice, worth 257319.65 — the dates lesson's 178"() {
        given:
        def r = sqlFor(engine).firstRow(script("shipped-orders-without-invoice"))

        expect: "case-file-result's card"
        [r.Orders as int, dec(r.Value)] == [178, dec("257319.65")]

        and: "\"Invoices\" is one row per order, so the LEFT JOIN cannot multiply anything"
        sqlFor(engine).firstRow('SELECT count(*) AS n, count(DISTINCT "OrderID") AS d FROM "Invoices"')
                .with { [it.n as int, it.d as int] } == [9532, 9532]

        and: "'count star would have said 429' — lines, not orders; DISTINCT counts the 178, and the value is the same"
        def direct = sqlFor(engine).firstRow('''SELECT count(*) AS n, count(DISTINCT o."OrderID") AS o,
                                                       ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS v
                                                FROM "Orders" o
                                                JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                                                LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
                                                WHERE o."Status" = 'Shipped' AND i."InvoiceID" IS NULL
                                                  AND o."OrderDate" >= DATE '2024-01-01'
                                                  AND o."OrderDate" < DATE '2025-01-01' ''')
        [direct.n as int, direct.o as int, dec(direct.v)] == [429, 178, dec("257319.65")]

        and: "the value is rounded once, on the SUM — rounded per order it would read 257319.74"
        dec(sqlFor(engine).firstRow('''SELECT SUM(v.s) AS s FROM "Orders" o
                                       JOIN (SELECT "OrderID", ROUND(SUM("UnitPrice" * "Quantity" * (1 - "Discount")), 2) AS s
                                             FROM "Order Details" GROUP BY "OrderID") v ON v."OrderID" = o."OrderID"
                                       LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
                                       WHERE o."Status" = 'Shipped' AND i."InvoiceID" IS NULL
                                         AND o."OrderDate" >= DATE '2024-01-01'
                                         AND o."OrderDate" < DATE '2025-01-01' ''').s) == dec("257319.74")

        and: "the locked figures sheet: 177 of them in the outage window (Speedy Express, placed 2024-03-04 .. 2024-08-30), 256894.67"
        def outage = sqlFor(engine).firstRow('''SELECT count(*) AS n, ROUND(SUM(v."Order value"), 2) AS v
                                                FROM "Orders" o
                                                JOIN (SELECT "OrderID", SUM("UnitPrice" * "Quantity" * (1 - "Discount")) AS "Order value"
                                                      FROM "Order Details" GROUP BY "OrderID") AS v ON v."OrderID" = o."OrderID"
                                                LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
                                                WHERE o."Status" = 'Shipped' AND i."InvoiceID" IS NULL
                                                  AND o."ShipVia" = 1
                                                  AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31' ''')
        [outage.n as int, dec(outage.v)] == [177, dec("256894.67")]

        and: "the 178 are EXACTLY the dates lesson's 178: shipped, no ship date, placed in 2024"
        sqlFor(engine).firstRow('''SELECT count(*) AS n FROM (
                                     SELECT o."OrderID" FROM "Orders" o WHERE o."Status" = 'Shipped' AND o."ShippedDate" IS NULL
                                       AND o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
                                     EXCEPT
                                     SELECT o."OrderID" FROM "Orders" o LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
                                     WHERE o."Status" = 'Shipped' AND i."InvoiceID" IS NULL
                                       AND o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01') t''').n == 0

        and: "the year matters: without it the same report answers for five years — 188 orders, 275698.44"
        def allYears = sqlFor(engine).firstRow(script("shipped-orders-without-invoice")
                .replace('  AND o."OrderDate" >= DATE \'2024-01-01\'\n  AND o."OrderDate" <  DATE \'2025-01-01\'\n', ""))
        [allYears.Orders as int, dec(allYears.Value)] == [188, dec("275698.44")]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] why May 2024: the fan-out moves number one at five-year scale too — a month is what fits a card"() {
        // The episode's header states the measurement; the lesson does not show it.
        expect: "over all five years the two reports crown different customers"
        sqlFor(engine).rows('''SELECT c."CompanyName" AS n, SUM(o."Freight") AS f FROM "Customers" c
                               JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
                               JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                               GROUP BY c."CompanyName" ORDER BY f DESC LIMIT 1''')[0].n == "Quayside Traders"
        sqlFor(engine).rows('''SELECT c."CompanyName" AS n, SUM(o."Freight") AS f FROM "Customers" c
                               JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
                               GROUP BY c."CompanyName" ORDER BY f DESC LIMIT 1''')[0].n == "Yarrow Pantry"

        and: "so the month is chosen for the card: 120 customers are not a result you can read on one"
        sqlFor(engine).firstRow('SELECT count(*) AS n FROM "Customers"').n == 120

        and: "any whole month of 2024 sells 60 to 69 of the 80 products — too many rows for a card"
        sqlFor(engine).rows('''SELECT EXTRACT(MONTH FROM o."OrderDate") AS m, count(DISTINCT d."ProductID") AS p
                               FROM "Order Details" d JOIN "Orders" o ON o."OrderID" = d."OrderID"
                               WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
                               GROUP BY EXTRACT(MONTH FROM o."OrderDate")''')
                .collect { it.p as int }.with { [it.size(), it.min(), it.max()] } == [12, 60, 69]

        where:
        engine << ENGINES
    }

    // --- 5. THE DATA FACTS, AND WHAT THE KOANS STAND ON -----------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S, and what has no match: 1 customer, 20 employees, no product, no order"() {
        expect: "the sizes the article quotes"
        ['Orders': 10000, 'Order Details': 25233, 'Products': 80, 'Customers': 120, 'Employees': 29, 'Invoices': 9532].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        and: "one customer has never ordered: Yarrow Supermarket"
        sqlFor(engine).rows('''SELECT c."CompanyName" AS n FROM "Customers" c
                               WHERE NOT EXISTS (SELECT 1 FROM "Orders" o WHERE o."CustomerID" = c."CustomerID")''')*.n == ["Yarrow Supermarket"]

        and: "20 employees take no orders: the chief executive, the two sales managers and everyone outside sales"
        sqlFor(engine).rows('''SELECT e."EmployeeID" AS id, e."Title" AS t FROM "Employees" e
                               WHERE NOT EXISTS (SELECT 1 FROM "Orders" o WHERE o."EmployeeID" = e."EmployeeID")
                               ORDER BY e."EmployeeID"''')
                .collect { it.id as int } == [1, 2, 3] + (13..29)
        sqlFor(engine).firstRow('''SELECT count(*) AS n FROM "Employees" e
                                   WHERE "Title" = 'Sales Representative'
                                     AND NOT EXISTS (SELECT 1 FROM "Orders" o WHERE o."EmployeeID" = e."EmployeeID")''').n == 0

        and: "every product has sold, and every order has lines"
        sqlFor(engine).firstRow('''SELECT count(*) AS n FROM "Products" p
                                   WHERE NOT EXISTS (SELECT 1 FROM "Order Details" d WHERE d."ProductID" = p."ProductID")''').n == 0
        sqlFor(engine).firstRow('''SELECT count(*) AS n FROM "Orders" o
                                   WHERE NOT EXISTS (SELECT 1 FROM "Order Details" d WHERE d."OrderID" = o."OrderID")''').n == 0

        and: "an order has between 1 and 6 lines"
        sqlFor(engine).rows('''SELECT DISTINCT n FROM (SELECT count(*) AS n FROM "Order Details" GROUP BY "OrderID") t ORDER BY n''')
                .collect { it.n as int } == [1, 2, 3, 4, 5, 6]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        expect: "koan 1: Jonas Novak took 530 orders"
        sqlFor(engine).firstRow('SELECT count(*) AS n FROM "Orders" WHERE "EmployeeID" = 10').n == 530
        sqlFor(engine).firstRow('SELECT "FirstName" || \' \' || "LastName" AS n FROM "Employees" WHERE "EmployeeID" = 10').n == "Jonas Novak"

        and: "koan 2: the LEFT, LEFT, JOIN version for 30 December 2024 returns 6 rows"
        sqlFor(engine).rows('''SELECT c."CategoryName" FROM "Categories" c
                               LEFT JOIN "Products" p ON p."CategoryID" = c."CategoryID"
                               LEFT JOIN "Order Details" d ON d."ProductID" = p."ProductID"
                               JOIN "Orders" o ON o."OrderID" = d."OrderID"
                                AND o."OrderDate" >= DATE '2024-12-30' AND o."OrderDate" < DATE '2024-12-31'
                               GROUP BY c."CategoryName"''').size() == 6

        and: "koan 3: 8 categories, 30 December 2024's real total is 459 units, and 955168 is every unit ever sold"
        sqlFor(engine).firstRow('SELECT count(*) AS n FROM "Categories"').n as int == 8
        sqlFor(engine).firstRow('''SELECT sum(d."Quantity") AS n FROM "Order Details" d
                                   JOIN "Orders" o ON o."OrderID" = d."OrderID"
                                   WHERE o."OrderDate" >= DATE '2024-12-30' AND o."OrderDate" < DATE '2024-12-31' ''').n as int == 459
        sqlFor(engine).firstRow('SELECT sum("Quantity") AS n FROM "Order Details"').n as int == 955168

        and: "koan 4: over Orders alone, customers in 21 countries paid freight, Germany's the most at 88364.1"
        sqlFor(engine).rows('''SELECT c."Country" AS c, SUM(o."Freight") AS f FROM "Customers" c
                               JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
                               GROUP BY c."Country" ORDER BY f DESC''')
                .with { [it.size(), it[0].c, dec(it[0].f)] } == [21, "Germany", dec("88364.1")]

        and: "koan 5: after joining the lines, count(*) per year is 4228, 4564, 4910, 5516 and 6015"
        sqlFor(engine).rows('''SELECT EXTRACT(YEAR FROM o."OrderDate") AS y, count(*) AS n FROM "Orders" o
                               JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                               GROUP BY EXTRACT(YEAR FROM o."OrderDate") ORDER BY y''')
                .collect { [it.y as int, it.n as int] } == [[2020, 4228], [2021, 4564], [2022, 4910], [2023, 5516], [2024, 6015]]

        and: "koan 6: SUM(DISTINCT) over the lines written into the query returns 50.40"
        dec(sqlFor(engine).firstRow('''SELECT SUM(DISTINCT "Freight") AS s
                                       FROM (VALUES (101, 32.00), (101, 32.00), (102, 32.00), (102, 32.00),
                                                    (103, 18.40), (103, 18.40)) AS t("OrderID", "Freight")''').s) == dec("50.40")

        and: "koan 7: customer 'KESTR' is Kestrel Provisions, with 7 orders, and no order lists a product twice"
        sqlFor(engine).firstRow('''SELECT "CompanyName" AS n FROM "Customers" WHERE "CustomerID" = 'KESTR' ''').n == "Kestrel Provisions"
        sqlFor(engine).firstRow('''SELECT count(*) AS n FROM "Orders" WHERE "CustomerID" = 'KESTR' ''').n as int == 7
        sqlFor(engine).firstRow('''SELECT count(*) AS n FROM (SELECT "OrderID", "ProductID" FROM "Order Details"
                                   GROUP BY "OrderID", "ProductID" HAVING count(*) > 1) t''').n as int == 0

        and: "koan 8: in one query each rep's 2024 orders and territories multiply — Ravi Keller (4): 362 orders, 5 territories, both 1810"
        sqlFor(engine).firstRow('''SELECT count(o."OrderID") AS n, count(t."TerritoryID") AS t FROM "Employees" e
                                   JOIN "Orders" o ON o."EmployeeID" = e."EmployeeID"
                                    AND o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
                                   JOIN "EmployeeTerritories" t ON t."EmployeeID" = e."EmployeeID"
                                   WHERE e."EmployeeID" = 4''').with { [it.n as int, it.t as int] } == [1810, 1810]
        sqlFor(engine).firstRow('''SELECT count(*) AS n FROM "Orders" WHERE "EmployeeID" = 4
                                   AND "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01' ''').n == 362
        sqlFor(engine).firstRow('SELECT "FirstName" || \' \' || "LastName" AS n FROM "Employees" WHERE "EmployeeID" = 4').n == "Ravi Keller"
        sqlFor(engine).firstRow('SELECT count(*) AS n, count(DISTINCT "EmployeeID") AS r FROM "EmployeeTerritories"')
                .with { [it.n as int, it.r as int] } == [45, 9]

        and: "koan 9: 2020's freight summed after joining the lines is 386324.04 (2020 is the row the hint shows)"
        dec(sqlFor(engine).firstRow('''SELECT SUM(o."Freight") AS f FROM "Orders" o
                                       JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                                       WHERE o."OrderDate" >= DATE '2020-01-01' AND o."OrderDate" < DATE '2021-01-01' ''').f) == dec("386324.04")

        and: "koan 10: counting orders after joining the lines gives Hugo Dubois (12) 990 in 2024"
        sqlFor(engine).firstRow('''SELECT count(*) AS n FROM "Orders" o
                                   JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                                   WHERE o."EmployeeID" = 12
                                     AND o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' ''').n == 990
        sqlFor(engine).firstRow('SELECT "FirstName" || \' \' || "LastName" AS n FROM "Employees" WHERE "EmployeeID" = 12').n == "Hugo Dubois"

        where:
        engine << ENGINES
    }

    // --- 6. THE KOAN FILE ITSELF, RUN AS WRITTEN (Series 1 · 50 §8) --------------------------------

    @Unroll
    def "[#engine] koan file, as written: '#title' runs and returns exactly what it claims"() {
        given:
        def sql = koanSql(title)
        def expected = koanExpected(title)

        expect:
        resultOf(engine, sql, expected) == expected

        where:
        [engine, title] << [ENGINES, ANSWERS.findAll { it.value != null }.keySet() as List].combinations()
    }

    @Unroll
    def "[#engine] koan 3 (predict), as written: the query runs and returns the 8 and 955168 the blanks stand for"() {
        given:
        def title = "predict: LEFT all the way looks repaired"
        def queries = koanQueries(title)

        expect: "one query, two blanks: all 8 categories, and every unit ever sold, not 30 December's 459"
        queries.size() == 1
        koanBody(title).count("== ___") == 2
        sqlFor(engine).firstRow(queries[0]).with { [it.getAt(0) as int, it.getAt(1) as int] } == [8, 955168]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 4 (predict), as written: 21 countries, each grown by its own multiple — the blanks' 21 and false"() {
        given:
        def title = "predict: what one more join does to freight per country"
        def queries = koanQueries(title)
        def alone = sqlFor(engine).rows(queries[0]).collectEntries { [it.getAt(0), dec(it.getAt(1))] }
        def withLines = sqlFor(engine).rows(queries[1])
        def multiples = withLines.collectEntries { [it.getAt(0), dec(it.getAt(1)) / alone[it.getAt(0)]] }

        expect: "two queries, two blanks"
        queries.size() == 2
        koanBody(title).count("== ___") == 2

        and: "the join loses no country: the same 21 come back"
        withLines.size() == 21
        (withLines.collect { it.getAt(0) } as Set) == alone.keySet()

        and: "no one multiple: Netherlands about 2.71 times, United Kingdom about 4.60, so the second blank is false"
        (multiples.values() as List).unique().size() > 1
        multiples.min { it.value }.with { [it.key, it.value.setScale(2, java.math.RoundingMode.HALF_UP)] } == ["Netherlands", 2.71]
        multiples.max { it.value }.with { [it.key, it.value.setScale(2, java.math.RoundingMode.HALF_UP)] } == ["United Kingdom", 4.60]

        where:
        engine << ENGINES
    }

    def "the koans file compiles, the way zeus koans compiles it"() {
        // The test above runs each koan's SQL out of the file's TEXT, so a koans file that does not compile
        // still passed it: on 2026-12-02 koan 3's shouldReturn( lost its closing bracket, the spec stayed
        // green, and only zeus koans caught it (owner: "add a compile check for the koans file to the spec").
        // The default build does not compile src/koans/groovy (only -Pkoans does), so this compiles the file
        // here, with that folder as the source path for NorthwindCoKoanBase and KoanBase.
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "MultiTableJoinsDuplicateRowsKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._15.MultiTableJoinsDuplicateRowsKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: ten koans, its three names, two whole queries last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "count the rows after the join: Jonas's orders become lines"
        titles[1] == "diagnose: an INNER JOIN after a LEFT JOIN drops categories"
        titles[2] == "predict: LEFT all the way looks repaired"
        koanQueries(titles[8])*.trim() == ["___"]
        koanQueries(titles[9])*.trim() == ["___"]
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 93   Col : 39") and animFill hard-code koan 1's blank line.
        given:
        def lines = koansSource().split("\n")

        expect:
        koanBody("count the rows after the join: Jonas's orders become lines").contains('JOIN "Order Details" d ON ___')
        lines[92].indexOf("___") == 38
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/15-multi-table-joins-duplicate-rows/scripts/${name}.sql").text
    }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_15/MultiTableJoinsDuplicateRowsKoans.groovy").text
    }

    private static String koanBody(String title) {
        def src = koansSource()
        int at = src.indexOf('def "' + title + '"()')
        assert at >= 0: "no koan titled '${title}' in the koans file — it was renamed or removed"
        int next = src.indexOf('\n    def "', at + 1)
        next < 0 ? src.substring(at) : src.substring(at, next)
    }

    private static List<String> koanQueries(String title) {
        (koanBody(title) =~ /(?s)'''(.*?)'''/).collect { it[1] }
    }

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order. */
    private static final Map<String, List<String>> ANSWERS = [
            "count the rows after the join: Jonas's orders become lines"            : ['d."OrderID" = o."OrderID"'],
            "diagnose: an INNER JOIN after a LEFT JOIN drops categories"            : ["o.\"OrderDate\" >= DATE '2024-12-30' AND o.\"OrderDate\" < DATE '2024-12-31'"],
            "predict: LEFT all the way looks repaired"                              : null,  // predictions: own tests above
            "predict: what one more join does to freight per country"               : null,
            "count what you mean: orders, not lines, per year"                      : ['count(DISTINCT o."OrderID")'],
            "SUM(DISTINCT) is wrong: two orders with the same freight"              : ['MAX("Freight")'],
            "through the bridge: lines and products for Kestrel Provisions"         : ['d."ProductID"'],
            "aggregate first: each rep's 2024 orders and territories"              : ['GROUP BY "EmployeeID"'],
            "write the whole query: orders, freight and sales per year"             : ['''
                SELECT f."Year", f."Orders", f."Freight", s."Sales"
                FROM (SELECT EXTRACT(YEAR FROM "OrderDate") AS "Year",
                             count(*) AS "Orders", SUM("Freight") AS "Freight"
                      FROM "Orders"
                      GROUP BY EXTRACT(YEAR FROM "OrderDate")) AS f
                JOIN (SELECT EXTRACT(YEAR FROM o."OrderDate") AS "Year",
                             ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Sales"
                      FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                      GROUP BY EXTRACT(YEAR FROM o."OrderDate")) AS s
                  ON s."Year" = f."Year"
                ORDER BY f."Year"
            '''],
            "write the whole query: every employee's orders and units in 2024"     : ['''
                SELECT e."EmployeeID", e."FirstName", n."Orders", u."Units"
                FROM "Employees" e
                LEFT JOIN (SELECT "EmployeeID", count(*) AS "Orders"
                           FROM "Orders"
                           WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01'
                           GROUP BY "EmployeeID") AS n
                  ON n."EmployeeID" = e."EmployeeID"
                LEFT JOIN (SELECT o."EmployeeID", sum(d."Quantity") AS "Units"
                           FROM "Orders" o
                           JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                           WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
                           GROUP BY o."EmployeeID") AS u
                  ON u."EmployeeID" = e."EmployeeID"
                ORDER BY e."EmployeeID"
            '''],
    ]

    private static String koanSql(String title) {
        def qs = koanQueries(title)
        assert qs.size() == 1: "koan '${title}' has ${qs.size()} queries; this helper expects one"
        def sql = qs[0]
        def answers = ANSWERS[title]
        int found = sql.count("___")
        assert found == answers.size(): "koan '${title}' has ${found} blank(s) but the answer table has ${answers.size()}"
        answers.each { a -> sql = sql.replaceFirst(/___/, java.util.regex.Matcher.quoteReplacement(a)) }
        sql
    }

    private static Object koanExpected(String title) {
        def body = koanBody(title)
        def rows = (body =~ /(?s)shouldReturn\(\s*(\[.*?\])\s*,\s*'''/)
        if (rows.find()) {
            return (Eval.me(rows.group(1)) as List).collect { row -> (row as List).collect { plain(it) } }
        }
        def single = (body =~ /shouldReturn\s+(-?\d+(?:\.\d+)?)\s*,\s*'''/)
        assert single.find(): "koan '${title}' declares neither rows nor a single value with shouldReturn"
        plain(new BigDecimal(single.group(1)))
    }

    private Object resultOf(String engine, String sql, Object expected) {
        if (expected instanceof List) {
            return sqlFor(engine).rows(sql).collect { r -> (0..<r.size()).collect { i -> plain(r.getAt(i)) } }
        }
        def row = sqlFor(engine).firstRow(sql)
        row == null ? null : plain(row.getAt(0))
    }

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
