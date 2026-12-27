// Opens the engine connection the same way for every bench step (load, run, record, files) and returns a groovy.sql.Sql.
// bench.sh passes the engine through BENCH_* environment variables. The password, when the engine has one, is the
// mounted file /run/secrets/bench-password: read here, never printed, never saved.
// An in-runner engine (DuckDB) gets its memory_limit and threads from the engine's --mem and --cpus (it would count
// the host's memory and CPUs, not the container's limits: 48 threads on a 4-CPU quota make every timing noisy),
// then its settings-<config>.sql.
import groovy.sql.Sql

Map<String, String> e = System.getenv()
Properties props = new Properties()
if (e.BENCH_DB_USER) props.user = e.BENCH_DB_USER
File secret = new File('/run/secrets/bench-password')
if (secret.exists()) props.password = secret.text.trim()
// BENCH_URL, when the calling script sets it, replaces the engine's usual URL (files.groovy: a database of its own).
String url = binding.variables.BENCH_URL ?: e.BENCH_JDBC_URL
Sql db = new Sql(java.sql.DriverManager.getConnection(url, props))
if (e.BENCH_VENDOR == 'DUCKDB' && e.BENCH_MEM_MB) {
    db.execute("SET memory_limit = '${e.BENCH_MEM_MB as int}MB'".toString())
    db.execute("SET threads = ${(e.BENCH_CPUS ?: '1') as int}".toString())
}
File profile = new File("/bench/engines/${e.BENCH_ENGINE}/settings-${e.BENCH_CONFIG ?: 'vanilla'}.sql")
if (profile.exists()) {
    int cpus = (e.BENCH_CPUS ?: '1') as int, mem = (e.BENCH_MEM_MB ?: '0') as int
    Map<String, String> fill = [cpus: "${cpus}", cpus_half: "${Math.max(1, cpus.intdiv(2))}", mem_mb: "${mem}",
                                mem_mb_25: "${mem.intdiv(4)}", mem_mb_75: "${(mem * 3).intdiv(4)}"].collectEntries { k, v -> [k, v.toString()] }
    profile.text.replaceAll(/(?m)--.*$/, '').split(';').collect { it.trim() }.findAll().each { String stmt ->
        String filled = stmt
        fill.each { k, v -> filled = filled.replace("{${k}}".toString(), v) }
        db.execute(filled)
    }
}
db
