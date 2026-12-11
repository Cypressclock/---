param(
    [string]$MysqlClient = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$passwordFile = Join-Path $root ".runtime\mysql-app-password"
if (-not (Test-Path -LiteralPath $passwordFile)) {
    throw "Application password file not found. Run scripts\init-db.ps1 first."
}
$password = (Get-Content -LiteralPath $passwordFile -Raw).Trim()

$jobScript = {
    param($mysqlClient, $password, $firstBook, $secondBook, $delay)
    $env:MYSQL_PWD = $password
    try {
        Start-Sleep -Milliseconds $delay
        $sql = @"
START TRANSACTION;
SELECT book_id FROM online_bookstore.book WHERE book_id = $firstBook FOR UPDATE;
DO SLEEP(2);
SELECT book_id FROM online_bookstore.book WHERE book_id = $secondBook FOR UPDATE;
ROLLBACK;
"@
        $output = $sql |
            & $mysqlClient --protocol=TCP -h 127.0.0.1 -u bookstore_app -N --batch 2>&1
        [pscustomobject]@{
            exitCode = $LASTEXITCODE
            output = ($output -join " ")
        }
    } finally {
        Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    }
}

$jobs = @(
    Start-Job -ScriptBlock $jobScript -ArgumentList $MysqlClient, $password, 1001, 1002, 0
    Start-Job -ScriptBlock $jobScript -ArgumentList $MysqlClient, $password, 1002, 1001, 350
)
$jobs | Wait-Job | Out-Null
$results = $jobs | Receive-Job
$jobs | Remove-Job

$results | Format-Table -AutoSize
$deadlockCount = @(
    $results | Where-Object {
        $_.exitCode -ne 0 -and $_.output -match "Deadlock found|1213"
    }
).Count
if ($deadlockCount -lt 1) {
    throw "No InnoDB deadlock was observed."
}
Write-Host "INNODB_DEADLOCK_DETECTED=$deadlockCount"
Write-Host "TRANSACTIONS_ROLLED_BACK=TRUE"
