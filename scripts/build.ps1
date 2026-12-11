param(
    [switch]$Clean
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$buildRoot = Join-Path $root "build"
$classes = Join-Path $buildRoot "classes"
$lib = Join-Path $buildRoot "lib"

if ($Clean -and (Test-Path -LiteralPath $buildRoot)) {
    $resolved = (Resolve-Path -LiteralPath $buildRoot).Path
    if (-not $resolved.StartsWith($root + [IO.Path]::DirectorySeparatorChar)) {
        throw "Refusing to clean a build directory outside the project"
    }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}

New-Item -ItemType Directory -Path $classes, $lib -Force | Out-Null

$connector = Get-ChildItem `
    -LiteralPath (Join-Path $env:USERPROFILE ".m2\repository\com\mysql\mysql-connector-j") `
    -Recurse -File -Filter "mysql-connector-j-*.jar" `
    -ErrorAction SilentlyContinue |
    Sort-Object FullName |
    Select-Object -Last 1

if (-not $connector) {
    throw "MySQL Connector/J was not found in the local Maven repository."
}

$connectorTarget = Join-Path $lib "mysql-connector-j.jar"
Copy-Item -LiteralPath $connector.FullName -Destination $connectorTarget -Force

$sources = Get-ChildItem `
    -LiteralPath (Join-Path $root "src\main\java") `
    -Recurse -File -Filter "*.java" |
    ForEach-Object { $_.FullName }

& javac --release 17 -encoding UTF-8 -cp $connectorTarget -d $classes $sources
if ($LASTEXITCODE -ne 0) {
    throw "Java compilation failed."
}

$classCount = (Get-ChildItem -LiteralPath $classes -Recurse -File -Filter "*.class").Count
Write-Host "Build complete: $classCount classes"
Write-Host "Classpath: $classes;$connectorTarget"
