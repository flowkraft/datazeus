package datazeus.learnsql.series3._10

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _10
 * "Recursive CTEs — Walk an Org Chart to the Top".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video's first draft (silent, 2026-12-27)
 * and its trailer put in front of a learner is asserted here; the article, the koans and the Short come after the
 * owner's Studio check and add their own sections then. The lesson's scripts, and the sections that run them:
 *
 *    ravi-nakamura-one-join-per-level, direct-reports-orders       §1 the org chart, and what one join per level gives
 *    everyone-under-maya, people-per-round                         §2 WITH RECURSIVE down from the top, round by round
 *    ravi-nakamura-to-the-top                                      §3 the same walk, up (Series 2 · 30's promise)
 *    title-path-fails, title-path                                  §4 the path of titles, and PostgreSQL's type rule
 *    the-loop-depth-guard, the-loop-union, the-loop-cycle          §5 the loop that never ends, and its guards
 *    above-each-rep, team-sales                                    §6 every manager's whole team's sales, 2024
 *    twelve-months                                                 §7 Series 2 · 10's twelve months, without generate_series
 *
 * §8 asserts the trailer's numbers.
 *
 * ── ONE FORM FOR BOTH ENGINES ────────────────────────────────────────────────────────────────────
 * Every script runs unchanged on both engines, with two exceptions the video says out loud: title-path-fails runs on
 * DuckDB and PostgreSQL refuses it (the type of the anchor's column, §4), and the-loop-cycle uses PostgreSQL's CYCLE
 * clause (14 and later), which DuckDB refuses (§5).
 *
 * ── THE HAND-OVER AND THE PROMISE ─────────────────────────────────────────────────────────────────
 * Series 3 · 05 ends on Mnemosyne's "Next lesson: Recursive CTEs." and Leo's "Good: an org chart, walked all the way to
 * the top."; that lesson has no article yet (its video is a silent draft), so the hand-over is asserted when its article
 * is written. Series 2 · 30's "To go up any number of levels, you need a recursive query, in Series 3." (promises.yaml,
 * other-series) is delivered by §3: the walk up from Ravi Nakamura to the top, the chain 2 · 30 needed five joins for.
 *
 * ── NOTHING HERE CREATES ANYTHING ─────────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class RecursiveCtesSpec extends NorthwindCoGateSpec {

    // --- 1. THE ORG CHART, AND ONE JOIN PER LEVEL ------------------------------------------------------------------

    @Unroll
    def "[#engine] the-org: 29 employees, one top (Maya Bauer, no manager), depths 0 to 5; Klara Ivanova and Anna Nakamura report to each other"() {
        given:
        def db = sqlFor(engine)

        expect:
        (cellsOf(db, 'SELECT COUNT(*) FROM "Employees"')[0] as int) == 29
        norm(rowsOf(db, 'SELECT "EmployeeID", "FirstName" || \' \' || "LastName", "Title" FROM "Employees" WHERE "ReportsTo" IS NULL')) ==
                norm([[1, "Maya Bauer", "Chief Executive Officer"]])
        norm(rowsOf(db, 'SELECT "EmployeeID", "FirstName" || \' \' || "LastName", "ReportsTo" FROM "Employees" WHERE "EmployeeID" IN (28, 29) ORDER BY 1')) ==
                norm([[28, "Klara Ivanova", 29], [29, "Anna Nakamura", 28]])
        // no one reports to someone who is not there
        (cellsOf(db, 'SELECT COUNT(*) FROM "Employees" e LEFT JOIN "Employees" m ON m."EmployeeID" = e."ReportsTo" WHERE e."ReportsTo" IS NOT NULL AND m."EmployeeID" IS NULL')[0] as int) == 0

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] one-join-per-level: Series 2 · 30's five self-joins take Ravi Nakamura to Maya Bauer, one join per level"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("ravi-nakamura-one-join-per-level"))) ==
                norm([["Ravi Nakamura", "Sofia Zeller", "Hugo Silva", "Vera Olsen", "Anna Eriksen", "Maya Bauer"]])
        // the file is Series 2 · 30's, line for line
        script("ravi-nakamura-one-join-per-level") == new File(S230 + "ravi-nakamura-to-the-top.sql").text

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] direct-reports: the 4 people who report to Maya directly took 0 orders in 2024; only the 9 sales reps take orders"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("direct-reports-orders"))) == norm([
                ["Anna Jansen", "Sales Manager", 0], ["Hugo Vargas", "Sales Manager", 0],
                ["Anna Eriksen", "Operations Director", 0], ["Maya Lindqvist", "Finance Director", 0]])
        norm(rowsOf(db, 'SELECT DISTINCT o."EmployeeID", e."Title" FROM "Orders" o JOIN "Employees" e ON e."EmployeeID" = o."EmployeeID" ORDER BY 1')) ==
                norm((4..12).collect { [it, "Sales Representative"] })
        (cellsOf(db, 'SELECT COUNT(*) FROM "Orders" WHERE "EmployeeID" IS NULL')[0] as int) == 0
        (cellsOf(db, YEAR_2024_ORDERS)[0] as int) == 2398

        where:
        engine << ENGINES
    }

    // --- 2. DOWN FROM THE TOP, ROUND BY ROUND -----------------------------------------------------------------------

    @Unroll
    def "[#engine] with-recursive: down from Maya Bauer, 27 people in 6 levels; the two who report to each other are not in it"() {
        given:
        def db = sqlFor(engine)
        def rows = norm(rowsOf(db, script("everyone-under-maya")))

        expect:
        rows.size() == 27
        rows.take(7) == norm([[0, "Maya Bauer"], [1, "Anna Jansen"], [1, "Hugo Vargas"], [1, "Anna Eriksen"], [1, "Maya Lindqvist"],
                              [2, "Ravi Keller"], [2, "Sven Keller"]])
        rows.takeRight(3) == norm([[5, "Ravi Nakamura"], [5, "Paula Andersen"], [5, "Olga Nakamura"]])
        !rows.any { it[1] in ["Klara Ivanova", "Anna Nakamura"] }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] how-it-runs: each round adds the people who report to the last round's: 1, 4, 12, 5, 2, 3, then none"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("people-per-round"))) == norm([[0, 1], [1, 4], [2, 12], [3, 5], [4, 2], [5, 3]])
        // the round after the last adds nobody: no one reports to the three warehouse operatives at depth 5
        (cellsOf(db, 'SELECT COUNT(*) FROM "Employees" WHERE "ReportsTo" IN (25, 26, 27)')[0] as int) == 0
        // round 2's twelve: the 9 sales reps and three managers of operations and finance
        norm(rowsOf(db, 'SELECT "EmployeeID" FROM "Employees" WHERE "ReportsTo" IN (2, 3, 13, 14) ORDER BY 1')) ==
                norm([4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 16, 17].collect { [it] })

        where:
        engine << ENGINES
    }

    // --- 3. THE SAME WALK, UP ---------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] up-the-chain: from Ravi Nakamura to the top in 5 steps, the join turned round, with no level counted in advance"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("ravi-nakamura-to-the-top"))) == norm([
                [0, "Ravi Nakamura", "Warehouse Operative"], [1, "Sofia Zeller", "Team Leader, Picking"],
                [2, "Hugo Silva", "Shift Supervisor"], [3, "Vera Olsen", "Warehouse Manager"],
                [4, "Anna Eriksen", "Operations Director"], [5, "Maya Bauer", "Chief Executive Officer"]])

        where:
        engine << ENGINES
    }

    // --- 4. THE PATH OF TITLES, AND POSTGRESQL'S TYPE RULE ----------------------------------------------------------

    def "[postgres] the-path-fails: the anchor's Title is VARCHAR(30) and the path grows: PostgreSQL refuses the query, with its hint"() {
        when:
        String m = refusal(sqlFor("postgres"), script("title-path-fails"))

        then:
        m.contains('recursive query "org" column 2 has type character varying(30) in non-recursive term but type character varying overall')
        m.contains("Cast the output of the non-recursive term to the correct type.")
    }

    def "[postgres] the-cast: a longer VARCHAR(200) is refused too; only the type itself, VARCHAR, is accepted"() {
        when:
        String m = refusal(sqlFor("postgres"), script("title-path").replace('CAST("Title" AS VARCHAR)', 'CAST("Title" AS VARCHAR(200))'))

        then:
        m.contains("has type character varying(200) in non-recursive term but type character varying overall")
        refusal(sqlFor("postgres"), script("title-path")) == null
    }

    def "[duckdb] the-path-fails: DuckDB runs the query without the CAST, and gives the same 27 paths"() {
        expect:
        norm(rowsOf(sqlFor("duckdb"), script("title-path-fails"))) == norm(rowsOf(sqlFor("duckdb"), script("title-path")))
    }

    @Unroll
    def "[#engine] the-cast: 27 paths of titles, in the order of the tree; the longest is 6 titles"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("title-path")))

        expect:
        rows.size() == 27
        rows.take(6) == norm(PATHS_FIRST_6.collect { [it] })
        rows.collect { it[0].count(" > ") + 1 }.max() == 6
        rows.count { it[0] == "Chief Executive Officer > Sales Manager > Sales Representative" } == 9

        where:
        engine << ENGINES
    }

    // --- 5. THE LOOP, AND ITS GUARDS --------------------------------------------------------------------------------

    def "[postgres] the-loop: without a guard the walk up from Klara Ivanova never ends: the first 100 rows go Klara, Anna, Klara, ..."() {
        given:
        // PostgreSQL reads a recursive query only as far as the outer query asks; DuckDB would run on forever, so only here
        String unguarded = script("the-loop-depth-guard").replace('  WHERE c."Steps" < 5\n', '').replace('ORDER BY "Steps";', 'LIMIT 100;')

        expect:
        !unguarded.contains("< 5")
        rowsOf(sqlFor("postgres"), unguarded).collect { it[1] } == (0..<100).collect { it % 2 == 0 ? "Klara Ivanova" : "Anna Nakamura" }
    }

    @Unroll
    def "[#engine] the-loop: the depth guard stops it after 6 rows (steps 0 to 5); UNION stops when a whole row repeats: 2 rows"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("the-loop-depth-guard"))) == norm((0..5).collect { [it, it % 2 == 0 ? "Klara Ivanova" : "Anna Nakamura"] })
        norm(rowsOf(db, script("the-loop-union")).sort { it[0] }) == norm([["Anna Nakamura"], ["Klara Ivanova"]])

        where:
        engine << ENGINES
    }

    def "[postgres] the-loop: a Steps column defeats UNION: no two rows repeat, so UNION alone never stops (100 rows asked, 100 given)"() {
        given:
        String withSteps = script("the-loop-depth-guard").replace('  WHERE c."Steps" < 5\n', '').replace("  UNION ALL\n", "  UNION\n")
                .replace('ORDER BY "Steps";', 'LIMIT 100;')

        expect:
        withSteps.contains("  UNION\n") && !withSteps.contains("< 5")
        rowsOf(sqlFor("postgres"), withSteps).size() == 100
    }

    def "[postgres] the-guards: CYCLE marks the row that closes the loop and stops there: 3 rows, the last one Loop = true"() {
        expect:
        norm(rowsOf(sqlFor("postgres"), script("the-loop-cycle"))) ==
                norm([["Klara Ivanova", false], ["Anna Nakamura", false], ["Klara Ivanova", true]])
    }

    def "[duckdb] the-guards: DuckDB has no CYCLE clause"() {
        expect:
        refusal(sqlFor("duckdb"), script("the-loop-cycle")) != null
    }

    // --- 6. EVERY MANAGER'S WHOLE TEAM'S SALES ----------------------------------------------------------------------

    @Unroll
    def "[#engine] above-each-rep: walking up from the 9 people who take orders gives 18 pairs: each rep's sales manager, and Maya Bauer"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("above-each-rep")))

        expect:
        rows.size() == 18
        rows.take(4) == norm([[4, 1], [4, 2], [5, 1], [5, 2]])
        rows.collect { it[1] }.unique().sort() == [1, 2, 3].collect { plain(it) }
        rows.findAll { it[1] == plain(2) }.collect { it[0] } == (4..8).collect { plain(it) }
        rows.findAll { it[1] == plain(3) }.collect { it[0] } == (9..12).collect { plain(it) }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] team-sales: 2024, each line rounded to the cent: Maya Bauer 9 reps 3628573.80 = Anna Jansen 1819770.35 + Hugo Vargas 1808803.45"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("team-sales"))) == norm(TEAM_SALES)
        new BigDecimal("1819770.35") + new BigDecimal("1808803.45") == new BigDecimal("3628573.80")
        // the reps' own 2024 sales, which the managers' totals add up
        norm(rowsOf(db, REP_SALES_2024)) == norm(REPS_2024)
        REPS_2024.findAll { it[0] in 4..8 }.sum { it[1] as BigDecimal } == new BigDecimal("1819770.35")
        REPS_2024.findAll { it[0] in 9..12 }.sum { it[1] as BigDecimal } == new BigDecimal("1808803.45")

        where:
        engine << ENGINES
    }

    // --- 7. THE TWELVE MONTHS, WITHOUT generate_series --------------------------------------------------------------

    @Unroll
    def "[#engine] which-databases: without generate_series, the same walk makes Series 2 · 10's twelve months of 2024: January, then one more per round"() {
        expect:
        rowsOf(sqlFor(engine), script("twelve-months")).collect { it[0].toString().take(10) } ==
                (1..12).collect { String.format("2024-%02d-01", it) }

        where:
        engine << ENGINES
    }

    // --- 8. THE TRAILER ---------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: rounds of 1, 4, 12, 5, 2, 3 people; Klara and Anna until a guard; 3628573.80 rolled up to Maya Bauer"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("people-per-round"))).collect { it[1] } == [1, 4, 12, 5, 2, 3].collect { plain(it) }
        norm(rowsOf(db, script("the-loop-depth-guard"))).size() == 6
        plain(norm(rowsOf(db, script("team-sales")))[0][2]) == plain(new BigDecimal("3628573.80"))

        where:
        engine << ENGINES
    }

    // --- DATA -------------------------------------------------------------------------------------------------------

    private static final List<String> PATHS_FIRST_6 = [
            "Chief Executive Officer",
            "Chief Executive Officer > Finance Director",
            "Chief Executive Officer > Finance Director > Accounts Manager",
            "Chief Executive Officer > Finance Director > Accounts Manager > Accounts Assistant",
            "Chief Executive Officer > Finance Director > Accounts Manager > Credit Controller",
            "Chief Executive Officer > Operations Director"]

    private static final List<List> TEAM_SALES = [
            ["Maya Bauer", 9, new BigDecimal("3628573.80")],
            ["Anna Jansen", 5, new BigDecimal("1819770.35")],
            ["Hugo Vargas", 4, new BigDecimal("1808803.45")]]

    private static final List<List> REPS_2024 = [
            [4, new BigDecimal("556882.30")], [5, new BigDecimal("105686.22")], [6, new BigDecimal("281206.95")],
            [7, new BigDecimal("515084.96")], [8, new BigDecimal("360909.92")], [9, new BigDecimal("396500.29")],
            [10, new BigDecimal("268881.36")], [11, new BigDecimal("551887.80")], [12, new BigDecimal("591534.00")]]

    private static final String REP_SALES_2024 = '''SELECT o."EmployeeID", SUM(ROUND(d."UnitPrice" * d."Quantity" * (1 - d."Discount"), 2))
FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
GROUP BY o."EmployeeID" ORDER BY 1'''

    private static final String YEAR_2024_ORDERS =
            "SELECT COUNT(*) FROM \"Orders\" WHERE \"OrderDate\" >= DATE '2024-01-01' AND \"OrderDate\" < DATE '2025-01-01'"

    // --- HELPERS ----------------------------------------------------------------------------------------------------

    private static final String DIR = "../courses/learnsql/series3-advanced/10-recursive-ctes/scripts/"
    private static final String S230 = "../courses/learnsql/series2-intermediate/30-self-joins-and-hierarchies/scripts/"

    private static String script(String name) { new File(DIR + name + ".sql").text }

    /** The engine's error message when it refuses the query, null when it runs it. */
    private static String refusal(Sql db, String q) {
        try { db.rows(q); null } catch (SQLException e) { e.message }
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

    /** Numbers by value (DuckDB's BIGINT count and PostgreSQL's NUMERIC sum compare as numbers), anything else by its text. */
    private static Object plain(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        v.toString()
    }
}
