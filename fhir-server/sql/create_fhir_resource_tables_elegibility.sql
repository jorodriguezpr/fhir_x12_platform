-- Copyright 2026 Jose Rodriguez Arroyo
-- Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
-- SPDX-License-Identifier: Apache-2.0
-- =====================================================================
-- FHIR Resource Tables for Elegibility Database (SQL Server 2019)
-- =====================================================================
-- Creates normalized tables for FHIR R4 resources:
-- - Patient, Practitioner, Observation, Subscription
-- Each with HAPI FHIR mapping and proper normalization
-- =====================================================================

USE Elegibility;
GO

-- =====================================================================
-- 1. PATIENT RESOURCE TABLE
-- =====================================================================
DROP TABLE IF EXISTS patient_resource;
GO

CREATE TABLE patient_resource (
    patient_id VARCHAR(255) PRIMARY KEY,
    hapi_resource_id BIGINT,
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    given_names VARCHAR(500),
    family_name VARCHAR(255),
    gender VARCHAR(50),
    birth_date DATE,
    email VARCHAR(255),
    phone VARCHAR(20),
    street_address VARCHAR(255),
    city VARCHAR(100),
    postal_code VARCHAR(10),
    state_province VARCHAR(100),
    country VARCHAR(100),
    marital_status_code VARCHAR(50),
    marital_status_display VARCHAR(100),
    emergency_contact_name VARCHAR(255),
    emergency_contact_phone VARCHAR(20),
    emergency_contact_relationship VARCHAR(100),
    managing_organization VARCHAR(255),
    general_practitioner VARCHAR(255),
    active BIT DEFAULT 1,
    deceased_datetime DATETIME,
    preferred_language VARCHAR(50),
    resource_type VARCHAR(50) DEFAULT 'Patient',
    fhir_version VARCHAR(20) DEFAULT 'R4',
    created_date DATETIME DEFAULT GETDATE(),
    modified_date DATETIME DEFAULT GETDATE(),
    created_by VARCHAR(255),
    modified_by VARCHAR(255),
    source_system VARCHAR(100)
);

CREATE INDEX idx_patient_id ON patient_resource(patient_id);
CREATE INDEX idx_identifier ON patient_resource(identifier_value);
CREATE INDEX idx_family_name ON patient_resource(family_name);
CREATE INDEX idx_given_names ON patient_resource(given_names);
CREATE INDEX idx_active ON patient_resource(active);
CREATE INDEX idx_created_date ON patient_resource(created_date);
GO

-- =====================================================================
-- 2. PRACTITIONER RESOURCE TABLE
-- =====================================================================
DROP TABLE IF EXISTS practitioner_resource;
GO

CREATE TABLE practitioner_resource (
    practitioner_id VARCHAR(255) PRIMARY KEY,
    hapi_resource_id BIGINT,
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    given_names VARCHAR(500),
    family_name VARCHAR(255),
    prefix VARCHAR(100),
    email VARCHAR(255),
    phone VARCHAR(20),
    fax VARCHAR(20),
    qualification_code VARCHAR(100),
    qualification_display VARCHAR(255),
    qualification_issuer VARCHAR(255),
    qualification_start_date DATE,
    qualification_end_date DATE,
    specialty_code VARCHAR(100),
    specialty_display VARCHAR(255),
    communication_language VARCHAR(50),
    active BIT DEFAULT 1,
    resource_type VARCHAR(50) DEFAULT 'Practitioner',
    fhir_version VARCHAR(20) DEFAULT 'R4',
    created_date DATETIME DEFAULT GETDATE(),
    modified_date DATETIME DEFAULT GETDATE(),
    created_by VARCHAR(255),
    modified_by VARCHAR(255),
    source_system VARCHAR(100)
);

CREATE INDEX idx_practitioner_id ON practitioner_resource(practitioner_id);
CREATE INDEX idx_identifier ON practitioner_resource(identifier_value);
CREATE INDEX idx_family_name ON practitioner_resource(family_name);
CREATE INDEX idx_given_names ON practitioner_resource(given_names);
CREATE INDEX idx_active ON practitioner_resource(active);
CREATE INDEX idx_specialty ON practitioner_resource(specialty_code);
GO

-- =====================================================================
-- 3. OBSERVATION RESOURCE TABLE
-- =====================================================================
DROP TABLE IF EXISTS observation_resource;
GO

CREATE TABLE observation_resource (
    observation_id VARCHAR(255) PRIMARY KEY,
    hapi_resource_id BIGINT,
    identifier_system VARCHAR(255),
    identifier_value VARCHAR(255),
    status VARCHAR(50),
    category_code VARCHAR(100),
    category_display VARCHAR(255),
    observation_code VARCHAR(100),
    observation_display VARCHAR(255),
    subject_type VARCHAR(50),
    subject_reference VARCHAR(255),
    performer_type VARCHAR(50),
    performer_reference VARCHAR(255),
    effective_datetime DATETIME,
    value_type VARCHAR(50),
    value_quantity DECIMAL(18, 6),
    value_unit VARCHAR(50),
    value_code VARCHAR(100),
    value_string VARCHAR(1000),
    interpretation_code VARCHAR(50),
    ref_range_low DECIMAL(18, 6),
    ref_range_high DECIMAL(18, 6),
    ref_range_low_unit VARCHAR(50),
    ref_range_high_unit VARCHAR(50),
    related_observation_ids VARCHAR(MAX),
    device_reference VARCHAR(255),
    specimen_reference VARCHAR(255),
    method_code VARCHAR(100),
    method_display VARCHAR(255),
    comments VARCHAR(MAX),
    based_on_reference VARCHAR(255),
    resource_type VARCHAR(50) DEFAULT 'Observation',
    fhir_version VARCHAR(20) DEFAULT 'R4',
    created_date DATETIME DEFAULT GETDATE(),
    modified_date DATETIME DEFAULT GETDATE(),
    created_by VARCHAR(255),
    modified_by VARCHAR(255),
    source_system VARCHAR(100)
);

