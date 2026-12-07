import sys
import io
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).parents[1]))
import check_continuity as continuity


class ContinuityChecks(unittest.TestCase):
    def test_actuator_vendor_json_is_decoded(self):
        response = io.BytesIO(b'{"status":"UP"}')
        response.headers = {"Content-Type": "application/vnd.spring-boot.actuator.v3+json"}
        with patch.object(continuity, "urlopen", return_value=response):
            self.assertEqual({"status": "UP"}, continuity.request("/actuator/health"))

    def test_old_instance_cannot_pass_failover_check(self):
        replies = [{"status": "UP"}, {"app": {"instance": "negociar-app1"}}]
        with patch.object(continuity, "request", side_effect=replies), \
                patch.object(continuity.time, "monotonic", side_effect=[0, 0, 2]), \
                patch.object(continuity.time, "sleep"):
            with self.assertRaisesRegex(RuntimeError, "identificación"):
                continuity.ready("negociar-app2", timeout=1)

    def test_unhealthy_survivor_cannot_pass_failover_check(self):
        replies = [{"status": "DOWN"}, {"app": {"instance": "negociar-app2"}}]
        with patch.object(continuity, "request", side_effect=replies), \
                patch.object(continuity.time, "monotonic", side_effect=[0, 0, 2]), \
                patch.object(continuity.time, "sleep"):
            with self.assertRaises(RuntimeError):
                continuity.ready("negociar-app2", timeout=1)

    def test_healthy_expected_survivor_is_accepted(self):
        with patch.object(continuity, "request", side_effect=[{"status": "UP"}, {"app": {"instance": "negociar-app2"}}]):
            self.assertEqual("negociar-app2", continuity.ready("negociar-app2"))


if __name__ == "__main__":
    unittest.main()
