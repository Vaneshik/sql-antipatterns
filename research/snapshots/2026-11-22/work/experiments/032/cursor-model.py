"""Finite arithmetic illustration of Twenty issue27804, not an app/SQL run."""
import json

# Fractional second in microseconds; UUID lexical order from the source issue.
a = {"name": "A", "us": 123100, "id": "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee"}
b = {"name": "B", "us": 123900, "id": "11111111-1111-4111-8111-111111111111"}
rows = [a, b]
ordered = sorted(rows, key=lambda r: (r["us"], r["id"]))
cursor = ordered[0]
bucket_start = (cursor["us"] // 1000) * 1000

def reported_bucket_continuation(row):
    return row["us"] >= bucket_start + 1000 or (
        bucket_start <= row["us"] < bucket_start + 1000
        and row["id"] > cursor["id"]
    )

def exact_continuation(row):
    return (row["us"], row["id"]) > (cursor["us"], cursor["id"])

result = {
    "source": "https://github.com/twentyhq/twenty/issues/27804",
    "status": "AUTHORED_FINITE_MODEL_OF_SOURCE_REPORTED_CONDITIONS",
    "input": rows,
    "ordered_names": [r["name"] for r in ordered],
    "cursor_bucket_start_us": bucket_start,
    "reported_bucket_next_page": [r["name"] for r in ordered if reported_bucket_continuation(r)],
    "exact_order_next_page": [r["name"] for r in ordered if exact_continuation(r)],
    "scope": "Non-NULL ascending keys only; one reported source instance. No GraphQL, driver, ORM, SQL, DB or original implementation executed. Exact comparator is an illustration, not the merged fix or universal repair.",
}
print(json.dumps(result, indent=2))
