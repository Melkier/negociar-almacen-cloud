#!/bin/sh
set -eu

TARGET_HOST="${TARGET_HOST:-negociar-web.onrender.com}"
PORT="${PORT:-10000}"

umask 077
: "${GRAFANA_ADMIN_PASSWORD:?Falta GRAFANA_ADMIN_PASSWORD}"
: "${METRICS_SCRAPE_TOKEN:?Falta METRICS_SCRAPE_TOKEN}"
[ "${#METRICS_SCRAPE_TOKEN}" -ge 32 ] || { echo "METRICS_SCRAPE_TOKEN debe tener al menos 32 caracteres" >&2; exit 1; }
printf '%s' "$METRICS_SCRAPE_TOKEN" > /tmp/metrics-token
unset METRICS_SCRAPE_TOKEN
sed "s/__TARGET_HOST__/${TARGET_HOST}/g" /etc/prometheus/prometheus.yml.tmpl > /tmp/prometheus.yml

cat <<EOF > /tmp/nginx.conf
worker_processes 1;
pid /tmp/nginx.pid;
error_log /dev/stderr warn;

events {
    worker_connections 512;
}

http {
    include /etc/nginx/mime.types;
    default_type application/octet-stream;
    access_log /dev/stdout;
    client_body_temp_path /tmp/nginx_body;
    proxy_temp_path /tmp/nginx_proxy;
    fastcgi_temp_path /tmp/nginx_fastcgi;
    uwsgi_temp_path /tmp/nginx_uwsgi;
    scgi_temp_path /tmp/nginx_scgi;

    server {
        listen ${PORT};
        listen [::]:${PORT};

        location = /healthz {
            default_type text/plain;
            return 200 "ok\n";
        }

        location = /prometheus { return 404; }
        location ^~ /prometheus/ { return 404; }

        location / {
            proxy_pass http://127.0.0.1:3000;
            proxy_http_version 1.1;
            proxy_set_header Upgrade \$http_upgrade;
            proxy_set_header Connection "upgrade";
            proxy_set_header Host \$http_host;
            proxy_set_header X-Forwarded-Proto \$scheme;
            proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        }
    }
}
EOF

/usr/local/bin/prometheus \
    --config.file=/tmp/prometheus.yml \
    --storage.tsdb.path=/var/lib/prometheus \
    --storage.tsdb.retention.time=24h \
    --storage.tsdb.retention.size=256MB \
    --web.listen-address=127.0.0.1:9090 \
    --web.external-url=/prometheus/ \
    --web.route-prefix=/prometheus &

GF_SERVER_HTTP_ADDR=127.0.0.1 \
GF_SERVER_HTTP_PORT=3000 \
GF_USERS_ALLOW_SIGN_UP=false \
GF_DASHBOARDS_DEFAULT_HOME_DASHBOARD_PATH=/var/lib/grafana/dashboards/negociar-overview.json \
GF_SECURITY_ADMIN_USER="${GRAFANA_ADMIN_USER:-admin}" \
GF_SECURITY_ADMIN_PASSWORD="$GRAFANA_ADMIN_PASSWORD" \
/run.sh &

i=0
while [ "$i" -lt 30 ]; do
    if curl -fsS --max-time 2 http://127.0.0.1:3000/api/health >/dev/null 2>&1 \
        && curl -fsS --max-time 2 http://127.0.0.1:9090/prometheus/-/ready >/dev/null 2>&1; then
        break
    fi
    i=$((i + 1))
    sleep 1
done

exec nginx -c /tmp/nginx.conf -g "daemon off;"
