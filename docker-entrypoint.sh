#!/bin/sh
set -eu

# Convierte DATABASE_URL (postgres:// o postgresql:// de Render/Neon/Railway) a DB_URL JDBC si DB_URL no viene definido
if [ -z "${DB_URL:-}" ] && [ -n "${DATABASE_URL:-}" ]; then
    RAW_URL="${DATABASE_URL#postgresql://}"
    RAW_URL="${RAW_URL#postgres://}"

    AUTH_PART="${RAW_URL%%@*}"
    HOST_AND_DB="${RAW_URL#*@}"

    if [ "$AUTH_PART" != "$RAW_URL" ]; then
        DB_USER_PARSED="${AUTH_PART%%:*}"
        DB_PASS_PARSED="${AUTH_PART#*:}"
        export DB_USERNAME="${DB_USERNAME:-$DB_USER_PARSED}"
        export DB_PASSWORD="${DB_PASSWORD:-$DB_PASS_PARSED}"
    fi

    HOST_PORT="${HOST_AND_DB%%/*}"
    DB_PATH="${HOST_AND_DB#*/}"
    case "$HOST_PORT" in
        *:*)
            PG_HOST="${HOST_PORT%%:*}"
            PG_PORT="${HOST_PORT#*:}"
            ;;
        *)
            PG_HOST="$HOST_PORT"
            PG_PORT="5432"
            ;;
    esac

    case "$PG_HOST" in
        localhost|127.0.0.1|postgres)
            DEFAULT_SSL="prefer"
            ;;
        *.*)
            DEFAULT_SSL="require"
            ;;
        *)
            DEFAULT_SSL="prefer"
            ;;
    esac

    case "$DB_PATH" in
        *sslmode=*)
            JDBC_TAIL="$DB_PATH"
            ;;
        *\?*)
            JDBC_TAIL="${DB_PATH}&sslmode=${DEFAULT_SSL}"
            ;;
        *)
            JDBC_TAIL="${DB_PATH}?sslmode=${DEFAULT_SSL}"
            ;;
    esac

    export DB_URL="jdbc:postgresql://${PG_HOST}:${PG_PORT}/${JDBC_TAIL}"
fi

exec java \
    -XX:MaxRAMPercentage="${JVM_MAX_RAM_PERCENTAGE:-55.0}" \
    -XX:+UseSerialGC \
    -Xss512k \
    -Djava.security.egd=file:/dev/./urandom \
    -jar /app/app.jar "$@"
