#!/bin/sh

set -u

PUBLIC_PORT="${PORT:-10000}"
OTP_PORT="${OTP_INTERNAL_PORT:-4000}"

OTP_PID=""
JAVA_PID=""

stop_services() {
    echo "Stopping application services..."

    if [ -n "$JAVA_PID" ]; then
        kill -TERM "$JAVA_PID" 2>/dev/null || true
    fi

    if [ -n "$OTP_PID" ]; then
        kill -TERM "$OTP_PID" 2>/dev/null || true
    fi

    if [ -n "$JAVA_PID" ]; then
        wait "$JAVA_PID" 2>/dev/null || true
    fi

    if [ -n "$OTP_PID" ]; then
        wait "$OTP_PID" 2>/dev/null || true
    fi
}

handle_signal() {
    stop_services
    exit 0
}

trap handle_signal TERM INT

echo "Starting OTP service on internal port ${OTP_PORT}..."

PORT="$OTP_PORT" \
NODE_ENV="${NODE_ENV:-production}" \
node /app/universal-email-otp/server.js &

OTP_PID=$!

echo "Starting Spring Boot service on public port ${PUBLIC_PORT}..."

java \
    -Xms64m \
    -Xmx300m \
    -XX:+UseSerialGC \
    -Dserver.port="$PUBLIC_PORT" \
    -jar /app/backend.jar &

JAVA_PID=$!

while kill -0 "$JAVA_PID" 2>/dev/null &&
      kill -0 "$OTP_PID" 2>/dev/null; do
    sleep 2
done

echo "One application service stopped unexpectedly."

stop_services
exit 1