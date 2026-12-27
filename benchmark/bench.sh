#!/usr/bin/env bash
# bench.sh - our own database benchmark, on DataZeus's business data (Northwind Company and its bench schema).
# One command: start pinned engines with equal limits, load a scale with the DataZeus generator scripts (or from the
# files bench.sh export makes once, for engines the scripts don't speak), run a use case over a matrix of settings,
# keep one record per run. Anything long can go on in a tmux session (--detach).
# Run `bench.sh help`. These also work as environment variables, or in benchmark/local.env (not in git):
#   BENCH_RESULTS       results, load records and logs      (default: benchmark/results)
#   BENCH_DATA          exports                              (default: benchmark/exports)
#   BENCH_STATE         passwords, engine limits, jobs       (default: benchmark/.state)
#   BENCH_SCRIPTS       the DataZeus generator scripts       (default: datasets/scripts beside this folder)
#   BENCH_RUNNER_IMAGE  the image whose JVM and JDBC drivers run every step (default: flowkraft/datapallas-server:16.8.0)
#   BENCH_BUSY_LOAD     a 1-minute load average above which a run is flagged busy (default: half the host's threads)
set -euo pipefail

HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
if [ -f "$HERE/local.env" ]; then . "$HERE/local.env"; fi
BENCH_RESULTS=${BENCH_RESULTS:-$HERE/results}
BENCH_DATA=${BENCH_DATA:-$HERE/exports}
BENCH_STATE=${BENCH_STATE:-$HERE/.state}
BENCH_SCRIPTS=${BENCH_SCRIPTS:-$(cd "$HERE/.." && pwd)/datasets/scripts}
BENCH_RUNNER_IMAGE=${BENCH_RUNNER_IMAGE:-flowkraft/datapallas-server:16.8.0}
NET=bench-net
# Every setting a run records, with the value it has when the matrix does not vary it.
DEFAULTS="indexes=pk index_when=after durability=strict config=vanilla sql=portable cache=cold keys=uniform users=1"
# Settings that act on the engine, so every use case takes them.
ENGINE_KEYS="config cache"

die() { echo "bench.sh: $*" >&2; exit 1; }
say() { echo "$(date -u +%H:%M:%S) $*"; }
utc() { date -u +%Y-%m-%dT%H:%M:%S.%3NZ; }
name_ok() { [[ $1 =~ ^[A-Za-z0-9][A-Za-z0-9_.-]*$ ]]; }
prop() { printf '%s=%s\n' "$2" "${3//\\/\\\\}" >> "$1"; }   # one line of a Java properties file

usage() {
cat <<'EOF'
bench.sh - our own database benchmark on DataZeus's business data

  bench.sh engines | usecases                 list what exists
  bench.sh up     --engine postgres [--cpus 4] [--mem 8g] [--numa auto|none|N] [--config vanilla|tuned]
  bench.sh export --scale S [--with dw,changes,bench] [--heap 2g]
                                              DuckDB's schemas of that scale to Parquet + manifest.json, a folder
                                              per schema in the exports (BENCH_DATA): made once, loaded anywhere
  bench.sh load   --engine postgres,duckdb --scale S [--with dw,changes,bench] [--fresh] [--from-files] [--heap 2g]
  bench.sh run    --engine postgres,duckdb --usecase <name> --scale S [--study <name>] [--rounds 3]
                  [--set key=v1,v2 ...] [--users 1,8] [--rate 500] [--keys uniform,zipfian,latest]
                  [--cache cold,warm,os-cold] [--repeat 5 --max-repeat 100 --cv 2 --max-seconds 300]
                  [--duration 60 --warmup 10]
                  [--seed 1] [--heap 2g]
  bench.sh report --study <name> [--format ascii|csv|md]
                                              a study's runs as tables: median, min..max, CV, n, bars, and whether
                                              a difference is bigger than the spread
  bench.sh status                             engines, detached jobs, runners, volumes
  bench.sh down   [--engine postgres]         stop and remove the engine containers (volumes stay); without
                                              --engine, all of them and the network bench-net
  Any command: --dry-run prints what it would do and does nothing; --detach [--session name] goes on in a
  tmux session and prints its name and log (bench.sh status shows it).

  up      the engine's limits (--cpus, --mem, --numa) are kept and used by load and run; NUMA: the engine on one
          node, the client on another (auto: the last node for the engine). In-runner engines (DuckDB) give the
          limits to the runner, and the record says the client shares them.
  load    installs Company at the scale, then dw, changes and bench as asked, with the generator scripts, skips a
          schema that is already installed, and checks what it installed with academy-verify. --fresh rebuilds
          every schema of that scale. One record per load: <results>/loads/<id>/load.json and loads.jsonl.
          --from-files (always, for an engine whose engine.conf says LOAD=files) loads the export instead: the
          tables made from the manifest and engines/<engine>/files.conf, bulk-loaded the engine's own way, keys
          added, then every table's checksum recomputed on the engine against the loaded _dataset_info.
  export  reads DuckDB's file of that scale, read-only (load it first); every table sorted by its key, so the files
          stay the same from one export to the next; _dataset_info goes with them, so every load can be checked.
  run     the matrix is every combination of --engine, --scale and each --set (and --users, --rate, --keys,
          --cache); the whole matrix runs --rounds times, interleaved (A B A B, not A A B B). One record per run:
          <results>/<study>/<run id>/run.json and one line in <results>/<study>/runs.jsonl. A setting an engine
          cannot do is skipped for that engine and recorded, never faked. --repeat/--max-repeat/--cv are the warm
          repeats inside one run: at least --repeat, then until the coefficient of variation of the fastest 80% is
          at or under --cv percent, at most --max-repeat or --max-seconds of repeats. The first engine of --engine
          is the reference: every other engine's answers must match its answers.
  report  reads <results>/<study>/runs.jsonl. Queries: one row per query, engine and setting; with one round the
          spread is the warm repeats' (n like 12w), with --rounds 2 or more the rounds' medians (n like 3r), which
          is the spread that counts. Mixes: goodput per cell. ">spread": the row's min..max does not overlap the
          best row's; "~spread": it does (not a real difference); "1 value": no spread to judge (use --rounds 3).
          Pairs (SAME_AS, APPROX_OF) side by side. Invalid and skipped runs are listed apart, never charted.
  settings  indexes (none, pk, full or a named set), index_when (before|after the load), durability
          (strict|relaxed), config (vanilla|tuned), sql (portable|vendor); defaults: indexes=pk index_when=after
          durability=strict config=vanilla sql=portable cache=cold keys=uniform users=1
EOF
}

