<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# Eligibility feeds

An eligibility feed keeps the platform's eligibility in step with an insurance company's own system. The insurer
keeps its **active eligibility** in one flat table, `dbo.eligibility_member` of the standard
**`EligibilityImportFeed`** database on its own SQL Server: one row per member per plan. The FHIR server reads that table on a schedule, or when an administrator clicks **Run now**, and adds, updates
or ends patients and coverage to match. Everything that checks eligibility (the portal, `CoverageEligibilityRequest/$submit`,
the X12 270/271 gateway) then answers from current data.

Each insurer is one **source**, with its own connection, and a source can only change its own members.

## How a sync works

1. The whole table is read (`SELECT * FROM <table>`). Rows with missing or wrong values are **rejected** and listed in
   the run's report; the rest are applied.
2. Each member becomes a **Patient** and each member-plan row a **Coverage**:
   - the Patient is identified by `urn:eligibility-feed:<source>:member|<member_id>`, the Coverage by
     `urn:eligibility-feed:<source>:coverage|<member_id>:<plan_code>` and carries the member id as the platform's
     `urn:fhir-portal:member-id` (which the X12 gateway returns as the member's own id) and `subscriberId`;
   - tagged `urn:eligibility-feed|<source>`;
   - the Coverage's payor is the source's insurance company, subscriber and policy holder are the subscriber's Patient.
3. **New** members and plans are created. **Changed** data is updated: the insurer's table wins for the fields it
   carries (name, contract number, birth date, gender, address, phone, email, plan, group, dates, status, copays). Anything the table
   does not carry, such as a note or a fax number added in the portal, is kept. **Unchanged** records are not written.
4. A coverage of this source whose row is **no longer in the table** is cancelled, with an end date of the sync day.
   **Safety limit:** if that would end more than `max-end-percent` (default 20%) of the source's active coverages,
   for example because the insurer's table was emptied by a failed load, nothing is ended and the run is a
   **warning**. Check the table, then run again (or raise the limit for an expected large change).
5. The run is recorded as an `AuditEvent` (type `urn:payerdb:codes|eligibility-feed-run`) with counts and the first 50
   rejected rows. The Administration page shows the latest runs.

A member who comes back into the table gets the coverage re-activated with the dates from the table. Rows with status
`cancelled`, `terminated` or `inactive` (or a `coverage_end` in the past) also end the coverage.

## The table

The standard is the **`EligibilityImportFeed`** database with the table **`dbo.eligibility_member`**;
`sql/create_eligibility_import_feed.sql` creates both on the insurer's SQL Server (only what does not exist yet).
Another database (the source's `url`) or table / view name (the source's `table`) works too. Column names matter;
their order does not.
`sql/sample_eligibility_import_feed.sql` adds fictitious members of the "Sample Payer" test insurer for trying it out.

| Column | Required | Meaning |
|---|---|---|
| `member_id` | yes | The member's own id (X12 2100C/D NM109). With `plan_code`, unique in the table. |
| `contract_no` | | Contract number: letters, digits, `-`, `_`, `.` (up to 64). Stored on the patient as identifier `urn:fhir-portal:contract`, the contract number the portal shows and searches by. Empty = the patient's contract number is kept. |
| `subscriber_id` | | The subscriber's member id; empty = the member is the subscriber. |
| `relationship_code` | | X12 `18` self, `01` spouse, `19` child, `53` life partner, `G8` other (or the words). Empty = self for the subscriber. |
| `dependent_sequence` | | `00` subscriber, `01`, `02` ... dependents. |
| `last_name`, `first_name` | yes | |
| `middle_name`, `name_suffix` | | |
| `birth_date` | yes | `DATE`, or text `yyyy-mm-dd` / `yyyymmdd`. |
| `gender` | | `M`, `F`, `U` (or `male`, `female`, `other`, `unknown`). |
| `address_line1`, `address_line2`, `city`, `state`, `postal_code` | | Home address. |
| `phone`, `email` | | |
| `group_number`, `group_name` | | Employer group. |
| `plan_code` | yes | The plan. When an `InsurancePlan` has this identifier, eligibility answers include its benefits. |
| `plan_name`, `coverage_type`, `network` | | `coverage_type`: medical, dental, vision ... |
| `coverage_start` | yes | First day of coverage. |
| `coverage_end` | | Last day; empty = open ended. |
| `status` | | `active` (default); `cancelled`, `terminated`, `inactive` end the coverage. |
| `copay_amount`, `specialist_copay_amount`, `emergency_copay_amount`, `deductible_amount` | | Amounts in USD. |

Other columns (such as `last_modified`) are ignored.

## Setting up a source

1. **The insurer** creates the `EligibilityImportFeed` database (`create_eligibility_import_feed.sql`) and keeps
   `dbo.eligibility_member` current from its own system, for example with a nightly job.
2. **A read-only login** for the FHIR server: `GRANT SELECT ON dbo.eligibility_member TO eligibility_reader`.
3. **The insurance company** must exist in the FHIR store as an Organization (Administration → Insurance companies).
   For the X12 gateway it also needs its payer id identifier.
4. **Administration → Feed sources** (with the platform folder, see ADMINISTRATION.md): add the source there, no
   restart needed. Without the platform folder, the FHIR server's `config/secrets.yaml` gets one entry per insurer, then
   restart the server:

   ```yaml
   eligibility-feed:
     sources:
       - name: sample-payer                         # permanent: part of the identifiers, never change it
         insurer: "urn:fhir-portal:payer-id|990000001" # or Organization/<id>
         url: jdbc:sqlserver://dbhost:1433;databaseName=EligibilityImportFeed;encrypt=true;trustServerCertificate=false
         username: "eligibility_reader"
         password: "..."
         table: dbo.eligibility_member                  # the default; set it only for another name or a view
         max-end-percent: 20
   ```

5. **Administration page → Eligibility feeds**: the source appears with **Run now** and its schedule
   (manual only, every 15 minutes, every hour, every 6 hours, or daily at a time). Schedules are kept in the FHIR
   store (one `Endpoint` per source) and survive restarts. Turning a schedule off = **Manual only**.

Any number of insurers can be connected this way; each runs on its own schedule. Runs never overlap: one worker runs
them one after the other.

## Operations (administrators only)

| Operation | Parameters | Result |
|---|---|---|
| `GET/POST [base]/$eligibility-feed-status` | `runs` (default 20) | Each source (schedule, last and next run, running) and the latest runs |
| `POST [base]/$eligibility-feed-run` | `source`, `wait` (true = run in the request and return the counts), `requestedBy` | Starts a sync |
| `POST [base]/$eligibility-feed-schedule` | `source`, `schedule` (cron with seconds, e.g. `0 30 2 * * *`; leave out for manual only) | Saves the schedule |

The SMART rules allow server operations only to the administrator role (`fhir-admin`).

## Notes

- **Size:** every run reads the whole table and compares it with what the feed wrote before; only differences are
  written, in transactions of 200 records. Tens of thousands of members per source are fine; run very large feeds
  less often (for example daily at night).
- **One server:** schedules run inside the FHIR server. If you ever run several FHIR server instances against one
  database, enable the scheduler on one of them only (`ELIGIBILITY_FEED_SCHEDULER=false` on the others).
- **Not merged with other records:** a feed's patients are its own; a person who is also in the payer database import
  or was added by hand is a separate Patient.
- **Server settings:** `eligibility-feed.scheduler-enabled` (default true) and `scheduler-tick-seconds` (default 60)
  in `application.yaml`.
