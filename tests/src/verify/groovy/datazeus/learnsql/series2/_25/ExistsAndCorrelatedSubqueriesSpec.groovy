package datazeus.learnsql.series2._25

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import java.sql.SQLException
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _25
 * "EXISTS & Correlated Subqueries — Questions About Each Row, and the NOT IN Trap".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer, the short and the koans put in front of a learner is asserted here. The lesson's
 * scripts, and the sections that run them:
 *
 *    december-customers-in, december-customers-exists, exists-select-null,
 *    december-customers-joined                                                §1 IN, EXISTS, and a join
 *    products-above-average-price, products-above-category-average             §2 correlated or not
 *    (inline) the December EXISTS's inner query, run alone: refused on both     §2 the video's test
 *    customers-who-never-ordered                                                §3 NOT EXISTS
 *    employees-managing-nobody-not-in, employees-reporting-to-nobody,
 *    not-in-with-a-null, employees-managing-nobody-not-exists                   §4 the NOT IN trap
 *    employee-27-in-and-not-in, employee-27-exists-and-not-exists               §4 the same, until you add NOT
 *    (inline) the December IN and EXISTS, EXPLAINed                              §4 "not today": the same plan
 *    orders-over-400-units                                                      §5 HAVING with no GROUP BY
 *    previous-order-exists, previous-order-date, first-order-date               §6 the same inner query: EXISTS, then in SELECT
 *    outage-customers, outage-customers-ordered-again-later,
 *    outage-customers-ordered-again-after                                       §7 the case
 *
 * §8 asserts the data facts the lesson leans on and every number the KOANS' comments state, and §9
 * walks the koans file itself, as written, on both engines, in order — the predictions with their
 * answers, the choice with its letter (and the two wrong queries proven wrong) — plus, on DuckDB, the
 * comparison exactly as KoanBase makes it (Sql.rows, Groovy ==).
 *
 * ── THE NUMBERS OTHER LESSONS OWN ARE READ FROM THEIR SCRIPTS ──────────────────────────────────
 * inner-alone's 30 is Series 2 · 00's above-average-price (counted), and the case's 49 customers sit
 * inside 2 · 15's 178 un-dated orders. If either lesson's script changes, this gate fails.
 *
 * ── NOTHING HERE CREATES ANYTHING ──────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class ExistsAndCorrelatedSubqueriesSpec extends NorthwindCoGateSpec {

    static final String S00 = "../courses/learnsql/series2-intermediate/00-subqueries/scripts/"

    // --- 1. IN, EXISTS, AND A JOIN ------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-ask, exists, select-one, why-not-join: 56 December customers three ways; the join gives 254 rows"() {
        given:
        def db = sqlFor(engine)
        def ex = db.rows(script("december-customers-exists"))
        def joined = db.rows(script("december-customers-joined"))

        expect: "the-ask's card: IN"
        (db.firstRow(script("december-customers-in")).Customers as int) == 56

        and: "exists' card: the same 56, Alpine Stores first; the first three rows as shown"
        ex.size() == 56
        ex.take(3).collect { [it.CustomerID, it.CompanyName] } ==
                [["ALPI1", "Alpine Stores"], ["ALPI2", "Alpine Provisions"], ["ALPI3", "Alpine Kitchen"]]

        and: "select-one's card: SELECT NULL inside EXISTS, still 56"
        (db.firstRow(script("exists-select-null")).Customers as int) == 56

        and: "why-not-join's left card: one row per December order, so Alpine Stores (2 December orders) twice; the first three rows as shown"
        joined.size() == 254
        joined.take(3).collect { [it.CustomerID, it.CompanyName] } ==
                [["ALPI1", "Alpine Stores"], ["ALPI1", "Alpine Stores"], ["ALPI2", "Alpine Provisions"]]

        and: "inner-alone's left card: the first two rows of the same EXISTS"
        ex.take(2).collect { it.CustomerID } == ["ALPI1", "ALPI2"]

        where:
        engine << ENGINES
    }

    // --- 2. CORRELATED OR NOT ----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] inner-alone: 30 above the average price (the subqueries lesson's), 34 above their own category's"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow(script("products-above-average-price")).Products as int) == 30
        db.rows(new File(S00 + "above-average-price.sql").text).size() == 30
        (db.firstRow(script("products-above-category-average")).Products as int) == 34

        where:
        engine << ENGINES
    }

    /** inner-alone's card, character for character: the inner query of december-customers-exists, taken out. */
    static final String INNER_ALONE = '''SELECT 1 FROM "Orders" o
WHERE o."CustomerID" = c."CustomerID"
  AND o."OrderDate" >= DATE '2024-12-01'
  AND o."OrderDate" <  DATE '2025-01-01';'''

    def "inner-alone: the December EXISTS's inner query will not run alone on PostgreSQL — 42P01, no c, position 49"() {
        // Leo's "It fails. On its own, it doesn't know which customer c is." The card shows this error.
        when:
        sqlFor("postgres").rows(INNER_ALONE)

        then:
        SQLException e = thrown()
        e.SQLState == "42P01"
        e.message.contains('missing FROM-clause entry for table "c"')
        e.message.contains("Position: 49")
    }

    def "inner-alone: DuckDB refuses the same inner query — Referenced table c not found"() {
        when:
        sqlFor("duckdb").rows(INNER_ALONE)

        then:
        Exception e = thrown()
        e.message.contains('Referenced table "c" not found')
    }

    // --- 3. NOT EXISTS ------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] never: one customer of 120 never ordered — YARR5 Yarrow Supermarket, Denmark"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("customers-who-never-ordered")).collect { [it.CustomerID, it.CompanyName, it.Country] } ==
                [["YARR5", "Yarrow Supermarket", "Denmark"]]
        (db.firstRow('SELECT count(*) AS n FROM "Customers"').n as int) == 120

        and: "no order lacks a customer, so NOT IN on the customers would agree here (the article says so)"
        (db.firstRow('''SELECT count(*) AS n FROM "Customers" WHERE "CustomerID" NOT IN (SELECT "CustomerID" FROM "Orders")''').n as int) == 1

        where:
        engine << ENGINES
    }

    // --- 4. THE NOT IN TRAP -------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] not-in-zero, the-null, unknown, not-exists-fix: NOT IN 0, Maya Bauer's NULL, NOT EXISTS 15"() {
        given:
        def db = sqlFor(engine)
        def nn = db.firstRow(script("not-in-with-a-null"))

        expect: "not-in-zero's card"
        (db.firstRow(script("employees-managing-nobody-not-in")).Employees as int) == 0

        and: "the-null's card: the one employee who reports to nobody, her ReportsTo shown as [NULL]"
        db.rows(script("employees-reporting-to-nobody")).collect { [it.FirstName, it.LastName, it.Title, it.ReportsTo] } ==
                [["Maya", "Bauer", "Chief Executive Officer", null]]

        and: "unknown's card: true, then [NULL]"
        nn["Without NULL"] == true
        nn["With NULL"] == null

        and: "not-exists-fix's card: 15 — 9 sales representatives, 3 warehouse operatives, one each of three titles"
        db.rows(script("employees-managing-nobody-not-exists")).collect { [it.Title, it.Employees as int] } ==
                [["Sales Representative", 9], ["Warehouse Operative", 3], ["Accounts Assistant", 1],
                 ["Credit Controller", 1], ["Driver", 1]]

        and: "29 employees, 28 with a manager, 14 distinct managers"
        def counts = db.firstRow('''SELECT count(*) AS n, count("ReportsTo") AS r, count(DISTINCT "ReportsTo") AS d FROM "Employees"''')
        [counts.n as int, counts.r as int, counts.d as int] == [29, 28, 14]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-null's chips and same-until-not: employee 27 gets [NULL], false, [NULL], true; IN and EXISTS keep the same 14 managers"() {
        given:
        def db = sqlFor(engine)
        def left = db.firstRow(script("employee-27-in-and-not-in"))
        def right = db.firstRow(script("employee-27-exists-and-not-exists"))
        def n = { String q -> db.firstRow(q).values().toList()[0] as int }

        expect: "the-null's chips: every distinct ReportsTo value, in the order drawn — the 14 managers' IDs, then the NULL"
        def ids = db.rows('SELECT DISTINCT "ReportsTo" AS r FROM "Employees"')*.r
        ids.findAll { it != null }.collect { it as int }.sort() == [1, 2, 3, 13, 14, 15, 16, 17, 18, 19, 23, 24, 28, 29]
        ids.count { it == null } == 1

        and: "the chips' and the card's employee: 27 is Olga Nakamura, and nobody reports to her"
        db.firstRow('SELECT "FirstName" AS f, "LastName" AS l FROM "Employees" WHERE "EmployeeID" = 27').with { [f, l] } == ["Olga", "Nakamura"]
        n('SELECT count(*) FROM "Employees" WHERE "ReportsTo" = 27') == 0

        and: "same-until-not's two cards, column by column: left IN and NOT IN, right EXISTS and NOT EXISTS"
        [left.FirstName, left["IN"], left["NOT IN"]] == ["Olga", null, null]
        [right.FirstName, right["EXISTS"], right["NOT EXISTS"]] == ["Olga", false, true]

        and: "Leo's \"the same rows\": with no NOT, IN and EXISTS keep the same 14 managers"
        n('''SELECT count(*) FROM "Employees" e WHERE e."EmployeeID" IN (SELECT "ReportsTo" FROM "Employees")''') == 14
        n('''SELECT count(*) FROM "Employees" e WHERE EXISTS (SELECT 1 FROM "Employees" x WHERE x."ReportsTo" = e."EmployeeID")''') == 14

        and: "the article's NULL on the other side: IN unknown, EXISTS false, NOT IN unknown, NOT EXISTS true"
        def other = db.firstRow('''SELECT CAST(NULL AS INTEGER) IN (SELECT "ReportsTo" FROM "Employees") AS a,
                  EXISTS (SELECT 1 FROM "Employees" x WHERE x."ReportsTo" = CAST(NULL AS INTEGER)) AS b,
                  CAST(NULL AS INTEGER) NOT IN (SELECT "ReportsTo" FROM "Employees") AS c,
                  NOT EXISTS (SELECT 1 FROM "Employees" x WHERE x."ReportsTo" = CAST(NULL AS INTEGER)) AS d''')
        [other.a, other.b, other.c, other.d] == [null, false, null, true]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] same-until-not: \"is EXISTS faster?\" — not today: the December IN and EXISTS are planned the same way"() {
        given:
        def db = sqlFor(engine)
        def dec = '''o."OrderDate" >= DATE '2024-12-01' AND o."OrderDate" < DATE '2025-01-01\''''
        def viaIn = '''SELECT count(*) FROM "Customers" c WHERE c."CustomerID" IN (SELECT o."CustomerID" FROM "Orders" o WHERE ''' + dec + ')'
        def viaExists = '''SELECT count(*) FROM "Customers" c WHERE EXISTS (SELECT 1 FROM "Orders" o WHERE o."CustomerID" = c."CustomerID" AND ''' + dec + ')'
        def plan = { String q -> db.rows((engine == "postgres" ? "EXPLAIN (COSTS OFF) " : "EXPLAIN ") + q).collect { it.values().join(" ") }.join("\n") }

        expect: "the same 56 both ways"
        (db.firstRow(viaIn).values().toList()[0] as int) == 56
        (db.firstRow(viaExists).values().toList()[0] as int) == 56

        and: "PostgreSQL: the very same plan; DuckDB: both a semi-join, the inner query decorrelated (measured 2026-12-07)"
        engine == "postgres" ? plan(viaIn) == plan(viaExists)
                             : plan(viaIn).contains("SEMI") && plan(viaExists).contains("SEMI")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the article: the other spellings — <> ALL gives 0, the LEFT JOIN anti-join 15, NOT IN with IS NOT NULL 15"() {
        given:
        def db = sqlFor(engine)
        def n = { String q -> db.firstRow(q).values().toList()[0] as int }

        expect:
        n('''SELECT count(*) FROM "Employees" WHERE "EmployeeID" <> ALL (SELECT "ReportsTo" FROM "Employees")''') == 0
        n('''SELECT count(*) FROM "Employees" e LEFT JOIN "Employees" x ON x."ReportsTo" = e."EmployeeID" WHERE x."EmployeeID" IS NULL''') == 15
        n('''SELECT count(*) FROM "Employees" WHERE "EmployeeID" NOT IN (SELECT "ReportsTo" FROM "Employees" WHERE "ReportsTo" IS NOT NULL)''') == 15

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the article's ANY and ALL: > ALL = > MAX = 14 on Beverages; against no products > MAX 0, > ALL 80; = ANY 10"() {
        given:
        def db = sqlFor(engine)
        def n = { String q -> db.firstRow(q).values().toList()[0] as int }
        def list = { int cat -> "(SELECT \"UnitPrice\" FROM \"Products\" WHERE \"CategoryID\" = ${cat})".toString() }
        def max = { int cat -> "(SELECT MAX(\"UnitPrice\") FROM \"Products\" WHERE \"CategoryID\" = ${cat})".toString() }

        expect:
        n("SELECT count(*) FROM \"Products\" WHERE \"UnitPrice\" > ALL ${list(1)}") == 14
        n("SELECT count(*) FROM \"Products\" WHERE \"UnitPrice\" > ${max(1)}") == 14
        n('SELECT count(*) FROM "Products" WHERE "CategoryID" = 9') == 0
        n("SELECT count(*) FROM \"Products\" WHERE \"UnitPrice\" > ${max(9)}") == 0
        n("SELECT count(*) FROM \"Products\" WHERE \"UnitPrice\" > ALL ${list(9)}") == 80
        n("SELECT count(*) FROM \"Products\" WHERE \"UnitPrice\" = ANY ${list(1)}") == 10
        n('SELECT count(*) FROM "Products" WHERE "CategoryID" = 1') == 10

        where:
        engine << ENGINES
    }

    // --- 5. HAVING WITH NO GROUP BY ----------------------------------------------------------------------------

    @Unroll
    def "[#engine] having-alone: six orders over 400 units — Series 1 · 35's promise; the largest order 436"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("orders-over-400-units")).collect { [it.OrderID as int, it.ShipCountry] } ==
                [[1419, "Germany"], [2305, "USA"], [4380, "Sweden"], [4688, "Spain"], [7726, "USA"], [8904, "Spain"]]
        (db.firstRow('''SELECT MAX(t) AS m FROM (SELECT SUM("Quantity") AS t FROM "Order Details" GROUP BY "OrderID") x''').m as int) == 436

        where:
        engine << ENGINES
    }

    // --- 6. A CORRELATED SUBQUERY IN SELECT --------------------------------------------------------------------

    @Unroll
    def "[#engine] previous-order: Quayside Wholefoods' five 2024 orders, each beside the one before"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("previous-order-date")).collect { [it.OrderID as int, day(it.OrderDate), day(it["Previous order"])] } ==
                [[7848, "2024-02-11", "2023-12-03"], [7887, "2024-02-17", "2024-02-11"], [8415, "2024-05-08", "2024-02-17"],
                 [8472, "2024-05-19", "2024-05-08"], [8742, "2024-07-03", "2024-05-19"]]

        and: "the same inner query under EXISTS (the video's left card): yes for all five, so the same five orders"
        db.rows(script("previous-order-exists")).collect { [it.OrderID as int, day(it.OrderDate)] } ==
                [[7848, "2024-02-11"], [7887, "2024-02-17"], [8415, "2024-05-08"], [8472, "2024-05-19"], [8742, "2024-07-03"]]

        and: "first-order: Quayside's first order, 871 on 2020-07-21, has no order before it: [NULL]"
        db.rows(script("first-order-date")).collect { [it.OrderID as int, day(it.OrderDate), it["Previous order"]] } == [[871, "2020-07-21", null]]

        and: "the customer's first order has no order before it: [NULL]"
        db.firstRow('''SELECT (SELECT MAX(p."OrderDate") FROM "Orders" p WHERE p."CustomerID" = o."CustomerID" AND p."OrderDate" < o."OrderDate") AS prev
                       FROM "Orders" o WHERE o."CustomerID" = 'QUAY3' ORDER BY o."OrderDate", o."OrderID" LIMIT 1''').prev == null

        where:
        engine << ENGINES
    }

    // --- 7. THE CASE -------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the case: 49 customers, 177 orders; ordered again later 47; after the outage 46 of 49"() {
        given:
        def db = sqlFor(engine)
        def base = db.firstRow(script("outage-customers"))

        expect: "case-file-base's card"
        [base.Customers as int, base.Orders as int] == [49, 177]

        and: "case-file-base's 'these 49 of the 78 customers who ordered in those months'"
        (db.firstRow('''SELECT COUNT(DISTINCT "CustomerID") AS n FROM "Orders"
                         WHERE "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31' ''').n as int) == 78

        and: "case-file-query's 47 and case-file-tighten's 46"
        (db.firstRow(script("outage-customers-ordered-again-later")).Customers as int) == 47
        (db.firstRow(script("outage-customers-ordered-again-after")).Customers as int) == 46

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the case's people: all Speedy Express; the 178th placed 2024-10-29; Meadow Delicatessen is the 47th; the three not counted"() {
        given:
        def db = sqlFor(engine)
        String undated = '''o."Status" = 'Shipped' AND o."ShippedDate" IS NULL'''
        String window = '''o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31\''''
        String in2024 = '''o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01\''''

        expect: "the 177 are all Speedy Express (ShipVia 1), placed 2024-03-05 .. 2024-08-30, inside the outage window"
        def w = db.firstRow("SELECT count(*) AS n, count(DISTINCT o.\"ShipVia\") AS v, MIN(o.\"ShipVia\") AS s, MIN(o.\"OrderDate\") AS lo, MAX(o.\"OrderDate\") AS hi FROM \"Orders\" o WHERE ${undated} AND ${window}".toString())
        [w.n as int, w.v as int, w.s as int, day(w.lo), day(w.hi)] == [177, 1, 1, "2024-03-05", "2024-08-30"]

        and: "2 · 15's 178 un-dated orders of 2024: the one outside the outage was placed on 2024-10-29"
        db.rows("SELECT o.\"OrderDate\" AS d FROM \"Orders\" o WHERE ${undated} AND ${in2024} AND NOT (${window})".toString()).collect { day(it.d) } == ["2024-10-29"]
        (db.firstRow("SELECT count(*) AS n FROM \"Orders\" o WHERE ${undated} AND ${in2024}".toString()).n as int) == 178

        and: "Meadow Delicatessen: un-dated 8655 on 2024-06-17, then 8866 and 9059 dated, both before the outage ended"
        db.rows('''SELECT "OrderID" AS id, "OrderDate" AS d, "ShippedDate" IS NULL AS undated FROM "Orders"
                   WHERE "CustomerID" = 'MEADO' AND "OrderDate" >= DATE '2024-06-01' AND "OrderDate" < DATE '2024-09-01'
                   ORDER BY "OrderDate"''').collect { [it.id as int, day(it.d), it.undated] } ==
                [[8655, "2024-06-17", true], [8866, "2024-07-21", false], [9059, "2024-08-24", false]]

        and: "the three of 49 not counted after the outage: MEADO, PAMP2, YARRO"
        db.rows("""SELECT DISTINCT c."CustomerID" AS id, c."CompanyName" AS name
                   FROM "Orders" o JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
                   WHERE ${undated} AND ${window}
                     AND NOT EXISTS (SELECT 1 FROM "Orders" later WHERE later."CustomerID" = o."CustomerID"
                                     AND later."OrderDate" >= DATE '2024-08-31' AND later."ShippedDate" IS NOT NULL)
                   ORDER BY c."CustomerID\"""".toString()).collect { [it.id, it.name] } ==
                [["MEADO", "Meadow Delicatessen"], ["PAMP2", "Pampas Foods"], ["YARRO", "Yarrow Wholefoods"]]
        db.rows('''SELECT "CustomerID" AS id, "Country" AS c FROM "Customers" WHERE "CustomerID" IN ('MEADO','PAMP2','YARRO') ORDER BY 1''')
                .collect { [it.id, it.c] } == [["MEADO", "Ireland"], ["PAMP2", "Canada"], ["YARRO", "France"]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the trailer: the four customer cards, the managers' IDs and employee 27"() {
        given:
        def db = sqlFor(engine)

        expect: "the cards' names; QUAY3 ordered, YARR5 never did"
        db.rows('''SELECT "CustomerID" AS id, "CompanyName" AS n FROM "Customers" WHERE "CustomerID" IN ('ALPI1','ALPI2','QUAY3','YARR5') ORDER BY 1''')
                .collect { [it.id, it.n] } ==
                [["ALPI1", "Alpine Stores"], ["ALPI2", "Alpine Provisions"], ["QUAY3", "Quayside Wholefoods"], ["YARR5", "Yarrow Supermarket"]]
        (db.firstRow('''SELECT count(*) AS n FROM "Orders" WHERE "CustomerID" = 'QUAY3' ''').n as int) > 0
        (db.firstRow('''SELECT count(*) AS n FROM "Customers" WHERE "CustomerID" IN ('ALPI3','ALPIN')''').n as int) == 2

        and: "the chips: 1, 2, 3, 13, 14 … 29, and NULL"
        def ids = db.rows('SELECT DISTINCT "ReportsTo" AS r FROM "Employees"')*.r.collect { it == null ? null : it as int }
        ids.findAll { it != null }.sort() == [1, 2, 3, 13, 14, 15, 16, 17, 18, 19, 23, 24, 28, 29]
        ids.contains(null)

        and: "employee 27 is a warehouse operative who manages nobody"
        db.firstRow('''SELECT "Title" AS t FROM "Employees" WHERE "EmployeeID" = 27''').t == "Warehouse Operative"
        !ids.contains(27)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short: the org chart it draws — every employee's manager; the 15 leaves; 28 and 29 report to each other"() {
        // learnsql-series2-25-short-exists draws this chart node by node (ORG in its file): change one and this fails.
        given:
        def db = sqlFor(engine)
        def pairs = db.rows('SELECT "EmployeeID" AS e, "ReportsTo" AS r FROM "Employees" ORDER BY 1')
                .collect { [it.e as int, it.r == null ? null : it.r as int] }

        expect:
        pairs == [[1, null], [2, 1], [3, 1], [4, 2], [5, 2], [6, 2], [7, 2], [8, 2], [9, 3], [10, 3], [11, 3], [12, 3],
                  [13, 1], [14, 1], [15, 13], [16, 13], [17, 14], [18, 15], [19, 15], [20, 16], [21, 17], [22, 17],
                  [23, 18], [24, 19], [25, 23], [26, 23], [27, 24], [28, 29], [29, 28]]
        pairs.collect { it[0] }.findAll { e -> !pairs.any { it[1] == e } } == [4, 5, 6, 7, 8, 9, 10, 11, 12, 20, 21, 22, 25, 26, 27]

        where:
        engine << ENGINES
    }

    // --- 8. THE DATA FACTS, AND WHAT THE KOANS STAND ON --------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Order Details': 25233, 'Products': 80, 'Customers': 120, 'Categories': 8, 'Suppliers': 20,
         'StockMovements': 29264, 'Employees': 29].every { t, n ->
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

        expect: "the schema box: 6 discontinued products, every product has a supplier, receipts and adjustments carry no order"
        (one('SELECT count(*) FROM "Products" WHERE "Discontinued"') as int) == 6
        (one('SELECT count(*) FROM "Products" WHERE "SupplierID" IS NULL') as int) == 0
        db.rows('''SELECT "MovementType" AS t, count(*) AS n, count("OrderID") AS o FROM "StockMovements" GROUP BY 1 ORDER BY 1''')
                .collect { [it.t, it.n as int, it.o as int] } ==
                [["Adjustment", 200, 0], ["Receipt", 4222, 0], ["Return", 306, 306], ["Sale", 24536, 24536]]
        (one('SELECT count(*) FROM "StockMovements" WHERE "OrderID" IS NULL') as int) == 4422

        and: "koan 1: each of the six suppliers has exactly one discontinued product"
        db.rows('''SELECT count(*) AS n FROM "Products" WHERE "Discontinued" GROUP BY "SupplierID"''')*.n.collect { it as int } == [1] * 6

        and: "koan 3: 4222 receipts; without the correlation, 613 are more than twice the average of all of them"
        (one('''SELECT count(*) FROM "StockMovements" WHERE "MovementType" = 'Receipt' ''') as int) == 4222
        (one('''SELECT count(*) FROM "StockMovements" r WHERE r."MovementType" = 'Receipt'
                AND r."Quantity" > 2 * (SELECT AVG(q."Quantity") FROM "StockMovements" q WHERE q."MovementType" = 'Receipt')''') as int) == 613

        and: "the schema box: the movements run from 2020 to 2024; 10000 orders"
        def span = db.firstRow('SELECT MIN("MovementDate") AS lo, MAX("MovementDate") AS hi FROM "StockMovements"')
        [day(span.lo), day(span.hi)] == ["2020-01-01", "2024-12-31"]
        (one('SELECT count(*) FROM "Orders"') as int) == 10000

        and: "koan 5: 280 orders moved no stock — 175 cancelled, 105 open"
        db.rows('''SELECT o."Status" AS s, count(*) AS n FROM "Orders" o
                   WHERE NOT EXISTS (SELECT 1 FROM "StockMovements" m WHERE m."OrderID" = o."OrderID")
                   GROUP BY o."Status" ORDER BY n DESC''').collect { [it.s, it.n as int] } == [["Cancelled", 175], ["Open", 105]]

        and: "koan 7: no single return is over 25 units"
        (one('''SELECT count(*) FROM "StockMovements" WHERE "MovementType" = 'Return' AND "Quantity" > 25''') as int) == 0

        and: "koan 9: its three products are discontinued (the comment sends the learner to look)"
        db.rows('''SELECT "ProductName" AS n FROM "Products" WHERE "Discontinued"
                   AND "ProductName" IN ('Classic Feta', 'Royal Raisins', 'Smoked Mustard')''').size() == 3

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
    def "[#engine] koan 6: only C returns the five products — A forgets the correlation, B filters a LEFT JOIN in WHERE"() {
        given:
        def db = sqlFor(engine)
        def q = choices("choose: the products never adjusted")
        def five = [["Meadow Tofu"], ["Rustic Dried Pears"], ["Smoked Cider"], ["Spiced Mussels"], ["Valley Caviar"]]

        expect:
        q.keySet() as List == ["A", "B", "C"]
        db.rows(q.A).size() == 0
        db.rows(q.B).size() == 29064
        db.rows(q.C).collect { it.values().toList() } == five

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
        def koans = loader.parseClass(koansSource(), "ExistsAndCorrelatedSubqueriesKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._25.ExistsAndCorrelatedSubqueriesKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: ten koans, its three names, two predictions, a choice, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "EXISTS: the suppliers with a discontinued product"
        titles[1] == "predict: a join repeats the product, EXISTS does not"
        titles[2] == "correlated: receipts more than twice their own product's average"
        titles.findAll { it.startsWith("predict:") } == [titles[1], titles[4]]
        titles[5].startsWith("choose:")
        checkSql(titles[9]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 93   Col : 33") and animFill (ANSWER p."SupplierID" = s."SupplierID") hard-code koan 1's blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[92] == "                          WHERE ___"
        lines[92].indexOf("___") == 32
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/25-exists-and-correlated-subqueries/scripts/${name}.sql").text
    }

    /** A date or a timestamp, as its day: both engines print it the same way. */
    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_25/ExistsAndCorrelatedSubqueriesKoans.groovy").text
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

    /** The choice koan's finished queries, by letter. */
    private static Map<String, String> choices(String title) {
        def out = [:] as LinkedHashMap
        (koanBody(title) =~ /(?s)([A-Z]): '''(.*?)'''/).each { out[it[1]] = it[2] }
        out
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
     * they claim (empty = all green).
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        def cell = { String q -> sql.firstRow(q).values().toList()[0] }
        ANSWERS.each { title, answers ->
            def body = koanBody(title)
            List actual
            if (title.startsWith("predict: a join")) {
                def q = givenQueries(title)
                def joined = cellsOf(sql, q[1])   // PostgreSQL names both columns "count": read them by position
                if ((cell(q[0]) as int) != 68) failures << "${title}: the EXISTS version is not 68".toString()
                actual = [plain(joined[0]).toPlainString(), plain(joined[1]).toPlainString()]
            } else if (title.startsWith("predict: NOT IN")) {
                def q = givenQueries(title)
                def notExists = cell(q[0]) as int, notIn = cell(q[1]) as int, inList = cell(q[2]) as int
                if (notExists != 280) failures << "${title}: NOT EXISTS is not 280".toString()
                actual = [notIn.toString(), inList.toString()]
            } else if (title.startsWith("choose:")) {
                String letter = answers[0].replace("'", "").trim().toUpperCase()
                def rows = sql.rows(choices(title)[letter]).collect { r -> r.values().toList() }
                if (rows != expectedOf(title)) failures << "${title}: ${letter} returned ${rows}".toString()
                return
            } else {
                String filled = fill(checkSql(title), answers)
                def expected = expectedOf(title)
                if (expected instanceof List) {
                    def got = sql.rows(filled).collect { r -> r.values().toList() }
                    if (engine == "duckdb" && got != expected) failures << "${title} [KoanBase ==]: ${got} vs ${expected}".toString()
                    if (norm(got) != norm(expected)) failures << "${title}: ${norm(got)} vs ${norm(expected)}".toString()
                } else {
                    def got = cell(filled)
                    if (plain(got) != plain(expected)) failures << "${title}: ${got} vs ${expected}".toString()
                }
                return
            }
            if (actual != answers) failures << "${title}: ${actual} vs ${answers}".toString()
        }
        failures
    }

    /** The first row's cells, by position (a row map would merge two columns of the same name). */
    private static List cellsOf(Sql sql, String q) {
        List out = null
        sql.eachRow(q) { r -> if (out == null) out = (1..r.getMetaData().columnCount).collect { i -> r.getObject(i) } }
        out
    }

    /** The expected value shouldReturn declares: a row list, or one value. */
    private static Object expectedOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(\s*(\[.*?\]|\d+)\s*,\s*(?:'''|queries)/)
        assert m.find(): "koan '${title}' declares no expected value"
        Eval.me(m.group(1))
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s225-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "EXISTS: the suppliers with a discontinued product"                          : ['p."SupplierID" = s."SupplierID"'],
            "predict: a join repeats the product, EXISTS does not"                       : ["306", "68"],
            "correlated: receipts more than twice their own product's average"           : ['q."ProductID" = r."ProductID"'],
            "NOT EXISTS: the products never returned"                                    : ['''NOT EXISTS (SELECT 1 FROM "StockMovements" m
                             WHERE m."ProductID" = p."ProductID"
                               AND m."MovementType" = 'Return')'''],
            "predict: NOT IN, against a list that holds NULLs"                           : ["0", "9720"],
            "choose: the products never adjusted"                                        : ["'C'"],
            "HAVING with no GROUP BY: products returned more than 25 units in all"       : ['HAVING SUM(m."Quantity") > 25'],
            "a correlated subquery in SELECT: each discontinued product, and its returns": ['''(SELECT COUNT(*) FROM "StockMovements" m
                    WHERE m."ProductID" = p."ProductID"
                      AND m."MovementType" = 'Return') AS "Returns"'''],
            "EXISTS and NOT EXISTS: products sold in 2024's first half, not its second"  : ['''NOT EXISTS (SELECT 1 FROM "StockMovements" s
                              WHERE s."ProductID" = p."ProductID"
                                AND s."MovementType" = 'Sale'
                                AND s."MovementDate" >= DATE '2024-07-01')'''],
            "write the whole thing: suppliers, and their products never returned"       : ['''SELECT s."CompanyName", COUNT(*) AS "Products"
            FROM "Suppliers" s
            JOIN "Products" p ON p."SupplierID" = s."SupplierID"
            WHERE NOT EXISTS (SELECT 1 FROM "StockMovements" m
                              WHERE m."ProductID" = p."ProductID"
                                AND m."MovementType" = 'Return')
            GROUP BY s."CompanyName"
            ORDER BY "Products" DESC, s."CompanyName"'''],
    ]

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
