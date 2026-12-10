#!/bin/sh
# Binds the server to this container's private IPv4 address (never 0.0.0.0) and to Render's PORT.
set -eu

IP=""
while read -r addr _names; do
  case "$addr" in
    ""|"#"*|127.*|::1) continue ;;
    *.*.*.*) IP="$addr" ;;
  esac
done < /etc/hosts

if [ -z "$IP" ]; then
  echo "Could not determine the container private IP; refusing to start." >&2
  exit 1
fi

export SERVER_ADDRESS="$IP"
export SERVER_PORT="${PORT:-8080}"
echo "Binding server to ${SERVER_ADDRESS}:${SERVER_PORT}"

# Memory-lean settings for small instances (512 MB): smaller heap share, single-threaded GC, small thread stacks.
exec java -XX:MaxRAMPercentage=50 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1 -jar /app/app.jar
