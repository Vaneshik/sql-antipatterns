#!/usr/bin/env python3
"""Check PostgreSQL scripts without a database. Only --details may return source-derived text."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys

DEMO = Path(__file__).resolve().parents[3] / "demo"
LIMIT = 1024 * 1024


def error(status):
    print(json.dumps({"status": status}))
    return 2


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--schema", type=Path, help="Local CREATE TABLE declarations. Never executed.")
    parser.add_argument("--details", action="store_true", help="Include explanations and SQL, which may contain private data.")
    parser.add_argument("--private", action="store_true", help="Require a network-denied macOS sandbox before reading input.")
    parser.add_argument("files", nargs="*", type=Path, help="UTF-8 SQL files in order, or stdin when omitted.")
    args = parser.parse_args()
    env = {k: os.environ[k] for k in ("PATH", "JAVA_HOME", "LANG", "LC_ALL", "TMPDIR") if k in os.environ}
    if args.private:
        sandbox = "/usr/bin/sandbox-exec"
        if sys.platform != "darwin" or not os.access(sandbox, os.X_OK):
            return error("private-mode-unavailable")
        argv = sys.argv[1:]
        argv.remove("--private")
        # No fallback to a normal process if the operating system refuses the sandbox.
        try:
            child = subprocess.run([sandbox, "-p", "(version 1)(allow default)(deny network*)",
                                    sys.executable, "-I", "-S", "-B", __file__, *argv],
                                   env=env, capture_output=True)
        except OSError:
            return error("private-mode-unavailable")
        if child.returncode not in (0, 1, 2) or not child.stdout:
            return error("private-mode-unavailable")
        sys.stdout.buffer.write(child.stdout)
        return child.returncode

    jar = DEMO / "target/sql-demo.jar"
    if not jar.is_file():
        return error("missing-engine")
    env["PATH"] = str(DEMO / "target/analysis-venv/bin") + os.pathsep + os.environ.get("PATH", os.defpath)
    java = str(Path(env["JAVA_HOME"]) / "bin/java") if env.get("JAVA_HOME") else "java"
    if len(args.files) > 256:
        return error("too-many-files")
    remaining = LIMIT

    def read(path):
        nonlocal remaining
        if path is None:
            data = sys.stdin.buffer.read(remaining + 1)
        else:
            if not path.is_file():
                raise OSError("file required")
            with path.open("rb") as stream:
                data = stream.read(remaining + 1)
        remaining -= len(data)
        if remaining < 0 or b"\0" in data:
            raise ValueError("input size or NUL")
        return data.decode("utf-8-sig")

    try:
        ddl = read(args.schema) if args.schema else None
        files = [read(path) for path in args.files] if args.files else [read(None)]
    except OSError:
        return error("unreadable-input")
    except ValueError:
        return error("input-too-large" if remaining < 0 else "invalid-encoding")

    payload = json.dumps(dict(files=files, schema=ddl, details=args.details)).encode()
    try:
        child = subprocess.run([java, "-Xmx512m", "-XX:-UsePerfData", "-cp", jar,
                                "io.github.vaneshik.sqlantipatterns.LocalCheck"],
                               input=payload, capture_output=True, env=env, timeout=180)
        if child.returncode:
            return error("engine-failed")
        result = json.loads(child.stdout)
    except subprocess.TimeoutExpired:
        return error("timeout")
    except (OSError, ValueError):
        return error("engine-unavailable")
    sys.stdout.buffer.write(json.dumps(result, ensure_ascii=False).encode("utf-8") + b"\n")
    return {"ok": 0, "partial": 1}.get(result["status"], 2)


if __name__ == "__main__":
    sys.exit(main())
