"""Ensayos aislados de continuidad; nunca detiene servicios de Render."""

import argparse
import json
import os
import re
import secrets
import subprocess
import time
from datetime import datetime, timezone
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

import cloud_database


def request(path, data=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = json.dumps(data).encode() if data is not None else None
    with urlopen(Request("http://127.0.0.1:8080" + path, data=body, headers=headers), timeout=10) as response:
        content = response.read()
        return json.loads(content) if "application/json" in response.headers.get("Content-Type", "") else content.decode()


def ready(expected_instance=None, timeout=240):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            health = request("/actuator/health")
            info = request("/actuator/info")
            if health.get("status") == "UP" and (expected_instance is None or info["app"]["instance"] == expected_instance):
                return info["app"]["instance"]
        except (OSError, URLError, HTTPError, ValueError, KeyError):
            pass
        time.sleep(1)
    raise RuntimeError("El servicio no superó salud e identificación dentro del plazo")


def authenticated_check(email, password):
    token = request("/api/auth/login", {"correo": email, "password": password})["accessToken"]
    profile = request("/api/auth/me", token=token)
    inventory = request("/api/inventario/existencias", token=token)
    if not profile or not isinstance(inventory, list):
        raise RuntimeError("La aplicación recuperada no devuelve perfil e inventario")
    # No se publican perfiles, JWT ni filas del inventario en el informe.
    return len(inventory)


def compose(*args):
    subprocess.run(["docker", "compose", *args], check=True, stdout=subprocess.DEVNULL)


def failover():
    # Sólo se ejecuta en un runner desechable, sin credenciales productivas.
    password = "Qa!" + secrets.token_urlsafe(24)
    os.environ.update(POSTGRES_PASSWORD=secrets.token_urlsafe(32), JWT_SECRET=secrets.token_urlsafe(48),
                      METRICS_SCRAPE_TOKEN=secrets.token_urlsafe(32), GRAFANA_ADMIN_PASSWORD=secrets.token_urlsafe(32),
                      INITIAL_ADMIN_PASSWORD=password, INITIAL_OPERATOR_PASSWORD="Op!" + secrets.token_urlsafe(24),
                      SESSION_COOKIE_SECURE="false")
    try:
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "300", "nginx")
        original = ready()
        if original not in ("negociar-app1", "negociar-app2"):
            raise RuntimeError("No se identificó la instancia servida por NGINX")
        authenticated_check("admin@negociar.com", password)
        stopped = "app1" if original == "negociar-app1" else "app2"
        remaining = "negociar-app2" if stopped == "app1" else "negociar-app1"
        started = time.monotonic()
        compose("stop", "-t", "0", stopped)
        ready(remaining, timeout=60)
        count = authenticated_check("admin@negociar.com", password)
        elapsed = round(time.monotonic() - started, 3)
        return {"alcance": "Conmutación de aplicación en Docker dentro de GitHub Actions; no es HA permanente de Render",
                "instancia_detenida": original, "instancia_que_responde": remaining,
                "conmutacion_y_aceptacion_segundos": elapsed, "login_y_consulta_inventario": True,
                "filas_inventario": count, "spof_pendientes": ["PostgreSQL compartido", "host del runner", "NGINX único"],
                "sesiones_web_replicadas": False}
    finally:
        compose("down", "--volumes", "--remove-orphans")


def recovery(artifact):
    started = time.monotonic()
    beginning = datetime.now(timezone.utc)
    match = re.fullmatch(r"negociar-db-(\d{8}_\d{6}Z)\.sql\.gz\.gpg", artifact.name)
    if not match:
        raise ValueError("El archivo no identifica la fecha del respaldo cloud")
    snapshot = datetime.strptime(match[1], "%Y%m%d_%H%M%SZ").replace(tzinfo=timezone.utc)
    age = (beginning - snapshot).total_seconds()
    if age < 0:
        raise ValueError("El respaldo indica una fecha futura")
    database = os.environ["RESTORE_DATABASE_URL"]
    report = cloud_database.restore(artifact, database)
    # La compilación se realiza antes del inicio del ensayo, como imagen preparada del DRP.
    environment = dict(os.environ, DB_URL="jdbc:postgresql://127.0.0.1:5432/negociar_recovery",
                       DB_USERNAME="postgres", DB_PASSWORD="recovery-isolated-check",
                       JWT_SECRET=secrets.token_urlsafe(48), METRICS_SCRAPE_TOKEN=secrets.token_urlsafe(32),
                       INSTANCE_NAME="recuperacion-aislada", SESSION_COOKIE_SECURE="false")
    names = ("DB_URL", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET", "METRICS_SCRAPE_TOKEN",
             "INSTANCE_NAME", "SESSION_COOKIE_SECURE")
    command = ["docker", "run", "-d", "--name", "negociar-recovery-app", "--network", "host"]
    for name in names:
        command += ["-e", name]
    command += ["negociar-recovery-test"]
    try:
        subprocess.run(command, env=environment, check=True, stdout=subprocess.DEVNULL)
        ready("recuperacion-aislada")
        count = authenticated_check(os.environ["RECOVERY_ADMIN_EMAIL"], os.environ["RECOVERY_ADMIN_PASSWORD"])
        elapsed = round(time.monotonic() - started, 3)
        report.update(alcance="Ensayo aislado en Actions: SHA-256, descifrado, SQL, arranque, login y consulta; imagen ya preparada",
                      inicio_utc=beginning.isoformat(), servicio_aceptado_utc=datetime.now(timezone.utc).isoformat(),
                      recuperacion_servicio_segundos=elapsed, objetivo_rto_segundos=14400,
                      cumple_rto_ensayo=elapsed <= 14400, login_y_consulta_inventario=True, filas_inventario=count,
                      respaldo=artifact.name, conmutacion_productiva=False)
        report.update(punto_recuperacion_utc=snapshot.isoformat(), antiguedad_respaldo_segundos=round(age, 3),
                      objetivo_rpo_segundos=86400, respaldo_dentro_24h_al_iniciar=age <= 86400)
        if elapsed > 14400:
            raise RuntimeError("El ensayo excedió el RTO de cuatro horas")
        return report
    finally:
        subprocess.run(["docker", "rm", "-f", "negociar-recovery-app"], stdout=subprocess.DEVNULL, check=False)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("failover", "recovery"))
    parser.add_argument("--artifact", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if os.environ.get("GITHUB_ACTIONS") != "true":
        parser.error("Este ensayo está limitado a runners aislados de GitHub Actions")
    if args.operation == "recovery" and args.artifact is None:
        parser.error("Indica el artefacto de respaldo")
    report = {"resultado": "error", "commit": os.environ.get("GITHUB_SHA"), "run_id": os.environ.get("GITHUB_RUN_ID")}
    try:
        report.update(failover() if args.operation == "failover" else recovery(args.artifact))
        report["resultado"] = "correcto"
    finally:
        args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
