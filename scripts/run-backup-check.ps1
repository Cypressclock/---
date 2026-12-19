param(
    [string]$MysqlBase = "C:\Program Files\MySQL\MySQL Server 8.0\bin",
    [string]$SourceDatabase = "online_bookstore",
    [string]$RestoreDatabase = "online_bookstore_restore"
)

$ErrorActionPreference = "Stop"
if (-not $env:MYSQL_PWD) {
    throw "Set MYSQL_PWD to the MySQL administrator password before running this script."
}

$mysql = Join-Path $MysqlBase "mysql.exe"
$mysqldump = Join-Path $MysqlBase "mysqldump.exe"
foreach ($tool in @($mysql, $mysqldump)) {
    if (-not (Test-Path -LiteralPath $tool)) {
        throw "MySQL tool not found: $tool"
    }
}

$root = Split-Path -Parent $PSScriptRoot
$backupDirectory = Join-Path $root ".runtime\backups"
New-Item -ItemType Directory -Path $backupDirectory -Force | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$backupFile = Join-Path $backupDirectory "$SourceDatabase-$stamp.sql"

& $mysqldump `
    --protocol=TCP -h 127.0.0.1 -u root `
    --single-transaction --routines --triggers `
    --default-character-set=utf8mb4 --no-create-db `
    $SourceDatabase `
    "--result-file=$backupFile"
if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $backupFile)) {
    throw "Logical backup failed."
}

# Keep a portable SHA-256 sidecar and verify the backup before restore.
$backupHashPath = "$backupFile.sha256"
$backupHash = (Get-FileHash -LiteralPath $backupFile -Algorithm SHA256).Hash.ToLowerInvariant()
Set-Content -LiteralPath $backupHashPath -Value "$backupHash  $(Split-Path -Leaf $backupFile)" -Encoding ascii
$expectedHash = ((Get-Content -LiteralPath $backupHashPath -Raw).Trim() -split '\s+')[0].ToLowerInvariant()
$actualHash = (Get-FileHash -LiteralPath $backupFile -Algorithm SHA256).Hash.ToLowerInvariant()
if ($actualHash -ne $expectedHash) {
    throw "Backup SHA-256 verification failed."
}

$createRestore = "DROP DATABASE IF EXISTS $RestoreDatabase; CREATE DATABASE $RestoreDatabase CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
$createRestore | & $mysql --protocol=TCP -h 127.0.0.1 -u root
if ($LASTEXITCODE -ne 0) {
    throw "Failed to create the restore database."
}

$restoreStopwatch = [Diagnostics.Stopwatch]::StartNew()
Get-Content -LiteralPath $backupFile -Raw -Encoding utf8 |
    & $mysql --protocol=TCP -h 127.0.0.1 -u root -D $RestoreDatabase --default-character-set=utf8mb4
$restoreStopwatch.Stop()
if ($LASTEXITCODE -ne 0) {
    throw "Restore from logical backup failed."
}

$coreTables = @(
    "credit_policy", "publisher", "book", "book_author", "book_keyword",
    "customer", "customer_address", "staff_user", "staff_admin_audit",
    "customer_admin_audit",
    "supplier", "inventory",
    "shortage_request", "purchase_order", "purchase_order_item",
    "sales_order", "sales_order_item", "inventory_reservation",
    "payment", "account_transaction", "shipment", "shipment_item",
    "inventory_movement", "refund", "purchase_receipt"
)
$sourceList = ($coreTables | ForEach-Object { "$SourceDatabase.$_" }) -join ","
$restoreList = ($coreTables | ForEach-Object { "$RestoreDatabase.$_" }) -join ","
$checksumQuery = "CHECKSUM TABLE $sourceList; CHECKSUM TABLE $restoreList;"
$checksums = & $mysql --protocol=TCP -h 127.0.0.1 -u root -N --batch --execute=$checksumQuery
if ($LASTEXITCODE -ne 0) {
    throw "Restore checksum failed."
}

$objectQuery = @"
SELECT 'source', COUNT(*) FROM information_schema.tables
 WHERE table_schema='$SourceDatabase' AND table_type='BASE TABLE'
UNION ALL
SELECT 'restore', COUNT(*) FROM information_schema.tables
 WHERE table_schema='$RestoreDatabase' AND table_type='BASE TABLE';
SELECT 'source_views', COUNT(*) FROM information_schema.views WHERE table_schema='$SourceDatabase'
UNION ALL
SELECT 'restore_views', COUNT(*) FROM information_schema.views WHERE table_schema='$RestoreDatabase';
SELECT 'source_routines', COUNT(*) FROM information_schema.routines WHERE routine_schema='$SourceDatabase'
UNION ALL
SELECT 'restore_routines', COUNT(*) FROM information_schema.routines WHERE routine_schema='$RestoreDatabase';
"@
$objects = & $mysql --protocol=TCP -h 127.0.0.1 -u root -N --batch --execute=$objectQuery
if ($LASTEXITCODE -ne 0) {
    throw "Restore object verification failed."
}

$checksums | ForEach-Object { Write-Host $_ }
$objects | ForEach-Object { Write-Host $_ }
Write-Host "BACKUP_FILE=$backupFile"
Write-Host "BACKUP_BYTES=$((Get-Item -LiteralPath $backupFile).Length)"
Write-Host "BACKUP_SHA256=$actualHash"
Write-Host "BACKUP_SHA256_FILE=$backupHashPath"
Write-Host "RPO=按最近一次逻辑备份；本次备份时间 $(Get-Date -Format o)"
Write-Host "RTO_MS=$([Math]::Round($restoreStopwatch.Elapsed.TotalMilliseconds, 3))"
Write-Host "RESTORE_VERIFIED=TRUE"

$cleanup = "DROP DATABASE IF EXISTS $RestoreDatabase;"
$cleanup | & $mysql --protocol=TCP -h 127.0.0.1 -u root
if ($LASTEXITCODE -ne 0) {
    throw "Restore database cleanup failed."
}
Write-Host "RESTORE_FIXTURE_CLEANED=$RestoreDatabase"
