param(
    [string]$BaseUrl = "http://127.0.0.1:8080",
    [long]$BookId = 1004,
    [int]$Quantity = 1
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$credentialsPath = Join-Path $root ".runtime\demo-credentials.txt"
if (-not (Test-Path -LiteralPath $credentialsPath)) {
    throw "Demo credentials were not found. Run scripts\init-db.ps1 first."
}
$credentialText = Get-Content -LiteralPath $credentialsPath -Raw
$password = [regex]::Match(
    $credentialText,
    "所有演示账号使用同一密码：([^\r\n]+)"
).Groups[1].Value
if (-not $password) {
    throw "Could not read the demo password."
}

$jobScript = {
    param($baseUrl, $loginName, $password, $bookId, $quantity)
    $ErrorActionPreference = "Stop"
    try {
        $auth = Invoke-RestMethod `
            -Uri "$baseUrl/api/auth/customer/login" `
            -Method Post `
            -ContentType "application/json; charset=utf-8" `
            -Body (@{ loginName = $loginName; password = $password } | ConvertTo-Json) `
            -SessionVariable session `
            -TimeoutSec 15
        $body = @{
            addressId = if ($loginName -eq "demo_customer_1") { 1001 } else { 1002 }
            items = @(@{ bookId = $bookId; quantity = $quantity })
        } | ConvertTo-Json -Depth 5
        $result = Invoke-RestMethod `
            -Uri "$baseUrl/api/orders" `
            -Method Post `
            -WebSession $session `
            -Headers @{ "X-CSRF-Token" = $auth.csrfToken } `
            -ContentType "application/json; charset=utf-8" `
            -Body $body `
            -TimeoutSec 15
        [pscustomobject]@{
            loginName = $loginName
            success = $true
            orderNo = $result.orderNo
            reserved = $result.reservedQuantity
            shortage = $result.shortageQuantity
            error = $null
        }
    } catch {
        [pscustomobject]@{
            loginName = $loginName
            success = $false
            orderNo = $null
            reserved = 0
            shortage = 0
            error = $_.Exception.Message
        }
    }
}

$jobs = @(
    Start-Job -ScriptBlock $jobScript -ArgumentList $BaseUrl, "demo_customer_1", $password, $BookId, $Quantity
    Start-Job -ScriptBlock $jobScript -ArgumentList $BaseUrl, "demo_customer_2", $password, $BookId, $Quantity
)
$jobs | Wait-Job | Out-Null
$results = $jobs | Receive-Job
$jobs | Remove-Job

$results | Format-Table -AutoSize
$totalReserved = ($results | Measure-Object -Property reserved -Sum).Sum
$totalShortage = ($results | Measure-Object -Property shortage -Sum).Sum
Write-Host "TOTAL_RESERVED=$totalReserved"
Write-Host "TOTAL_SHORTAGE=$totalShortage"
Write-Host "EXPECTED_RESERVED=$Quantity"
if ($totalReserved -ne $Quantity) {
    throw "Concurrent reservation check failed: expected $Quantity reserved, got $totalReserved."
}
