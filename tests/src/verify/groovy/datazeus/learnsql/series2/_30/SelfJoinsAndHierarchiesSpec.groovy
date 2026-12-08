package datazeus.learnsql.series2._30

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _30
 * "Self-JOINs & Hierarchies — One Table, Two Roles".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer, the short and the koans put in front of a learner is asserted here. The lesson's
 * scripts, and the sections that run them:
 *
 *    employees-and-their-managers, employees-and-their-managers-left-join      §1 one table, two names
 *    managers-reporting-to-each-other, managers-reporting-to-each-other-once   §2 a loop in the org chart
 *    warehouse-operatives-two-levels-up, ravi-nakamura-to-the-top (article)     §3 the manager's manager
 *    reports-per-manager, reports-per-employee-with-zeros                       §4 people per manager
 *    order-9760-joined-to-itself, order-9760-different-products,
 *    order-9760-each-pair-once, pairs-counted-twice, pairs-counted-once,
 *    products-bought-together                                                   §5 products bought together
 *    orders-per-month-and-month-before                                          §6 a WITH step joined to itself
 *
 * §7 asserts the trailer's cards and numbers, §8 the data facts the lesson and the KOANS' comments
 * lean on, and §9 walks the koans file itself, as written, on both engines, in order — the predictions
 * with their answers — plus, on DuckDB, the comparison exactly as KoanBase makes it (Sql.rows, Groovy ==).
 *
 * ── THE NUMBERS OTHER LESSONS OWN ARE READ FROM THEIR DATA ─────────────────────────────────────
 * Klara Ivanova and Anna Nakamura reporting to each other is the same pair Series 2 · 25's Short draws
 * (its spec pins the whole chart), and "the fifteen who manage nobody" are 2 · 25's NOT EXISTS 15.
 *
 * ── NOTHING HERE CREATES ANYTHING ──────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class SelfJoinsAndHierarchiesSpec extends NorthwindCoGateSpec {

    // --- 1. ONE TABLE, TWO NAMES -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-ask: 28 employees beside their manager, of 29; the first three as shown"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("employees-and-their-managers"))

        expect:
        rows.size() == 28
        rows.take(3).collect { [it.EmployeeID as int, it.Employee, it.Manager] } ==
                [[2, "Anna Jansen", "Maya Bauer"], [3, "Hugo Vargas", "Maya Bauer"], [4, "Ravi Keller", "Anna Jansen"]]
        (db.firstRow('SELECT count(*) AS n FROM "Employees"').n as int) == 29

        and: "Leo: Anna Jansen, a sales manager, under Maya Bauer"
        db.firstRow('''SELECT "Title" AS t FROM "Employees" WHERE "EmployeeID" = 2''').t == "Sales Manager"

        and: "the two copies drawn while she names e and m: employees 1-3, their names and ReportsTo, as the cards print them"
        db.rows('''SELECT "EmployeeID" AS id, "FirstName" AS f, "LastName" AS l, "ReportsTo" AS r
                   FROM "Employees" WHERE "EmployeeID" <= 3 ORDER BY 1''')
                .collect { [it.id as int, it.f, it.l, it.r == null ? null : it.r as int] } ==
                [[1, "Maya", "Bauer", null], [2, "Anna", "Jansen", 1], [3, "Hugo", "Vargas", 1]]

        and: "her check: the list starts at employee 2, and the one missing is Maya Bauer, the chief executive"
        (rows.first().EmployeeID as int) == 2
        db.firstRow('''SELECT "FirstName" || ' ' || "LastName" AS n, "Title" AS t FROM "Employees" WHERE "ReportsTo" IS NULL''')
                .with { [it.n, it.t] } == ["Maya Bauer", "Chief Executive Officer"]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] keep-the-ceo: the LEFT JOIN keeps Maya Bauer with a NULL manager — 29 rows; the first 2 and the last 2"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("employees-and-their-managers-left-join"))
                .collect { [it.EmployeeID as int, it.Employee, it.Manager] }

        expect:
        rows.size() == 29
        rows.take(2) == [[1, "Maya Bauer", null], [2, "Anna Jansen", "Maya Bauer"]]
        rows.takeRight(2) == [[28, "Klara Ivanova", "Anna Nakamura"], [29, "Anna Nakamura", "Klara Ivanova"]]

        and: "her ReportsTo is empty, and she is the only one; she is the chief executive"
        db.rows('''SELECT "FirstName" || ' ' || "LastName" AS n, "Title" AS t FROM "Employees" WHERE "ReportsTo" IS NULL''')
                .collect { [it.n, it.t] } == [["Maya Bauer", "Chief Executive Officer"]]

        where:
        engine << ENGINES
    }

    // --- 2. A LOOP IN THE ORG CHART ----------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-loop, loop-once: Klara Ivanova and Anna Nakamura report to each other — 2 rows, then 1; two interim sales managers"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("managers-reporting-to-each-other")).collect { [it.Employee, it.Manager] } ==
                [["Klara Ivanova", "Anna Nakamura"], ["Anna Nakamura", "Klara Ivanova"]]
        db.rows(script("managers-reporting-to-each-other-once")).collect { [it.Employee, it.Manager] } ==
                [["Klara Ivanova", "Anna Nakamura"]]
        db.rows('''SELECT "EmployeeID" AS id, "Title" AS t FROM "Employees" WHERE "EmployeeID" IN (28, 29) ORDER BY 1''')
                .collect { [it.id as int, it.t] } == [[28, "Interim Sales Manager"], [29, "Interim Sales Manager"]]

        where:
        engine << ENGINES
    }

    // --- 3. THE MANAGER'S MANAGER ------------------------------------------------------------------------------

    @Unroll
    def "[#engine] two-levels: three warehouse operatives, each with a team leader and a shift supervisor above"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("warehouse-operatives-two-levels-up")).collect { [it.Employee, it.Manager, it["Manager's manager"]] } ==
                [["Ravi Nakamura", "Sofia Zeller", "Hugo Silva"], ["Paula Andersen", "Sofia Zeller", "Hugo Silva"],
                 ["Olga Nakamura", "Omar Keller", "Vera Torres"]]

        and: "the manager is a team leader, the manager's manager a shift supervisor, for all three"
        db.rows('''SELECT m."Title" AS mt, g."Title" AS gt
                   FROM "Employees" e
                   JOIN "Employees" m ON m."EmployeeID" = e."ReportsTo"
                   JOIN "Employees" g ON g."EmployeeID" = m."ReportsTo"
                   WHERE e."Title" = 'Warehouse Operative' ORDER BY e."EmployeeID"''')
                .every { it.mt.startsWith("Team Leader") && it.gt == "Shift Supervisor" }

        and: "Maya Bauer is not two levels up from any of them: the top needs more joins"
        db.rows('''SELECT g."ReportsTo" AS r
                   FROM "Employees" e
                   JOIN "Employees" m ON m."EmployeeID" = e."ReportsTo"
                   JOIN "Employees" g ON g."EmployeeID" = m."ReportsTo"
                   WHERE e."Title" = 'Warehouse Operative' ''').every { it.r != null }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the article's five levels: Ravi Nakamura to Maya Bauer, five copies of Employees"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("ravi-nakamura-to-the-top")).collect { it.values().toList() } ==
                [["Ravi Nakamura", "Sofia Zeller", "Hugo Silva", "Vera Olsen", "Anna Eriksen", "Maya Bauer"]]

        and: "a team leader, a shift supervisor, the warehouse manager and the operations director between them"
        db.rows('''SELECT "Title" AS t FROM "Employees" WHERE "EmployeeID" IN (23, 18, 15, 13) ORDER BY "EmployeeID" DESC''')*.t ==
                ["Team Leader, Picking", "Shift Supervisor", "Warehouse Manager", "Operations Director"]
        db.rows('''SELECT "EmployeeID" AS id, "ReportsTo" AS r FROM "Employees" WHERE "EmployeeID" IN (25, 23, 18, 15, 13) ORDER BY 1''')
                .collect { [it.id as int, it.r as int] } == [[13, 1], [15, 13], [18, 15], [23, 18], [25, 23]]

        where:
        engine << ENGINES
    }

    // --- 4. PEOPLE PER MANAGER ---------------------------------------------------------------------------------

    @Unroll
    def "[#engine] team-size: 14 managers, Anna Jansen 5 first; team-size-zero: all 29, the fifteen with 0 first"() {
        given:
        def db = sqlFor(engine)
        def per = db.rows(script("reports-per-manager")).collect { [it.Manager, it.Reports as int] }
        def all = db.rows(script("reports-per-employee-with-zeros")).collect { [it.Employee, it.Reports as int] }

        expect: "team-size's card: the first 3 of 14"
        per.size() == 14
        per.take(3) == [["Anna Jansen", 5], ["Maya Bauer", 4], ["Hugo Vargas", 4]]

        and: "team-size-zero's card: the first 3 of 29, each 0; fifteen 0s in all; the same 28 reports either way"
        all.size() == 29
        all.take(3) == [["Ravi Keller", 0], ["Sven Keller", 0], ["Lukas Young", 0]]
        all.count { it[1] == 0 } == 15
        all.sum { it[1] } == 28
        per.sum { it[1] } == 28

        and: "Leo: the sales representatives come first, with zero — the first nine rows"
        db.rows('''SELECT e."Title" AS t
                   FROM "Employees" e
                   WHERE NOT EXISTS (SELECT 1 FROM "Employees" x WHERE x."ReportsTo" = e."EmployeeID")
                   ORDER BY e."EmployeeID" LIMIT 9''').every { it.t == "Sales Representative" }

        and: "team-size-zero's left card: the same query with COUNT(*) gives the same first three 1, not 0"
        db.rows('''SELECT m."FirstName" || ' ' || m."LastName" AS "Employee", COUNT(*) AS "Reports"
                   FROM "Employees" m
                   LEFT JOIN "Employees" e ON e."ReportsTo" = m."EmployeeID"
                   GROUP BY m."EmployeeID", m."FirstName", m."LastName"
                   ORDER BY "Reports", m."EmployeeID"''').take(3).collect { [it.Employee, it.Reports as int] } ==
                [["Ravi Keller", 1], ["Sven Keller", 1], ["Lukas Young", 1]]

        and: "COUNT(*) instead would give every one of the fifteen a 1"
        db.rows('''SELECT COUNT(*) AS n FROM "Employees" m LEFT JOIN "Employees" e ON e."ReportsTo" = m."EmployeeID"
                   GROUP BY m."EmployeeID"''').count { (it.n as int) == 1 } >= 15

        where:
        engine << ENGINES
    }

    // --- 5. PRODUCTS BOUGHT TOGETHER ---------------------------------------------------------------------------

    @Unroll
    def "[#engine] bought-together, not-itself, pairs-once: order 9760, Quayside Traders, Germany — 9 rows, 6, 3"() {
        given:
        def db = sqlFor(engine)
        def pairs = { String s -> db.rows(script(s)).collect { [it.ProductID as int, it["Bought with"] as int] } }

        expect:
        pairs("order-9760-joined-to-itself") ==
                [[22, 22], [22, 28], [22, 30], [28, 22], [28, 28], [28, 30], [30, 22], [30, 28], [30, 30]]
        pairs("order-9760-different-products") == [[22, 28], [22, 30], [28, 22], [28, 30], [30, 22], [30, 28]]
        pairs("order-9760-each-pair-once") == [[22, 28], [22, 30], [28, 30]]

        and: "the order: Quayside Traders, Germany; three products, 22, 28 and 30"
        db.firstRow('''SELECT c."CompanyName" AS n, c."Country" AS k FROM "Orders" o
                       JOIN "Customers" c ON c."CustomerID" = o."CustomerID" WHERE o."OrderID" = 9760''')
                .with { [it.n, it.k] } == ["Quayside Traders", "Germany"]
        db.rows('''SELECT "ProductID" AS p FROM "Order Details" WHERE "OrderID" = 9760 ORDER BY 1''')*.p.collect { it as int } == [22, 28, 30]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] whole-table: 56530 rows with <>, 28265 pairs with <: exactly twice; every order of the five years"() {
        given:
        def db = sqlFor(engine)
        int twice = db.firstRow(script("pairs-counted-twice")).Pairs as int
        int once = db.firstRow(script("pairs-counted-once")).Pairs as int

        expect:
        twice == 56530
        once == 28265
        twice == 2 * once

        and: "the orders span five years, 2020 to 2024"
        db.firstRow('''SELECT MIN(EXTRACT(YEAR FROM "OrderDate")) AS lo, MAX(EXTRACT(YEAR FROM "OrderDate")) AS hi FROM "Orders"''')
                .with { [it.lo as int, it.hi as int] } == [2020, 2024]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] top-pairs: Island Sausages and Rustic Granola on 137 orders; the next four within eight of it"() {
        given:
        def db = sqlFor(engine)
        def top = db.rows(script("products-bought-together")).collect { [it.Product, it["Bought with"], it.Orders as int] }

        expect:
        top == [["Island Sausages", "Rustic Granola", 137], ["Island Sausages", "Orchard Salami", 136],
                ["Orchard Salami", "Rustic Granola", 132], ["Island Sausages", "Island Shrimp", 130],
                ["Island Shrimp", "Rustic Granola", 129]]
        top[0][2] - top[4][2] == 8

        and: "with <> every pair comes back twice, both ways round, at the same count"
        db.rows('''SELECT pa."ProductName" AS a, pb."ProductName" AS b, COUNT(*) AS n
                   FROM "Order Details" x JOIN "Order Details" y ON y."OrderID" = x."OrderID" AND y."ProductID" <> x."ProductID"
                   JOIN "Products" pa ON pa."ProductID" = x."ProductID" JOIN "Products" pb ON pb."ProductID" = y."ProductID"
                   GROUP BY pa."ProductName", pb."ProductName" ORDER BY n DESC, a LIMIT 2''')
                .collect { [it.a, it.b, it.n as int] } ==
                [["Island Sausages", "Rustic Granola", 137], ["Rustic Granola", "Island Sausages", 137]]

        where:
        engine << ENGINES
    }

    // --- 6. A WITH STEP JOINED TO ITSELF ------------------------------------------------------------------------

    @Unroll
    def "[#engine] month-before: the 12 months of 2024, each beside the one before; January 189 beside December's 234"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("orders-per-month-and-month-before"))
                .collect { [day(it.Month), it.Orders as int, it["Month before"] == null ? null : it["Month before"] as int] }

        expect:
        rows.size() == 12
        rows.take(3) == [["2024-01-01", 189, 234], ["2024-02-01", 182, 189], ["2024-03-01", 204, 182]]
        (1..11).every { rows[it][2] == rows[it - 1][1] }

        and: "December 2023 had 234 orders"
        (db.firstRow('''SELECT count(*) AS n FROM "Orders" WHERE "OrderDate" >= DATE '2023-12-01' AND "OrderDate" < DATE '2024-01-01\'''').n as int) == 234

        and: "the article: filtered inside the WITH step instead, January has no month before it"
        db.firstRow('''WITH monthly AS (
                         SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
                         FROM "Orders" WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01'
                         GROUP BY "Month")
                       SELECT m."Orders" AS o, p."Orders" AS b FROM monthly m
                       LEFT JOIN monthly p ON p."Month" = m."Month" - INTERVAL '1 month'
                       ORDER BY m."Month" LIMIT 1''').with { [it.o as int, it.b] } == [189, null]

        where:
        engine << ENGINES
    }

    // --- 7. THE TRAILER ----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: the five Employees rows and their ReportsTo; the loop's cards; the grid's 9, 6, 3; the five bars"() {
        // learnsql-series2-30-self-joins-and-hierarchies/intro.tsx draws these (ROWS, the loop cards, PIDS, TOP5).
        given:
        def db = sqlFor(engine)

        expect:
        db.rows('''SELECT "EmployeeID" AS id, "FirstName" || ' ' || "LastName" AS n, "ReportsTo" AS r
                   FROM "Employees" WHERE "EmployeeID" IN (1, 2, 3, 4, 9) ORDER BY 1''')
                .collect { [it.id as int, it.n, it.r == null ? null : it.r as int] } ==
                [[1, "Maya Bauer", null], [2, "Anna Jansen", 1], [3, "Hugo Vargas", 1], [4, "Ravi Keller", 2], [9, "Ines Torres", 3]]
        db.rows('''SELECT "EmployeeID" AS id, "FirstName" || ' ' || "LastName" AS n FROM "Employees" WHERE "EmployeeID" IN (28, 29) ORDER BY 1''')
                .collect { [it.id as int, it.n] } == [[28, "Klara Ivanova"], [29, "Anna Nakamura"]]
        db.rows(script("products-bought-together"))*.Orders.collect { it as int } == [137, 136, 132, 130, 129]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short: order 9760's three lines joined to themselves — 9 lines, 6 with <>, 3 with <"() {
        // learnsql-series2-30-short-self-joins draws "Order Details" twice, as a and b, each with order 9760's three
        // lines (IDS = [22, 28, 30]), then one line for each row its SQL card returns:
        //   FROM "Order Details" a / JOIN "Order Details" b / ON b."OrderID" = a."OrderID" / AND … (LINE_NE, then LINE_LT).
        // Its count reads 9, then 6, then 3: the red lines are a product with itself, the gold twins 22-28 and 28-22,
        // and the three green ones the smaller ID first. Change the order's lines or the card's SQL and this fails.
        given:
        def db = sqlFor(engine)
        def drawn = { String extra ->
            db.rows('''SELECT a."ProductID" AS p, b."ProductID" AS q
                       FROM "Order Details" a
                       JOIN "Order Details" b
                         ON b."OrderID" = a."OrderID" ''' + extra + '''
                       WHERE a."OrderID" = 9760
                       ORDER BY 1, 2''').collect { [it.p as int, it.q as int] }
        }

        expect: "the two cards: order 9760's three lines, products 22, 28 and 30"
        db.rows('''SELECT "ProductID" AS p FROM "Order Details" WHERE "OrderID" = 9760 ORDER BY 1''')*.p.collect { it as int } == [22, 28, 30]

        and: "every row meets every row: 9 lines, three of them a product with itself"
        drawn('') == [[22, 22], [22, 28], [22, 30], [28, 22], [28, 28], [28, 30], [30, 22], [30, 28], [30, 30]]

        and: "<> takes those three away: 6, and every pair is still there twice, 22 with 28 and 28 with 22"
        drawn('AND b."ProductID" <> a."ProductID"') == [[22, 28], [22, 30], [28, 22], [28, 30], [30, 22], [30, 28]]

        and: "< keeps the smaller ID first: 3, each pair once"
        drawn('AND a."ProductID" < b."ProductID"') == [[22, 28], [22, 30], [28, 30]]

        where:
        engine << ENGINES
    }

    // --- 8. THE DATA FACTS, AND WHAT THE KOANS STAND ON --------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Order Details': 25233, 'Products': 80, 'Customers': 120, 'Categories': 8, 'Suppliers': 20,
         'Employees': 29, 'PriceChanges': 255].every { t, n ->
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

        expect: "koan 1: suppliers sharing a country — Italy 3, Switzerland 3, Norway 2, USA 2"
        db.rows('''SELECT "Country" AS c, count(*) AS n FROM "Suppliers" GROUP BY "Country" HAVING count(*) > 1 ORDER BY n DESC, c''')
                .collect { [it.c, it.n as int] } == [["Italy", 3], ["Switzerland", 3], ["Norway", 2], ["USA", 2]]

        and: "koans 2 and 3: Geneva has five customers, Madrid four; every customer has a city"
        (one('''SELECT count(*) FROM "Customers" WHERE "City" = 'Geneva' ''') as int) == 5
        (one('''SELECT count(*) FROM "Customers" WHERE "City" = 'Madrid' ''') as int) == 4
        (one('SELECT count(*) FROM "Customers" WHERE "City" IS NULL') as int) == 0

        and: "the schema box: no city name is shared between two countries"
        (one('SELECT count(*) FROM (SELECT "City" FROM "Customers" GROUP BY "City" HAVING count(DISTINCT "Country") > 1) x') as int) == 0

        and: "koan 4: the ON the wrong way round finds 22 rows"
        (one('''SELECT count(*) FROM "Employees" e JOIN "Employees" m ON e."EmployeeID" = m."ReportsTo"
                WHERE e."HireDate" < m."HireDate"''') as int) == 22

        and: "koans 5 and 6: Beverages are ten drinks at ten different prices; Highland Cider the cheapest, with none cheaper"
        db.firstRow('''SELECT count(*) AS n, count(DISTINCT "UnitPrice") AS p FROM "Products" WHERE "CategoryID" = 1''')
                .with { [it.n as int, it.p as int] } == [10, 10]
        one('''SELECT "ProductName" FROM "Products" WHERE "CategoryID" = 1 ORDER BY "UnitPrice" LIMIT 1''') == "Highland Cider"

        and: "koans 7 and 8: 255 changes of 80 products, every product at least once; each change starts from the price the change before set"
        db.firstRow('SELECT count(*) AS n, count(DISTINCT "ProductID") AS p FROM "PriceChanges"').with { [it.n as int, it.p as int] } == [255, 80]
        (one('''SELECT count(*) FROM "PriceChanges" pc JOIN "PriceChanges" prev
                ON prev."ProductID" = pc."ProductID" AND prev."NewPrice" = pc."OldPrice"
                WHERE prev."ChangedDate" >= pc."ChangedDate"''') as int) == 0
        (one('''SELECT count(*) FROM (SELECT "ProductID", "NewPrice" FROM "PriceChanges" GROUP BY 1, 2 HAVING count(*) > 1) x''') as int) == 0

        and: "koan 7: Meadow Cider changed price five times; without the product, 7 rows"
        (one('''SELECT count(*) FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID"
                WHERE p."ProductName" = 'Meadow Cider' ''') as int) == 5
        (one('''SELECT count(*) FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID"
                LEFT JOIN "PriceChanges" prev ON prev."NewPrice" = pc."OldPrice"
                WHERE p."ProductName" = 'Meadow Cider' ''') as int) == 7

        and: "koan 11: Germany and Spain have nine customers each, and no country has more"
        db.rows('''SELECT "Country" AS c, count(*) AS n FROM "Customers" GROUP BY "Country" ORDER BY n DESC, c LIMIT 3''')
                .collect { [it.c, it.n as int] } == [["Germany", 9], ["Spain", 9], ["France", 8]]

        where:
        engine << ENGINES
    }

    // --- 9. THE KOAN FILE ITSELF, WALKED AS WRITTEN ------------------------------------------------------------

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
        def koans = loader.parseClass(koansSource(), "SelfJoinsAndHierarchiesKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._30.SelfJoinsAndHierarchiesKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: eleven koans, its three names, three predictions, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 11
        titles[0] == "self-join: suppliers in the same country"
        titles[1] == "predict: one city's customers, joined to themselves"
        titles[2] == "each pair once: customers in the same city"
        titles.findAll { it.startsWith("predict:") } == [titles[1], titles[5], titles[7]]
        checkSql(titles[10]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 89   Col : 35") and animFill (ANSWER b."Country" = a."Country") hard-code koan 1's blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[88] == '            JOIN "Suppliers" b ON ___'
        lines[88].indexOf("___") == 34
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/30-self-joins-and-hierarchies/scripts/${name}.sql").text
    }

    /** A date or a timestamp, as its day: both engines print it the same way. */
    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_30/SelfJoinsAndHierarchiesKoans.groovy").text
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

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s230-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "self-join: suppliers in the same country"                          : ['b."Country" = a."Country"'],
            "predict: one city's customers, joined to themselves"               : ["25", "20", "10"],
            "each pair once: customers in the same city"                        : ['a."CustomerID" < b."CustomerID"'],
            "two roles: employees hired before their own manager"               : ['m."EmployeeID" = e."ReportsTo"'],
            "LEFT JOIN: each drink, and how many drinks are cheaper"            : ['c."CategoryID" = p."CategoryID" AND c."UnitPrice" < p."UnitPrice"'],
            "predict: COUNT(*) or COUNT of a column, over all ten drinks"       : ["46", "45"],
            "each price change, beside the one before it"                       : ['prev."ProductID" = pc."ProductID" AND prev."NewPrice" = pc."OldPrice"'],
            "predict: the changes with no change before them"                   : ["80", "175"],
            "one more level: each price change, two changes back"               : ['prev2."ProductID" = prev."ProductID" AND prev2."NewPrice" = prev."OldPrice"'],
            "price rises bigger than the rise before"                           : ['pc."NewPrice" - pc."OldPrice" > prev."NewPrice" - prev."OldPrice"'],
            "write the whole thing: the countries with the most customer pairs" : ['''SELECT a."Country", COUNT(*) AS "Pairs"
            FROM "Customers" a
            JOIN "Customers" b ON b."Country" = a."Country"
            WHERE a."CustomerID" < b."CustomerID"
            GROUP BY a."Country"
            HAVING COUNT(*) > 20
            ORDER BY "Pairs" DESC, a."Country"'''],
    ]

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
