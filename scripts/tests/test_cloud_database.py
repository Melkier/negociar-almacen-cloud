import gzip
import hashlib
import importlib.util
import os
import subprocess
import tempfile
import unittest
from pathlib import Path


spec = importlib.util.spec_from_file_location("cloud_database", Path(__file__).parents[1] / "cloud_database.py")
database = importlib.util.module_from_spec(spec)
spec.loader.exec_module(database)


@unittest.skipUnless(os.getenv("TEST_DATABASE_URL"), "Requiere PostgreSQL aislado en Actions")
class RecoveryTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.admin = os.environ["TEST_DATABASE_URL"]
        cls.key = "clave-de-pruebas-sin-uso-en-produccion-2026"
        os.environ["BACKUP_ENCRYPTION_PASSPHRASE"] = cls.key
        cls.source = cls.admin.rsplit("/", 1)[0] + "/backup_fixture"
        cls.target = cls.admin.rsplit("/", 1)[0] + "/restore_fixture"
        database.query(cls.admin, "CREATE DATABASE backup_fixture")
        database.query(cls.source, "CREATE SCHEMA inventario")
        for table in database.TABLES:
            columns = "stock_fisico bigint, stock_reservado bigint" if table == "existencias" else "id integer"
            database.query(cls.source, f"CREATE TABLE inventario.{table} ({columns})")

    def setUp(self):
        database.query(self.admin, "DROP DATABASE IF EXISTS restore_fixture WITH (FORCE)")
        database.query(self.admin, "CREATE DATABASE restore_fixture")
        for table in database.TABLES:
            database.query(self.source, "TRUNCATE inventario." + table)
        os.environ["BACKUP_ENCRYPTION_PASSPHRASE"] = self.key
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)

    def artifact(self, compressed=None):
        if compressed is None:
            environment = dict(os.environ, DATABASE_URL=self.source)
            dump = subprocess.run(["docker", "run", "--rm", "--network", "host", "-e", "DATABASE_URL",
                                   "-e", "PGSSLMODE", "postgres:17-alpine", "sh", "-c",
                                   'pg_dump "$DATABASE_URL" --schema=inventario --no-owner --no-privileges'],
                                  env=environment, capture_output=True, check=True).stdout
            compressed = gzip.compress(dump)
        folder = Path(self.temp.name)
        plain = folder / "fixture.sql.gz"
        plain.write_bytes(compressed)
        artifact = folder / "fixture.sql.gz.gpg"
        subprocess.run(["gpg", "--batch", "--yes", "--pinentry-mode", "loopback", "--passphrase-fd", "0",
                        "--cipher-algo", "AES256", "--symmetric", "--output", str(artifact), str(plain)],
                       input=self.key.encode(), capture_output=True, check=True)
        Path(str(artifact) + ".sha256").write_text(hashlib.sha256(artifact.read_bytes()).hexdigest() + "  " + artifact.name)
        return artifact

    def test_empty_tables_are_valid_and_restore(self):
        before = database.verify(self.source)
        self.assertTrue(all(count == 0 for count in before["conteos"].values()))
        after = database.restore(self.artifact(), self.target)
        self.assertEqual(before["conteos"], after["conteos"])

    def test_populated_backup_preserves_counts_and_stock(self):
        database.query(self.source, "INSERT INTO inventario.productos VALUES (1), (2)")
        database.query(self.source, "INSERT INTO inventario.existencias VALUES (10, 2)")
        after = database.restore(self.artifact(), self.target)
        self.assertEqual(2, after["conteos"]["productos"])
        self.assertEqual("10|2", database.query(self.target, "SELECT * FROM inventario.existencias"))

    def test_existing_destination_is_not_overwritten(self):
        database.query(self.target, "CREATE TABLE proteger (valor integer)")
        database.query(self.target, "INSERT INTO proteger VALUES (42)")
        with self.assertRaisesRegex(ValueError, "vacío"):
            database.restore(self.artifact(), self.target)
        self.assertEqual("42", database.query(self.target, "SELECT valor FROM proteger"))

    def test_corrupted_checksum_is_rejected_before_connecting(self):
        artifact = self.artifact()
        with artifact.open("ab") as stream:
            stream.write(b"changed")
        with self.assertRaisesRegex(ValueError, "SHA-256 no coincide"):
            database.restore(artifact, "postgresql://unreachable.invalid/test")

    def test_wrong_key_is_rejected_before_connecting(self):
        artifact = self.artifact()
        os.environ["BACKUP_ENCRYPTION_PASSPHRASE"] = "otra-clave-de-pruebas-sin-uso-real-2026"
        with self.assertRaisesRegex(RuntimeError, "descifrar"):
            database.restore(artifact, "postgresql://unreachable.invalid/test")

    def test_invalid_gzip_is_rejected_before_connecting(self):
        with self.assertRaisesRegex(ValueError, "gzip válido"):
            database.restore(self.artifact(b"not gzip"), "postgresql://unreachable.invalid/test")

    def test_invalid_stock_fails_validation(self):
        database.query(self.source, "INSERT INTO inventario.existencias VALUES (1, 2)")
        with self.assertRaisesRegex(RuntimeError, "saldos"):
            database.verify(self.source)


if __name__ == "__main__":
    unittest.main()
