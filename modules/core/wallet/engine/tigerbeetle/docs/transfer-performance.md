# Wallet requestor load test with 30 workers

Local comparison on 16 December 2026. The workload uses three wallets, with ten workers per direction on a circular route. Each payment includes reserve and commit through NATS. The reported rate excludes setup and final balance and history checks. Both engines use the same Wallet domain database code.

## Longer runs without instrumentation

The replier used 20 domain write connections for both engines and 10 additional engine connections for MySQL. Each worker issued 100 payments. The comparison excludes an initial MySQL run that stopped on a deadlock, described below.

| Engine | Payments | Elapsed | Transfers per second |
| --- | ---: | ---: | ---: |
| MySQL, first rerun | 3,000 | 5.602 s | 535 |
| MySQL, second rerun | 3,000 | 5.499 s | 546 |
| TigerBeetle | 3,000 | 6.159 s | 487 |

In the initial MySQL run, InnoDB reported that reserve held a wallet lock while inserting a reservation and commit held a reservation lock while waiting for a wallet. Migration `V1_13__sp_commit_transfer_lock_order.sql` makes commit read the participant IDs without locking, acquire both wallets in the same order as reserve, then conditionally claim the unchanged pending reservation before moving funds. A concurrent duplicate cannot pass the conditional update twice. The claim rolls back if any subsequent step fails.

The successful runs each had 3,000 matched load-test payments, one successful integration-test payment, one rejected reservation and an empty recovery queue.

## Pool comparison

Each result is completed payments per second in one instrumented run of 753 transfers. The middle MySQL column isolates transaction consolidation. The final MySQL column includes the lock-order fix. The MySQL engine has a separate pool for stored procedures. TigerBeetle only uses the Wallet domain pool for MySQL writes.

| Domain write pool | MySQL engine pool | MySQL before | MySQL consolidated | MySQL final | TigerBeetle before | TigerBeetle final |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 2 | 2 | 286 | 299 | 334 | 141 | 148 |
| 5 | 2 | 305 | 315 | 364 | 288 | 163 |
| 10 | 2 | 311 | 304 | 367 | 360 | 332 |
| 20 | 2 | 324 | 313 | 355 | 405 | 418 |
| 20 | 10 | 384 | 399 | 459 | — | — |

Temporary timing probes measured 5,271 domain write connection checkouts before consolidation and 3,012 after it in each run. Each TigerBeetle run made 1,506 client calls. All 753 commitments in every run matched the source, destination and amount of their history records. Confirmed payments after consolidation made no inserts or deletes in `wlt_history_recovery`.

With two domain connections, the updated TigerBeetle path waited an average of 153.1 ms per payment for domain connections. At 20 connections the wait fell to 1.8 ms. In the updated MySQL path with 20 domain connections, increasing the engine pool from two connections to ten reduced average engine connection wait from 63.6 ms to 10.3 ms.

The largest throughput changes came from pool sizing. The transaction changes reduced checkouts consistently, but rates varied and some short runs regressed. For example, at five domain connections TigerBeetle's average domain wait increased from 48.5 ms to 101.6 ms. These single-host runs do not establish production sizing or a sustained throughput limit.

## Repeating the workload

Start one Wallet replier on an isolated NATS test subject space with a fresh MySQL schema and, for TigerBeetle, a dedicated test ledger. Select `WALLET_OPERATION_ENGINE=mysql` or `WALLET_OPERATION_ENGINE=tigerbeetle`. Set both `WRITE_DB_MIN_POOL_SIZE` and `WRITE_DB_MAX_POOL_SIZE` to the domain pool size. For MySQL also set `MYSQL_WALLET_DB_MIN_POOL_SIZE` and `MYSQL_WALLET_DB_MAX_POOL_SIZE` to the engine pool size. Restart the replier between configurations.

Run from the repository root with the replier already listening. Each round sends three transfers across the three routes. Set rounds to 1,000 for a 3,000-payment run.

```sh
mvn -f modules/pom.xml -pl :mojave-core-wallet-intercom-requestor -am test \
  -Dtest=WalletCommandsRequestorLT -Dsurefire.failIfNoSpecifiedTests=false \
  -Dwallet.load.workers=30 -Dwallet.load.rounds=251 \
  -Dwallet.test.nats.url=nats://localhost:4222
```

The test creates real records. Use a test ledger that can retain the transfers. The command reports throughput without the temporary profiling agent.
