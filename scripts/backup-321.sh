#!/usr/bin/env bash
set -euo pipefail

# Respaldo automatizado 3-2-1 para PostgreSQL (formato personalizado + SHA-256 + copia secundaria/offsite)
BACKUP_ROOT="${BACKUP_ROOT:-./backups}"
LOCAL_DIR="$BACKUP_ROOT/local"
OFFSITE_DIR="$BACKUP_ROOT/offsite"
CONTAINER_NAME="${POSTGRES_CONTAINER:-negociar-postgres}"
PG_USER="${POSTGRES_USER:-negociar}"
PG_DB="${POSTGRES_DB:-negociar_almacen}"
RETENTION_DAYS="${RETENTION_DAYS:-7}"

mkdir -p "$LOCAL_DIR" "$OFFSITE_DIR"
STAMP="$(date +%Y%m%d_%H%M%S)"
DUMP_FILE="$LOCAL_DIR/negociar_${STAMP}.dump"
SHA_FILE="${DUMP_FILE}.sha256"

echo "[backup-321] Generando respaldo lógico $DUMP_FILE..."
if command -v docker >/dev/null 2>&1 && docker ps --format '{{.Names}}' | grep -qx "$CONTAINER_NAME"; then
  docker exec -t "$CONTAINER_NAME" pg_dump -U "$PG_USER" -d "$PG_DB" -Fc > "$DUMP_FILE"
elif command -v pg_dump >/dev/null 2>&1; then
  pg_dump -U "$PG_USER" -d "$PG_DB" -Fc -f "$DUMP_FILE"
else
  echo "[backup-321] ERROR: No se encontró contenedor $CONTAINER_NAME activo ni pg_dump local." >&2
  exit 1
fi

sha256sum "$DUMP_FILE" > "$SHA_FILE"
cp "$DUMP_FILE" "$OFFSITE_DIR/"
cp "$SHA_FILE" "$OFFSITE_DIR/"

if [[ -n "${BACKUP_OFFSITE_S3_URI:-}" ]] && command -v aws >/dev/null 2>&1; then
  echo "[backup-321] Replicando hacia almacenamiento offsite S3..."
  aws s3 cp "$DUMP_FILE" "$BACKUP_OFFSITE_S3_URI/"
  aws s3 cp "$SHA_FILE" "$BACKUP_OFFSITE_S3_URI/"
fi

# Rotación de retención local y secundaria
find "$LOCAL_DIR" -type f -name 'negociar_*.dump*' -mtime +"$RETENTION_DAYS" -delete
find "$OFFSITE_DIR" -type f -name 'negociar_*.dump*' -mtime +"$RETENTION_DAYS" -delete

echo "[backup-321] OK: $(basename "$DUMP_FILE") | SHA256=$(cut -d' ' -f1 "$SHA_FILE")"
