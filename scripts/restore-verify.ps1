param(
    [string]$DumpFile = "",
    [string]$ContainerName = $(if ($env:POSTGRES_CONTAINER) { $env:POSTGRES_CONTAINER } else { "negociar-postgres" }),
    [string]$PostgresUser = $(if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "negociar" })
)

$ErrorActionPreference = "Stop"
if (-not $DumpFile) {
    $latest = Get-ChildItem -Path ".\backups\local" -Filter "negociar_*.dump" -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $latest) { throw "No se encontro ningun respaldo .dump en .\backups\local" }
    $DumpFile = $latest.FullName
}

$shaFile = "$DumpFile.sha256"
if (Test-Path $shaFile) {
    $expected = ((Get-Content $shaFile -Raw).Trim() -split "\s+")[0].ToLower()
    $actual = (Get-FileHash -Path $DumpFile -Algorithm SHA256).Hash.ToLower()
    if ($expected -ne $actual) {
        throw "Integridad SHA-256 invalida para $DumpFile (esperado=$expected, actual=$actual)"
    }
    Write-Host "[restore-verify] SHA-256 verificado: $actual"
}

$testDb = "negociar_restore_test"
$sw = [System.Diagnostics.Stopwatch]::StartNew()
$useDocker = (Get-Command docker -ErrorAction SilentlyContinue) -and ((docker ps --format "{{.Names}}") -contains $ContainerName)

function Invoke-Sql([string]$Db, [string]$Sql) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        if ($useDocker) {
            $out = $Sql | docker exec -i $ContainerName psql -U $PostgresUser -d $Db -v ON_ERROR_STOP=1 2>&1
        } else {
            $out = $Sql | psql -U $PostgresUser -d $Db -v ON_ERROR_STOP=1 2>&1
        }
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    $out | ForEach-Object { Write-Host $_ }
    if ($code -ne 0) { throw "Error SQL en base $Db (codigo $code)" }
}

try {
    Invoke-Sql "postgres" "DROP DATABASE IF EXISTS $testDb;"
    Invoke-Sql "postgres" "CREATE DATABASE $testDb;"
    Write-Host "[restore-verify] Restaurando $DumpFile en $testDb..."
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        if ($useDocker) {
            $rOut = Get-Content $DumpFile -Encoding Byte -Raw | docker exec -i $ContainerName pg_restore -U $PostgresUser -d $testDb --no-owner 2>&1
        } else {
            $rOut = pg_restore -U $PostgresUser -d $testDb --no-owner $DumpFile 2>&1
        }
        $rCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    $rOut | ForEach-Object { Write-Host $_ }
    if ($rCode -ne 0) { throw "pg_restore fallo con codigo $rCode" }

    $verifySql = @"
SELECT 'productos' AS tabla, COUNT(*) AS registros FROM inventario.productos
UNION ALL SELECT 'lotes', COUNT(*) FROM inventario.lotes
UNION ALL SELECT 'existencias', COUNT(*) FROM inventario.existencias
UNION ALL SELECT 'movimientos_inventario', COUNT(*) FROM inventario.movimientos_inventario
UNION ALL SELECT 'solicitudes_ajuste', COUNT(*) FROM inventario.solicitudes_ajuste;
SELECT COUNT(*) AS saldos_invalidos FROM inventario.existencias WHERE stock_fisico < 0 OR stock_reservado < 0 OR stock_reservado > stock_fisico;
"@
    Invoke-Sql $testDb $verifySql
    $sw.Stop()
    Write-Host "[restore-verify] OK: Restauracion verificada en $([math]::Round($sw.Elapsed.TotalSeconds, 2))s (RTO medido)."
} finally {
    try { Invoke-Sql "postgres" "DROP DATABASE IF EXISTS $testDb;" } catch {}
}
