-- Copyright 2026 Jose Rodriguez Arroyo
-- Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
-- SPDX-License-Identifier: Apache-2.0
-- =====================================================================
-- ELEGIBILITY DATABASE - HL7 FHIR R4 COMPLIANT SCHEMA
-- =====================================================================
-- This database stores insurance eligibility, coverage, pre-authorization,
-- and claims information according to HL7 FHIR R4 standards
-- =====================================================================

USE master;
GO

-- Drop database if exists
IF EXISTS (SELECT name FROM sys.databases WHERE name = 'Elegibility')
BEGIN
    ALTER DATABASE Elegibility SET SINGLE_USER WITH ROLLBACK IMMEDIATE;
    DROP DATABASE Elegibility;
END
GO

-- Create database
CREATE DATABASE Elegibility;
GO

USE Elegibility;
GO

-- =====================================================================
-- 1. COVERAGE TABLE - Insurance Plans/Policies
-- =====================================================================
CREATE TABLE coverage (
    coverage_id VARCHAR(255) PRIMARY KEY,
    
    -- Identifiers
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    
    -- Status & Type (FHIR Binding: active | cancelled | draft | entered-in-error)
    status VARCHAR(50) NOT NULL DEFAULT 'active',
    type_code VARCHAR(100),              -- medical | dental | vision | pharmacy
    type_display VARCHAR(255),
    
    -- Parties Involved
    beneficiary_patient_id VARCHAR(255) NOT NULL,  -- Who is covered
    subscriber_id VARCHAR(255),                    -- Who owns the policy
    subscriber_id_number VARCHAR(100),             -- Member ID on card
    policy_holder_id VARCHAR(255),                 -- Organization or Person
    payor_id VARCHAR(255) NOT NULL,                -- Insurance company
    
    -- Coverage Period
    period_start DATE,
    period_end DATE,
    
    -- Relationship
    relationship_code VARCHAR(50),                 -- self | spouse | child | parent
    relationship_display VARCHAR(255),
    
    -- Plan Classification
    plan_class_type VARCHAR(50),                   -- group | plan | class | subplan
    plan_class_value VARCHAR(100),
    plan_class_name VARCHAR(255),
    
    -- Network Info
    network VARCHAR(100),
    order_preference INT,
    
    -- Dependent
    dependent_number VARCHAR(50),
    
    -- Cost/Copay Structure
    copay_type VARCHAR(50),                        -- Copay | coinsurance | deductible
    copay_value DECIMAL(10,2),
    
    -- Metadata
    created_date DATETIME DEFAULT GETDATE(),
    last_updated DATETIME DEFAULT GETDATE(),
    source_system VARCHAR(100),
    
    INDEX idx_patient (beneficiary_patient_id),
    INDEX idx_payor (payor_id),
    INDEX idx_status (status),
    INDEX idx_period (period_start, period_end)
);

-- =====================================================================
-- 2. COVERAGE COST TO BENEFICIARY TABLE - Copay/Coinsurance Details
-- =====================================================================
CREATE TABLE coverage_cost_to_beneficiary (
    cost_id INT PRIMARY KEY IDENTITY(1,1),
    coverage_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES coverage(coverage_id),
    
    cost_type VARCHAR(50),
    cost_type_display VARCHAR(255),
    
    value_amount DECIMAL(10,2),
    value_percentage DECIMAL(5,2),
    
    -- Exceptions
    exception_type VARCHAR(100),
    exception_period_start DATE,
    exception_period_end DATE,
    
    created_date DATETIME DEFAULT GETDATE(),
    
    INDEX idx_coverage (coverage_id)
);