# ---- engines, use cases, limits -------------------------------------------------------------------------------
engine_names() { local f; for f in "$HERE"/engines/*/engine.conf; do if [ -f "$f" ]; then basename "$(dirname "$f")"; fi; done; }
engine_conf() {
    if ! name_ok "$1" || [ ! -f "$HERE/engines/$1/engine.conf" ]; then die "no engine '$1' (bench.sh engines lists them)"; fi
    DESCRIPTION= KIND= IMAGE= VENDOR= JDBC_URL= DB_USER= DOCKER_ENV= DOCKER_ARGS= VOLUME= VOLUME_PATH= SERVER_CMD=
    SETTING_ARG_PREFIX= READY_CMD= VERSION_SQL= SETTINGS_SQL= PLAN_PREFIX= COLD= UNSUPPORTED= LOAD=
    STATS_SQL= RELAXED_SQL= RETRY_SQLSTATES= RETRY_MESSAGE= DROP_SCHEMA_SQL=
    . "$HERE/engines/$1/engine.conf"
}
usecase_names() { local f; for f in "$HERE"/usecases/*/usecase.conf; do if [ -f "$f" ]; then basename "$(dirname "$f")"; fi; done; }
usecase_conf() {
    if ! name_ok "$1" || [ ! -f "$HERE/usecases/$1/usecase.conf" ]; then die "no use case '$1' (bench.sh usecases lists them)"; fi
    DESCRIPTION= KIND= SCHEMAS= SWITCHES=
    . "$HERE/usecases/$1/usecase.conf"
}
limits_read() {   # L_CPUS L_MEM L_NUMA: as bench.sh up set them, else the defaults
    L_CPUS=4 L_MEM=8g L_NUMA=auto
    if [ -f "$BENCH_STATE/engines/$1.env" ]; then . "$BENCH_STATE/engines/$1.env"; fi
}
mem_mb() {
    local v=${1,,}
    [[ $v =~ ^[0-9]+[gm]$ ]] || die "memory is a number with g or m, like 8g (got '$1')"
    if [[ $v == *g ]]; then echo $(( ${v%g} * 1024 )); else echo "${v%m}"; fi
}
cpu_list() {   # "18-23,42-47" -> one CPU number per line
    local part
    for part in ${1//,/ }; do if [[ $part == *-* ]]; then seq "${part%-*}" "${part#*-}"; else echo "$part"; fi; done
}
# pin <numa setting>: the engine gets --cpus CPUs of its own (ENG_CPUSET, physical cores first as the node lists them)
# on one NUMA node (ENG_NODE), the client another node (RUN_CPUSET, RUN_NODE). A set of whole CPUs rather than a
# --cpus quota: a quota spread over a node throttles in bursts and makes short timings bimodal. "" = not pinned
# (--numa none, or a machine with too few CPUs): then the engine gets a --cpus quota instead.
pin() {
    local n all; n=$(ls -d /sys/devices/system/node/node[0-9]* 2>/dev/null | wc -l)
    ENG_NODE= RUN_NODE= ENG_CPUSET= RUN_CPUSET=
    if [ "$1" = none ]; then return 0; fi
    if [ "$n" -lt 2 ]; then
        mapfile -t all < <(cpu_list "$(cat /sys/devices/system/cpu/online)")
        if [ "$L_CPUS" -ge "${#all[@]}" ]; then return 0; fi
        ENG_CPUSET=$(IFS=,; echo "${all[*]:0:$L_CPUS}"); RUN_CPUSET=$(IFS=,; echo "${all[*]:$L_CPUS}")
        return 0
    fi
    if [ "$1" = auto ]; then ENG_NODE=$((n - 1)); else ENG_NODE=$1; fi
    if ! [[ $ENG_NODE =~ ^[0-9]+$ ]] || [ "$ENG_NODE" -ge "$n" ]; then die "--numa takes auto, none or a node 0..$((n - 1))"; fi
    RUN_NODE=$(( (ENG_NODE + n - 1) % n ))
    mapfile -t all < <(cpu_list "$(cat "/sys/devices/system/node/node$ENG_NODE/cpulist")")
    [ "$L_CPUS" -le "${#all[@]}" ] || die "--cpus $L_CPUS is more than NUMA node $ENG_NODE has (${#all[@]}): fewer CPUs, or --numa none"
    ENG_CPUSET=$(IFS=,; echo "${all[*]:0:$L_CPUS}")
    RUN_CPUSET=$(cat "/sys/devices/system/node/node$RUN_NODE/cpulist")
}
eng_cpu_args() {   # CPU_ARGS: the engine's CPUs for docker run
    if [ -n "$ENG_CPUSET" ]; then CPU_ARGS=(--cpuset-cpus "$ENG_CPUSET"); else CPU_ARGS=(--cpus "$L_CPUS"); fi
    if [ -n "$ENG_NODE" ]; then CPU_ARGS+=(--cpuset-mems "$ENG_NODE"); fi
}
fill() {   # fills {cpus} {cpus_half} {mem_mb} {mem_mb_25} {mem_mb_75} in one settings line
    local m s=$1 half=$(( L_CPUS / 2 > 0 ? L_CPUS / 2 : 1 )); m=$(mem_mb "$L_MEM")
    s=${s//\{cpus\}/$L_CPUS}; s=${s//\{cpus_half\}/$half}; s=${s//\{mem_mb\}/$m}
    s=${s//\{mem_mb_25\}/$((m / 4))}; s=${s//\{mem_mb_75\}/$((m * 3 / 4))}
    printf '%s' "$s"
}
password_file() {   # made once per engine; mounted into containers, never printed, never in results
    local d="$BENCH_STATE/secrets" f="$BENCH_STATE/secrets/$1.password"
    if [ ! -f "$f" ]; then
        mkdir -p "$d"; chmod 700 "$d"
        # 644 inside a 700 folder: the database image reads it after switching to its own user
        (umask 022; head -c 18 /dev/urandom | base64 | tr -d '/+=\n' > "$f")
    fi
    printf '%s' "$f"
}
image_meta() {   # "<image id> <repo digest>" of a local image
    docker image inspect -f '{{.Id}} {{if .RepoDigests}}{{index .RepoDigests 0}}{{else}}none{{end}}' "$1" 2>/dev/null || echo "missing none"
}
current_config() { docker inspect -f '{{index .Config.Labels "bench.config"}}' "bench-$1" 2>/dev/null || echo vanilla; }

# ---- starting and stopping ------------------------------------------------------------------------------------
wait_ready() {
    local i
    for i in $(seq 1 120); do
        if docker exec "bench-$1" $READY_CMD >/dev/null 2>&1; then return 0; fi
        sleep 1
    done
    die "bench-$1 is not ready after 120 s (docker logs bench-$1)"
}
ensure_up() {   # ensure_up <engine> <config>: runs with this config and its limits; recreated when they differ
    local e=$1 config=$2
    engine_conf "$e"; limits_read "$e"; pin "$L_NUMA"
    if [ ! -f "$HERE/engines/$e/settings-$config.conf" ] && [ ! -f "$HERE/engines/$e/settings-$config.sql" ]; then die "$e has no config '$config'"; fi
    docker network inspect $NET >/dev/null 2>&1 || docker network create $NET >/dev/null
    if [ "$KIND" = in-runner ]; then docker volume create "$VOLUME" >/dev/null; return 0; fi
    local spec="$IMAGE|$config|$L_CPUS|$L_MEM|${ENG_CPUSET:-quota}|${ENG_NODE:-any}" now
    now=$(docker inspect -f '{{.State.Running}}|{{index .Config.Labels "bench.spec"}}' "bench-$e" 2>/dev/null || true)
    if [ "$now" = "true|$spec" ]; then return 0; fi
    if [ -n "$now" ]; then say "bench-$e runs with other settings: recreated (volume $VOLUME stays)"; docker rm -f "bench-$e" >/dev/null; fi
    local args=() envs=() mounts=(-v "$VOLUME:$VOLUME_PATH") line kv
    if [ -f "$HERE/engines/$e/settings-$config.conf" ]; then
        while read -r line || [ -n "$line" ]; do
            line=${line%%#*}; line=${line// /}
            if [ -n "$line" ]; then args+=(${SETTING_ARG_PREFIX:+"$SETTING_ARG_PREFIX"} "$(fill "$line")"); fi
        done < "$HERE/engines/$e/settings-$config.conf"
    fi
    for kv in $DOCKER_ENV; do envs+=(-e "$kv"); done
    if [ -n "$DB_USER" ]; then mounts+=(-v "$(password_file "$e"):/run/secrets/bench-password:ro"); fi
    say "starting bench-$e: $IMAGE, config $config, cpus $L_CPUS (${ENG_CPUSET:-a quota}), mem $L_MEM, NUMA node ${ENG_NODE:-not pinned}"
    eng_cpu_args
    docker run -d --name "bench-$e" --network $NET --label "bench.spec=$spec" --label "bench.config=$config" \
        "${CPU_ARGS[@]}" --memory "$L_MEM" --memory-swap "$L_MEM" \
        $DOCKER_ARGS "${envs[@]}" "${mounts[@]}" "$IMAGE" $SERVER_CMD "${args[@]}" >/dev/null
    wait_ready "$e"
}
# One JVM in the runner image. runner <engine> <dir mounted as /out> <heap> <measured|light> <script> [args...]
# measured: an in-runner engine gets the engine's limits (the client shares them); otherwise the client's NUMA node.
runner() {
    local e=$1 out=$2 heap=$3 how=$4; shift 4
    local lim=() mounts=(-v "$HERE:/bench:ro" -v "$BENCH_SCRIPTS:/scripts:ro" -v "$out:/out" -v bench-runner-tmp:/tmp) memmb=""
    if [ "$KIND" = in-runner ]; then
        memmb=$(mem_mb "$L_MEM")
        mounts+=(-v "$VOLUME:$VOLUME_PATH")
        if [ "$how" = measured ]; then
            eng_cpu_args; lim=("${CPU_ARGS[@]}" --memory "$(( memmb + $(mem_mb "$heap") + 512 ))m")
        fi
    fi
    if [ ${#lim[@]} -eq 0 ]; then lim=(${RUN_CPUSET:+--cpuset-cpus "$RUN_CPUSET"} ${RUN_NODE:+--cpuset-mems "$RUN_NODE"}); fi
    if [ -n "$DB_USER" ]; then mounts+=(-v "$(password_file "$e"):/run/secrets/bench-password:ro"); fi
    if [ -n "${FILES_RO:-}" ]; then mounts+=(-v "$FILES_RO:/files:ro"); fi   # the exports, for a load from files
    docker run --rm --name "bench-runner-$$-$RANDOM" --user root --network $NET "${lim[@]}" "${mounts[@]}" \
        -e BENCH_ENGINE="$e" -e BENCH_VENDOR="$VENDOR" -e BENCH_JDBC_URL="${JDBC_URL//\{scale\}/${SCALE,,}}" -e BENCH_DB_USER="$DB_USER" \
        -e BENCH_SCALE="$SCALE" -e BENCH_CONFIG="$CONFIG_NOW" -e BENCH_CPUS="$L_CPUS" -e BENCH_MEM_MB="$memmb" -e BENCH_HEAP="$heap" \
        -e BENCH_VERSION_SQL="$VERSION_SQL" -e BENCH_SETTINGS_SQL="$SETTINGS_SQL" -e BENCH_PLAN_PREFIX="$PLAN_PREFIX" \
        -e BENCH_STATS_SQL="$STATS_SQL" -e BENCH_RELAXED_SQL="$RELAXED_SQL" -e BENCH_RETRY_SQLSTATES="$RETRY_SQLSTATES" -e BENCH_RETRY_MESSAGE="$RETRY_MESSAGE" \
        -e BENCH_DROP_SCHEMA_SQL="$DROP_SCHEMA_SQL" \
        --entrypoint java "$BENCH_RUNNER_IMAGE" "-Xmx$heap" -Dlog4j2.configurationFile=/bench/lib/log4j2.xml \
        -cp '/app/lib/burst/*' groovy.ui.GroovyMain "$@"
}
host_snapshot() {   # host_snapshot <properties file> <before|after>: load average and the five busiest containers
    local top
    top=$(timeout 30 docker stats --no-stream --format '{{.Name}} {{.CPUPerc}}' 2>/dev/null | sort -k2 -rn | head -5 | paste -sd, -) || true
    prop "$1" "host_$2_loadavg" "$(cut -d' ' -f1-3 /proc/loadavg)"
    prop "$1" "host_$2_top" "$top"
}

# ---- commands -------------------------------------------------------------------------------------------------
cmd_engines() {
    local e; printf '%-12s %-10s %s\n' ENGINE KIND DESCRIPTION
    for e in $(engine_names); do engine_conf "$e"; printf '%-12s %-10s %s\n' "$e" "$KIND" "$DESCRIPTION"; done
}
cmd_usecases() {
    local u; printf '%-20s %-8s %-22s %s\n' USECASE KIND SCHEMAS DESCRIPTION
    for u in $(usecase_names); do usecase_conf "$u"; printf '%-20s %-8s %-22s %s\n' "$u" "$KIND" "$SCHEMAS" "$DESCRIPTION"; done
}
cmd_up() {
    [ -n "$ENGINES" ] || die "up needs --engine"
    local e
    for e in ${ENGINES//,/ }; do
        engine_conf "$e"; limits_read "$e"
        if [ -n "$CPUS" ]; then L_CPUS=$CPUS; fi
        if [ -n "$MEM" ]; then L_MEM=$MEM; fi
        if [ -n "$NUMA" ]; then L_NUMA=$NUMA; fi
        [[ $L_CPUS =~ ^[1-9][0-9]*$ ]] || die "--cpus is a whole number"
        mem_mb "$L_MEM" >/dev/null; pin "$L_NUMA"
        if [ "$DRY" = 1 ]; then
            echo "up $e ($KIND): ${IMAGE:-in the runner}, config ${CONFIG:-vanilla}, cpus $L_CPUS (${ENG_CPUSET:-a quota}), mem $L_MEM, engine NUMA node ${ENG_NODE:-not pinned}, client ${RUN_CPUSET:-not pinned}"
            continue
        fi
        mkdir -p "$BENCH_STATE/engines"
        printf 'L_CPUS=%s\nL_MEM=%s\nL_NUMA=%s\n' "$L_CPUS" "$L_MEM" "$L_NUMA" > "$BENCH_STATE/engines/$e.env"
        ensure_up "$e" "${CONFIG:-vanilla}"
        say "$e is up: cpus $L_CPUS (${ENG_CPUSET:-a quota}), mem $L_MEM, NUMA node ${ENG_NODE:-not pinned} (client: ${RUN_CPUSET:-not pinned})"
    done
}
cmd_down() {
    local list=${ENGINES//,/ } e
    if [ -z "$list" ]; then list=$(engine_names); fi
    for e in $list; do
        engine_conf "$e"
        if [ "$KIND" = container ] && docker inspect "bench-$e" >/dev/null 2>&1; then
            if [ "$DRY" = 1 ]; then echo "down: would remove the container bench-$e (volume $VOLUME stays)"
            else docker rm -f "bench-$e" >/dev/null; say "bench-$e stopped and removed (volume $VOLUME stays)"; fi
        fi
    done
    if [ -z "$ENGINES" ] && [ "$DRY" = 0 ] && docker network inspect $NET >/dev/null 2>&1; then
        if docker network rm $NET >/dev/null 2>&1; then say "network $NET removed"; else say "network $NET kept: a container still uses it"; fi
    fi
}
cmd_status() {
    local e st j name log rc v mp
    echo "ENGINES"
    for e in $(engine_names); do
        engine_conf "$e"; limits_read "$e"
        if [ "$KIND" = container ]; then
            st=$(docker inspect -f '{{.State.Status}}, config {{index .Config.Labels "bench.config"}}' "bench-$e" 2>/dev/null || echo "not started")
        else st="in the runner (volume $VOLUME)"; fi
        printf '  %-10s %-36s cpus %s, mem %s, NUMA %s\n' "$e" "$st" "$L_CPUS" "$L_MEM" "$L_NUMA"
    done
    echo "DETACHED JOBS (newest first, last 10)"
    if [ -d "$BENCH_STATE/jobs" ]; then
        for name in $(ls -t "$BENCH_STATE/jobs" | head -10); do
            j="$BENCH_STATE/jobs/$name"; log=$(sed -n 's/^log=//p' "$j")
            if tmux has-session -t "=$name" 2>/dev/null; then st=running
            else rc=$(grep -ao 'BENCH_END rc=[0-9]*' "$log" 2>/dev/null | tail -1 || true); st="finished${rc:+, ${rc#BENCH_END }}"; fi
            printf '  %-26s %-18s started %s\n    log:  %s\n    last: %s\n' "$name" "$st" "$(sed -n 's/^started=//p' "$j")" "$log" \
                "$(grep -av '^BENCH_END' "$log" 2>/dev/null | tail -1 | cut -c1-160 || true)"
        done
    fi
    echo "RUNNERS"
    docker ps --filter name=^bench-runner- --format '{{.Names}}  {{.Status}}' | sed 's/^/  /'
    echo "VOLUMES"
    for v in $(docker volume ls -q --filter name=^bench-); do
        mp=$(docker volume inspect -f '{{.Mountpoint}}' "$v"); printf '  %-24s %s\n' "$v" "$(du -sh "$mp" 2>/dev/null | cut -f1)"
    done
}
default_heap() { case $1 in S) echo 2g;; M) echo 4g;; L) echo 8g;; XL) echo 16g;; esac; }
check_scales() { local s; for s in ${SCALES//,/ }; do case $s in S|M|L|XL) ;; *) die "--scale takes S, M, L or XL (got '$s')";; esac; done; }
with_list() {   # --with in install order: dw,changes,bench
    local w out=""
    for w in ${WITH//,/ }; do case $w in dw|changes|bench) ;; *) die "--with takes dw, changes and bench";; esac; done
    for w in dw changes bench; do if [[ ,$WITH, == *,$w,* ]]; then out+="${out:+,}$w"; fi; done
    printf '%s' "$out"
}
schema_of() { if [ "$1" = company ]; then echo "northwind_co_${2,,}"; else echo "northwind_co_$1_${2,,}"; fi; }   # <part> <scale>
cmd_export() {
    [ -n "$SCALES" ] || die "export needs --scale"
    check_scales
    local with s heap p
    with=$(with_list) || exit 1
    engine_conf duckdb; limits_read duckdb; pin "$L_NUMA"
    for s in ${SCALES//,/ }; do
        heap=${HEAP:-$(default_heap "$s")}
        if [ "$DRY" = 1 ]; then
            echo "export $s: Company${with:+ + $with} from DuckDB's ${JDBC_URL//\{scale\}/${s,,}} (volume $VOLUME), opened read-only"
            echo "  1. runner $BENCH_RUNNER_IMAGE, -Xmx$heap: lib/files.groovy; the schemas must be in DuckDB (bench.sh load --engine duckdb --scale $s${with:+ --with $with})"
            echo "  2. every table to Parquet, sorted by its key (by all its columns where it has none), _dataset_info included, into:"
            for p in company ${with//,/ }; do echo "       $BENCH_DATA/$(schema_of "$p" "$s")/"; done
            echo "  3. manifest.json in each folder: columns, types, keys, the longest text, row counts, checksums, file md5s, the source file's md5"
            echo "  4. written beside as .<schema>.part, then swapped in: a half export never replaces a whole one"
            continue
        fi
        mkdir -p "$BENCH_DATA"
        say "export $s: Company${with:+ + $with} from DuckDB to $BENCH_DATA, heap $heap"
        SCALE=$s CONFIG_NOW=vanilla
        runner duckdb "$BENCH_DATA" "$heap" light /bench/lib/files.groovy export "$with" /out || die "export $s failed: see the lines above"
    done
}
cmd_load() {
    [ -n "$ENGINES" ] && [ -n "$SCALES" ] || die "load needs --engine and --scale"
    check_scales
    local with e s heap id rc config route p m
    with=$(with_list) || exit 1
    for e in ${ENGINES//,/ }; do
        engine_conf "$e"
        case $LOAD in generator|files) ;; *) die "engines/$e/engine.conf: LOAD is generator or files (got '$LOAD')";; esac
        if [ "$FROM_FILES" = 1 ] || [ "$LOAD" = files ]; then route=files; else route=generator; fi
        if [ $route = files ] && [ ! -f "$HERE/engines/$e/files.conf" ]; then die "$e has no files.conf, so it cannot load from files (README: Adding an engine)"; fi
        for s in ${SCALES//,/ }; do
            heap=${HEAP:-$(default_heap "$s")}; id="$(date -u +%Y%m%dT%H%M%SZ)-$e-${s,,}"
            if [ "$KIND" = container ]; then config=${CONFIG:-$(current_config "$e")}; else config=${CONFIG:-vanilla}; fi
            limits_read "$e"; pin "$L_NUMA"
            if [ "$DRY" = 1 ] && [ $route = files ]; then
                echo "load $e $s from files: Company${with:+ + $with}, fresh: $([ "$FRESH" = 1 ] && echo "yes (every schema of $s is dropped first)" || echo no)"
                echo "  1. bench-$e up if needed ($IMAGE, config $config, cpus $L_CPUS, mem $L_MEM, NUMA node ${ENG_NODE:-not pinned})"
                echo "  2. runner $BENCH_RUNNER_IMAGE, -Xmx$heap: lib/files.groovy, into $(sed -n 's/^jdbc_url *= *//p' "$HERE/engines/$e/files.conf" | grep . || echo "${JDBC_URL//\{scale\}/${s,,}}"); each schema unless already there, from:"
                for p in company ${with//,/ }; do
                    m="$BENCH_DATA/$(schema_of "$p" "$s")/manifest.json"
                    if [ -f "$m" ]; then echo "       ${m%/manifest.json}/ ($(grep -o '"exported_at": "[^"]*"' "$m" | head -1 | tr -d '"'))"
                    else echo "       ${m%/manifest.json}/ (missing: bench.sh export --scale $s${with:+ --with $with} first)"; fi
                done
                echo "  3. each table: CREATE TABLE from the manifest and engines/$e/files.conf, its Parquet file turned into CSV by DuckDB,"
                echo "     bulk-loaded ($(sed -n 's/^bulk *= *//p' "$HERE/engines/$e/files.conf")), rows counted against the manifest, then its key added"
                echo "  4. every table's checksum recomputed on $e against the loaded _dataset_info; academy-verify too where it speaks $VENDOR"
                echo "  5. load time, peak heap, rows and size on disk: $BENCH_RESULTS/loads/$id/load.json + loads.jsonl"
                continue
            fi
            if [ "$DRY" = 1 ]; then
                echo "load $e $s: Company${with:+ + $with}, fresh: $([ "$FRESH" = 1 ] && echo "yes (every schema of $s is dropped first)" || echo no)"
                if [ "$KIND" = container ]; then echo "  1. bench-$e up if needed ($IMAGE, config $config, cpus $L_CPUS, mem $L_MEM, NUMA node ${ENG_NODE:-not pinned})"
                else echo "  1. $e runs in the runner, with its limits: cpus $L_CPUS, mem $L_MEM, NUMA node ${ENG_NODE:-not pinned}; file in the volume $VOLUME"; fi
                echo "  2. runner $BENCH_RUNNER_IMAGE, -Xmx$heap: each schema installed with its generator script unless already there"
                echo "  3. academy-verify on every schema it installed"
                echo "  4. load time, peak heap, rows and size on disk: $BENCH_RESULTS/loads/$id/load.json + loads.jsonl"
                continue
            fi
            ensure_up "$e" "$config"
            mkdir -p "$BENCH_RESULTS/loads"
            say "load $e $s$([ $route = files ] && echo " from files" || true): Company${with:+ + $with}, heap $heap"
            SCALE=$s CONFIG_NOW=$config
            rc=0
            if [ $route = files ]; then
                FILES_RO=$BENCH_DATA runner "$e" "$BENCH_RESULTS/loads" "$heap" measured /bench/lib/files.groovy load "$with" "$([ "$FRESH" = 1 ] && echo true || echo false)" "/out/$id" || rc=$?
            else
                runner "$e" "$BENCH_RESULTS/loads" "$heap" measured /bench/lib/tool.groovy load "$with" "$([ "$FRESH" = 1 ] && echo true || echo false)" "/out/$id" || rc=$?
            fi
            [ "$rc" = 0 ] || die "load $e $s failed (exit code $rc): see the lines above"
            say "load record: $BENCH_RESULTS/loads/$id/load.json"
        done
    done
}
cmd_run() {
    [ -n "$ENGINES" ] && [ -n "$USECASE" ] && [ -n "$SCALES" ] || die "run needs --engine, --usecase and --scale"
    check_scales
    usecase_conf "$USECASE"; UC_SCHEMAS=$SCHEMAS
    local uc_switches=$SWITCHES e kv k v i c seen=" engine scale "
    for e in ${ENGINES//,/ }; do engine_conf "$e"; done
    [[ $ROUNDS =~ ^[1-9][0-9]*$ ]] || die "--rounds is a whole number"
    [[ $SEED =~ ^[0-9]+$ ]] || die "--seed is a whole number"
    STUDY=${STUDY:-adhoc}; name_ok "$STUDY" || die "--study: letters, digits, . _ -"
    local dims=(engine scale) vals=("$ENGINES" "$SCALES")
    for kv in "${SETS[@]}"; do
        k=${kv%%=*}; v=${kv#*=}
        if [[ $kv != *=* ]] || ! [[ $k =~ ^[a-z_]+$ ]] || ! [[ $v =~ ^[A-Za-z0-9_.:-]+(,[A-Za-z0-9_.:-]+)*$ ]]; then die "--set key=v1,v2 (got '$kv')"; fi
        [[ " $ENGINE_KEYS $uc_switches " == *" $k "* ]] || die "$USECASE does not take '$k' (it takes: $ENGINE_KEYS $uc_switches)"
        [[ $seen != *" $k "* ]] || die "'$k' is given twice"
        seen+="$k "; dims+=("$k"); vals+=("$v")
    done
    for kv in "${OPTS[@]}"; do [[ ${kv#*=} =~ ^[0-9]+(\.[0-9]+)?$ ]] || die "--${kv%%=*} takes a number"; done
    # the matrix: every combination, in the order the dimensions were given
    CELLS=("")
    for i in "${!dims[@]}"; do
        local next=()
        for c in "${CELLS[@]}"; do for v in ${vals[$i]//,/ }; do next+=("${c:+$c;}${dims[$i]}=$v"); done; done
        CELLS=("${next[@]}")
    done
    echo "MATRIX: ${#CELLS[@]} cell(s) x $ROUNDS round(s), interleaved (each round runs every cell once); study $STUDY, use case $USECASE"
    printf '  %-5s' CELL; for k in "${dims[@]}"; do printf ' %-12s' "${k^^}"; done; echo
    for i in "${!CELLS[@]}"; do
        printf '  %-5s' "$((i + 1))"; IFS=';' read -ra parts <<< "${CELLS[$i]}"
        for kv in "${parts[@]}"; do printf ' %-12s' "${kv#*=}"; done
        e=${parts[0]#*=}; engine_conf "$e"
        for kv in $UNSUPPORTED; do if [[ ";${CELLS[$i]};" == *";$kv;"* ]]; then printf '  (skipped: %s cannot do %s)' "$e" "$kv"; fi; done
        echo
    done
    if [ "$DRY" = 1 ]; then
        echo "STEPS for each cell, in every round:"
        echo "  1. the engine up with the cell's config and the limits from bench.sh up (recreated if its config differs)"
        echo "  2. host load and the busiest containers, before"
        echo "  3. cache: cold = container restarted (in-runner engines: a new process anyway); warm = nothing; os-cold = restart + drop the OS file cache"
        echo "  4. lib/runner.groovy: one JVM, the use case's measurement (cold run, warm repeats or a mix), plans, answer checks"
        echo "  5. host load after; lib/tool.groovy record: run.json (+ config/settings.tsv) and a line in runs.jsonl"
        echo "  results: $BENCH_RESULTS/$STUDY/<run id>/"
        return 0
    fi
    STUDY_DIR="$BENCH_RESULTS/$STUDY"; mkdir -p "$STUDY_DIR"
    RUNS_DONE=0 RUNS_VALID=0
    local r
    for r in $(seq 1 "$ROUNDS"); do
        for i in "${!CELLS[@]}"; do run_cell "$r" "$((i + 1))" "${CELLS[$i]}"; done
    done
    say "RUN END: $RUNS_DONE run(s), $RUNS_VALID valid; records in $STUDY_DIR (runs.jsonl)"
}
run_cell() {   # run_cell <round> <cell number> <"key=value;key=value">
    local round=$1 cno=$2 cell=$3 kv k e s id dir pf skip="" act t0 rc note="" meta
    declare -A S=()
    for kv in $DEFAULTS; do S[${kv%%=*}]=${kv#*=}; done
    IFS=';' read -ra parts <<< "$cell"
    for kv in "${parts[@]}"; do S[${kv%%=*}]=${kv#*=}; done
    e=${S[engine]} s=${S[scale]}
    local label="$e-$USECASE-${s,,}"
    for kv in "${parts[@]:2}"; do label+="-${kv%%=*}_${kv#*=}"; done
    id="$(date -u +%Y%m%dT%H%M%SZ)-r$round-c$cno"; dir="$STUDY_DIR/$id"; pf="$dir/run.properties"
    mkdir -p "$dir/raw" "$dir/plans" "$dir/config"; : > "$pf"
    engine_conf "$e"
    for kv in $UNSUPPORTED; do if [ "${S[${kv%%=*}]:-}" = "${kv#*=}" ]; then skip="$e cannot do $kv (engine.conf UNSUPPORTED): skipped, never faked"; fi; done
    ensure_up "$e" "${S[config]}"
    prop "$pf" run_id "$id"; prop "$pf" study "$STUDY"; prop "$pf" label "$label"; prop "$pf" repeat "$round"; prop "$pf" rounds "$ROUNDS"
    prop "$pf" seed "$SEED"; prop "$pf" usecase "$USECASE"; prop "$pf" schemas "${UC_SCHEMAS// /,}"; prop "$pf" scale "$s"
    prop "$pf" reference_engine "${ENGINES%%,*}"
    prop "$pf" command_line "$COMMAND_LINE"; prop "$pf" harness_git_sha "$HARNESS_SHA"; prop "$pf" harness_dirty "$HARNESS_DIRTY"
    prop "$pf" started_at "$(utc)"
    for k in "${!S[@]}"; do case $k in engine|scale) ;; *) prop "$pf" "setting.$k" "${S[$k]}";; esac; done
    for kv in "${OPTS[@]}"; do prop "$pf" "setting.${kv%%=*}" "${kv#*=}"; done
    if [ "$KIND" = container ]; then meta=$(image_meta "$IMAGE"); prop "$pf" image "$IMAGE"
    else meta=$(image_meta "$BENCH_RUNNER_IMAGE"); prop "$pf" image "$BENCH_RUNNER_IMAGE (in-process)"; fi
    prop "$pf" image_id "${meta% *}"; prop "$pf" image_digest "${meta#* }"
    meta=$(image_meta "$BENCH_RUNNER_IMAGE"); prop "$pf" client_image "$BENCH_RUNNER_IMAGE"
    prop "$pf" client_image_id "${meta% *}"; prop "$pf" client_image_digest "${meta#* }"
    prop "$pf" limits_cpus "$L_CPUS"; prop "$pf" limits_mem "$L_MEM"; prop "$pf" limits_numa "$ENG_NODE"; prop "$pf" limits_cpuset_cpus "$ENG_CPUSET"
    if [ "$KIND" = in-runner ]; then prop "$pf" client_cpuset_cpus "$ENG_CPUSET"; prop "$pf" client_shares_limits true
    else prop "$pf" client_cpuset_cpus "$RUN_CPUSET"; prop "$pf" client_shares_limits false; fi
    prop "$pf" client_heap "$RUN_HEAP"; prop "$pf" host_threads "$(nproc --all)"; prop "$pf" busy_load "${BENCH_BUSY_LOAD:-}"
    SCALE=$s CONFIG_NOW=${S[config]}
    if [ -n "$skip" ]; then
        prop "$pf" state skipped; prop "$pf" skip_reason "$skip"; say "cell $cno round $round: $skip"
    else
        prop "$pf" state run
        host_snapshot "$pf" before
        t0=$(utc)
        case ${S[cache]} in
            cold)    if [ "$KIND" = container ]; then docker restart "bench-$e" >/dev/null; wait_ready "$e"; act="container restarted"; else act="new runner process"; fi;;
            warm)    act="none: what the previous run left";;
            os-cold) if [ "$KIND" = container ]; then docker restart "bench-$e" >/dev/null; wait_ready "$e"; fi
                     sync; echo 3 > /proc/sys/vm/drop_caches; act="restarted and the OS file cache dropped";;
            *)       die "--cache takes cold, warm or os-cold";;
        esac
        prop "$pf" phase_cache_start "$t0"; prop "$pf" phase_cache_end "$(utc)"; prop "$pf" cache_action "$act"
        say "cell $cno/${#CELLS[@]} round $round/$ROUNDS: $label ($id)"
        t0=$(utc); rc=0
        if [ -f "$HERE/lib/runner.groovy" ]; then
            runner "$e" "$STUDY_DIR" "$RUN_HEAP" measured /bench/lib/runner.groovy "/out/$id" 2>&1 | tee "$dir/raw/runner.log" || rc=$?
        else rc=127; note="lib/runner.groovy is missing"; fi
        prop "$pf" phase_runner_start "$t0"; prop "$pf" phase_runner_end "$(utc)"; prop "$pf" runner_rc "$rc"; prop "$pf" runner_note "$note"
        host_snapshot "$pf" after
    fi
    prop "$pf" ended_at "$(utc)"
    runner "$e" "$STUDY_DIR" 1g light /bench/lib/tool.groovy record "/out/$id" || say "the record of $id failed: see above"
    if [ -f "$dir/run.json" ]; then
        RUNS_DONE=$((RUNS_DONE + 1))
        if grep -q '"valid": true' "$dir/run.json"; then RUNS_VALID=$((RUNS_VALID + 1)); fi
    fi
}
detach() {   # goes on in a tmux session; its name and log are printed, bench.sh status shows it
    local name=${SESSION:-bench-$CMD-$(date -u +%H%M%S)} log args=() skip=0 a q
    name_ok "$name" || die "--session: letters, digits, . _ -"
    command -v tmux >/dev/null || die "--detach needs tmux"
    if tmux has-session -t "=$name" 2>/dev/null; then die "the tmux session $name is already running"; fi
    for a in "${ORIG[@]}"; do
        if [ $skip = 1 ]; then skip=0; continue; fi
        case $a in --detach) ;; --session) skip=1;; *) args+=("$a");; esac
    done
    mkdir -p "$BENCH_RESULTS/logs" "$BENCH_STATE/jobs"; log="$BENCH_RESULTS/logs/$name.log"
    q=$(printf '%q ' env BENCH_RESULTS="$BENCH_RESULTS" BENCH_DATA="$BENCH_DATA" BENCH_STATE="$BENCH_STATE" BENCH_SCRIPTS="$BENCH_SCRIPTS" \
        BENCH_RUNNER_IMAGE="$BENCH_RUNNER_IMAGE" BENCH_BUSY_LOAD="${BENCH_BUSY_LOAD:-}" bash "$HERE/bench.sh" "$CMD" "${args[@]}")
    tmux new-session -d -s "$name" "$q > $(printf '%q' "$log") 2>&1; echo BENCH_END rc=\$? >> $(printf '%q' "$log")"
    printf 'command=bench.sh %s %s\nlog=%s\nstarted=%s\n' "$CMD" "${args[*]}" "$log" "$(utc)" > "$BENCH_STATE/jobs/$name"
    echo "detached: tmux session $name"
    echo "log: $log"
    echo "bench.sh status shows it; the log ends with BENCH_END rc=<exit code>"
}

cmd_report() {
    [ -n "$STUDY" ] || die "report needs --study"
    name_ok "$STUDY" || die "--study: letters, digits, . _ - only"
    case $FORMAT in ascii|csv|md) ;; *) die "--format takes ascii, csv or md";; esac
    local dir="$BENCH_RESULTS/$STUDY"
    [ -f "$dir/runs.jsonl" ] || die "no runs in $dir (runs.jsonl)"
    if [ "$DRY" = 1 ]; then echo "would print the report of $dir/runs.jsonl as $FORMAT (lib/report.groovy in $BENCH_RUNNER_IMAGE)"; return; fi
    docker run --rm --user root --network none -v "$HERE:/bench:ro" -v "$dir:/study:ro" --entrypoint java "$BENCH_RUNNER_IMAGE" \
        -Xmx1g -Dlog4j2.configurationFile=/bench/lib/log4j2.xml -cp '/app/lib/burst/*' groovy.ui.GroovyMain /bench/lib/report.groovy /study "$FORMAT"
}

# ---- arguments ------------------------------------------------------------------------------------------------
CMD=${1:-help}; if [ $# -gt 0 ]; then shift; fi
ORIG=("$@")
ENGINES="" USECASE="" SCALES="" WITH="" FRESH=0 FROM_FILES=0 DETACH=0 DRY=0 SESSION="" STUDY="" ROUNDS=1 SEED=1 FORMAT=ascii
CPUS="" MEM="" NUMA="" CONFIG="" HEAP=""
SETS=() OPTS=()
while [ $# -gt 0 ]; do
    case $1 in --fresh|--from-files|--detach|--dry-run) ;; *) [ $# -ge 2 ] || die "$1 needs a value";; esac
    case $1 in
        --engine) ENGINES=$2;; --usecase) USECASE=$2;; --scale) SCALES=$2;; --with) WITH=$2;; --study) STUDY=$2;;
        --rounds) ROUNDS=$2;; --seed) SEED=$2;; --session) SESSION=$2;; --heap) HEAP=$2;; --format) FORMAT=$2;;
        --cpus) CPUS=$2;; --mem) MEM=$2;; --numa) NUMA=$2;; --config) CONFIG=$2;;
        --set) SETS+=("$2");;
        --users|--rate|--keys|--cache) SETS+=("${1#--}=$2");;
        --repeat|--max-repeat|--cv|--max-seconds|--duration|--warmup) k=${1#--}; OPTS+=("${k//-/_}=$2");;
        --fresh) FRESH=1; shift; continue;;
        --from-files) FROM_FILES=1; shift; continue;;
        --detach) DETACH=1; shift; continue;;
        --dry-run) DRY=1; shift; continue;;
        *) die "unknown option $1 (bench.sh help)";;
    esac
    shift 2
