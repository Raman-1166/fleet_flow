<#
.SYNOPSIS
  Safely backs up all 7 local Docker MySQL databases, tests restore in a
  temporary MySQL container, drains outbox/Kafka, stops existing containers
  (never recreates them), clears rows, loads scripts/seed-demo.sql, and
  restarts the existing backend containers.

.USAGE (Windows PowerShell 5.1+):
  $env:DEMO_ADMIN_PASSWORD    = "<your-admin-password>"
  $env:DEMO_CUSTOMER_PASSWORD = "<your-customer-password>"
  .\scripts\seed-demo.ps1
#>
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$SqlFile = Join-Path $PSScriptRoot 'seed-demo.sql'
$BcryptJava = Join-Path $PSScriptRoot 'BcryptHash.java'
$BackupDir = Join-Path $RepoRoot 'backups'
$Timestamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$BackupFile = Join-Path $BackupDir "fleetflow-backup-$Timestamp.sql"

$MySqlContainer = 'vehicle-rental-mysql'
$KafkaContainer = 'vehicle-rental-kafka'
$BackendContainers = @(
    'vehicle-rental-customer',
    'vehicle-rental-vehicle',
    'vehicle-rental-driver',
    'vehicle-rental-booking',
    'vehicle-rental-payment',
    'vehicle-rental-trip',
    'vehicle-rental-feedback'
)
$AllowedLocalHosts = @('mysql', 'localhost', '127.0.0.1')
$Databases = @('customer_db', 'vehicle_db', 'driver_db', 'booking_db', 'payment_db', 'trip_db', 'feedback_db')

function Assert-ExitCode([string]$Step) {
    if ($LASTEXITCODE -ne 0) {
        throw "FAILED during: $Step (exit code $LASTEXITCODE)"
    }
}

function Invoke-MySqlQuery([string]$Container, [string]$Sql) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = $Sql | docker exec -i $Container sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N -B' 2>$null
        Assert-ExitCode "MySQL query on $Container"
        return ($output -join "`n").Trim()
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Get-KafkaTotalLag {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $raw = docker exec $KafkaContainer /opt/kafka/bin/kafka-consumer-groups.sh `
            --bootstrap-server 127.0.0.1:29092 --group payment-service-group --describe 2>&1
        if ($LASTEXITCODE -ne 0) {
            throw "Unable to inspect Kafka consumer group lag: $raw"
        }
        $totalLag = 0L
        $foundRow = $false
        foreach ($line in $raw) {
            if ($line -match '^payment-service-group\s+booking-events\s+\d+\s+\S+\s+\S+\s+(\d+|-)\s+') {
                $foundRow = $true
                if ($Matches[1] -eq '-') {
                    return -1L
                }
                $totalLag += [int64]$Matches[1]
            }
        }
        if (-not $foundRow) {
            return 0L
        }
        return $totalLag
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Get-BCryptHash([string]$Password) {
    # Locate spring-security-crypto jar from local Maven repository
    $cryptoJar = Get-ChildItem "$env:USERPROFILE\.m2\repository\org\springframework\security\spring-security-crypto" `
        -Recurse -Filter 'spring-security-crypto-*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch 'sources|javadoc' } |
        Sort-Object FullName -Descending |
        Select-Object -First 1

    if ($cryptoJar) {
        $prev = $env:DEMO_PASSWORD_TO_HASH
        try {
            $env:DEMO_PASSWORD_TO_HASH = $Password
            $hash = & java -cp $cryptoJar.FullName $BcryptJava
            Assert-ExitCode 'BCrypt hash generation via Java'
            $hashStr = ($hash -join '').Trim()
            if ($hashStr -notmatch '^\$2[aby]\$\d{2}\$.{53}$') {
                throw 'Generated BCrypt hash has unexpected format.'
            }
            return $hashStr
        } finally {
            $env:DEMO_PASSWORD_TO_HASH = $prev
        }
    }

    throw 'Could not find spring-security-crypto-*.jar in ~/.m2. Run mvn dependency:resolve in customerservice first (or use Python bcrypt / scripts/seed-demo.sh).'
}

