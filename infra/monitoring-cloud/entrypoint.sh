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
            proxy_pass http://127.0.0.1:9101/healthz;
            proxy_connect_timeout 2s;
            proxy_read_timeout 8s;
            add_header Cache-Control "no-store" always;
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

exec python3 /usr/local/lib/negociar/monitor.py