done
if [ -n "$HEAP" ]; then [[ $HEAP =~ ^[0-9]+[gm]$ ]] || die "--heap is like 2g"; fi
RUN_HEAP=${HEAP:-2g}
# the command line as recorded: anything that looks like a secret is masked
COMMAND_LINE=$(printf 'bench.sh %s %s' "$CMD" "${ORIG[*]}" | sed -E 's/((pass(word)?|secret|token|api[_-]?key)[=: ]+)[^ ]+/\1***/Ig')
HARNESS_SHA=$(git -C "$HERE" rev-parse HEAD 2>/dev/null || echo unknown)
if [ -n "$(git -C "$HERE" status --porcelain -- . 2>/dev/null | head -1)" ]; then HARNESS_DIRTY=true; else HARNESS_DIRTY=false; fi

if [ "$DETACH" = 1 ] && [ "$DRY" = 0 ]; then
    case $CMD in up|load|export|run|down) detach; exit 0;; *) die "--detach is for up, load, export, run and down";; esac
fi
case $CMD in
    help|-h|--help) usage;;
    engines) cmd_engines;;
    usecases) cmd_usecases;;
    up) cmd_up;;
    down) cmd_down;;
    status) cmd_status;;
    load) cmd_load;;
    export) cmd_export;;
    run) cmd_run;;
    report) cmd_report;;
    *) die "unknown command '$CMD' (bench.sh help)";;
esac
