# List query performance

How `GET /api/incidents` behaves with **1,000,000 incidents** in one agency, measured with
`EXPLAIN (ANALYZE, BUFFERS)` and end-to-end timings through the HTTP layer.

## Environment (read the numbers with this in mind)

- **Embedded PostgreSQL 16.16** (zonky binaries, Windows build) started by the `local` profile,
  `shared_buffers=256MB`, `work_mem=16MB`, everything else default. Not a tuned server.
- Dev desktop: AMD Ryzen 7 5800X3D (8 cores), 16 GB RAM, NVMe SSD, Windows 11. The app and the
  database run on the same machine.
- Data: 1,000,030 incidents for agency 1 (the 30 seeded plus 1,000,000 synthetic ones); table
  plus indexes are 721 MB. The data set fits in RAM, and every query is run once before
  measuring, so all plans below are **warm cache** (`shared hit`, no disk reads). Cold-cache
  and production-hardware numbers will be different. Only the relative picture carries over.
- Synthetic data distribution: one incident per minute, going back about 2 years. 97% `CLOSED`,
  1% each `NEW` / `DISPATCHED` / `ON_SCENE`. Priorities P1 10%, P2 20%, P3 40%, P4 30%.
  The bulk loader inserted 1M rows (with all 7 indexes in place) in **59 s**.

## How to reproduce

```bash
mvn verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ListQueryPerformanceCheck
# full plans: target/perf/perf-report.txt
```

`ListQueryPerformanceCheck` starts the app with the `local,perf` profiles (the `perf` profile
runs `PerfDataRunner`, which calls `IncidentBulkGenerator`). It then runs the queries below and
times the real endpoint. The SQL has the same shape as the query Hibernate produces from
`IncidentSearchRepositoryImpl`. To load the data into a running dev instance instead, use
`mvn spring-boot:run -Dspring-boot.run.profiles=local,perf` (`PERF_INCIDENTS` sets the count).

## Results

Page size 50; the query fetches 51 rows, and the extra row tells it whether there is a next page.
There is no `COUNT(*)`.

| # | Query | Plan | Rows read | Buffers | Execution |
|---|---|---|---|---|---|
| 1 | First page, no filter | Index Scan `ix_incidents_agency_created` | 51 | 8 | **0.058 ms** |
| 2 | Deep page, keyset (after row 500,000) | Index Scan, `created_at <= :t` as index bound | 52 | 8 | **0.053 ms** |
| 3 | Same deep page with `OFFSET 500000` (comparison only) | Index Scan, reads and throws away 500k rows | 500,051 | 15,484 | **208.9 ms** |
| 4 | `status=NEW & priority=P1`, first page | Index Scan `ix_incidents_agency_status_priority_created` | 51 | 55 | **0.071 ms** |
| 5 | `status=NEW,DISPATCHED,ON_SCENE` (open board) | Index Scan `ix_incidents_agency_created` + filter | 1,595 | 56 | **0.282 ms** |
| 6 | `priority=P1`, deep keyset page | Index Scan `ix_incidents_agency_priority_created` | 51 | 17 | **0.087 ms** |
| 7 | `q=oak` (about 6% of rows match) | Index Scan in list order + filter | 921 | 35 | **1.23 ms** |
| 8 | `q=ref 777777` (1 matching row) | BitmapOr over the two trigram GIN indexes, sort | 1,120 rechecked | 1,487 | **13.4 ms** |

End to end (`GET /api/incidents`, MockMvc so no network, including JWT check, Hibernate, the
second query for `assignedUnits` and JSON; 25 runs after 5 warm-up runs):

| Request | median | p95 |
|---|---|---|
| first page | 5.46 ms | 11.17 ms |
| deep keyset page | 4.80 ms | 5.20 ms |
| `status=NEW&priority=P1` | 4.73 ms | 5.44 ms |
| `status=NEW,DISPATCHED,ON_SCENE` | 4.57 ms | 5.03 ms |
| `q=oak` | 5.49 ms | 6.45 ms |

Most of the roughly 5 ms is application overhead: JWT verification, Hibernate hydration and
serialisation. The database's share is well under a millisecond.

## What the plans show

**Keyset vs OFFSET (rows 2 and 3).** Both return the same 51 rows at depth 500,000. With
keyset, the cursor turns into an index bound (`Index Cond: created_at <= ...`), so PostgreSQL
starts reading right where the previous page stopped. It touches 8 buffers and takes the same
time as page 1. `OFFSET` has to walk 500,051 index entries and join them all before it can
throw them away: about 3,900x slower (209 ms) and about 1,900x the buffer reads. It gets
linearly worse with depth. OFFSET pages also shift when new incidents arrive at the top, so a
user paging through would see duplicates. Keyset pages don't shift (the integration test
`keysetPagesAreStableAndDoNotOverlap` checks this).

**Why the cursor predicate is written the way it is.** The predicate is
`created_at <= :t AND (created_at < :t OR id < :id)`. That means the same as
`(created_at, id) < (:t, :id)`, and JPA Criteria can express it. The plain OR form
`created_at < :t OR (created_at = :t AND id < :id)` gives no index bound: PostgreSQL would scan
from the newest row and filter, which is OFFSET-like cost for deep pages. The redundant
`created_at <= :t` provides the bound. The OR then removes at most the rows with the same
timestamp (`Rows Removed by Filter: 1`).

**Filters (rows 4 to 6).** Equality filters on status and/or priority use the composite indexes
`(agency_id, status[, priority], created_at DESC, id DESC)`. The rows come out already in list
order, so there's no sort and the `LIMIT` stops early, even for rare combinations (`NEW`+`P1`
is about 0.1% of rows). A multi-value status filter (row 5) can't use one ordered range on
PostgreSQL 16. The planner walks the main index and filters instead. That's cheap here because
open incidents are 3% of rows and concentrated near the top. If the open set were sparse
(a very old backlog), a partial index `WHERE status <> 'CLOSED'` would be the next step.

**Text search (rows 7 and 8).** `q` becomes `lower(col) LIKE '%q%'`, which matches the
`gin_trgm_ops` expression indexes. The planner chooses per term. A common term ("oak") is
found faster by walking the ordered index and filtering, because 51 hits turn up within about
900 rows. A rare term uses a BitmapOr over both trigram indexes and sorts the few matches.
Without the trigram indexes, row 8 would be a sequential scan of 721 MB. The 13 ms mostly comes
from the synthetic descriptions: all of them contain "ref <number>", so the trigrams for
`ref 777777` are not very selective (1,120 candidate rows to recheck). Real free text would do
better.

**No N+1.** The page query fetch-joins `created_by` (Memoize shows 50 cache hits of 51), and
`assignedUnits` for the whole page come from one extra query
(`IncidentAssignmentRepository.findActiveByIncidentIds`). So it's two queries per page,
whatever the page size.

## Caveats

- Warm cache only. A cold first page still reads only about 8 index and heap pages, but the
  deep OFFSET query would add real I/O on top of its 209 ms.
- One agency holds all 1M rows. Every index leads with `agency_id`, so more tenants don't slow
  down any one tenant's queries.
- Write cost: seven indexes on `incidents` (two of them GIN) make inserts more expensive. At
  dispatch-board volumes (thousands of incidents per day) that cost is negligible. The bulk load
  still managed about 17k rows/s.
