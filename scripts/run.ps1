param(
    [int]$Port = 8080
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$runtime = Join-Path $root ".runtime"
$classes = Join-Path $root "build\classes"
$connector = Join-Path $root "build\lib\mysql-connector-j.jar"
$passwordFile = Join-Path $runtime "mysql-app-password"

if (-not (Test-Path -LiteralPath $classes) -or -not (Test-Path -LiteralPath $connector)) {
    & (Join-Path $PSScriptRoot "build.ps1")
}

if (-not $env:DB_PASSWORD) {
    if (-not (Test-Path -LiteralPath $passwordFile)) {
        throw "DB_PASSWORD is not set and .runtime\mysql-app-password does not exist. Run scripts\init-db.ps1 first."
    }
    $env:DB_PASSWORD = (Get-Content -LiteralPath $passwordFile -Raw).Trim()
}
if (-not $env:DB_USER) {
    $env:DB_USER = "bookstore_app"
}
$env:PORT = "$Port"

Push-Location $root
try {
    & java -cp "$classes;$connector" bookstore.App
} finally {
    Pop-Location
    Remove-Item Env:DB_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:DB_USER -ErrorAction SilentlyContinue
    Remove-Item Env:PORT -ErrorAction SilentlyContinue
}