-- =====================================================================
-- 3. COVERAGE ELIGIBILITY REQUEST TABLE - Eligibility Checks
-- =====================================================================
CREATE TABLE coverage_eligibility_request (
    eligibility_request_id VARCHAR(255) PRIMARY KEY,
    
    -- Identifiers
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    
    -- Status & Details
    status VARCHAR(50) NOT NULL DEFAULT 'active',  -- active | cancelled | draft | entered-in-error
    priority VARCHAR(50),                          -- stat | normal | deferred
    purpose VARCHAR(100) NOT NULL,                 -- validation | benefits | discovery | auth-requirements
    
    -- Parties
    patient_id VARCHAR(255) NOT NULL,
    enterer_id VARCHAR(255),
    provider_id VARCHAR(255),
    insurer_id VARCHAR(255) NOT NULL,
    facility_id VARCHAR(255),
    
    -- Dates
    created_date DATETIME NOT NULL DEFAULT GETDATE(),
    serviced_date DATE,
    serviced_period_start DATE,
    serviced_period_end DATE,
    
    -- Coverage Info
    coverage_id VARCHAR(255) FOREIGN KEY REFERENCES coverage(coverage_id),
    business_arrangement VARCHAR(255),
    is_focal BIT DEFAULT 1,
    
    last_updated DATETIME DEFAULT GETDATE(),
    
    INDEX idx_patient (patient_id),
    INDEX idx_insurer (insurer_id),
    INDEX idx_status (status),
    INDEX idx_created (created_date)
);

-- =====================================================================
-- 4. COVERAGE ELIGIBILITY REQUEST ITEMS
-- =====================================================================
CREATE TABLE coverage_eligibility_request_item (
    item_id INT PRIMARY KEY IDENTITY(1,1),
    eligibility_request_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES coverage_eligibility_request(eligibility_request_id),
    
    -- Service/Product Details
    category_code VARCHAR(100),                    -- oral | medical | vision | pharmacy
    category_display VARCHAR(255),
    
    product_or_service_code VARCHAR(100),          -- CPT, HCPCS, NDC, ICD-10
    product_or_service_display VARCHAR(255),
    
    modifier_code VARCHAR(50),
    
    -- Diagnosis
    diagnosis_code VARCHAR(100),
    diagnosis_display VARCHAR(255),
    
    -- Quantity & Pricing
    quantity INT,
    unit_price DECIMAL(10,2),
    
    -- Provider & Facility
    provider_id VARCHAR(255),
    facility_id VARCHAR(255),
    
    created_date DATETIME DEFAULT GETDATE(),
    
    INDEX idx_request (eligibility_request_id),
    INDEX idx_service (product_or_service_code)
);

-- =====================================================================
-- 5. COVERAGE ELIGIBILITY RESPONSE TABLE - Eligibility Results
-- =====================================================================
CREATE TABLE coverage_eligibility_response (
    response_id VARCHAR(255) PRIMARY KEY,
    
    -- Identifiers
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    
    -- Status (FHIR: active | cancelled | draft | entered-in-error)
    status VARCHAR(50) NOT NULL DEFAULT 'active',
    
    -- References
    request_id VARCHAR(255) FOREIGN KEY REFERENCES coverage_eligibility_request(eligibility_request_id),
    patient_id VARCHAR(255) NOT NULL,
    insurer_id VARCHAR(255),
    requestor_id VARCHAR(255),
    
    -- Response Details
    outcome VARCHAR(50),                           -- queued | complete | error | partial
    created_date DATETIME NOT NULL DEFAULT GETDATE(),
    service_date DATE,
    
    -- Eligibility Status
    is_eligible BIT,
    eligible_from DATE,
    eligible_until DATE,
    
    -- Coverage Reference
    coverage_id VARCHAR(255) FOREIGN KEY REFERENCES coverage(coverage_id),
    is_focal_coverage BIT DEFAULT 1,
    
    -- Pre-Authorization Info
    preauth_required BIT DEFAULT 0,
    preauth_ref VARCHAR(100),
    preauth_supported BIT DEFAULT 1,
    auth_support_required VARCHAR(MAX),            -- What documents needed
    
    -- Notes
    disposition VARCHAR(MAX),
    
    last_updated DATETIME DEFAULT GETDATE(),
    
    INDEX idx_patient (patient_id),
    INDEX idx_request (request_id),
    INDEX idx_eligible (is_eligible),
    INDEX idx_created (created_date)
);