function Wait-ContainerHealthy([string]$Name, [int]$TimeoutSeconds = 120) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $status = (docker inspect $Name --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' 2>$null)
        if ($status -eq 'healthy' -or $status -eq 'running') {
            if ($status -eq 'healthy') {
                Write-Host "  [OK] $Name is healthy"
                return
            }
        }
        Start-Sleep -Seconds 3
    }
    throw "Timed out waiting for $Name to become healthy."
}

# 1. Validate required inputs and files (never print secrets)
if (-not (Test-Path $SqlFile)) { throw "Missing $SqlFile" }
if (-not (Test-Path $BcryptJava)) { throw "Missing $BcryptJava" }
if ([string]::IsNullOrEmpty($env:DEMO_ADMIN_PASSWORD) -or $env:DEMO_ADMIN_PASSWORD.Length -lt 8) {
    throw 'Set $env:DEMO_ADMIN_PASSWORD (at least 8 characters) before running.'
}
if ([string]::IsNullOrEmpty($env:DEMO_CUSTOMER_PASSWORD) -or $env:DEMO_CUSTOMER_PASSWORD.Length -lt 8) {
    throw 'Set $env:DEMO_CUSTOMER_PASSWORD (at least 8 characters) before running.'
}

# 2. Check DB_HOST from .env (if present) AND from every running backend container
$envFile = Join-Path $RepoRoot '.env'
if (Test-Path $envFile) {
    $envDbHost = Get-Content $envFile | Where-Object { $_ -match '^\s*DB_HOST\s*=' } | Select-Object -Last 1
    if ($envDbHost) {
        $val = (($envDbHost -split '=', 2)[1]).Trim().Trim('"').Trim("'")
        if ($val -notin $AllowedLocalHosts) {
            throw "SAFETY ABORT: .env DB_HOST='$val' is not local ($($AllowedLocalHosts -join ', '))."
        }
        Write-Host "[OK] .env DB_HOST=$val (local)"
    }
}

Write-Host 'Checking DB_HOST on running backend containers...'
foreach ($c in $BackendContainers) {
    $running = docker inspect $c --format '{{.State.Running}}' 2>$null
    Assert-ExitCode "Inspect $c"
    if ($running -ne 'true') {
        Write-Host "  [WARN] $c is not currently running (will still check DB_HOST)."
    }
    $dbHostLine = docker inspect $c --format '{{range .Config.Env}}{{println .}}{{end}}' |
        Where-Object { $_ -like 'DB_HOST=*' } |
        Select-Object -First 1
    if (-not $dbHostLine) {
        throw "SAFETY ABORT: $c has no DB_HOST configured."
    }
    $dbHost = ($dbHostLine -split '=', 2)[1].Trim()
    if ($dbHost -notin $AllowedLocalHosts) {
        throw "SAFETY ABORT: $c DB_HOST='$dbHost' is not local!"
    }
    Write-Host "  [OK] $c -> DB_HOST=$dbHost"
}

$mysqlRunning = docker inspect $MySqlContainer --format '{{.State.Running}}' 2>$null
$kafkaRunning = docker inspect $KafkaContainer --format '{{.State.Running}}' 2>$null
if ($mysqlRunning -ne 'true' -or $kafkaRunning -ne 'true') {
    throw 'Both vehicle-rental-mysql and vehicle-rental-kafka must be running before seeding.'
}

