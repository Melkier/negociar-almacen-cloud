"""Espera a que aplicación y monitor ejecuten el commit publicado por CI."""

import json
import os
import re
import time
from urllib.error import HTTPError
from urllib.request import urlopen


def read_json(url):
    with urlopen(url, timeout=20) as response:
        return json.load(response)


def verify(app_url, monitor_url, commit):
    app = read_json(app_url)
    info = read_json(app_url.removesuffix('/health') + '/info')
    monitor = read_json(monitor_url)
    versions = {"app": info.get("app", {}).get("commit"), "monitor": monitor.get("release")}
    ready = (app.get("status") == "UP" and monitor.get("status") == "ok"
             and monitor.get("checks", {}).get("grafana") is True
             and monitor.get("checks", {}).get("prometheus") is True
             and all(version == commit for version in versions.values()))
    return ready, versions


def main():
    commit = os.environ.get("EXPECTED_COMMIT", "")
    app_url = os.environ.get("CLOUD_HEALTH_URL", "").rstrip('/')
    monitor_url = os.environ.get("MONITOR_HEALTH_URL", "").rstrip('/')
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        raise SystemExit("EXPECTED_COMMIT debe identificar el commit completo")
    if not app_url.startswith('https://') or not app_url.endswith('/actuator/health') or not monitor_url.startswith('https://'):
        raise SystemExit("Configura CLOUD_HEALTH_URL y MONITOR_HEALTH_URL con los endpoints HTTPS")
    deadline = time.monotonic() + 900
    while time.monotonic() < deadline:
        try:
            ready, versions = verify(app_url, monitor_url, commit)
            print(json.dumps({"ready": ready, "versiones": versions, "esperado": commit}), flush=True)
            if ready:
                return
        except HTTPError as error:
            print(json.dumps({"ready": False, "http": error.code}), flush=True)
        except (OSError, ValueError):
            print(json.dumps({"ready": False, "motivo": "Servicio aún no disponible"}), flush=True)
        time.sleep(15)
    raise SystemExit("Render no publicó el commit esperado en ambos servicios dentro de 15 minutos")


if __name__ == '__main__':
    main()