-- =====================================================================
-- 6. COVERAGE ELIGIBILITY RESPONSE BENEFITS
-- =====================================================================
CREATE TABLE coverage_eligibility_response_benefit (
    benefit_id INT PRIMARY KEY IDENTITY(1,1),
    response_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES coverage_eligibility_response(response_id),
    
    -- Service/Product
    category_code VARCHAR(100),                    -- oral | medical | vision | pharmacy
    product_or_service_code VARCHAR(100),
    product_or_service_display VARCHAR(255),
    
    -- Benefit Status
    is_benefit_covered BIT DEFAULT 1,
    
    -- Copay/Coinsurance
    copay_type VARCHAR(50),
    copay_amount DECIMAL(10,2),
    copay_percentage DECIMAL(5,2),
    
    -- Deductible Info
    deductible_month DECIMAL(10,2),
    deductible_remaining DECIMAL(10,2),
    deductible_family_month DECIMAL(10,2),
    deductible_family_remaining DECIMAL(10,2),
    
    -- Out of Pocket Maximum
    out_of_pocket_max DECIMAL(10,2),
    out_of_pocket_used DECIMAL(10,2),
    
    -- Network Status
    is_in_network BIT DEFAULT 1,
    
    -- Authorization
    authorization_required BIT DEFAULT 0,
    authorization_reason VARCHAR(255),
    
    -- Exclusions
    is_excluded BIT DEFAULT 0,
    exclusion_reason VARCHAR(255),
    
    created_date DATETIME DEFAULT GETDATE(),
    
    INDEX idx_response (response_id),
    INDEX idx_service (product_or_service_code)
);

-- =====================================================================
-- 7. CLAIM TABLE - Service Request/Pre-Authorization/Claim
-- =====================================================================
CREATE TABLE claim (
    claim_id VARCHAR(255) PRIMARY KEY,
    
    -- Identifiers
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    
    -- Status & Type
    status VARCHAR(50) NOT NULL DEFAULT 'active',  -- active | cancelled | draft | entered-in-error
    type_code VARCHAR(50) NOT NULL,                -- institutional | oral | pharmacy | professional | vision
    subtype_code VARCHAR(50),
    [use] VARCHAR(50) NOT NULL,                      -- claim | preauthorization | predetermination
    
    -- Parties
    patient_id VARCHAR(255) NOT NULL,
    provider_id VARCHAR(255) NOT NULL,
    insurer_id VARCHAR(255) NOT NULL,
    
    -- Dates
    billable_period_start DATE,
    billable_period_end DATE,
    created_date DATETIME NOT NULL DEFAULT GETDATE(),
    
    -- Authorization References
    related_preauth_id VARCHAR(255),
    authorization_ref VARCHAR(100),
    
    -- Facility
    facility_id VARCHAR(255),
    
    -- Priority (stat | urgent | normal | deferred)
    priority_code VARCHAR(50),
    
    -- Primary Diagnosis
    primary_diagnosis_code VARCHAR(50),
    primary_diagnosis_display VARCHAR(255),
    
    -- Additional Info
    prescription_id VARCHAR(255),
    original_prescription_id VARCHAR(255),
    work_related BIT DEFAULT 0,
    school_required BIT DEFAULT 0,
    hospitalization_start DATE,
    hospitalization_end DATE,
    
    -- Amounts
    total_amount DECIMAL(12,2),
    
    -- Accident Info
    accident_date DATE,
    accident_type VARCHAR(50),                     -- auto | workplace | other
    accident_value DECIMAL(10,2),
    
    last_updated DATETIME DEFAULT GETDATE(),
    
    INDEX idx_patient (patient_id),
    INDEX idx_provider (provider_id),
    INDEX idx_insurer (insurer_id),
    INDEX idx_use ([use]),
    INDEX idx_created (created_date)
);

