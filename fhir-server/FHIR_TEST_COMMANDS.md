<!--
  Copyright 2026 Jose Rodriguez Arroyo
  Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
  SPDX-License-Identifier: Apache-2.0
-->
# FHIR API Test Commands

## Quick Test Examples Using PowerShell & curl

### 1. **Get Server Metadata**
```powershell
curl.exe "http://localhost:8080/fhir/metadata" -H "Accept: application/fhir+json" | More
```

### 2. **List All Patients**
```powershell
curl.exe "http://localhost:8080/fhir/Patient" -H "Accept: application/fhir+json" | More
```

### 3. **Search Patients by Name**
```powershell
curl.exe "http://localhost:8080/fhir/Patient?family=Smith" -H "Accept: application/fhir+json" | More
```

### 4. **Get Patient by ID**
```powershell
curl.exe "http://localhost:8080/fhir/Patient/1052" -H "Accept: application/fhir+json" | More
```

### 5. **Get Patient Bundle (Structured)**
```powershell
curl.exe "http://localhost:8080/fhir/Patient/1052/_history" -H "Accept: application/fhir+json" | More
```

### 6. **Create New Medication Resource**
```powershell
$medication = @{
    resourceType = "Medication"
    code = @{
        coding = @(@{
            system = "http://www.nlm.nih.gov/research/umls/rxnorm"
            code = "315677"
            display = "Metformin 500 MG Oral Tablet"
        })
    }
    form = @{
        coding = @(@{
            system = "http://snomed.info/sct"
            code = "385055001"
            display = "Tablet"
        })
    }
    ingredient = @(@{
        item = @{
            reference = "Substance/metformin"
        }
        strength = @{
            numerator = @{
                value = 500
                unit = "mg"
            }
            denominator = @{
                value = 1
                unit = "{tablet}"
            }
        }
    })
} | ConvertTo-Json -Depth 10

$response = Invoke-WebRequest -Uri "http://localhost:8080/fhir/Medication" `
    -Method POST `
    -ContentType "application/fhir+json" `
    -Body $medication `
    -UseBasicParsing

Write-Host "Medication Created - Status: $($response.StatusCode)"
```

### 7. **Create Medication Request**
```powershell
$medRequest = @{
    resourceType = "MedicationRequest"
    status = "active"
    intent = "order"
    subject = @{
        reference = "Patient/1052"
    }
    medication = @{
        reference = "Medication/1055"
    }
    dosageInstruction = @(@{
        text = "Take one tablet twice daily"
        timing = @{
            repeat = @{
                frequency = 2
                period = 1
                periodUnit = "d"
            }
        }
        route = @{
            coding = @(@{
                system = "http://snomed.info/sct"
                code = "26643006"
                display = "Oral route"
            })
        }
        doseAndRate = @(@{
            doseQuantity = @{
                value = 1
                unit = "{tablet}"
            }
        })
    })
    authoredOn = "2026-03-11T10:00:00Z"
    requester = @{
        reference = "Practitioner/1053"
    }
} | ConvertTo-Json -Depth 10

Invoke-WebRequest -Uri "http://localhost:8080/fhir/MedicationRequest" `
    -Method POST -ContentType "application/fhir+json" -Body $medRequest -UseBasicParsing | Select StatusCode
```

### 8. **Search by Multiple Criteria**
```powershell
# Patients modified after a date
curl.exe "http://localhost:8080/fhir/Patient?_lastUpdated=ge2026-03-11" -H "Accept: application/fhir+json" | More

# Observations for a specific patient
curl.exe "http://localhost:8080/fhir/Observation?subject=Patient/1052" -H "Accept: application/fhir+json" | More

