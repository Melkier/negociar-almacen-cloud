"""Verificación y recuperación de los respaldos publicados en Actions."""

import argparse
import gzip
import hashlib
import json
import os
import re
import shutil
import subprocess
import tempfile
import time
from pathlib import Path


TABLES = ("usuarios", "productos", "lotes", "existencias", "movimientos_inventario",
          "solicitudes_ajuste", "flyway_schema_history")


def client_command(database_url, *args):
    environment = os.environ.copy()
    environment["DATABASE_URL"] = database_url
    environment["PGSSLMODE"] = os.environ.get("PGSSLMODE", "require")
    command = ["docker", "run", "--rm", "-i", "--network", "host", "-e", "DATABASE_URL",
               "-e", "PGSSLMODE", "-e", "PGCONNECT_TIMEOUT=15", "postgres:17-alpine", "sh", "-c",
               'exec psql "$DATABASE_URL" -X -v ON_ERROR_STOP=1 "$@"', "psql", *args]
    return command, environment


def query(database_url, sql):
    command, environment = client_command(database_url, "-At", "-c", sql)
    result = subprocess.run(command, env=environment, capture_output=True, text=True)
    if result.returncode:
        raise RuntimeError("La consulta PostgreSQL falló; revisa conexión, permisos y esquema")
    return result.stdout.strip()


def verify(database_url):
    # Cero filas es válido. La integridad depende del esquema y de los saldos.
    counts = {table: int(query(database_url, "SELECT COUNT(*) FROM inventario." + table))
              for table in TABLES}
    invalid = int(query(database_url, """
        SELECT COUNT(*) FROM inventario.existencias
        WHERE stock_fisico < 0 OR stock_reservado < 0 OR stock_reservado > stock_fisico
    """))
    if invalid:
        raise RuntimeError("El respaldo restaurado contiene saldos de stock inválidos")
    return {"conteos": counts, "saldos_invalidos": invalid}


def check_checksum(artifact):
    checksum = Path(str(artifact) + ".sha256")
    if not checksum.is_file():
        raise ValueError("Falta la huella SHA-256 del respaldo cifrado")
    fields = checksum.read_text(encoding="utf-8").strip().split()
    if len(fields) != 2 or not re.fullmatch(r"[0-9a-fA-F]{64}", fields[0]):
        raise ValueError("El archivo SHA-256 no tiene el formato esperado")
    if fields[1].lstrip("*") != artifact.name:
        raise ValueError("La huella corresponde a otro archivo")
    digest = hashlib.sha256()
    with artifact.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    if digest.hexdigest() != fields[0].lower():
        raise ValueError("La huella SHA-256 no coincide; no se restauró ningún dato")


def restore(artifact, database_url):
    if not artifact.is_file() or not artifact.name.endswith(".sql.gz.gpg"):
        raise ValueError("Selecciona el respaldo cloud con extensión .sql.gz.gpg")
    check_checksum(artifact)
    key = os.environ.get("BACKUP_ENCRYPTION_PASSPHRASE", "")
    if len(key) < 32 or "\n" in key or "\r" in key:
        raise ValueError("Configura BACKUP_ENCRYPTION_PASSPHRASE con la clave del respaldo")
    with tempfile.TemporaryDirectory(prefix="negociar-restore-") as directory:
        os.chmod(directory, 0o700)
        compressed = Path(directory) / "respaldo.sql.gz"
        decrypted = subprocess.run([
            "gpg", "--batch", "--yes", "--pinentry-mode", "loopback", "--no-symkey-cache",
            "--passphrase-fd", "0", "--output", str(compressed), "--decrypt", str(artifact),
        ], input=key.encode(), capture_output=True)
        if decrypted.returncode:
            raise RuntimeError("No fue posible descifrar el respaldo; no se restauró ningún dato")
        sql_file = Path(directory) / "respaldo.sql"
        try:
            with gzip.open(compressed, "rb") as source, sql_file.open("wb") as destination:
                shutil.copyfileobj(source, destination)
        except (OSError, EOFError) as error:
            raise ValueError("El respaldo descifrado no contiene un gzip válido") from error
        objects = int(query(database_url, """
            SELECT COUNT(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname NOT IN ('pg_catalog', 'information_schema')
              AND n.nspname NOT LIKE 'pg_toast%' AND n.nspname NOT LIKE 'pg_temp_%'
              AND c.relkind IN ('r', 'p', 'S', 'v', 'm', 'f')
        """))
        if objects:
            raise ValueError("El destino debe estar vacío; no se modificó la base existente")
        command, environment = client_command(database_url, "--single-transaction", "-q")
        started = time.monotonic()
        with sql_file.open("rb") as sql:
            result = subprocess.run(command, env=environment, stdin=sql, capture_output=True)
        if result.returncode:
            raise RuntimeError("Falló la restauración; PostgreSQL revirtió la transacción")
        report = verify(database_url)
        report["restauracion_segundos"] = round(time.monotonic() - started, 3)
        return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("verify", "restore"))
    parser.add_argument("artifact", nargs="?", type=Path)
    args = parser.parse_args()
    database_url = os.environ.get("RESTORE_DATABASE_URL", "").strip()
    if not database_url.startswith(("postgres://", "postgresql://")):
        parser.error("Configura RESTORE_DATABASE_URL para una base cloud de prueba")
    try:
        if args.operation == "restore" and args.artifact is None:
            parser.error("Indica la ruta al artefacto .sql.gz.gpg")
        report = verify(database_url) if args.operation == "verify" else restore(args.artifact, database_url)
        print(json.dumps(report, ensure_ascii=False, indent=2))
    except (ValueError, RuntimeError, OSError) as error:
        parser.exit(1, "ERROR: " + str(error) + "\n")


if __name__ == "__main__":
    main()