-- =====================================================================
-- 8. CLAIM ITEMS - Line Items in Claim
-- =====================================================================
CREATE TABLE claim_item (
    item_sequence INT PRIMARY KEY IDENTITY(1,1),
    claim_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES claim(claim_id),
    
    -- Service/Product Code
    product_or_service_code VARCHAR(100) NOT NULL, -- CPT, HCPCS, NDC, ICD-10
    product_or_service_display VARCHAR(255),
    
    -- Modifiers
    modifier_code VARCHAR(50),
    
    -- Quantities & Pricing
    quantity INT,
    unit_price DECIMAL(10,2),
    factor DECIMAL(5,2),
    net_amount DECIMAL(10,2),
    
    -- Dates
    service_date DATE,
    service_start_date DATE,
    service_end_date DATE,
    
    -- Location
    location_code VARCHAR(100),                    -- Place of service code
    
    -- Provider
    provider_id VARCHAR(255),
    
    -- Diagnosis
    diagnosis_code VARCHAR(50),
    diagnosis_sequence INT,
    
    -- Prior Authorization
    preauth_ref VARCHAR(100),
    preauth_period_start DATE,
    preauth_period_end DATE,
    
    -- Anatomical Details
    body_site_code VARCHAR(50),
    body_site_display VARCHAR(255),
    sub_site_code VARCHAR(50),
    
    created_date DATETIME DEFAULT GETDATE(),
    
    INDEX idx_claim (claim_id),
    INDEX idx_service (product_or_service_code),
    INDEX idx_sequence (item_sequence)
);

-- =====================================================================
-- 9. CLAIM RESPONSE - Adjudication Results
-- =====================================================================
CREATE TABLE claim_response (
    response_id VARCHAR(255) PRIMARY KEY,
    
    -- Identifiers
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    
    -- Status
    status VARCHAR(50) NOT NULL DEFAULT 'active',
    type_code VARCHAR(50) NOT NULL,
    [use] VARCHAR(50) NOT NULL,
    
    -- References
    claim_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES claim(claim_id),
    patient_id VARCHAR(255),
    insurer_id VARCHAR(255),
    requestor_id VARCHAR(255),
    
    -- Dates
    created_date DATETIME NOT NULL DEFAULT GETDATE(),
    
    -- Outcome
    outcome VARCHAR(50),                           -- queued | complete | error | partial
    disposition VARCHAR(500),
    
    -- Pre-Authorization
    preauth_ref VARCHAR(100),
    preauth_period_start DATE,
    preauth_period_end DATE,
    
    -- Payee
    payee_type_code VARCHAR(50),                   -- provider | subscriber | other
    
    -- Payment Info
    payment_type_code VARCHAR(50),
    payment_date DATE,
    payment_amount DECIMAL(12,2),
    payment_identifier VARCHAR(255),
    payment_adjustment DECIMAL(12,2),
    payment_adjustment_reason VARCHAR(255),
    
    last_updated DATETIME DEFAULT GETDATE(),
    
    INDEX idx_claim (claim_id),
    INDEX idx_patient (patient_id),
    INDEX idx_outcome (outcome),
    INDEX idx_created (created_date)
);

-- =====================================================================
-- 10. CLAIM RESPONSE ITEM ADJUDICATION - Line Item Results
-- =====================================================================
CREATE TABLE claim_response_item_adjudication (
    adj_id INT PRIMARY KEY IDENTITY(1,1),
    response_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES claim_response(response_id),
    item_sequence INT,
    
    -- Adjudication Category
    adjudication_category VARCHAR(50),             -- submitted | eligible | deductible | copay | coinsurance
                                                    -- out-of-pocket | allowable | benefit | etc
    
    -- Reason
    reason_code VARCHAR(100),
    reason_display VARCHAR(255),
    
    -- Amounts
    amount DECIMAL(12,2),
    percentage DECIMAL(5,2),
    
    -- Status
    is_approved BIT DEFAULT 0,
    is_denied BIT DEFAULT 0,
    is_pended BIT DEFAULT 0,
    
    created_date DATETIME DEFAULT GETDATE(),
    
    INDEX idx_response (response_id),
    INDEX idx_category (adjudication_category)
);

-- =====================================================================
-- 11. CLAIM RESPONSE TOTALS - Summary Amounts
-- =====================================================================
CREATE TABLE claim_response_total (
    total_id INT PRIMARY KEY IDENTITY(1,1),
    response_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES claim_response(response_id),
    
    total_category VARCHAR(50),                    -- submitted | copay | coinsurance | deductible
                                                    -- out-of-pocket | allowable | benefit | etc
    total_amount DECIMAL(12,2),
    
    created_date DATETIME DEFAULT GETDATE(),
    
    INDEX idx_response (response_id)
);

