param(
    [string]$MysqlClient = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe",
    [int]$Rows = 50000
)

$ErrorActionPreference = "Stop"
if (-not $env:MYSQL_PWD) {
    throw "Set MYSQL_PWD to the MySQL administrator password before running this script."
}
if ($Rows -lt 1000 -or $Rows -gt 200000) {
    throw "Rows must be between 1000 and 200000."
}

$database = "online_bookstore_perf"
$setup = @"
DROP DATABASE IF EXISTS $database;
CREATE DATABASE $database CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE $database;

CREATE TABLE digits (n TINYINT NOT NULL PRIMARY KEY);
INSERT INTO digits VALUES (0),(1),(2),(3),(4),(5),(6),(7),(8),(9);

CREATE TABLE orders_no_idx (
    order_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    customer_id BIGINT UNSIGNED NOT NULL,
    ordered_at DATETIME(6) NOT NULL,
    status VARCHAR(24) NOT NULL,
    payable_amount DECIMAL(12,2) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE orders_idx LIKE orders_no_idx;
ALTER TABLE orders_idx ADD INDEX idx_customer_time (customer_id, ordered_at);

INSERT INTO orders_no_idx
SELECT n + 1,
       1001 + MOD(n, 3),
       DATE_SUB(CURRENT_TIMESTAMP(6), INTERVAL n SECOND),
       'CONFIRMED',
       50.00 + MOD(n, 100)
  FROM (
      SELECT a.n + b.n * 10 + c.n * 100 + d.n * 1000 + e.n * 10000 AS n
        FROM digits AS a
        CROSS JOIN digits AS b
        CROSS JOIN digits AS c
        CROSS JOIN digits AS d
        CROSS JOIN digits AS e
  ) AS sequence_numbers
 WHERE n < $Rows;

INSERT INTO orders_idx SELECT * FROM orders_no_idx;
ANALYZE TABLE orders_no_idx, orders_idx;
"@

$setup | & $MysqlClient --protocol=TCP -h 127.0.0.1 -u root --default-character-set=utf8mb4
if ($LASTEXITCODE -ne 0) {
    throw "Performance fixture creation failed."
}

$queryTemplate = @"
SELECT order_id, customer_id, ordered_at, payable_amount
  FROM {0}
 WHERE customer_id = 1002
 ORDER BY ordered_at DESC
 LIMIT 50;
"@

Write-Host "Rows: $Rows"
foreach ($table in @("orders_no_idx", "orders_idx")) {
    $query = $queryTemplate -f $table
    Write-Host "--- EXPLAIN ANALYZE: $table ---"
    ("EXPLAIN ANALYZE " + $query) |
        & $MysqlClient --protocol=TCP -h 127.0.0.1 -u root -D $database -N --batch
    if ($LASTEXITCODE -ne 0) {
        throw "EXPLAIN ANALYZE failed for $table."
    }

    $timings = @()
    for ($iteration = 1; $iteration -le 5; $iteration++) {
        $stopwatch = [Diagnostics.Stopwatch]::StartNew()
        $query |
            & $MysqlClient --protocol=TCP -h 127.0.0.1 -u root -D $database -N --batch |
            Out-Null
        if ($LASTEXITCODE -ne 0) {
            throw "Timed query failed for $table."
        }
        $stopwatch.Stop()
        $timings += [Math]::Round($stopwatch.Elapsed.TotalMilliseconds, 3)
    }
    Write-Host "TIMES_MS=$($timings -join ',')"
}

$cleanup = "DROP DATABASE IF EXISTS $database;"
$cleanup | & $MysqlClient --protocol=TCP -h 127.0.0.1 -u root
if ($LASTEXITCODE -ne 0) {
    throw "Performance fixture cleanup failed."
}
Write-Host "PERFORMANCE_FIXTURE_CLEANED=$database"