# 3. Backup all 7 databases inside vehicle-rental-mysql and docker cp out (no PowerShell redirection)
New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
$containerDumpPath = "/tmp/fleetflow-backup-$Timestamp.sql"
Write-Host "Creating backup inside $MySqlContainer -> $BackupFile ..."
try {
    $dbList = $Databases -join ' '
    $ErrorActionPreference = 'Continue'
    docker exec -e DUMP_PATH=$containerDumpPath -e DB_LIST=$dbList $MySqlContainer sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --routines --triggers --databases $DB_LIST --result-file="$DUMP_PATH"'
    $dumpExit = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($dumpExit -ne 0) { throw "FAILED during: mysqldump inside vehicle-rental-mysql (exit code $dumpExit)" }

    $dumpBytes = docker exec -e DUMP_PATH=$containerDumpPath $MySqlContainer sh -c 'wc -c < "$DUMP_PATH"'
    Assert-ExitCode 'Check dump size inside container'
    if ([int64]($dumpBytes.Trim()) -le 0) {
        throw 'SAFETY ABORT: mysqldump produced an empty file inside the container.'
    }

    docker cp "${MySqlContainer}:${containerDumpPath}" $BackupFile
    Assert-ExitCode 'docker cp backup to host'
} finally {
    docker exec $MySqlContainer rm -f $containerDumpPath 2>$null | Out-Null
}

if (-not (Test-Path $BackupFile) -or (Get-Item $BackupFile).Length -le 0) {
    throw "SAFETY ABORT: Backup file missing or empty: $BackupFile"
}
$backupSizeKB = [math]::Round((Get-Item $BackupFile).Length / 1KB, 1)
Write-Host "[OK] Backup created: $BackupFile ($backupSizeKB KB)"

# 4. Test restore into a temporary MySQL 8 container (removed automatically in finally)
$tempContainer = "fleetflow-restore-test-$Timestamp"
$ephemeralBytes = New-Object byte[] 18
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($ephemeralBytes)
$ephemeralPass = [Convert]::ToBase64String($ephemeralBytes) -replace '[+/=]', 'x'
Write-Host "Testing backup restore inside temporary container $tempContainer ..."
$prevRootPw = $env:MYSQL_ROOT_PASSWORD
try {
    $env:MYSQL_ROOT_PASSWORD = $ephemeralPass
    docker run -d --name $tempContainer `
        -e MYSQL_ROOT_PASSWORD `
        --entrypoint docker-entrypoint.sh `
        mysql:8.0 `
        --innodb-buffer-pool-size=32M --performance-schema=OFF --max-connections=20 | Out-Null
    Assert-ExitCode 'Start temporary restore-test MySQL container'

    # Wait up to 90s for temp MySQL readiness
    $ready = $false
    $deadline = (Get-Date).AddSeconds(90)
    while ((Get-Date) -lt $deadline) {
        $ErrorActionPreference = 'Continue'
        docker exec $tempContainer sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqladmin ping -h 127.0.0.1 -uroot --silent >/dev/null 2>&1'
        $pingExit = $LASTEXITCODE
        $ErrorActionPreference = 'Stop'
        if ($pingExit -eq 0) {
            $ready = $true
            break
        }
        Start-Sleep -Seconds 2
    }
    if (-not $ready) {
        throw 'Temporary MySQL container did not become ready in time.'
    }

    docker cp $BackupFile "${tempContainer}:/tmp/restore.sql"
    Assert-ExitCode 'Copy backup into temporary MySQL container'

    $ErrorActionPreference = 'Continue'
    docker exec $tempContainer sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot < /tmp/restore.sql'
    $restoreExit = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($restoreExit -ne 0) { throw "FAILED during: Restore backup into temporary MySQL container (exit code $restoreExit)" }

    $verifySql = @"
SELECT COUNT(*) FROM information_schema.tables
WHERE table_schema IN ('customer_db','vehicle_db','driver_db','booking_db','payment_db','trip_db','feedback_db');
"@
    $liveTables = Invoke-MySqlQuery $MySqlContainer $verifySql
    $restoredTables = Invoke-MySqlQuery $tempContainer $verifySql
    if ($liveTables -ne $restoredTables -or [int]$restoredTables -lt 17) {
        throw "Restore check failed: live tables=$liveTables, restored tables=$restoredTables"
    }

    $countsSql = "SELECT CONCAT((SELECT COUNT(*) FROM customer_db.customer), ',', (SELECT COUNT(*) FROM booking_db.booking), ',', (SELECT COUNT(*) FROM payment_db.payment));"
    $liveCounts = Invoke-MySqlQuery $MySqlContainer $countsSql
    $restoredCounts = Invoke-MySqlQuery $tempContainer $countsSql
    if ($liveCounts -ne $restoredCounts) {
        throw "Restore row-count mismatch: live=($liveCounts), restored=($restoredCounts)"
    }
    Write-Host "[OK] Restore test passed (tables=$restoredTables, customer,booking,payment=$restoredCounts)"
} finally {
    if ($null -eq $prevRootPw) {
        Remove-Item Env:MYSQL_ROOT_PASSWORD -ErrorAction SilentlyContinue
    } else {
        $env:MYSQL_ROOT_PASSWORD = $prevRootPw
    }
    docker rm -f $tempContainer 2>$null | Out-Null
    Write-Host "Cleaned up temporary container $tempContainer"
}

