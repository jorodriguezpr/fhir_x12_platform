-- Copyright 2026 Jose Rodriguez Arroyo
-- Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
-- SPDX-License-Identifier: Apache-2.0
-- =====================================================================
-- EligibilityImportFeed: the standard eligibility import database
-- =====================================================================
-- Each insurance company keeps its ACTIVE eligibility in dbo.eligibility_member of an EligibilityImportFeed
-- database on its own SQL Server: one row per member (subscriber or dependent) per plan. The FHIR server reads
-- the whole table on every sync (manual or scheduled) and adds, updates or ends patients and coverage to match.
-- See docs/ELIGIBILITY-FEED.md.
--
--   sqlcmd -S <server> -E -b -i create_eligibility_import_feed.sql
--
-- Creates the database and the table only when they do not exist yet, so it is safe to run again.
-- (Another database name works too: change the two names below and the source's url.)
--
-- Required columns: member_id, last_name, first_name, birth_date, plan_code, coverage_start.
-- The other columns are optional: an insurer may also expose a view with only some of them.
-- =====================================================================

SET NOCOUNT ON;
GO

IF DB_ID('EligibilityImportFeed') IS NULL
BEGIN
    CREATE DATABASE EligibilityImportFeed;
    PRINT 'Database EligibilityImportFeed created.';
END
GO

USE EligibilityImportFeed;
GO

IF OBJECT_ID('dbo.eligibility_member', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.eligibility_member (
        member_id               VARCHAR(80)    NOT NULL,  -- the member's own id (X12 NM109)
        contract_no             VARCHAR(64)    NULL,      -- contract number (letters, digits, - _ .); the portal searches by it
        subscriber_id           VARCHAR(80)    NULL,      -- the subscriber's member id; same as member_id for the subscriber
        relationship_code       VARCHAR(20)    NULL,      -- X12: 18 self, 01 spouse, 19 child, 53 life partner, G8 other (or the words)
        dependent_sequence      VARCHAR(10)    NULL,      -- 00 subscriber, 01, 02 ... dependents
        last_name               NVARCHAR(60)   NOT NULL,
        first_name              NVARCHAR(35)   NOT NULL,
        middle_name             NVARCHAR(25)   NULL,
        name_suffix             NVARCHAR(10)   NULL,
        birth_date              DATE           NOT NULL,
        gender                  VARCHAR(10)    NULL,      -- M, F, U (or male, female, other, unknown)
        address_line1           NVARCHAR(55)   NULL,
        address_line2           NVARCHAR(55)   NULL,
        city                    NVARCHAR(30)   NULL,
        state                   CHAR(2)        NULL,
        postal_code             VARCHAR(15)    NULL,
        phone                   VARCHAR(25)    NULL,
        email                   VARCHAR(120)   NULL,
        group_number            VARCHAR(50)    NULL,
        group_name              NVARCHAR(60)   NULL,
        plan_code               VARCHAR(50)    NOT NULL,  -- matches an InsurancePlan identifier for benefit details
        plan_name               NVARCHAR(80)   NULL,
        coverage_type           VARCHAR(20)    NULL,      -- medical, dental, vision, pharmacy ...
        network                 NVARCHAR(60)   NULL,
        coverage_start          DATE           NOT NULL,
        coverage_end            DATE           NULL,      -- empty = open ended
        status                  VARCHAR(20)    NOT NULL CONSTRAINT df_eligibility_member_status DEFAULT 'active',
                                                          -- active; cancelled / terminated / inactive end the coverage
        copay_amount            DECIMAL(9,2)   NULL,      -- primary care visit
        specialist_copay_amount DECIMAL(9,2)   NULL,
        emergency_copay_amount  DECIMAL(9,2)   NULL,
        deductible_amount       DECIMAL(11,2)  NULL,
        last_modified           DATETIME2(0)   NOT NULL CONSTRAINT df_eligibility_member_modified DEFAULT SYSUTCDATETIME(),
        CONSTRAINT pk_eligibility_member PRIMARY KEY (member_id, plan_code)
    );
    CREATE INDEX ix_eligibility_member_subscriber ON dbo.eligibility_member (subscriber_id);
    CREATE INDEX ix_eligibility_member_contract ON dbo.eligibility_member (contract_no);
    PRINT 'Table dbo.eligibility_member created.';
END
ELSE
    PRINT 'Table dbo.eligibility_member already exists.';
GO

-- Read-only access for the FHIR server (example; choose your own login name and password):
-- CREATE LOGIN eligibility_reader WITH PASSWORD = '<strong password>';
-- USE EligibilityImportFeed;
-- CREATE USER eligibility_reader FOR LOGIN eligibility_reader;
-- GRANT SELECT ON dbo.eligibility_member TO eligibility_reader;
