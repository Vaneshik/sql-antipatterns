"""Exercise the installed engine through the skill from a directory outside the checkout."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
CHECK = ROOT / "skills/sql-antipatterns/scripts/check.py"


def main():
    with tempfile.TemporaryDirectory() as work:
        root = Path(work)
        ddl = root / "example schema.sql"
        source = root / "sample.sql"
        marker = "private_12aЖ"
        ddl.write_text(f'CREATE TABLE "{marker}" (id INT PRIMARY KEY, label text);', encoding="utf-8")
        sql = f"""-- {marker}
SELECT DISTINCT id FROM "{marker}" WHERE label = $body$ {marker};$body$;"""
        source.write_text(sql, encoding="utf-8")

        def run(*args, stdin="", code=0):
            p = subprocess.run([sys.executable, "-I", "-S", "-B", CHECK, *args], cwd=root,
                               input=stdin, capture_output=True, timeout=60, encoding="utf-8")
            if p.returncode != code or marker in p.stderr or "--details" not in args and marker in p.stdout:
                raise RuntimeError(f"Unexpected exit ({p.returncode}) or echoed input")
            return json.loads(p.stdout)

        private = ["--private"] if "--private" in sys.argv else []
        report = run(*private, "--schema", ddl, source)["results"][0]
        if not (report["status"] == "planned" and report["rewrite"] and report["line"] == 2):
            raise RuntimeError("Unexpected declared-schema analysis")
        changed = run(*private, "--details", "--schema", ddl, stdin=sql)["results"][0]["sql"]
        if marker not in changed or "DISTINCT" in changed:
            raise RuntimeError("Missing or incomplete local preview")
        response = run(*private, stdin=f"{sql}\nUPDATE x SET n = 1; SELECT 1 WHERE NULL = 1; SELECT '{marker}", code=1)
        if response["status"] != "partial" or any(item["rewrite"] for item in response["results"]):
            raise RuntimeError("Untrusted or malformed SQL received a rewrite")
        if run(*private, "--schema", source, source, code=2)["status"] != "invalid-schema":
            raise RuntimeError("Non-DDL schema accepted")
        print("PASS  Local CLI, Unicode, redaction, stdin, opt-in SQL, no guessed keys, invalid input",
              "with network denied" if private else "")


if __name__ == "__main__":
    main()
