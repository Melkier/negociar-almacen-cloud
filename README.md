# NEGOCIAR Almacén y Distribución

Aplicación Java 21, Spring Boot 4.1.1 y PostgreSQL 17 con Alta Disponibilidad (NGINX + 2 réplicas), Observabilidad (Actuator + Prometheus + Grafana + logs JSON ECS con `X-Request-Id`), respaldos 3-2-1 automatizados y CI/CD en GitHub Actions (`ghcr.io`).

## Despliegue rápido con Docker Compose

1. Copia `.env.example` a `.env` y define contraseñas y `JWT_SECRET` reales.
2. Ejecuta `docker compose up -d --build`.
3. Accesos locales:
   - Aplicación vía balanceador NGINX (`app1`/`app2`): `http://localhost:8080`
   - Prometheus y reglas de alerta: `http://localhost:9090`
   - Grafana (dashboard `NEGOCIAR - Salud, Rendimiento y Negocio`): `http://localhost:3000`

Consulta [operación y despliegue](OPERACION_Y_DESPLIEGUE.md) para reglas funcionales, respaldo/restauración DRP y pipeline CI/CD.