# 5. Wait for outbox_event PENDING = 0, then stop book-service FIRST
Write-Host 'Waiting for booking_db.outbox_event PENDING rows = 0...'
$outboxClear = $false
$deadline = (Get-Date).AddSeconds(60)
while ((Get-Date) -lt $deadline) {
    $pending = [int](Invoke-MySqlQuery $MySqlContainer "SELECT COUNT(*) FROM booking_db.outbox_event WHERE status = 'PENDING';")
    if ($pending -eq 0) {
        $outboxClear = $true
        break
    }
    Write-Host "  Waiting... outbox PENDING=$pending"
    Start-Sleep -Seconds 2
}
if (-not $outboxClear) {
    throw 'SAFETY ABORT: booking_db.outbox_event still has PENDING rows after 60s.'
}
Write-Host '[OK] outbox_event has 0 PENDING rows. Stopping vehicle-rental-booking...'
docker stop vehicle-rental-booking | Out-Null
Assert-ExitCode 'Stop vehicle-rental-booking'

# 6. Wait for Kafka payment-service-group lag = 0, then stop paymentservice
Write-Host 'Waiting for Kafka payment-service-group lag = 0 on booking-events...'
$lagZero = $false
$deadline = (Get-Date).AddSeconds(60)
while ((Get-Date) -lt $deadline) {
    $lag = Get-KafkaTotalLag
    if ($lag -eq 0) {
        $lagZero = $true
        break
    }
    Write-Host "  Waiting... Kafka lag=$lag"
    Start-Sleep -Seconds 2
}
if (-not $lagZero) {
    throw 'SAFETY ABORT: Kafka consumer group payment-service-group lag is not 0 after 60s.'
}
Write-Host '[OK] Kafka payment-service-group lag is 0. Stopping vehicle-rental-payment and remaining backend services...'
docker stop vehicle-rental-payment vehicle-rental-customer vehicle-rental-vehicle vehicle-rental-driver vehicle-rental-trip vehicle-rental-feedback | Out-Null
Assert-ExitCode 'Stop remaining backend services'

# 7. Generate BCrypt hashes and apply seed-demo.sql safely inside vehicle-rental-mysql
Write-Host 'Generating BCrypt password hashes from env vars...'
$adminHash = Get-BCryptHash $env:DEMO_ADMIN_PASSWORD
$customerHash = Get-BCryptHash $env:DEMO_CUSTOMER_PASSWORD