CREATE INDEX idx_observation_id ON observation_resource(observation_id);
CREATE INDEX idx_subject ON observation_resource(subject_reference);
CREATE INDEX idx_status ON observation_resource(status);
CREATE INDEX idx_category ON observation_resource(category_code);
CREATE INDEX idx_code ON observation_resource(observation_code);
CREATE INDEX idx_effective_date ON observation_resource(effective_datetime);
CREATE INDEX idx_performer ON observation_resource(performer_reference);
CREATE INDEX idx_created_date ON observation_resource(created_date);
GO

-- =====================================================================
-- 4. SUBSCRIPTION RESOURCE TABLE
-- =====================================================================
DROP TABLE IF EXISTS subscription_resource;
GO

CREATE TABLE subscription_resource (
    subscription_id VARCHAR(255) PRIMARY KEY,
    hapi_resource_id BIGINT,
    status VARCHAR(50),
    reason VARCHAR(500),
    criteria VARCHAR(500),
    end_datetime DATETIME,
    channel_type VARCHAR(50),
    channel_url VARCHAR(500),
    channel_payload_type VARCHAR(50),
    channel_header_name VARCHAR(255),
    channel_header_value VARCHAR(500),
    contact_system VARCHAR(50),
    contact_value VARCHAR(255),
    description VARCHAR(1000),
    owner_reference VARCHAR(255),
    filter_by_resource_type VARCHAR(100),
    filter_by_event_type VARCHAR(255),
    last_event_datetime DATETIME,
    event_count INT DEFAULT 0,
    error_count INT DEFAULT 0,
    last_error_message VARCHAR(1000),
    max_retries INT DEFAULT 5,
    retry_interval_seconds INT DEFAULT 60,
    resource_type VARCHAR(50) DEFAULT 'Subscription',
    fhir_version VARCHAR(20) DEFAULT 'R4',
    created_date DATETIME DEFAULT GETDATE(),
    modified_date DATETIME DEFAULT GETDATE(),
    created_by VARCHAR(255),
    modified_by VARCHAR(255),
    source_system VARCHAR(100),
    activated_date DATETIME
);

CREATE INDEX idx_subscription_id ON subscription_resource(subscription_id);
CREATE INDEX idx_status ON subscription_resource(status);
CREATE INDEX idx_criteria ON subscription_resource(criteria);
CREATE INDEX idx_channel_type ON subscription_resource(channel_type);
CREATE INDEX idx_created_date ON subscription_resource(created_date);
GO

-- =====================================================================
-- 5. AUDIT TABLE
-- =====================================================================
DROP TABLE IF EXISTS fhir_resource_audit;
GO

CREATE TABLE fhir_resource_audit (
    audit_id INT PRIMARY KEY IDENTITY(1,1),
    fhir_resource_id VARCHAR(255),
    resource_type VARCHAR(50),
    operation VARCHAR(50),
    operation_datetime DATETIME DEFAULT GETDATE(),
    changed_by VARCHAR(255),
    change_reason VARCHAR(500),
    previous_values VARCHAR(MAX),
    new_values VARCHAR(MAX),
    status VARCHAR(50),
    error_message VARCHAR(1000)
);

CREATE INDEX idx_resource_id ON fhir_resource_audit(fhir_resource_id);
CREATE INDEX idx_resource_type ON fhir_resource_audit(resource_type);
CREATE INDEX idx_operation_date ON fhir_resource_audit(operation_datetime);
GO

-- =====================================================================
-- 6. RESOURCE LINK TABLE
-- =====================================================================
DROP TABLE IF EXISTS fhir_resource_link;
GO

CREATE TABLE fhir_resource_link (
    link_id INT PRIMARY KEY IDENTITY(1,1),
    source_resource_type VARCHAR(50),
    source_resource_id VARCHAR(255),
    target_resource_type VARCHAR(50),
    target_resource_id VARCHAR(255),
    relationship_type VARCHAR(100),
    created_date DATETIME DEFAULT GETDATE(),
    UNIQUE(source_resource_type, source_resource_id, target_resource_type, target_resource_id, relationship_type)
);

CREATE INDEX idx_source ON fhir_resource_link(source_resource_type, source_resource_id);
CREATE INDEX idx_target ON fhir_resource_link(target_resource_type, target_resource_id);
GO

-- =====================================================================
-- 7. MIGRATION STAGING TABLE
-- =====================================================================
DROP TABLE IF EXISTS migration_staging;
GO

CREATE TABLE migration_staging (
    staging_id INT PRIMARY KEY IDENTITY(1,1),
    source_resource_id BIGINT,
    resource_type VARCHAR(50),
    fhir_id VARCHAR(255),
    json_content VARCHAR(MAX),
    migration_status VARCHAR(50),
    error_message VARCHAR(MAX),
    created_date DATETIME DEFAULT GETDATE(),
    migration_date DATETIME
);

CREATE INDEX idx_status ON migration_staging(migration_status);
CREATE INDEX idx_resource_type ON migration_staging(resource_type);
GO

PRINT '✅ All FHIR resource tables created successfully in Elegibility database!';
PRINT 'Tables created:';
PRINT '  - patient_resource';
PRINT '  - practitioner_resource';
PRINT '  - observation_resource';
PRINT '  - subscription_resource';
PRINT '  - fhir_resource_audit';
PRINT '  - fhir_resource_link';
PRINT '  - migration_staging';
GO
