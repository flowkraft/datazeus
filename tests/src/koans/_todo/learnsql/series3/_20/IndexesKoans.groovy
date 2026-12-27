package datazeus.learnsql.series3._20

import datazeus._internal.KoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 3 · 20
 * ╚══════════════════════════════════════════════════════════════════════╝
 *
 * Indexes — Making a Query Faster, and What an Index Costs
 *
 * TODO — NOT A KOAN YET. Lives under src/koans/_todo/, which maven does not compile and zeus
 * does not see, so it cannot mislead anyone into thinking the exercise exists. MOVE IT into
 * src/koans/groovy/datazeus/learnsql/series3/_20/ when it is real.
 *
 *     zeus.bat koans learnsql series3 _20     (Windows)
 *     ./zeus.sh koans learnsql series3 _20    (macOS/Linux)
 *
 * ── READ THESE FIRST ────────────────────────────────────────────────────
 *   KoanBase                                  shouldReturn, the ___ blank, the dataset
 *   learnsql/series1/_10/WhereFilteringKoans   the worked example: twelve koans, one per idea
 *
 * ── THE RULES ───────────────────────────────────────────────────────────
 *  1. THE BLANK GOES INSIDE THE SQL. The learner WRITES THE QUERY; the koan checks the
 *     RESULT. You learn SQL by writing queries, not by typing in a number.
 *  2. ONE KOAN PER IDEA IN THE LESSON, IN THE LESSON'S ORDER. The koans are a parallel set of
 *     drills, not a blanked copy of the gate in src/verify.
 *  3. PREDICT FIRST. Word each koan so the reader can say the answer out loud before running
 *     it — that is the skill, and the hint shows returned-vs-expected so they fix the SQL
 *     rather than guess a number.
 *  4. END WITH A WHOLE-QUERY KOAN. A row-set expectation is fake-resistant in a way a single
 *     count is not.
 *
 * ── WHY THIS EPISODE, SPECIFICALLY ──────────────────────────────────────
 * GOAL: make a specific slow query fast, and know what it costs.
 * SQL: CREATE INDEX, composite indexes and column order, covering indexes, why an index is not
 * used, and the write cost.
 * seed: bulk. BOUNDARY: Data Modeling Series 2 · 40 owns indexing as a DESIGN decision made
 * before the query exists; this is the mechanics on a query that already exists.
 *
 * ── PLACE IN THE SERIES ─────────────────────────────────────────────────
 * LEVEL ●●● of ●●●●. BUILDS ON: Series 3 · 15 (Company L: primary keys only), 3 · 18 (the
 * plan shows whether an index is used). SETS UP: Series 3 · 22, 3 · 25, 3 · 27, 3 · 30. DATA: seed: bulk, which is not built yet (see curriculum.yaml).
 */
@Stepwise // walk the koans in order — once one fails, the rest wait
class IndexesKoans extends KoanBase {

    // TODO: koans, one per idea in the lesson, in the same order.
    //
    //   fragment koan — the lesson is the one blanked token
    //     def "keep only the German customers"() {
    //         expect:
    //         shouldReturn 11, '''
    //             SELECT count(*) FROM "Customers" WHERE "Country" = ___
    //         '''
    //     }
    //
    //   whole-query koan — write all of it; a row set cannot be guessed
    //     def "the five cheapest products, with their prices"() {
    //         expect:
    //         shouldReturn([["Geitost", 2.5000], /* … */], '''
    //             ___
    //         ''')
    //     }
}
