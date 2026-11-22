#!/usr/bin/env python3
"""Bounded native Debezium Server/JDBC test; synthetic, isolated, own resources only."""
import datetime
import hashlib
import json
import os
from pathlib import Path
import subprocess
import time
import uuid

BASE = Path(__file__).resolve().parent
RAW = BASE / "raw"
RAW.mkdir(exist_ok=True)
ORACLE = json.loads((BASE / "expected.json").read_text())
STAMP = "vkr149delivery-" + uuid.uuid4().hex[:10]
NAMES = {k: STAMP + "-" + k for k in ("pg", "mysql", "server")}
NETWORK = STAMP + "-net"
COMMANDS = []
CREATED = []
RESULT = {"run_id": STAMP, "started_at_utc": datetime.datetime.now(datetime.timezone.utc).isoformat(),
          "oracle_sha256": hashlib.sha256((BASE / "expected.json").read_bytes()).hexdigest(),
          "phases": [], "status": "RUNNING", "source": "native Debezium Server JDBC alternative, not Kafka Connect or issue7750 reproduction"}


def save():
    (BASE / "commands.json").write_text(json.dumps(COMMANDS, indent=2) + "\n")
    (BASE / "results.json").write_text(json.dumps(RESULT, ensure_ascii=False, indent=2) + "\n")


def cmd(args, *, stdin=None, timeout=60, check=True, label=None):
    n = len(COMMANDS)
    name = f"{n:04d}-" + (label or args[0])
    before = time.monotonic()
    try:
        p = subprocess.run(args, input=stdin, text=True, capture_output=True, timeout=timeout)
        rc, out, err = p.returncode, p.stdout, p.stderr
    except subprocess.TimeoutExpired as exc:
        rc = 124
        out = exc.stdout or ""
        err = exc.stderr or ""
        if isinstance(out, bytes): out = out.decode(errors="replace")
        if isinstance(err, bytes): err = err.decode(errors="replace")
    (RAW / (name + ".stdout")).write_text(out)
    (RAW / (name + ".stderr")).write_text(err)
    COMMANDS.append({"argv": args, "stdin": stdin, "returncode": rc,
                     "elapsed_seconds": round(time.monotonic() - before, 3),
                     "stdout": str((RAW / (name + ".stdout")).relative_to(BASE)),
                     "stderr": str((RAW / (name + ".stderr")).relative_to(BASE))})
    save()
    if check and rc:
        raise RuntimeError(f"{name}: return code {rc}; {err[-1000:]}")
    return rc, out, err


def pg(sql, *, check=True):
    return cmd(["docker", "exec", "-i", "-e", "PGPASSWORD=postgres", NAMES["pg"], "psql", "-h", "127.0.0.1", "-U", "postgres", "-d", "postgres",
                "-X", "-v", "ON_ERROR_STOP=1", "-A", "-t", "-c", sql], check=check, label="source-sql")


def mysql(sql, *, check=True):
    # Password is generated public synthetic demo material, never a user credential.
    return cmd(["docker", "exec", "-i", NAMES["mysql"], "mysql", "-h127.0.0.1", "-uroot", "-pdebezium", "target_db",
                "--batch", "--raw", "--skip-column-names", "-e", sql], check=check, label="target-sql")


def wait_sql(which, deadline=120):
    end = time.monotonic() + deadline
    while time.monotonic() < end:
        rc, out, _ = which("SELECT 1;", check=False)
        if rc == 0 and out.strip() == "1": return
        time.sleep(2)
    raise RuntimeError("database startup deadline expired")


def read_rows():
    rc, out, err = mysql("SELECT id,label,quantity FROM migration_inventory_delivery_items ORDER BY id;", check=False)
    if rc: return None, err
    rows = []
    for line in out.strip().splitlines():
        a, b, c = line.split("\t")
        rows.append({"id": int(a), "label": b, "quantity": int(c)})
    return rows, None


def check_phase(phase):
    before = time.monotonic()
    end = before + 120
    actual = None
    error = None
    while time.monotonic() < end:
        actual, error = read_rows()
        if actual == phase["expected_rows"]:
            rc, out, _ = mysql(ORACLE["reader_sql"])
            ids = [int(s) for s in out.split()]
            if ids != phase["expected_reader_ids"]:
                raise RuntimeError("reader differs from predeclared expected IDs")
            RESULT["phases"].append({"name": phase["name"], "actual_rows": actual,
                                     "actual_reader_ids": ids, "matches_predeclared_expected": True,
                                     "poll_elapsed_seconds": round(time.monotonic() - before, 3)})
            save()
            print(phase["name"] + ": expected rows and reader match", flush=True)
            return
        rc, state, _ = cmd(["docker", "inspect", "--format", "{{.State.Running}}", NAMES["server"]], check=False, label="server-state")
        if rc == 0 and state.strip() != "true":
            raise RuntimeError("Debezium Server stopped before convergence")
        time.sleep(2)
    RESULT["last_unmatched"] = {"phase": phase["name"], "actual_rows": actual, "last_error": error}
    raise RuntimeError("target convergence deadline expired")


