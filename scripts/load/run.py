"""Load test: how fast are documents processed, and do reads get slower meanwhile?

Usage (repo root, everything committed):
    python3 scripts/load/run.py --label compare --rounds 3 before:e49f295:1:1 queue:HEAD:1:1 split:HEAD:1:2

A variant is name:commit:workers:processes. 2 processes = one for the web, one for documents, on the
same CPUs as the single process, so a split gets no extra hardware. Variants take turns (A B C, A B C),
because a laptop's speed changes over minutes: three runs of A and then three of B would compare
the moments, not the variants.

Needs Docker, Java and Maven. Uses its own throwaway Postgres, Redis and RabbitMQ (ports 25432, 26379,
25672) and the app on 28080/28081, never your Compose services. AI is the fake provider: no network, no
quota. Every run starts empty. Results go to results/load-<label>-<time>.json.
"""
import argparse
import datetime
import json
import os
import pathlib
import platform
import re
import statistics
import subprocess
import tempfile
import threading
import time
import urllib.request

REPO = pathlib.Path(__file__).resolve().parents[2]
HERE = pathlib.Path(__file__).resolve().parent
BASE = "http://localhost:28080"
PG, REDIS, RABBIT, K6 = "sa-load-pg", "sa-load-redis", "sa-load-rabbit", "sa-load-k6"
# Separate CPUs, so the load generator and the database don't take time from the app. Two logical
# CPUs for the app is about a small cloud machine.
APP_CPUS, DB_CPUS, K6_CPUS = "0,1", "2,3", "4-7"


def sh(*command, **options):
    return subprocess.run(command, check=True, text=True, capture_output=True, **options).stdout.strip()


def build(work, commit):
    """A jar of exactly that commit: built in a fresh clone, not in the working folder."""
    folder = work / f"src-{commit}"
    sh("git", "clone", "-q", str(REPO), str(folder))
    sh("git", "-C", str(folder), "checkout", "-q", commit)
    sh("mvn", "-o", "-q", "-DskipTests", "package", cwd=folder / "backend")
    return next((folder / "backend/target").glob("study-*.jar"))


def start_rabbit():
    sh("docker", "run", "-d", "--rm", "--name", RABBIT, "--cpuset-cpus", DB_CPUS, "--memory", "256m",
       "-e", "RABBITMQ_DEFAULT_USER=study", "-e", "RABBITMQ_DEFAULT_PASS=load",
       "-p", "127.0.0.1:25672:5672", "rabbitmq:4.4.2-alpine")
    # As user rabbitmq: as root, a check that comes before the server has started creates the server's
    # cookie file with root's permissions, and the server stops (DIFFICULTIES.md, P5-02).
    while subprocess.run(["docker", "exec", "-u", "rabbitmq", RABBIT, "rabbitmq-diagnostics", "-q", "check_port_connectivity"],
                         capture_output=True).returncode:
        sh("docker", "inspect", RABBIT)  # fails if the container is gone, instead of waiting forever
        time.sleep(1)


def start_containers():
    sh("docker", "run", "-d", "--rm", "--name", PG, "--cpuset-cpus", DB_CPUS, "--memory", "256m",
       "-e", "POSTGRES_USER=study", "-e", "POSTGRES_PASSWORD=load", "-e", "POSTGRES_DB=study",
       "-p", "127.0.0.1:25432:5432", "pgvector/pgvector:0.8.7-pg18", "postgres", "-c", "shared_buffers=64MB")
    sh("docker", "run", "-d", "--rm", "--name", REDIS, "--cpuset-cpus", DB_CPUS,
       "-p", "127.0.0.1:26379:6379", "redis:7-alpine")
    start_rabbit()
    while subprocess.run(["docker", "exec", PG, "pg_isready", "-h", "127.0.0.1", "-U", "study"],
                         capture_output=True).returncode:
        time.sleep(0.3)


def stop_containers():
    subprocess.run(["docker", "stop", "-t", "2", K6, PG, REDIS, RABBIT], capture_output=True)


def start_app(jar, work, args, workers, log, port=28080, consume=True):
    env = {**os.environ, "JWT_SECRET": "load-test-only-secret-0123456789abcdef", "POSTGRES_PASSWORD": "load",
           "RABBITMQ_PASSWORD": "load", "EMBEDDING_PROVIDER": "fake", "CHAT_PROVIDER": "fake",
           "STORAGE_DIR": str(work / "uploads")}
    return subprocess.Popen(
        ["taskset", "-c", APP_CPUS, "java", f"-Xmx{args.heap}", "-jar", str(jar), f"--server.port={port}",
         "--spring.datasource.url=jdbc:postgresql://localhost:25432/study", "--spring.data.redis.port=26379",
         "--spring.rabbitmq.port=25672", f"--app.ingestion.consume={str(consume).lower()}",
         f"--app.ingestion.workers={workers}", f"--app.embedding.fake-delay={args.fake_delay}",
         "--app.limits.user.per-minute=1000000", "--app.limits.user.burst=100000"],
        env=env, stdout=log, stderr=subprocess.STDOUT)


