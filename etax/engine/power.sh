#!/system/bin/sh
# Separate from VDrive. No privileged fallback, network socket or device-wide changes.
set -eu
umask 077
D=${0%/*}
U=${D##*-}
case "$U" in ''|*[!0-9]*) exit 64;; esac
[ "$D" = "/data/local/tmp/eta-key-$U" ] && [ "$0" = "$D/power.sh" ] || exit 64
[ "$(id -u)" = 2000 ] || exit 77
[ ! -L "$D" ] && [ "$(stat -c %u:%a "$D")" = 2000:700 ] || exit 77

ticks() { sed 's/.*) //' "/proc/$1/stat" 2>/dev/null | awk '{print $20}'; }

# Check real/effective UID, exact process name and birth ticks together before any signal.
owned() {
  [ -r "/proc/$1/status" ] || return 1
  [ "$(awk '/^Uid:/ {print $2 ":" $3; exit}' "/proc/$1/status" 2>/dev/null)" = 2000:2000 ] || return 1
  [ "$(tr '\000' '\n' < "/proc/$1/cmdline" 2>/dev/null | head -1)" = "eta-key-$U" ] || return 1
  [ "$(ticks "$1")" = "$2" ]
}

record() {
  [ -s "$1" ] && read -r pid birth < "$1" || return 1
  case "$pid" in ''|0*|1|*[!0-9]*) return 1;; esac
  case "$birth" in ''|*[!0-9]*) return 1;; esac
  owned "$pid" "$birth"
}

ready() {
  record "$D/watch.pid" || return 1
  echo "running $pid"
}

stop_owned() {
  for file in "$D/watch.pid" "$D/launch"; do
    record "$file" || continue
    kill "$pid" 2>/dev/null || true
    tries=0
    while owned "$pid" "$birth"; do
      [ "$tries" -lt 30 ] || return 1
      sleep 0.1
      tries=$((tries + 1))
    done
  done
}

control() {
  case "${1:-}" in
    status) ready; return $?;;
    stop)
      stop_owned || return 1
      rm -f "$D/watch.pid" "$D/watch.new" "$D/launch" "$D/instance" "$D/control" \
        "$D/vdrive.dex" "$D/power.sh" "$D/dex.tmp" "$D/script.tmp"
      rmdir "$D"
      return $?;;
    start) ;;
    *) return 64;;
  esac
  ready && return 0
  [ -s "$D/vdrive.dex" ] && [ ! -L "$D/vdrive.dex" ] &&
    [ "$(stat -c %u:%a "$D/vdrive.dex")" = 2000:400 ] || return 77
  stop_owned || return 1
  rm -f "$D/watch.pid" "$D/watch.new" "$D/launch"
  # Toybox setsid may fork. Capture the actual PID before exec instead of trusting $!.
  setsid nohup sh -c '
    born=$(sed "s/.*) //" "/proc/$$/stat" | awk "{print \$20}")
    echo "$$ $born" > "$1/launch" || exit 1
    exec env CLASSPATH="$1/vdrive.dex" /system/bin/app_process /system/bin --nice-name="eta-key-$2" PowerKeyWatch "$2"
  ' shortcut "$D" "$U" </dev/null >/dev/null 2>&1 &
  count=0
  while [ "$count" -lt 120 ]; do
    if ready; then return 0; fi
    if [ -s "$D/launch" ] && read -r child tick < "$D/launch" && [ -n "$tick" ] &&
        [ "$(ticks "$child")" != "$tick" ]; then break; fi
    count=$((count + 1))
    sleep 0.1
  done
  stop_owned
  if [ -s "$D/watch.new" ] && read -r reason < "$D/watch.new"; then
    rm -f "$D/watch.new"
    case "$reason" in
      USER) return 81;;
      VOICE) return 82;;
      ASSISTANT) return 83;;
      CAPABILITIES) return 84;;
      UNREADABLE) return 85;;
      INIT) return 86;;
    esac
  fi
  return 1
}
: >> "$D/control"
(
  flock -n 0 || exit 75
  control "$@"
) < "$D/control"
