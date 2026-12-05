import json
import subprocess
import time
import unittest
from urllib.error import HTTPError, URLError
from urllib.request import urlopen


class MonitorTests(unittest.TestCase):
    def setUp(self):
        self.name = "negociar-monitor-check"
        subprocess.run(["docker", "rm", "-f", self.name], capture_output=True)
        self.addCleanup(lambda: subprocess.run(["docker", "rm", "-f", self.name], capture_output=True))
        subprocess.run(["docker", "run", "-d", "--name", self.name, "-p", "127.0.0.1:18081:10000",
                        "-e", "GRAFANA_ADMIN_PASSWORD=clave-aislada-solo-para-pruebas",
                        "-e", "METRICS_SCRAPE_TOKEN=token-aislado-de-pruebas-sin-uso-real-2026",
                        "-e", "TARGET_HOST=example.invalid", "negociar-monitor-test"], check=True, capture_output=True)
        self.wait_health(200)

    def wait_health(self, expected):
        deadline = time.monotonic() + 120
        while time.monotonic() < deadline:
            try:
                try:
                    response = urlopen("http://127.0.0.1:18081/healthz", timeout=10)
                except HTTPError as error:
                    response = error
                with response:
                    if response.status == expected:
                        return json.load(response)
            except (OSError, URLError):
                pass
            running = subprocess.check_output(["docker", "inspect", "-f", "{{.State.Running}}", self.name], text=True).strip()
            if running != "true":
                self.fail(subprocess.check_output(["docker", "logs", self.name], stderr=subprocess.STDOUT, text=True))
            time.sleep(1)
        self.fail("El monitor no alcanzó el estado HTTP esperado")

    def signal(self, name, signal):
        subprocess.run(["docker", "exec", self.name, "sh", "-c", f"kill -{signal} $(pidof {name})"], check=True)

    def assert_stops(self):
        result = subprocess.run(["docker", "wait", self.name], capture_output=True, text=True, timeout=25)
        self.assertEqual("1", result.stdout.strip())

    def test_health_detects_unresponsive_component_and_recovers(self):
        self.signal("prometheus", "STOP")
        try:
            report = self.wait_health(503)
            self.assertFalse(report["checks"]["prometheus"])
            self.assertTrue(report["checks"]["grafana"])
        finally:
            self.signal("prometheus", "CONT")
        self.assertEqual("ok", self.wait_health(200)["status"])

    def test_prometheus_exit_stops_container(self):
        self.signal("prometheus", "TERM")
        self.assert_stops()

    def test_grafana_exit_stops_container(self):
        self.signal("grafana", "TERM")
        self.assert_stops()


if __name__ == "__main__":
    unittest.main()