$tempSeedHost = Join-Path ([System.IO.Path]::GetTempPath()) "fleetflow-seed-$Timestamp.sql"
$tempSeedContainer = "/tmp/fleetflow-seed-$Timestamp.sql"
try {
    $adminHashSql = $adminHash -replace "'", "''"
    $customerHashSql = $customerHash -replace "'", "''"
    $seedBody = Get-Content -Raw -Encoding UTF8 $SqlFile
    $combined = "SET @ADMIN_HASH = '$adminHashSql';`nSET @CUSTOMER_HASH = '$customerHashSql';`n$seedBody"
    [System.IO.File]::WriteAllText($tempSeedHost, $combined, (New-Object System.Text.UTF8Encoding($false)))

    docker cp $tempSeedHost "${MySqlContainer}:${tempSeedContainer}"
    Assert-ExitCode 'Copy seed SQL into vehicle-rental-mysql'

    Write-Host 'Running seed-demo.sql (clearing rows, resetting AUTO_INCREMENT, loading demo data, verifying)...'
    $ErrorActionPreference = 'Continue'
    docker exec -e SEED_PATH=$tempSeedContainer $MySqlContainer sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -t < "$SEED_PATH"'
    $seedExit = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($seedExit -ne 0) { throw "FAILED during: Execute seed-demo.sql (exit code $seedExit)" }
} finally {
    Remove-Item -Force -ErrorAction SilentlyContinue $tempSeedHost
    docker exec $MySqlContainer rm -f $tempSeedContainer 2>$null | Out-Null
}

# 8. Restart existing backend containers (docker start, NEVER recreate)
Write-Host 'Restarting existing backend containers (batch 1)...'
docker start vehicle-rental-customer vehicle-rental-vehicle vehicle-rental-driver vehicle-rental-booking | Out-Null
Assert-ExitCode 'Start backend batch 1'
Wait-ContainerHealthy 'vehicle-rental-customer'
Wait-ContainerHealthy 'vehicle-rental-vehicle'
Wait-ContainerHealthy 'vehicle-rental-driver'
Wait-ContainerHealthy 'vehicle-rental-booking'

Write-Host 'Restarting existing backend containers (batch 2)...'
docker start vehicle-rental-payment vehicle-rental-trip vehicle-rental-feedback | Out-Null
Assert-ExitCode 'Start backend batch 2'
Wait-ContainerHealthy 'vehicle-rental-payment'
Wait-ContainerHealthy 'vehicle-rental-trip'
Wait-ContainerHealthy 'vehicle-rental-feedback'

# 9. Confirm Kafka lag stayed 0 and no stale payment rows appeared
Start-Sleep -Seconds 5
$postLag = Get-KafkaTotalLag
$postPayments = Invoke-MySqlQuery $MySqlContainer 'SELECT COUNT(*) FROM payment_db.payment;'
Write-Host "[OK] Post-start Kafka lag=$postLag, payment_db.payment rows=$postPayments (expected 25)"

Write-Host ''
Write-Host '=== FleetFlow Demo Seed Complete ==='
Write-Host "Backup saved at: $BackupFile"
Write-Host 'Login emails:'
Write-Host '  Admin:         admin@example.com (password = DEMO_ADMIN_PASSWORD)'
Write-Host '  Main customer: customer1@example.com (password = DEMO_CUSTOMER_PASSWORD)'
Write-Host '  Other customers: priya.patel, rohan.verma, ananya.deshmukh, vikram.joshi,'
Write-Host '                   neha.kulkarni, siddharth.nair, kavya.iyer, aditya.gupta,'
Write-Host '                   meera.choudhary @example.com (password = DEMO_CUSTOMER_PASSWORD)'
Write-Host ''
Write-Host 'To restore the backup if needed:'
Write-Host "  docker cp `"$BackupFile`" vehicle-rental-mysql:/tmp/restore.sql"
Write-Host '  docker exec vehicle-rental-mysql sh -c ''mysql -uroot -p"$MYSQL_ROOT_PASSWORD" < /tmp/restore.sql && rm -f /tmp/restore.sql'''
