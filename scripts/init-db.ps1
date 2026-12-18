param(
    [string]$MysqlClient = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe",
    [string]$AppUser = "bookstore_app"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$runtime = Join-Path $root ".runtime"
New-Item -ItemType Directory -Path $runtime -Force | Out-Null

if (-not (Test-Path -LiteralPath $MysqlClient)) {
    throw "MySQL client was not found at $MysqlClient"
}

if ($env:MYSQL_ROOT_PASSWORD) {
    $rootPassword = $env:MYSQL_ROOT_PASSWORD
} else {
    $secureRootPassword = Read-Host "MySQL root password" -AsSecureString
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureRootPassword)
    try {
        $rootPassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
}

if ([string]::IsNullOrWhiteSpace($rootPassword)) {
    throw "MySQL root password cannot be empty."
}

$env:MYSQL_PWD = $rootPassword
try {
    foreach ($relative in @(
        "sql\01_schema.sql",
        "sql\02_procedures.sql",
        "sql\03_seed_demo.sql",
        "sql\04_security_refund_purchase.sql",
        "sql\05_staff_management.sql",
        "sql\06_customer_management.sql"
    )) {
        $file = Join-Path $root $relative
        Get-Content -LiteralPath $file -Raw -Encoding utf8 |
            & $MysqlClient --protocol=TCP -h 127.0.0.1 -u root --default-character-set=utf8mb4
        if ($LASTEXITCODE -ne 0) {
            throw "Database initialization failed while applying $relative"
        }
    }

    $randomBytes = New-Object byte[] 24
    [Security.Cryptography.RandomNumberGenerator]::Fill($randomBytes)
    $appPassword = "App-" + [Convert]::ToBase64String($randomBytes).Replace("+", "A").Replace("/", "B").TrimEnd("=")
    $escapedPassword = $appPassword.Replace("'", "''")
    $userSql = @"
CREATE USER IF NOT EXISTS '$AppUser'@'localhost' IDENTIFIED BY '$escapedPassword';
ALTER USER '$AppUser'@'localhost' IDENTIFIED BY '$escapedPassword';
GRANT SELECT, INSERT, UPDATE, EXECUTE ON online_bookstore.* TO '$AppUser'@'localhost';
GRANT DELETE ON online_bookstore.app_session TO '$AppUser'@'localhost';
"@
    $userSql |
        & $MysqlClient --protocol=TCP -h 127.0.0.1 -u root --default-character-set=utf8mb4
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to create the least-privilege application account."
    }

    Set-Content -LiteralPath (Join-Path $runtime "mysql-app-password") -Value $appPassword -NoNewline -Encoding ascii

    $demoPassword = "Demo-" + [Convert]::ToHexString(
        [Security.Cryptography.RandomNumberGenerator]::GetBytes(8)
    ).ToLowerInvariant() + "9"
    function New-PasswordHash([string]$Password) {
        $salt = [Security.Cryptography.RandomNumberGenerator]::GetBytes(16)
        $derive = [Security.Cryptography.Rfc2898DeriveBytes]::new(
            $Password,
            $salt,
            120000,
            [Security.Cryptography.HashAlgorithmName]::SHA256
        )
        try {
            $hash = $derive.GetBytes(32)
        } finally {
            $derive.Dispose()
        }
        return "pbkdf2-sha256`$120000`$" +
            [Convert]::ToBase64String($salt).TrimEnd("=") +
            "`$" +
            [Convert]::ToBase64String($hash).TrimEnd("=")
    }

    $demoLogins = @(
        @{ Table = "customer"; IdColumn = "customer_id"; Id = 1001; Login = "demo_customer_1" },
        @{ Table = "customer"; IdColumn = "customer_id"; Id = 1002; Login = "demo_customer_2" },
        @{ Table = "customer"; IdColumn = "customer_id"; Id = 1003; Login = "demo_customer_3" },
        @{ Table = "staff_user"; IdColumn = "staff_id"; Id = 1001; Login = "demo_admin" },
        @{ Table = "staff_user"; IdColumn = "staff_id"; Id = 1002; Login = "demo_warehouse" }
    )
    foreach ($login in $demoLogins) {
        $hash = New-PasswordHash $demoPassword
        $hashSql = "UPDATE online_bookstore.$($login.Table) " +
            "SET password_hash = '$hash' " +
            "WHERE $($login.IdColumn) = $($login.Id);"
        $hashSql |
            & $MysqlClient --protocol=TCP -h 127.0.0.1 -u root --default-character-set=utf8mb4
        if ($LASTEXITCODE -ne 0) {
            throw "Failed to initialize the demo password for $($login.Login)"
        }
    }

    $credentialText = @"
所有演示账号使用同一密码：$demoPassword

顾客：
demo_customer_1  林小满
demo_customer_2  陈星河
demo_customer_3  周明远

员工：
demo_admin       管理员
demo_warehouse   仓管员
"@
    Set-Content -LiteralPath (Join-Path $runtime "demo-credentials.txt") -Value $credentialText -Encoding utf8
    Write-Host "Database initialized."
    Write-Host "Application account: $AppUser@localhost"
    Write-Host "Runtime password file: .runtime\mysql-app-password"
    Write-Host "Demo credentials: .runtime\demo-credentials.txt"
} finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    Remove-Item Env:MYSQL_ROOT_PASSWORD -ErrorAction SilentlyContinue
}
