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
# Diagnostics (network layout only, no secrets): which addresses does this container really have?
echo "--- /etc/hosts"; cat /etc/hosts || true
echo "--- local IPv4 addresses (/proc/net/fib_trie)"; grep -E '/32 host LOCAL' -B1 /proc/net/fib_trie 2>/dev/null | grep -oE '[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+' | sort -u || true
echo "--- end diagnostics"

# Memory-lean settings for small instances (512 MB): smaller heap share, single-threaded GC, small thread stacks.
exec java -XX:MaxRAMPercentage=50 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1 -jar /app/app.jar
