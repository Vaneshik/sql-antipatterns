# Native result-delivery material, cycle 149

The public example is pinned in acquisition.json. Retained source bytes are under artifact/. The selected compact example runs native Debezium Server JDBC from PostgreSQL to MySQL without Kafka. It is an alternate implementation of the complete change-to-readable-copy job, not a Kafka Connect or Feldera issue7750 reproduction.

expected.json contains the AUTHORED oracle, fixed before any database output. run.py uses only uniquely named own containers and an internal network, no host-published ports, 1GiB/2CPU limits per container, and synthetic data. It records exact Docker/SQL commands, stdout/stderr and cleanup. It runs pulled images by immutable local ID and records repository digests.

The required images are quay.io/debezium/example-postgres:3.6, mysql:9.1 and quay.io/debezium/server:nightly as documented by the pinned example. Tag3.6 identifies the Debezium example image, not the PostgreSQL server version. The actual SQL server versions and resolved digests must be read from results.json if the native run completes.

Image acquisition attempts and actual failure/retry outcomes are in pulls.json. See results.json for native execution status if present; the existence of this script is not a claim it has run or passed. If all required images are available, the bounded reproduction command is:

```sh
python3 experiments/149/result-delivery/run.py
```

This retains the predeclared oracle. Source capture does not require running any external repository script. A finite match would establish only these converged states/reader results, not exactly-once delivery, transaction atomicity, performance superiority or human benefit.

Actual outcome: native run NOT STARTED. Two terminal Debezium Server image acquisition failures prevented closure. No own containers/networks were created. Source/target image cache remains explicitly retained; no shared image pruning occurred. Temporary git clone removed only after retained source hashes were rechecked. See results.json, pulls.json and cleanup.json.
