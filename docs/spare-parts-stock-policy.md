# Spare parts stock policy (US27)

Spare parts stock is implemented in the `maintenance` bounded context (`SparePart`, `SparePartMovement`).
It talks to the other contexts only through their facades (`GymContextFacade`, `IamContextFacade`) and the
alert command service.

## Required database change BEFORE deploying (manual, one time)

Hibernate `ddl-auto=update` creates the two new tables (`spare_parts`, `spare_part_movements`) by itself, but it
never widens an existing MySQL `ENUM` column. `alerts.source` is `ENUM('ANOMALY','MAINTENANCE','SENSOR')`, so the
new `AlertSource.INVENTORY` value must be added by hand in every database that will run this version
(local, VM/staging, production). No migration runs automatically.

```sql
ALTER TABLE alerts
    MODIFY COLUMN source ENUM('ANOMALY','MAINTENANCE','SENSOR','INVENTORY') NULL,
    ALGORITHM=INSTANT;
```

`ALGORITHM=INSTANT` needs MySQL 8.0.12 or later. On older versions use `ALGORITHM=INPLACE, LOCK=NONE` instead.
With an explicit `ALGORITHM` MySQL refuses the statement if it cannot honour it, instead of silently copying the
table. Do not run it without the clause on a big table: MySQL could pick `COPY`.

Check the result:

```sql
SHOW COLUMNS FROM alerts LIKE 'source';
```

Expected: `Type = enum('ANOMALY','MAINTENANCE','SENSOR','INVENTORY')`, `Null = YES`, `Default = NULL`.
Running the statement twice is harmless (the second run changes nothing).

### What was measured (isolated MySQL 8.4, database created with develop, 300,006 existing alerts)

| | Before | After `ALGORITHM=INSTANT` |
|---|---|---|
| rows / content checksum of the whole table | 300,006 / same | 300,006 / same |
| rows per source (`NULL`, `ANOMALY`, `MAINTENANCE`, `SENSOR`) | 75,000 / 75,001 / 75,005 / 75,000 | identical |
| `INFORMATION_SCHEMA.INNODB_TABLES.TABLE_ID` | 1070 | 1070 (the table was not rebuilt) |
| `.ibd` file size | 37,748,736 B | 37,748,736 B |
| duration | | 0.00 s |

`INPLACE, LOCK=NONE` was also metadata-only on 8.4. For contrast, `ALGORITHM=COPY` took 0.34 s on the same data
because it rewrites every row; that is the case to avoid. Only the column definition changes: the existing values are
stored by position and `INVENTORY` is appended as the fourth member, so existing rows keep their meaning.

### Deployment order

1. Run the `ALTER TABLE` above on each database.
2. Merge `platform` (the backend deploy creates `spare_parts` and `spare_part_movements`).
3. Merge `webapp`.

Running the `ALTER` before the merge is safe: the code that is deployed today never writes `INVENTORY`, reads
`alerts.source` only as one of the three old values, and an `ENUM` that only gains a member at the end is a
metadata change that does not touch data or block readers and writers.

If the platform is deployed WITHOUT the `ALTER`:

- The application starts and logs a warning once, from a read-only check (`AlertSourceSchemaCheck`):
  `The database column alerts.source cannot store [INVENTORY] ... Run the ALTER TABLE in docs/spare-parts-stock-policy.md; this check does not change the schema.`
  The check only reads `INFORMATION_SCHEMA`; it never modifies anything.
- Registering a usage keeps working. Creating the restock alert fails, is logged as an ERROR with the reason
  (`Data truncated for column 'source'`) and the part stays pending, see "Failure of the alert" below.
  After the `ALTER`, the next usage creates the alert; nothing has to be repaired by hand.

## Endpoints

