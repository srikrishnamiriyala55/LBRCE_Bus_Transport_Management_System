# Official college transport import

Source: https://www.lbrce.ac.in/studentcorner_pages/transportation.php

Catalog captured on 2026-11-01: 36 routes, 346 unique route stops. Source
spelling and published order are retained. The duplicate RANGAPURAM entry
within J8 is merged. The user confirmed on 2026-11-01 that J13 KUSUMAHARA's
correct fare is INR 27,000. The catalog and production boarding point were
corrected and the stop activated; the obsolete verification note was removed.

`frontend/src/data/collegeTransportCatalog.json` is the shared source catalog.
The admin bus view uses actual database stops/fares and matches published pickup
times from this catalog. Editing the database does not change the source catalog.

## Controlled one-time migration

The script reads credentials from `BTMS_DB_HOST`, `BTMS_DB_PORT`, `BTMS_DB_USER`,
`BTMS_DB_NAME` and the MySQL client's `MYSQL_PWD` environment variable.

Run `python scripts/migrate_official_transport.py` for a read-only preview.
Review the SQL and CSV files in the newly printed `tmp/official-transport-*`
directory. Student CSVs contain sensitive identifiers and are gitignored.

Only after the exact preview is approved, use `--apply`. This first dumps the
database, encrypts the dump with Windows DPAPI for the current Windows user,
and then runs the migration transaction. Keep access to that Windows account
to recover the backup. No secrets are embedded in the script.

The replacement keeps existing bus IDs and in-charge assignments. Exact stop
names on the chosen official bus are matched; other old demo stops are assigned
deterministically to valid stops of that bus and explicitly marked
`demo-reassignment` in the CSV. These assignments are demonstration data, not
verified commuting locations. They require review before real operations.

Current-year route snapshots are refreshed. Older immutable snapshots are kept.
Historical master foreign keys point to the replacement official bus/stops;
historical screens must continue using snapshots. Existing charged fees,
payments and pass records are retained; new applications use published fares.

New buses use the existing application's 50-seat default because capacities
are absent from the source. College staff must verify capacities and assign
in-charges to newly added buses before accepting real applications.

Before commit the script verifies bus/stop consistency, available capacity,
financial totals and counts of applications, allocations, payments and passes.
Any SQL error or failed validation rolls the transaction back. It refuses to
run on a fleet that no longer matches the reviewed legacy bus numbers.

The user approved the preview and production execution completed on 2026-11-01.
The encrypted backup, applied SQL and mapping CSVs are in
`tmp/official-transport-20261101-180130/`. The native mysqldump client stalled;
the working mysql client was used instead for a consistent-snapshot SQL export,
with binary-safe encoding of photos and numeric values. The dump was encrypted
with Windows DPAPI before the migration began.

Use `before-restorable.sql.dpapi` for recovery. A follow-up backup validation
excluded the stored generated-column values from INSERT statements (MySQL
recomputes these automatically). The original encrypted export is also retained.
Post-migration checks: 36 buses, zero legacy operational bus numbers, 346 stops,
168 allocations, 37 payments, 25 passes, zero inconsistent bus/stop links, and
13 preserved in-charge assignments. The 23 new buses need college assignments.
