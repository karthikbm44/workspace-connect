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

# SERVER_ADDRESS can be set in the Render environment (e.g. 127.0.0.1) to override the detected private IP.
export SERVER_ADDRESS="${SERVER_ADDRESS:-$IP}"
export SERVER_PORT="${PORT:-8080}"
echo "Binding server to ${SERVER_ADDRESS}:${SERVER_PORT}"
# Diagnostics (network layout only, no secrets): which addresses does this container really have?
echo "--- /etc/hosts"; cat /etc/hosts || true
echo "--- local IPv4 addresses (/proc/net/fib_trie)"; grep -E '/32 host LOCAL' -B1 /proc/net/fib_trie 2>/dev/null | grep -oE '[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+' | sort -u || true
echo "--- end diagnostics"

# Diagnostics: after startup, print which local address:port pairs are in LISTEN state (state 0A).
# /proc/net/tcp holds IPv4 sockets, /proc/net/tcp6 holds IPv6 sockets (Java often opens dual-stack IPv6 sockets,
# so IPv4 binds can show up there as IPv4-mapped ::ffff:a.b.c.d). Addresses are little-endian hex,
# e.g. 9BA81B0A:2710 = 10.27.168.155:10000. Network layout only, no secrets.
hex_ipv4() {
  printf '%d.%d.%d.%d' "0x$(echo "$1" | cut -c7-8)" "0x$(echo "$1" | cut -c5-6)" \
    "0x$(echo "$1" | cut -c3-4)" "0x$(echo "$1" | cut -c1-2)"
}
print_listeners() {
  echo "--- listening sockets"
  while read -r _sl laddr _remote state _rest; do
    [ "$state" = "0A" ] || continue
    echo "LISTEN ipv4 $(hex_ipv4 "${laddr%%:*}"):$(printf '%d' "0x${laddr##*:}")"
  done < /proc/net/tcp || true
  while read -r _sl laddr _remote state _rest; do
    [ "$state" = "0A" ] || continue
    hexip="${laddr%%:*}"
    port="$(printf '%d' "0x${laddr##*:}")"
    case "$hexip" in
      00000000000000000000000000000000) echo "LISTEN ipv6 [::] (all interfaces):${port}" ;;
      0000000000000000FFFF0000????????) echo "LISTEN ipv6 ::ffff:$(hex_ipv4 "$(echo "$hexip" | cut -c25-32)"):${port}" ;;
      *) echo "LISTEN ipv6 raw=${hexip}:${port}" ;;
    esac
  done < /proc/net/tcp6 || true
  echo "--- end listening sockets"
}
( sleep 110; print_listeners; sleep 90; print_listeners ) &

# Memory-lean settings for small instances (512 MB): smaller heap share, single-threaded GC, small thread stacks.
exec java -XX:MaxRAMPercentage=50 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1 -jar /app/app.jar