| Method | Path | Role | Result |
|---|---|---|---|
| POST | `/api/v1/maintenance/spare-parts` | ADMIN | 201; 400 invalid; 403 branch not of the admin's gym; 409 name already used in the branch |
| GET | `/api/v1/maintenance/spare-parts?branchId=` | ADMIN | parts of the branch, each with `lowStock` |
| POST | `/api/v1/maintenance/spare-parts/{id}/restock` | ADMIN | 200; 400 quantity < 1 |
| POST | `/api/v1/maintenance/spare-parts/{id}/adjustments` | ADMIN | 200 signed correction with a mandatory reason; 409 would leave negative stock |
| PATCH | `/api/v1/maintenance/spare-parts/{id}/minimum-level` | ADMIN | 200; 400 negative |
| GET | `/api/v1/maintenance/spare-parts/{id}/movements` | ADMIN | audited history (USAGE, RESTOCK, ADJUSTMENT) with the stock after each movement |
| GET | `/api/v1/maintenance/tickets/{ticketId}/spare-parts` | ADMIN, TECHNICIAN | parts of the ticket's branch that can be picked |
| GET | `/api/v1/maintenance/tickets/{ticketId}/spare-part-usages` | ADMIN, TECHNICIAN | usages registered in the ticket |
| POST | `/api/v1/maintenance/tickets/{ticketId}/spare-part-usages` | ADMIN, TECHNICIAN | 201; 409 not enough stock (stock intact); 422 ticket not in progress or part of another branch |

Technicians may only act on their own tickets; an administrator only on his gym's branches.

## Rules (decisions, not literal US27 criteria)

- Stock is per (branch, part name). Names are unique within a branch, up to 80 characters.
- A usage takes the quantity the technician reports, at least 1 (default 1), and is only accepted while the ticket
  is `IN_PROGRESS`. There is no "critical part" flag: the alert applies to every part.
- Not enough stock gives 409 and leaves the stock and the history untouched.
- Usages are never reversed. A wrong count is corrected by the administrator with an `ADJUSTMENT`, which is audited
  (who, when, reason, stock after).
- The restock alert is due when `quantityOnHand <= minimumLevel` and no alert has been created for the part since the
  stock was last above the minimum. It fires once and is re-armed when a restock, an adjustment or a higher
  minimum level puts the stock back above the minimum.
- Concurrency: the usage reads the part with `SELECT ... FOR UPDATE` inside one transaction. Verified against MySQL
  with 30 simultaneous usages of 1 unit on a part with 10 units: exactly 10 succeeded, 20 got 409, stock 0, 10
  `USAGE` movements, one alert.

## The alert (extends US46)

- The `.feature` mentions "the purchasing department". That role does not exist in SpotTrack, so the alert goes to the
  gym administrator through the alert center (`source = INVENTORY`, severity `WARNING`).
- Message: `Low stock of "<part>" at "<branch>": N unit(s) left, minimum level M.`
  The alert is attached to the equipment of the ticket that used the part.
- It respects the administrator's notification preference (`notifyOnWarning`). If the alert is muted nothing is
  created and, because no alert exists, the part is not marked: the low stock stays visible in the inventory list
  (`lowStock = true`) and the next usage evaluates again.
- A gym without an administrator also creates nothing (same effect).
- The quote/analytics side (US18) is not touched.

### Failure of the alert

The usage is committed first. The alert is raised afterwards, in its own transaction, by an `AFTER_COMMIT` listener
(`SparePartLowStockAlertEventHandler` -> `SparePartCommandService.handle(RaiseLowStockAlert)`), so:

- a failure creating the alert never rolls back the registered usage or the deduction;
- the part is flagged `low_stock_alert_raised` only if the alert was created;
- the failure is logged at ERROR with the reason, and the next usage retries while the stock is still at or below
  the minimum (an `UnexpectedRollbackException` is translated to the `alerts.source` explanation above);
- the handler never throws into the caller.

Known caveat: if many technicians push usages of the same low-stock part at the same instant, the raise handlers
queue on the part's row lock and each holds a connection (pool of 10, 3 s wait). Some can time out; that is logged and
retried at the next usage, and in the burst test above exactly one alert was created.

## Seed data

`DevDataSeeder` (dev profile) and `RealisticDataSeeder` create stock lines for the seeded branches; the realistic
seeder sizes them from the simulated consumption (minimum = 2 weeks, stock = 6 weeks, an assumed lead time used only
for the seed). `DemoDataSeeder` and production seed nothing.

Tests: `SparePartTest`, `SparePartCommandServiceImplTest`, `SparePartLowStockAlertEventHandlerTest`,
`AlertSourceSchemaCheckTest`, `SparePartsControllerTest`. The Cucumber scenarios in
`us27_spare_parts_stock.feature` stay `@wip` until the runner exists (TA-18).
