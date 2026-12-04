#!/bin/sh
set -eu

gen_hex() {
    head -c "${1:-24}" /dev/urandom | od -An -tx1 | tr -d ' \n'
}

if [ -z "${DB_URL:-}" ] && [ -z "${DATABASE_URL:-}" ]; then
    PG_BIN="$(dirname "$(find /usr/lib/postgresql -maxdepth 3 -name initdb | head -n 1)")"
    PGDATA="${PGDATA:-/app/pgdata}"
    mkdir -p "$PGDATA" /app/logs
    chmod 700 "$PGDATA"

    if [ -z "${DB_PASSWORD:-}" ]; then
        if [ -s "${PGDATA}/.db_pass" ]; then
            DB_PASSWORD="$(cat "${PGDATA}/.db_pass")"
        else
            DB_PASSWORD="$(gen_hex 24)"
            umask 077
            printf '%s' "$DB_PASSWORD" > "${PGDATA}/.db_pass"
            umask 022
        fi
    fi

    if [ ! -s "${PGDATA}/PG_VERSION" ]; then
        "$PG_BIN/initdb" -D "$PGDATA" --username=postgres \
            --auth-local=trust --auth-host=scram-sha-256 \
            --encoding=UTF8 --locale=C.UTF-8 >/app/logs/initdb.log 2>&1
    fi

    "$PG_BIN/pg_ctl" -D "$PGDATA" -l /app/logs/postgres.log -o "-h 127.0.0.1 -p 5432 -k /tmp" start

    READY=0
    i=0
    while [ "$i" -lt 30 ]; do
        if "$PG_BIN/pg_isready" -h 127.0.0.1 -p 5432 -U postgres >/dev/null 2>&1; then
            READY=1
            break
        fi
        i=$((i + 1))
        sleep 1
    done
    if [ "$READY" -ne 1 ]; then
        echo "PostgreSQL no respondio tras 30s" >&2
        cat /app/logs/postgres.log >&2 || true
        exit 1
    fi

    "$PG_BIN/psql" -h /tmp -U postgres -v ON_ERROR_STOP=1 --set="db_pass=${DB_PASSWORD}" <<'SQL'
SELECT CASE
    WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'negociar')
    THEN format('ALTER ROLE negociar WITH LOGIN PASSWORD %L', :'db_pass')
    ELSE format('CREATE ROLE negociar WITH LOGIN PASSWORD %L', :'db_pass')
END
\gexec
SELECT 'CREATE DATABASE negociar_almacen OWNER negociar'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'negociar_almacen')
\gexec
SQL

    "$PG_BIN/psql" -h /tmp -U postgres -d negociar_almacen -v ON_ERROR_STOP=1 \
        -c "CREATE SCHEMA IF NOT EXISTS inventario AUTHORIZATION negociar;"

    export DB_URL="jdbc:postgresql://127.0.0.1:5432/negociar_almacen"
    export DB_USERNAME="negociar"
    export DB_PASSWORD
elif [ -z "${DB_URL:-}" ] && [ -n "${DATABASE_URL:-}" ]; then
    RAW_URL="${DATABASE_URL#postgresql://}"
    RAW_URL="${RAW_URL#postgres://}"
    AUTH_PART="${RAW_URL%%@*}"
    HOST_AND_DB="${RAW_URL#*@}"
    if [ "$AUTH_PART" != "$RAW_URL" ]; then
        export DB_USERNAME="${DB_USERNAME:-${AUTH_PART%%:*}}"
        export DB_PASSWORD="${DB_PASSWORD:-${AUTH_PART#*:}}"
    fi
    HOST_PORT="${HOST_AND_DB%%/*}"
    DB_PATH="${HOST_AND_DB#*/}"
    case "$HOST_PORT" in
        *:*) PG_HOST="${HOST_PORT%%:*}"; PG_PORT="${HOST_PORT#*:}" ;;
        *)   PG_HOST="$HOST_PORT"; PG_PORT="5432" ;;
    esac
    case "$PG_HOST" in
        localhost|127.0.0.1|postgres) DEFAULT_SSL="prefer" ;;
        *.*)                        DEFAULT_SSL="require" ;;
        *)                          DEFAULT_SSL="prefer" ;;
    esac
    case "$DB_PATH" in
        *sslmode=*) JDBC_TAIL="$DB_PATH" ;;
        *\?*)       JDBC_TAIL="${DB_PATH}&sslmode=${DEFAULT_SSL}" ;;
        *)          JDBC_TAIL="${DB_PATH}?sslmode=${DEFAULT_SSL}" ;;
    esac
    export DB_URL="jdbc:postgresql://${PG_HOST}:${PG_PORT}/${JDBC_TAIL}"
fi

if [ -z "${JWT_SECRET:-}" ]; then
    export JWT_SECRET="$(gen_hex 48)"
fi

exec java \
    -XX:MaxRAMPercentage="${JVM_MAX_RAM_PERCENTAGE:-50.0}" \
    -XX:+UseSerialGC \
    -Xss512k \
    -Djava.security.egd=file:/dev/./urandom \
    -jar /app/app.jar "$@"