# Practitioners in organization
curl.exe "http://localhost:8080/fhir/PractitionerRole?organization=Organization/1" -H "Accept: application/fhir+json" | More
```

### 9. **Delete Resource**
```powershell
curl.exe -X DELETE "http://localhost:8080/fhir/Observation/1054" -H "Accept: application/fhir+json"
```

### 10. **Get Total Count**
```powershell
curl.exe "http://localhost:8080/fhir/Patient?_summary=count" -H "Accept: application/fhir+json" | findstr "total"
```

---

## Advanced FHIR Queries

### Search with Page Size
```powershell
curl.exe "http://localhost:8080/fhir/Patient?_count=10&_sort=-_lastUpdated" -H "Accept: application/fhir+json" | More
```

### Include References
```powershell
curl.exe "http://localhost:8080/fhir/Observation?_include=Observation:performer" -H "Accept: application/fhir+json" | More
```

### Get All Revisions of Resource
```powershell
curl.exe "http://localhost:8080/fhir/Patient/1052/_history" -H "Accept: application/fhir+json" | More
```

### Conditional Create (Only if not exists)
```powershell
curl.exe -X POST "http://localhost:8080/fhir/Medication?identifier=http://example.com|met-001" `
    -H "Content-Type: application/fhir+json" `
    -d '{"resourceType":"Medication","code":{"text":"Aspirin"}}'
```

---

## Performance Testing

### Create Multiple Resources in Batch
```powershell
1..10 | ForEach-Object {
    $patient = @{
        resourceType = "Patient"
        name = @(@{
            family = "TestPatient"
            given = @("Patient$_")
        })
        birthDate = "1990-01-01"
        gender = "male"
    } | ConvertTo-Json -Depth 10
    
    Invoke-WebRequest -Uri "http://localhost:8080/fhir/Patient" `
        -Method POST -ContentType "application/fhir+json" `
        -Body $patient -UseBasicParsing -ErrorAction SilentlyContinue | Out-Null
    
    Write-Host "Created Patient $_"
}
```

### Measure Query Performance
```powershell
$timer = [System.Diagnostics.Stopwatch]::StartNew()

$response = curl.exe "http://localhost:8080/fhir/Patient?_count=100" -H "Accept: application/fhir+json"

$timer.Stop()
Write-Host "Query completed in $($timer.ElapsedMilliseconds)ms"
```

---

## cURL Examples (For any platform)

```bash
# Get patient
curl -X GET http://localhost:8080/fhir/Patient/1052 \
  -H "Accept: application/fhir+json"

# Create patient
curl -X POST http://localhost:8080/fhir/Patient \
  -H "Content-Type: application/fhir+json" \
  -d '{
    "resourceType": "Patient",
    "name": [{"family": "Doe", "given": ["Jane"]}],
    "birthDate": "1990-05-15",
    "gender": "female"
  }'

# Update patient
curl -X PUT http://localhost:8080/fhir/Patient/1052 \
  -H "Content-Type: application/fhir+json" \
  -d '{
    "resourceType": "Patient",
    "id": "1052",
    "name": [{"family": "Smith", "given": ["John", "Jr"]}],
    "birthDate": "1980-03-20",
    "gender": "male"
  }'

# Search
curl -X GET "http://localhost:8080/fhir/Patient?family=Smith&given=John" \
  -H "Accept: application/fhir+json"

# Delete
curl -X DELETE http://localhost:8080/fhir/Patient/1052 \
  -H "Accept: application/fhir+json"
```

---

## HTTP Status Codes to Expect

| Code | Meaning |
|------|---------|
| 200 | OK - Resource retrieved successfully |
| 201 | Created - New resource created |
| 204 | No Content - Resource deleted successfully |
| 400 | Bad Request - Invalid syntax/parameters |
| 401 | Unauthorized - Authentication required |
| 403 | Forbidden - Insufficient permissions |
| 404 | Not Found - Resource doesn't exist |
| 409 | Conflict - Version conflict or duplicate |
| 500 | Internal Error - Server error |

---

## Tips for Testing

1. **Use Pretty-Print JSON**: Pipe curl output to `| More` or use `jq` for formatting
2. **Test in Stages**: Start with GET, then POST, then UPDATE operations
3. **Validate IDs**: Make sure resource IDs exist before referencing them
4. **Check Limits**: Some operations have page size limits (default 20, max varies)
5. **Enable SQL Logging**: Add `show_sql: true` in `application.yaml` to debug queries

---

**Happy Testing! 🚀**
