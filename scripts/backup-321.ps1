param(
    [string]$BackupRoot = ".\backups",
    [string]$ContainerName = $(if ($env:POSTGRES_CONTAINER) { $env:POSTGRES_CONTAINER } else { "negociar-postgres" }),
    [string]$PostgresUser = $(if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "negociar" }),
    [string]$PostgresDb = $(if ($env:POSTGRES_DB) { $env:POSTGRES_DB } else { "negociar_almacen" }),
    [int]$RetentionDays = 7
)

$ErrorActionPreference = "Stop"
$localDir = Join-Path $BackupRoot "local"
$offsiteDir = Join-Path $BackupRoot "offsite"
New-Item -ItemType Directory -Force -Path $localDir, $offsiteDir | Out-Null

$stamp = Get-Date -Format "yyyyMMdd_HHmmss"
$dumpFile = Join-Path $localDir "negociar_$stamp.dump"
$shaFile = "$dumpFile.sha256"

Write-Host "[backup-321] Generando respaldo logico en $dumpFile..."
$dockerCmd = Get-Command docker -ErrorAction SilentlyContinue
$pgDumpCmd = Get-Command pg_dump -ErrorAction SilentlyContinue

if ($dockerCmd -and ((docker ps --format "{{.Names}}") -contains $ContainerName)) {
    docker exec $ContainerName pg_dump -U $PostgresUser -d $PostgresDb -Fc | Set-Content -Path $dumpFile -Encoding Byte
} elseif ($pgDumpCmd) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & $pgDumpCmd.Source -U $PostgresUser -d $PostgresDb -Fc -f $dumpFile 2>&1 | ForEach-Object { Write-Host $_ }
        $dumpCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    if ($dumpCode -ne 0) { throw "pg_dump fallo con codigo $dumpCode" }
} else {
    throw "No se encontro contenedor $ContainerName activo ni pg_dump en PATH."
}

$hash = (Get-FileHash -Path $dumpFile -Algorithm SHA256).Hash.ToLower()
"$hash  $(Split-Path $dumpFile -Leaf)" | Set-Content -Path $shaFile -Encoding Ascii

Copy-Item -Path $dumpFile -Destination $offsiteDir -Force
Copy-Item -Path $shaFile -Destination $offsiteDir -Force

if ($env:BACKUP_OFFSITE_S3_URI -and (Get-Command aws -ErrorAction SilentlyContinue)) {
    aws s3 cp $dumpFile "$($env:BACKUP_OFFSITE_S3_URI)/"
    aws s3 cp $shaFile "$($env:BACKUP_OFFSITE_S3_URI)/"
}

$limitDate = (Get-Date).AddDays(-$RetentionDays)
Get-ChildItem -Path $localDir, $offsiteDir -Filter "negociar_*.dump*" | Where-Object { $_.LastWriteTime -lt $limitDate } | Remove-Item -Force

Write-Host "[backup-321] OK: $(Split-Path $dumpFile -Leaf) | SHA256=$hash"