def post(path, body):
    request = urllib.request.Request(BASE + path, json.dumps(body).encode(), {"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(request, timeout=10))


def wait_for_health(app, base=BASE):
    for _ in range(120):
        try:
            return json.load(urllib.request.urlopen(base + "/health", timeout=2))
        except OSError:
            if app.poll() is not None:
                raise SystemExit("The app stopped during startup, see the log.")
            time.sleep(0.5)
    raise SystemExit("The app did not start.")


def users(count=5):
    tokens = []
    for i in range(count):
        account = {"email": f"load-{i}@example.com", "password": "only for load tests"}
        post("/auth/signup", account)
        login = post("/auth/login", account)
        tokens.append(next(v for v in login.values() if isinstance(v, str) and v.count(".") == 2))
    return tokens


def sql(query):
    return sh("docker", "exec", PG, "psql", "-U", "study", "-d", "study", "-At", "-F", ",", "-c", query)


def wait_until_processed(limit=300):
    for _ in range(limit):
        if sql("SELECT count(*) FROM documents WHERE status IN ('UPLOADED', 'PROCESSING')") == "0":
            return
        time.sleep(1)
    print("WARNING: documents are still waiting after", limit, "s")


class CpuMeter(threading.Thread):
    """Reads a process's CPU time twice a second, to say how many CPUs it kept busy in a time window."""

    def __init__(self, pid):
        super().__init__(daemon=True)
        self.pid, self.samples, self.running = pid, [], True

    def run(self):
        while self.running:
            try:
                fields = pathlib.Path(f"/proc/{self.pid}/stat").read_text().rsplit(")", 1)[1].split()
            except OSError:
                return
            self.samples.append((time.time(), (int(fields[11]) + int(fields[12])) / os.sysconf("SC_CLK_TCK")))
            time.sleep(0.5)

    def cpus_used(self, start, end):
        window = [s for s in self.samples if start <= s[0] <= end]
        return round((window[-1][1] - window[0][1]) / (window[-1][0] - window[0][0]), 2)


def peak_rss_mb(pid):
    return int(re.search(r"VmHWM:\s+(\d+)", pathlib.Path(f"/proc/{pid}/status").read_text())[1]) // 1024


def scenario(metrics, name):
    def values(metric):
        return metrics.get(f"{metric}{{scenario:{name}}}", {}).get("values", {})
    times = values("http_req_duration")
    return {"requests": times.get("count"), "failed_share": values("http_req_failed").get("rate"),
            "not_sent": values("dropped_iterations").get("count", 0),
            **{f"{k}_ms": round(times[v], 1) for k, v in
               {"median": "med", "p95": "p(95)", "p99": "p(99)", "max": "max"}.items() if v in times}}


def ingestion(log_text, warm_uploads):
    statuses = dict(line.split(",") for line in sql("SELECT status, count(*) FROM documents WHERE filename LIKE 'doc-%' GROUP BY 1").splitlines())
    seconds, median, worst = sql("""
        SELECT extract(epoch FROM max(n.created_at) - min(d.created_at)),
               percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM n.created_at - d.created_at)),
               max(extract(epoch FROM n.created_at - d.created_at))
        FROM documents d JOIN notifications n ON n.document_id = d.id WHERE d.filename LIKE 'doc-%'""").split(",")
    stages = re.findall(r"chunks in (\d+) ms \(text (\d+), vectors (\d+), saving (\d+)\)", log_text)[warm_uploads:]
    done = int(statuses.get("READY", 0))
    return {"documents": statuses, "chunks_in_table": int(sql("SELECT count(*) FROM chunks")),
            "seconds_first_upload_to_last_ready": round(float(seconds), 1),
            "documents_per_minute": round(60 * done / float(seconds), 1),
            "upload_to_ready_s": {"median": round(float(median), 1), "max": round(float(worst), 1)},
            "median_ms_per_document": dict(zip(["total", "text", "vectors", "saving"],
                                               (statistics.median(map(int, s)) for s in zip(*stages))))}


def one_run(variant, jar, work, args):
    logs, apps = [], []
    start_containers()
    try:
        for i in range(variant["processes"]):
            logs.append(work / f"app-{i}.log")
            with open(logs[-1], "w") as log:
                # The last process takes the documents; with 2, the first one only serves the web.
                apps.append(start_app(jar, work, args, variant["workers"], log, 28080 + i,
                                      consume=i == variant["processes"] - 1))
            health = wait_for_health(apps[-1], f"http://localhost:{28080 + i}")
        meters = [CpuMeter(app.pid) for app in apps]
        for meter in meters:
            meter.start()
        tokens = json.dumps(users())
        k6_start = time.time()
        k6 = sh("docker", "run", "--rm", "--name", K6, "--network", "host", "--cpuset-cpus", K6_CPUS,
                "-v", f"{HERE}:/scripts:ro", "-v", f"{work / 'pdfs'}:/pdfs:ro",
                "-e", f"BASE={BASE}", "-e", f"TOKENS={tokens}", "-e", f"READ_RATE={args.read_rate}",
                "-e", f"SECONDS={args.seconds}", "-e", f"UPLOADS={args.uploads}",
                "-e", f"WARMUP={args.warmup}", "-e", f"WARM_UPLOADS={args.warm_uploads}",
                "grafana/k6:latest", "run", "--quiet", "--no-color", "/scripts/load.js")
        metrics = json.loads(k6[k6.index("{"):])["metrics"]
        wait_until_processed()
        quiet, busy = k6_start + args.warmup, k6_start + args.warmup + args.seconds
        available = re.search(r"MemAvailable:\s+(\d+)", pathlib.Path("/proc/meminfo").read_text())[1]
        return {"variant": variant["name"], "commit": health["commit"],
                "ingestion": ingestion(logs[-1].read_text(), args.warm_uploads),
                "reads_quiet": scenario(metrics, "quiet"), "reads_busy": scenario(metrics, "busy"),
                "uploads": scenario(metrics, "upload"), "ram_available_mb": int(available) // 1024,
                "app_processes": [{"peak_rss_mb": peak_rss_mb(app.pid),
                                   "cpus_used_quiet": meter.cpus_used(quiet + 2, busy),
                                   "cpus_used_busy": meter.cpus_used(busy + 2, busy + args.seconds)}
                                  for app, meter in zip(apps, meters)]}
    finally:
        for app in apps:
            app.terminate()
        for app in apps:
            app.wait(20)
        stop_containers()


def parse_variant(text):
    name, commit, workers, processes = text.split(":")
    return {"name": name, "commit": sh("git", "-C", str(REPO), "rev-parse", "--short", commit),
            "workers": int(workers), "processes": int(processes)}


def summary(runs):
    """One line per variant: the median of its runs, and the lowest and highest."""
    def spread(values):
        return f"{statistics.median(values):g} ({min(values):g}-{max(values):g})"
    print("| variant | documents/min | upload to ready, median s | quiet p95 ms | busy p95 ms | busy p99 ms |")
    print("|---|---|---|---|---|---|")
    for name in dict.fromkeys(r["variant"] for r in runs):
        mine = [r for r in runs if r["variant"] == name]
        print("|", " | ".join([name, spread([r["ingestion"]["documents_per_minute"] for r in mine]),
                                 spread([r["ingestion"]["upload_to_ready_s"]["median"] for r in mine]),
                                 spread([r["reads_quiet"]["p95_ms"] for r in mine]),
                                 spread([r["reads_busy"]["p95_ms"] for r in mine]),
                                 spread([r["reads_busy"]["p99_ms"] for r in mine])]), "|")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--label", required=True)
    parser.add_argument("--rounds", type=int, default=3)
    parser.add_argument("variants", nargs="+", type=parse_variant, metavar="name:commit:workers:processes")
    parser.add_argument("--fake-delay", default="0ms")
    parser.add_argument("--heap", default="256m")
    parser.add_argument("--read-rate", type=int, default=100, help="reads per second")
    parser.add_argument("--uploads", type=int, default=60)
    parser.add_argument("--pages", type=int, default=20)
    parser.add_argument("--seconds", type=int, default=20, help="length of the quiet and of the busy part")
    parser.add_argument("--warmup", type=int, default=40, help="seconds")
    parser.add_argument("--warm-uploads", type=int, default=20)
    args = parser.parse_args()
    cpu = re.search(r"model name\s*: (.*)", pathlib.Path("/proc/cpuinfo").read_text())[1]
    with tempfile.TemporaryDirectory(prefix="sa-load-", ignore_cleanup_errors=True) as folder:
        work = pathlib.Path(folder)
        jars = {commit: build(work, commit) for commit in {v["commit"] for v in args.variants}}
        sh("python3", str(HERE / "make_pdfs.py"), str(work / "pdfs"),
           "--count", str(args.uploads + args.warm_uploads), "--pages", str(args.pages))
        runs = []
        for number in range(args.rounds):
            for variant in args.variants:
                runs.append(one_run(variant, jars[variant["commit"]], work, args))
                print(f"round {number + 1}:", json.dumps(runs[-1]), flush=True)
    result = {"label": args.label, "date": datetime.datetime.now().isoformat(timespec="seconds"),
              "settings": vars(args),
              "machine": {"cpu": cpu, "ram_mb": os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES") // 2**20,
                          "system": platform.platform(), "cpus": {"app": APP_CPUS, "database": DB_CPUS, "k6": K6_CPUS},
                          "java": sh("java", "--version").splitlines()[0], "k6": "2.4.0 (Docker)"},
              "ai": "fake provider, no network", "runs": runs}
    summary(runs)
    path = REPO / "results" / f"load-{args.label}-{datetime.datetime.now():%Y%m%d-%H%M%S}.json"
    path.write_text(json.dumps(result, indent=2) + "\n")
    print("Written:", path.relative_to(REPO))


if __name__ == "__main__":
    main()
