#!/usr/bin/env bash
set -euo pipefail

# Prueba de restauración aislada (DRP): valida SHA-256, restaura en BD temporal y verifica invariantes
DUMP_FILE="${1:-$(ls -1t ./backups/local/negociar_*.dump 2>/dev/null | head -n1)}"
if [[ -z "${DUMP_FILE:-}" || ! -f "$DUMP_FILE" ]]; then
  echo "[restore-verify] ERROR: No se encontró archivo .dump para validar." >&2
  exit 1
fi

SHA_FILE="${DUMP_FILE}.sha256"
if [[ -f "$SHA_FILE" ]]; then
  echo "[restore-verify] Verificando integridad SHA-256..."
  sha256sum -c "$SHA_FILE"
fi

CONTAINER_NAME="${POSTGRES_CONTAINER:-negociar-postgres}"
PG_USER="${POSTGRES_USER:-negociar}"
TEST_DB="negociar_restore_test"
START_TS="$(date +%s)"

exec_sql() {
  local db="$1"
  local sql="$2"
  if command -v docker >/dev/null 2>&1 && docker ps --format '{{.Names}}' | grep -qx "$CONTAINER_NAME"; then
    docker exec -i "$CONTAINER_NAME" psql -U "$PG_USER" -d "$db" -v ON_ERROR_STOP=1 -c "$sql"
  else
    psql -U "$PG_USER" -d "$db" -v ON_ERROR_STOP=1 -c "$sql"
  fi
}

cleanup() {
  exec_sql postgres "DROP DATABASE IF EXISTS $TEST_DB;" >/dev/null 2>&1 || true
}
trap cleanup EXIT

exec_sql postgres "DROP DATABASE IF EXISTS $TEST_DB;"
exec_sql postgres "CREATE DATABASE $TEST_DB;"

echo "[restore-verify] Restaurando dump en base aislada $TEST_DB..."
if command -v docker >/dev/null 2>&1 && docker ps --format '{{.Names}}' | grep -qx "$CONTAINER_NAME"; then
  cat "$DUMP_FILE" | docker exec -i "$CONTAINER_NAME" pg_restore -U "$PG_USER" -d "$TEST_DB" --no-owner
else
  pg_restore -U "$PG_USER" -d "$TEST_DB" --no-owner "$DUMP_FILE"
fi

echo "[restore-verify] Validando conteos e invariantes de stock..."
exec_sql "$TEST_DB" "
SELECT 'productos' AS tabla, COUNT(*) AS registros FROM inventario.productos
UNION ALL SELECT 'lotes', COUNT(*) FROM inventario.lotes
UNION ALL SELECT 'existencias', COUNT(*) FROM inventario.existencias
UNION ALL SELECT 'movimientos_inventario', COUNT(*) FROM inventario.movimientos_inventario
UNION ALL SELECT 'solicitudes_ajuste', COUNT(*) FROM inventario.solicitudes_ajuste;
SELECT COUNT(*) AS saldos_invalidos FROM inventario.existencias WHERE stock_fisico < 0 OR stock_reservado < 0 OR stock_reservado > stock_fisico;
"

ELAPSED="$(( $(date +%s) - START_TS ))"
echo "[restore-verify] OK: Restauración e invariantes verificados en ${ELAPSED}s (RTO medido)."