-- =====================================================================
-- 12. CLAIM RESPONSE PROCESSING NOTES
-- =====================================================================
CREATE TABLE claim_response_process_note (
    note_id INT PRIMARY KEY IDENTITY(1,1),
    response_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES claim_response(response_id),
    
    note_sequence INT,
    note_type VARCHAR(50),                         -- display | print | printoper
    note_text VARCHAR(MAX),
    note_language VARCHAR(10),
    
    created_date DATETIME DEFAULT GETDATE()
);

-- =====================================================================
-- 13. CLAIM RESPONSE ERRORS
-- =====================================================================
CREATE TABLE claim_response_error (
    error_id INT PRIMARY KEY IDENTITY(1,1),
    response_id VARCHAR(255) NOT NULL FOREIGN KEY REFERENCES claim_response(response_id),
    
    item_sequence INT,
    error_code VARCHAR(100),
    error_display VARCHAR(255),
    
    created_date DATETIME DEFAULT GETDATE(),
    
    INDEX idx_response (response_id)
);

-- =====================================================================
-- 14. REFERENCE DATA - FHIR Coding Systems
-- =====================================================================
CREATE TABLE reference_coding_systems (
    system_id INT PRIMARY KEY IDENTITY(1,1),
    system_url VARCHAR(255),
    system_name VARCHAR(255),
    description VARCHAR(MAX),
    
    -- Common Systems
    -- http://hl7.org/fhir/CodeSystem/coverage-type
    -- http://terminology.hl7.org/CodeSystem/v2-0203
    -- http://terminology.hl7.org/CodeSystem/benefits
    -- http://terminology.hl7.org/CodeSystem/adjudication
    
    created_date DATETIME DEFAULT GETDATE()
);

-- =====================================================================
-- INDEXES FOR PERFORMANCE
-- =====================================================================
CREATE INDEX idx_coverage_dates ON coverage(period_start, period_end);
CREATE INDEX idx_eligibility_response_outcome ON coverage_eligibility_response(outcome, created_date);
CREATE INDEX idx_claim_response_outcome ON claim_response(outcome, created_date);
CREATE INDEX idx_claim_response_adjudication_category ON claim_response_item_adjudication(adjudication_category);

-- =====================================================================
-- SAMPLE DATA
-- =====================================================================

-- Insert sample coverage
INSERT INTO coverage (
    coverage_id, identifier_value, status, type_code, type_display,
    beneficiary_patient_id, subscriber_id_number, payor_id,
    period_start, period_end, plan_class_type, plan_class_value,
    plan_class_name, network, copay_type, copay_value
) VALUES (
    'COVERAGE-001',
    'GRP-123456-789',
    'active',
    'medical',
    'Medical Insurance',
    'Patient-001',
    'MEM-987654321',
    'Organization-Insurance-Company',
    '2024-01-01',
    '2025-12-31',
    'group',
    'GRP-123456',
    'Employer Health Plan',
    'HMO',
    'copay',
    25.00
);

-- Insert sample eligibility request
INSERT INTO coverage_eligibility_request (
    eligibility_request_id, status, purpose,
    patient_id, insurer_id, coverage_id, created_date
) VALUES (
    'ELIG-REQ-001',
    'active',
    'validation',
    'Patient-001',
    'Organization-Insurance-Company',
    'COVERAGE-001',
    GETDATE()
);

-- Insert sample eligibility response
INSERT INTO coverage_eligibility_response (
    response_id, status, request_id, patient_id, insurer_id,
    outcome, is_eligible, eligible_from, eligible_until,
    coverage_id, preauth_required, created_date
) VALUES (
    'ELIG-RESP-001',
    'active',
    'ELIG-REQ-001',
    'Patient-001',
    'Organization-Insurance-Company',
    'complete',
    1,
    '2024-01-01',
    '2025-12-31',
    'COVERAGE-001',
    0,
    GETDATE()
);

-- Insert sample benefit
INSERT INTO coverage_eligibility_response_benefit (
    response_id, category_code, product_or_service_code,
    is_benefit_covered, copay_type, copay_amount,
    is_in_network, authorization_required
) VALUES (
    'ELIG-RESP-001',
    'medical',
    '99213',  -- Office visit
    1,
    'copay',
    25.00,
    1,
    0
);

PRINT 'Elegibility database successfully created!';
