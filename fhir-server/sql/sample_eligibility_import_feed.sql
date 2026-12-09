-- Copyright 2026 Jose Rodriguez Arroyo
-- Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
-- SPDX-License-Identifier: Apache-2.0
-- =====================================================================
-- Sample rows for EligibilityImportFeed.dbo.eligibility_member (fictitious members of the "Sample Payer" test insurer)
-- =====================================================================
-- For trying the eligibility feed. Plan EOPR24-PLAN is the plan of the CAQH test data set, so eligibility
-- answers include its benefits. Run after create_eligibility_import_feed.sql:
--   sqlcmd -S localhost -E -b -i create_eligibility_import_feed.sql
--   sqlcmd -S localhost -E -b -i sample_eligibility_import_feed.sql
-- Safe to run again: it replaces these sample members only.
-- All names, addresses and identifiers are fictitious.
-- =====================================================================

SET NOCOUNT ON;
GO
USE EligibilityImportFeed;
GO

DELETE FROM dbo.eligibility_member WHERE member_id IN ('EF1000001', 'EF1000002', 'EF1000003', 'EF1000010', 'EF1000020');

INSERT INTO dbo.eligibility_member
    (member_id, contract_no, subscriber_id, relationship_code, dependent_sequence, last_name, first_name, middle_name,
     birth_date, gender, address_line1, city, state, postal_code, phone, email, group_number, group_name, plan_code,
     plan_name, coverage_type, network, coverage_start, coverage_end, status, copay_amount, specialist_copay_amount,
     emergency_copay_amount, deductible_amount)
VALUES
    ('EF1000001', 'CT-51001', 'EF1000001', '18', '00', N'Whitaker', N'Owen', N'James', '1979-09-14', 'M',
     N'210 Cedar Lane', N'Hartford', 'CT', '06103', '555-0141', 'owen.whitaker@example.com', 'GRP-5100', N'Harborview Logistics',
     'EOPR24-PLAN', N'Sample Gold Plan', 'medical', N'National', '2026-01-01', NULL, 'active', 20.00, 40.00, 150.00, 750.00),
    ('EF1000002', 'CT-51001', 'EF1000001', '01', '01', N'Whitaker', N'Nora', NULL, '1981-02-27', 'F',
     N'210 Cedar Lane', N'Hartford', 'CT', '06103', NULL, NULL, 'GRP-5100', N'Harborview Logistics',
     'EOPR24-PLAN', N'Sample Gold Plan', 'medical', N'National', '2026-01-01', NULL, 'active', 20.00, 40.00, 150.00, 750.00),
    ('EF1000003', 'CT-51001', 'EF1000001', '19', '02', N'Whitaker', N'Liam', NULL, '2014-06-05', 'M',
     N'210 Cedar Lane', N'Hartford', 'CT', '06103', NULL, NULL, 'GRP-5100', N'Harborview Logistics',
     'EOPR24-PLAN', N'Sample Gold Plan', 'medical', N'National', '2026-01-01', NULL, 'active', 20.00, 40.00, 150.00, 750.00),
    ('EF1000001', 'CT-51001', 'EF1000001', '18', '00', N'Whitaker', N'Owen', N'James', '1979-09-14', 'M',
     N'210 Cedar Lane', N'Hartford', 'CT', '06103', '555-0141', 'owen.whitaker@example.com', 'GRP-5100', N'Harborview Logistics',
     'DENT-BASIC', N'Sample Dental Basic', 'dental', NULL, '2026-01-01', NULL, 'active', NULL, NULL, NULL, 50.00),
    ('EF1000010', 'CT-52010', 'EF1000010', '18', '00', N'Muñoz Ortega', N'Valeria', NULL, '1992-11-03', 'F',
     N'15 Calle Luna', N'San Juan', 'PR', '00901', '555-0152', NULL, 'GRP-5200', N'Bayside Design Studio',
     'EOPR24-PLAN', N'Sample Gold Plan', 'medical', N'National', '2025-07-01', NULL, 'active', 20.00, 40.00, 150.00, 750.00),
    ('EF1000020', 'CT-53020', 'EF1000020', '18', '00', N'Prescott', N'Julian', NULL, '1968-04-19', 'M',
     N'9 Ridge Road', N'Denver', 'CO', '80202', NULL, NULL, 'GRP-5300', N'Prescott Hardware',
     'EOPR24-PLAN', N'Sample Gold Plan', 'medical', N'National', '2025-01-01', '2026-06-30', 'terminated', 20.00, 40.00, 150.00, 750.00);
GO

DECLARE @rows INT = (SELECT COUNT(*) FROM dbo.eligibility_member);
PRINT 'EligibilityImportFeed.dbo.eligibility_member holds ' + CAST(@rows AS VARCHAR(10)) + ' rows.';
GO
