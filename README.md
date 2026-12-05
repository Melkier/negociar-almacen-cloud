# NEGOCIAR Almacén y Distribución

Aplicación Java 21, Spring Boot 4.1.1 y PostgreSQL 17 con Alta Disponibilidad (NGINX + 2 réplicas), Observabilidad (Actuator + Prometheus + Grafana + logs JSON ECS con `X-Request-Id`), respaldos 3-2-1 automatizados y CI/CD en GitHub Actions (`ghcr.io`).

## Despliegue en la Nube (Activo)

- **Aplicación Web y API REST (`negociar-web` en Render Free):** https://negociar-web.onrender.com/login
  - Healthcheck: https://negociar-web.onrender.com/actuator/health
  - Métricas Actuator/Prometheus: https://negociar-web.onrender.com/actuator/prometheus
  - Credenciales de demostración: `admin@negociar.com` / `Admin#Negociar2026!` y `almacen@negociar.com` / `Operador#Neg2026!`
- **Monitoreo Web (`negociar-monitor` en segunda cuenta Render Free):**
  - **Grafana (`admin` / `Negociar#Grafana2026!`):** https://negociar-monitor.onrender.com/
  - **Prometheus Targets y Alertas (`MON01`–`MON07`):** https://negociar-monitor.onrender.com/prometheus/targets y https://negociar-monitor.onrender.com/prometheus/alerts
- **Automatización en GitHub Actions:**
  - `.github/workflows/verify.yml`: pruebas H2 + PostgreSQL 17, Gitleaks y publicación Docker en `ghcr.io`.
  - `.github/workflows/keepalive.yml`: ping periódico de disponibilidad hacia `CLOUD_HEALTH_URL` y `MONITOR_HEALTH_URL`.
  - `.github/workflows/backup-cloud.yml`: respaldo `pg_dump` de `negociar-db`, checksum SHA-256, restauración verificada DRP en PostgreSQL 17 y almacenamiento en Artifacts.

## Despliegue rápido con Docker Compose

1. Copia `.env.example` a `.env` y define contraseñas y `JWT_SECRET` reales.
2. Ejecuta `docker compose up -d --build`.
3. Accesos locales:
   - Aplicación vía balanceador NGINX (`app1`/`app2`): `http://localhost:8080`
   - Prometheus y reglas de alerta: `http://localhost:9090`
   - Grafana (dashboard `NEGOCIAR - Salud, Rendimiento y Negocio`): `http://localhost:3000`

Consulta [operación y despliegue](OPERACION_Y_DESPLIEGUE.md) para reglas funcionales, respaldo/restauración DRP y pipeline CI/CD.
