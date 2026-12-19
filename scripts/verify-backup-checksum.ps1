param(
    [Parameter(Mandatory = $true)]
    [string]$BackupFile,
    [string]$ChecksumFile
)

$ErrorActionPreference = "Stop"
$backupPath = (Resolve-Path -LiteralPath $BackupFile).Path
if (-not $ChecksumFile) { $ChecksumFile = "$backupPath.sha256" }
$checksumPath = (Resolve-Path -LiteralPath $ChecksumFile).Path
$line = (Get-Content -LiteralPath $checksumPath -Raw).Trim()
if ($line -notmatch '^([0-9a-fA-F]{64})\s+(.+)$') {
    throw "Invalid SHA-256 sidecar format: $checksumPath"
}
$expected = $Matches[1].ToLowerInvariant()
$recordedName = $Matches[2].Trim().TrimStart('*')
if ($recordedName -ne (Split-Path -Leaf $backupPath)) {
    throw "Checksum sidecar names '$recordedName', but supplied backup is '$(Split-Path -Leaf $backupPath)'."
}
$actual = (Get-FileHash -LiteralPath $backupPath -Algorithm SHA256).Hash.ToLowerInvariant()
Write-Host "BACKUP_FILE=$backupPath"
Write-Host "EXPECTED_SHA256=$expected"
Write-Host "ACTUAL_SHA256=$actual"
if ($actual -ne $expected) { throw "Backup SHA-256 mismatch. The backup may be damaged or altered." }
Write-Host "CHECKSUM_VERIFIED=TRUE"
