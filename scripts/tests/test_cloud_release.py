import importlib.util
from pathlib import Path
import unittest
from unittest.mock import patch


spec = importlib.util.spec_from_file_location('cloud_release', Path(__file__).parents[1] / 'verify_cloud_release.py')
release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release)


class CloudReleaseTests(unittest.TestCase):
    def check(self, app_commit, monitor_commit, prometheus=True):
        with patch.object(release, 'read_json', side_effect=[
            {'status': 'UP'}, {'app': {'commit': app_commit}},
            {'status': 'ok', 'release': monitor_commit, 'checks': {'grafana': True, 'prometheus': prometheus}},
        ]):
            return release.verify('https://example.invalid/actuator/health', 'https://monitor.invalid/healthz', 'a' * 40)[0]

    def test_healthy_previous_version_does_not_pass(self):
        self.assertFalse(self.check('b' * 40, 'a' * 40))
        self.assertFalse(self.check('a' * 40, 'b' * 40))

    def test_current_version_requires_both_monitor_components(self):
        self.assertFalse(self.check('a' * 40, 'a' * 40, prometheus=False))
        self.assertTrue(self.check('a' * 40, 'a' * 40))


if __name__ == '__main__':
    unittest.main()
