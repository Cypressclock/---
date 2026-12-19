param(
    [string]$BaseUrl = "http://127.0.0.1:8080"
)

$ErrorActionPreference = "Stop"

function Get-Books([string]$Query) {
    $encoded = [Uri]::EscapeDataString($Query)
    Invoke-RestMethod -Uri "$BaseUrl/api/books?q=$encoded" -Method Get -TimeoutSec 15
}

# Positive control: the seeded catalog contains this exact title.
$normal = @(Get-Books "JDBC 数据库应用开发")
if ($normal.Count -lt 1) {
    throw "Positive control failed: expected the seeded JDBC title to be searchable."
}

# Boolean-tautology and comment payloads must remain literal search text.
$payloads = @(
    "' OR 1=1 -- ",
    "' OR '1'='1' -- "
)
foreach ($payload in $payloads) {
    $results = @(Get-Books $payload)
    if ($results.Count -ne 0) {
        throw "SQL injection check failed: payload returned $($results.Count) book rows."
    }
    Write-Host "PAYLOAD_REJECTED=$payload"
}

# Oversized input must be rejected by the application boundary.
$longQuery = "x" * 81
$lengthRejected = $false
try {
    $null = Get-Books $longQuery
} catch {
    if ($_.Exception.Message -match '400|Bad Request') {
        $lengthRejected = $true
    } else {
        throw
    }
}
if (-not $lengthRejected) {
    throw "Length-boundary check failed: expected HTTP 400 for an 81-character query."
}

Write-Host "POSITIVE_CONTROL_ROWS=$($normal.Count)"
Write-Host "SQL_INJECTION_CHECK=PASSED"
Write-Host "TEST_SCOPE=read-only public catalog search; no database writes"
