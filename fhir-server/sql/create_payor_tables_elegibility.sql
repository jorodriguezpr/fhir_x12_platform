-- Copyright 2026 Jose Rodriguez Arroyo
-- Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
-- SPDX-License-Identifier: Apache-2.0
-- =====================================================================
-- Payor/Organization Resource Table for Elegibility Database (SQL Server 2019)
-- =====================================================================
-- Creates normalized table for FHIR R4 Organization resources (Insurance Payors)
-- =====================================================================

USE Elegibility;
GO

-- =====================================================================
-- ORGANIZATION/PAYOR RESOURCE TABLE
-- =====================================================================
IF OBJECT_ID('organization_payor', 'U') IS NOT NULL DROP TABLE organization_payor;
GO

CREATE TABLE organization_payor (
    payor_id VARCHAR(255) PRIMARY KEY,
    hapi_resource_id BIGINT,
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    organization_name VARCHAR(500) NOT NULL,
    organization_type_code VARCHAR(100),
    organization_type_display VARCHAR(255),
    alias_names VARCHAR(MAX),
    active BIT DEFAULT 1,
    address_street VARCHAR(500),
    address_city VARCHAR(255),
    address_postal_code VARCHAR(20),
    address_state VARCHAR(50),
    address_country VARCHAR(100),
    phone VARCHAR(20),
    email VARCHAR(255),
    website VARCHAR(500),
    contact_name VARCHAR(255),
    contact_title VARCHAR(255),
    contact_phone VARCHAR(20),
    contact_email VARCHAR(255),
    headquarters_location VARCHAR(255),
    year_established INT,
    network_type VARCHAR(100),
    network_coverage_area VARCHAR(500),
    accepted_insurance_plans VARCHAR(MAX),
    provider_count INT,
    member_count INT,
    resource_type VARCHAR(50) DEFAULT 'Organization',
    fhir_version VARCHAR(20) DEFAULT 'R4',
    created_date DATETIME DEFAULT GETDATE(),
    modified_date DATETIME DEFAULT GETDATE(),
    created_by VARCHAR(255),
    modified_by VARCHAR(255),
    source_system VARCHAR(100)
);

CREATE INDEX idx_payor_id ON organization_payor(payor_id);
CREATE INDEX idx_organization_name ON organization_payor(organization_name);
CREATE INDEX idx_active ON organization_payor(active);
CREATE INDEX idx_created ON organization_payor(created_date);

GO

-- =====================================================================
-- INSERT PAYOR DATA FROM EXISTING COVERAGE RECORDS
-- =====================================================================

-- Seed payors from distinct coverage records
INSERT INTO organization_payor 
(payor_id, identifier_system, identifier_value, organization_name, organization_type_code, 
 organization_type_display, active, network_type, created_date, source_system)
SELECT DISTINCT 
    payor_id,
    'http://elegibility.example.com/payors',
    payor_id,
    CASE 
        WHEN payor_id = 'INS-BHP-001' THEN 'Bayshore Health Plan'
        WHEN payor_id = 'INS-BDP-001' THEN 'Brightline Dental Plan'
        WHEN payor_id = 'INS-CVP-001' THEN 'Clearpoint Vision Plan'
        WHEN payor_id = 'INS-RHP-001' THEN 'Riverbend Health Partners'
        WHEN payor_id = 'INS-CHA-001' THEN 'Crestline Health Assurance'
        ELSE payor_id
    END AS organization_name,
    'prov',
    'Insurance Provider',
    1,
    'PPO',
    GETDATE(),
    'ELEGIBILITY_DB'
FROM coverage
WHERE payor_id IS NOT NULL
AND NOT EXISTS (
    SELECT 1 FROM organization_payor WHERE payor_id = coverage.payor_id
);

GO

-- =====================================================================
-- UPDATE COVERAGE TABLE TO ADD REFERENCE TO PAYOR ORGANIZATION
-- =====================================================================
-- Check if payor_organization_id column exists, if not add it
IF NOT EXISTS (SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS 
               WHERE TABLE_NAME = 'coverage' AND COLUMN_NAME = 'payor_organization_id')
BEGIN
    ALTER TABLE coverage ADD payor_organization_id VARCHAR(255);
    ALTER TABLE coverage ADD CONSTRAINT FK_coverage_payor_org FOREIGN KEY (payor_organization_id) 
                          REFERENCES organization_payor(payor_id);
    PRINT 'Added payor_organization_id column and FK constraint to coverage table';
END

GO

-- Update existing coverage records with payor_organization_id
UPDATE coverage 
SET payor_organization_id = payor_id 
WHERE payor_organization_id IS NULL 
AND payor_id IS NOT NULL;

GO

-- =====================================================================
-- VERIFICATION QUERIES
-- =====================================================================

PRINT '';
PRINT '========== VERIFICATION: Organization/Payor Table ==========';
PRINT '';

SELECT 'Payors in Organization Table:' AS [Check];
SELECT payor_id, organization_name, active, created_date 
FROM organization_payor 
ORDER BY organization_name;

PRINT '';
SELECT 'Coverage Records Linked to Payors:' AS [Check];
SELECT TOP 5 
    c.coverage_id, 
    c.payor_id, 
    c.payor_organization_id,
    o.organization_name,
    c.beneficiary_patient_id
FROM coverage c
LEFT JOIN organization_payor o ON c.payor_organization_id = o.payor_id
WHERE c.payor_id IS NOT NULL
ORDER BY c.payor_id;

PRINT '';
SELECT 'Payor Count Summary:' AS [Check];
SELECT COUNT(DISTINCT payor_id) AS total_payors FROM organization_payor;

PRINT '';
PRINT 'Complete! Organization/Payor table created and linked to coverage records.';
