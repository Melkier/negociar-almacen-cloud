FROM prom/prometheus:v2.55.1 AS prom

FROM grafana/grafana:11.3.0
USER root
RUN apk add --no-cache nginx curl ca-certificates python3
COPY --from=prom /bin/prometheus /usr/local/bin/prometheus
COPY --from=prom /bin/promtool /usr/local/bin/promtool

COPY infra/monitoring/alert_rules.yml /etc/prometheus/alert_rules.yml
COPY infra/monitoring-cloud/prometheus-cloud.yml /etc/prometheus/prometheus.yml.tmpl
COPY infra/monitoring-cloud/datasource.yml /etc/grafana/provisioning/datasources/prometheus.yml
COPY infra/monitoring/grafana/provisioning/dashboards/dashboards.yml /etc/grafana/provisioning/dashboards/dashboards.yml
COPY infra/monitoring/grafana/dashboards/negociar-overview.json /var/lib/grafana/dashboards/negociar-overview.json
COPY infra/monitoring-cloud/entrypoint.sh /usr/local/bin/monitor-entrypoint.sh
COPY infra/monitoring-cloud/monitor.py /usr/local/lib/negociar/monitor.py

RUN sed -i 's/\r$//' /usr/local/bin/monitor-entrypoint.sh \
    && chmod +x /usr/local/bin/monitor-entrypoint.sh \
    && mkdir -p /var/lib/prometheus /tmp/nginx_body /tmp/nginx_proxy /tmp/nginx_fastcgi /tmp/nginx_uwsgi /tmp/nginx_scgi /var/log/nginx \
    && chown -R 472:472 /var/lib/prometheus /etc/prometheus /var/lib/grafana/dashboards /etc/grafana/provisioning /var/log/nginx /tmp/nginx_*

USER 472
EXPOSE 10000
ENTRYPOINT ["/usr/local/bin/monitor-entrypoint.sh"]