try:
    RESULT["versions"] = {}
    for label, args in [("docker", ["docker", "version", "--format", "{{json .}}"]),
                        ("python", ["python3", "--version"])]:
        RESULT["versions"][label] = cmd(args)[1].strip()
    RESULT["images"] = {}
    for image in ("quay.io/debezium/example-postgres:3.6", "mysql:9.1", "quay.io/debezium/server:nightly"):
        data = json.loads(cmd(["docker", "image", "inspect", image], label="image-inspect")[1])[0]
        RESULT["images"][image] = {"id": data["Id"], "repo_digests": data.get("RepoDigests"), "created": data["Created"]}
    save()
    cmd(["docker", "network", "create", "--internal", "--label", "vkr149delivery=" + STAMP, NETWORK])
    RESULT["network_created"] = True
    for role, alias, image, env in [
        ("pg", "postgres", "quay.io/debezium/example-postgres:3.6", ["POSTGRES_USER=postgres", "POSTGRES_PASSWORD=postgres"]),
        ("mysql", "mysql", "mysql:9.1", ["MYSQL_ROOT_PASSWORD=debezium", "MYSQL_DATABASE=target_db"]),
    ]:
        args = ["docker", "run", "-d", "--memory", "1g", "--cpus", "2", "--name", NAMES[role], "--label", "vkr149delivery=" + STAMP,
                "--network", NETWORK, "--network-alias", alias]
        for value in env: args += ["-e", value]
        args += [RESULT["images"][image]["id"]]
        cmd(args)
        CREATED.append(NAMES[role])
    wait_sql(pg)
    wait_sql(mysql)
    RESULT["versions"]["source_postgresql"] = pg("SELECT version();")[1].strip()
    RESULT["versions"]["target_mysql"] = mysql("SELECT version();")[1].strip()
    # This preparation uses only authored rows and precedes native capture startup.
    pg(ORACLE["schema_sql"] + ORACLE["seed_sql"])
    original = BASE / "artifact/data-replication/debezium-server/application.properties"
    conf = original.read_text() + "\ndebezium.source.table.include.list=inventory.delivery_items\n"
    config = BASE / "application149.properties"
    config.write_text(conf)
    os.chmod(config, 0o644)
    RESULT["adaptation"] = "Original source properties plus one table.include.list; unique private Docker network/aliases and no published host ports. Images run by local immutable ID. Table/expected states are AUTHORED."
    cmd(["docker", "run", "-d", "--memory", "1g", "--cpus", "2", "--name", NAMES["server"], "--label", "vkr149delivery=" + STAMP,
         "--network", NETWORK, "-v", str(config) + ":/debezium/config/application.properties:ro",
         RESULT["images"]["quay.io/debezium/server:nightly"]["id"]])
    CREATED.append(NAMES["server"])
    jrc, jout, jerr = cmd(["docker", "exec", NAMES["server"], "java", "-version"], check=False, label="container-java-version")
    RESULT["versions"]["server_java"] = {"returncode": jrc, "stdout": jout.strip(), "stderr": jerr.strip()}
    for phase in ORACLE["phases"]:
        if phase["name"] == "restart_then_insert":
            cmd(["docker", "restart", "--time", "20", NAMES["server"]], timeout=60)
        if phase["source_sql"]:
            pg(phase["source_sql"])
        check_phase(phase)
    RESULT["status"] = "FINITE_EXPECTED_STATES_MATCH"
except Exception as exc:
    RESULT["status"] = "FAILED_OR_INCOMPLETE"
    RESULT["failure"] = str(exc)
    print("FAILED: " + str(exc), flush=True)
finally:
    for name in CREATED:
        cmd(["docker", "logs", name], check=False, label="logs-" + name, timeout=30)
        cmd(["docker", "inspect", name], check=False, label="inspect-" + name)
    cleanup = {"run_id": STAMP, "containers": {}, "network": NETWORK, "no_host_ports_published": True}
    for name in reversed(CREATED):
        rc, _, err = cmd(["docker", "rm", "-f", "-v", name], check=False, label="cleanup-container")
        cleanup["containers"][name] = {"remove_exit": rc, "error": err.strip()}
    if RESULT.get("network_created"):
        rc, _, err = cmd(["docker", "network", "rm", NETWORK], check=False, label="cleanup-network")
        cleanup["network_remove_exit"] = rc
        cleanup["network_error"] = err.strip()
    rc, out, err = cmd(["docker", "ps", "-a", "--filter", "label=vkr149delivery=" + STAMP,
                        "--format", "{{.Names}}"], check=False, label="cleanup-verify")
    cleanup["remaining_owned_containers"] = out.splitlines()
    cleanup["no_owned_containers_remaining"] = rc == 0 and not out.strip()
    (BASE / "cleanup.json").write_text(json.dumps(cleanup, indent=2) + "\n")
    RESULT["finished_at_utc"] = datetime.datetime.now(datetime.timezone.utc).isoformat()
    save()
    print(json.dumps({"status": RESULT["status"], "phases": len(RESULT["phases"]), "cleanup": cleanup["no_owned_containers_remaining"]}), flush=True)
