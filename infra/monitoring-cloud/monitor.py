import json
import os
import signal
import subprocess
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import URLError
from urllib.request import urlopen


def log(event, **fields):
    severity = fields.pop("severity", "INFO")
    print(json.dumps({"event": event, "severity": severity, **fields}, ensure_ascii=False), flush=True)


def component_health(url, grafana=False):
    try:
        with urlopen(url, timeout=2) as response:
            if response.status != 200:
                return False
            return not grafana or json.load(response).get("database") == "ok"
    except (OSError, ValueError, URLError):
        return False


def health():
    return {
        "grafana": component_health("http://127.0.0.1:3000/api/health", grafana=True),
        "prometheus": component_health("http://127.0.0.1:9090/prometheus/-/ready"),
    }


class HealthHandler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path != "/healthz":
            self.send_error(404)
            return
        checks = health()
        ready = all(checks.values())
        body = json.dumps({
            "status": "ok" if ready else "unavailable",
            "checks": checks,
            "release": os.environ.get("RENDER_GIT_COMMIT", "unknown"),
        }).encode()
        self.send_response(200 if ready else 503)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *_):
        pass


def stop_children(children):
    for _, child in children:
        if child.poll() is None:
            try:
                os.killpg(child.pid, signal.SIGTERM)
            except ProcessLookupError:
                pass
    deadline = time.monotonic() + 10
    for _, child in children:
        try:
            child.wait(timeout=max(0.1, deadline - time.monotonic()))
        except subprocess.TimeoutExpired:
            try:
                os.killpg(child.pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
            child.wait()


def run():
    os.umask(0o077)
    environment = os.environ.copy()
    grafana_env = dict(environment, GF_SERVER_HTTP_ADDR="127.0.0.1", GF_SERVER_HTTP_PORT="3000",
                       GF_USERS_ALLOW_SIGN_UP="false", GF_SECURITY_ADMIN_USER=os.getenv("GRAFANA_ADMIN_USER", "admin"),
                       GF_SECURITY_ADMIN_PASSWORD=os.environ["GRAFANA_ADMIN_PASSWORD"],
                       GF_DASHBOARDS_DEFAULT_HOME_DASHBOARD_PATH="/var/lib/grafana/dashboards/negociar-overview.json")
    environment.pop("GRAFANA_ADMIN_PASSWORD", None)
    stopped = threading.Event()
    for sig in (signal.SIGTERM, signal.SIGINT):
        signal.signal(sig, lambda *_: stopped.set())
    server = ThreadingHTTPServer(("127.0.0.1", 9101), HealthHandler)
    server.daemon_threads = True
    threading.Thread(target=server.serve_forever, daemon=True).start()
    children = []
    commands = [
        ("prometheus", ["/usr/local/bin/prometheus", "--config.file=/tmp/prometheus.yml",
                        "--storage.tsdb.path=/var/lib/prometheus", "--storage.tsdb.retention.time=24h",
                        "--storage.tsdb.retention.size=256MB", "--web.listen-address=127.0.0.1:9090",
                        "--web.external-url=/prometheus/", "--web.route-prefix=/prometheus"], environment),
        ("grafana", ["/run.sh"], grafana_env),
    ]
    try:
        for name, command, env in commands:
            children.append((name, subprocess.Popen(command, env=env, start_new_session=True)))
        deadline = time.monotonic() + 120
        while not stopped.is_set():
            failed = [(name, child.returncode) for name, child in children if child.poll() is not None]
            if failed:
                log("componente_detenido", severity="CRITICAL", components=failed)
                return 1
            if all(health().values()):
                break
            if time.monotonic() >= deadline:
                log("arranque_sin_disponibilidad", severity="CRITICAL")
                return 1
            stopped.wait(1)
        if stopped.is_set():
            return 0
        children.append(("nginx", subprocess.Popen(["nginx", "-c", "/tmp/nginx.conf", "-g", "daemon off;"],
                                                   env=environment, start_new_session=True)))
        log("monitor_disponible")
        while not stopped.wait(1):
            failed = [(name, child.returncode) for name, child in children if child.poll() is not None]
            if failed:
                log("componente_detenido", severity="CRITICAL", components=failed)
                return 1
        return 0
    finally:
        server.shutdown()
        server.server_close()
        stop_children(children)


if __name__ == "__main__":
    raise SystemExit(run())
