#!/system/bin/sh
# One transaction: validate -> stop/verify -> atomic replace -> start/verify -> rollback.
set -eu
[ -x /system/bin/app_process ] || { echo 'Android environment required'; exit 1; }
# Root, or shell (uid 2000) when PANG deploys over its built-in wireless debugging
# (31.1d). App UIDs never qualify.
case "$(id -u)" in 0|2000) ;; *) echo ETA_NO_ROOT; exit 97 ;; esac
umask 077
D=/data/local/tmp/eta
SOURCE=${1:-}
[ -d "$SOURCE" ] || { echo 'usage: install_vdrive.sh <staged payload directory>'; exit 2; }
mkdir -p "$D"
chmod 700 "$D"
# mksh marks descriptors opened by `exec 9>` close-on-exec. Toybox flock only
# accepts descriptors, so hold the lock on redirected stdin in a supervising shell.
# Standard descriptors survive exec in mksh, ash and dash; the kernel releases the
# lock when the supervisor/installer exits, including crashes.
if [ "${ETA_ENGINE_LOCKED:-0}" != 1 ]; then
  : >> "$D/engine.lock"
  (
    flock -n 0 || { echo 'ETA_ENGINE_ERROR=DEPLOY_BUSY'; exit 75; }
    export ETA_ENGINE_LOCKED=1
    sh "$0" "$@"
  ) < "$D/engine.lock"
  exit $?
fi
# The lock stays in this supervisor. A hung subprocess cannot start the next
# step later, after the app has already reported a timeout. Both transports
# receive only the step identifier and its elapsed time, never shell output
# from a credential-bearing command.
uptime_ms() {
  read -r seconds rest < /proc/uptime
  echo $(( ${seconds%.*} * 1000 + (1${seconds#*.} - 100) * 10 ))
}
phase() {
  step=$1 budget=$2
  shift 2
  began=$(uptime_ms)
  echo "ETA_ENGINE_PHASE=$step"
  result=0
  timeout -k 1 "$budget" "$@" || result=$?
  echo "ETA_ENGINE_DURATION=${step}_$(( $(uptime_ms) - began ))ms"
  case "$result" in
    124) echo "ETA_ENGINE_ERROR=${step}_TIMEOUT" ;;
    137|143) echo "ETA_ENGINE_ERROR=INSTALL_INTERRUPTED" ;;
  esac
  return "$result"
}

WORK=$(mktemp -d "$D/.install.XXXXXX") || { echo 'ETA_ENGINE_ERROR=STORAGE_FAILED'; exit 3; }
trap 'rm -rf "$WORK"' EXIT
FILES='vdrive.dex vdrive.version vd.sh install_vdrive.sh check_pair.sh'
phase VERIFY 8 sh -eu -s -- "$SOURCE" "$D" "$WORK" "$FILES" <<'VERIFY'
SOURCE=$1 D=$2 WORK=$3 FILES=$4
BACKUP=$WORK/previous
mkdir -p "$BACKUP"
copy() {
  cp "$1" "$2" || { echo 'ETA_ENGINE_ERROR=STORAGE_FAILED'; exit 3; }
}
changed=0
# The App's private staging token is the authority. It is installation state, not
# a versioned payload: reverting to a pre-authentication dex must not delete it.
if [ ! -f "$SOURCE/engine.token" ]; then echo 'ETA_ENGINE_ERROR=TOKEN_MISSING'; exit 78; fi
if [ "$(wc -c < "$SOURCE/engine.token")" -gt 65 ] ||
   ! LC_ALL=C grep -aEq '^[0-9a-f]{64}$' "$SOURCE/engine.token"; then
  echo 'ETA_ENGINE_ERROR=TOKEN_INVALID'; exit 78
fi
copy "$SOURCE/engine.token" "$WORK/engine.token"
chmod 600 "$WORK/engine.token"
cmp -s "$WORK/engine.token" "$D/engine.token" || changed=1
for file in $FILES; do
  [ -s "$SOURCE/$file" ] || { echo "missing staged $file"; exit 3; }
  copy "$SOURCE/$file" "$WORK/$file"
  chmod 600 "$WORK/$file"
  source_digest=$(sha256sum "$SOURCE/$file")
  staged_digest=$(sha256sum "$WORK/$file")
  [ "${source_digest%% *}" = "${staged_digest%% *}" ] || exit 4
  if [ -f "$D/$file" ]; then
    copy "$D/$file" "$BACKUP/$file"
    cmp -s "$WORK/$file" "$D/$file" || changed=1
  else
    changed=1
  fi
done
if [ "$changed" = 0 ] && sh "$WORK/vd.sh" status >/dev/null 2>&1; then
  touch "$WORK/current"
fi
VERIFY
if [ -f "$WORK/current" ]; then echo 'engine already verified'; exit 0; fi

# Restore only after a verified stop. A rollback never re-launches legacy code.
restore() {
  phase RESTORE 4 sh -eu -s -- "$D" "$WORK/previous" "$FILES" <<'RESTORE'
D=$1 BACKUP=$2 FILES=$3
for file in $FILES; do
  if [ -f "$BACKUP/$file" ]; then mv -f "$BACKUP/$file" "$D/$file"; else rm -f "$D/$file"; fi
done
RESTORE
}
phase STOP 21 sh "$WORK/vd.sh" stop || { echo 'ETA_ENGINE_ERROR=STOP_FAILED'; exit 5; }
swap=0
phase REPLACE 4 sh -eu -s -- "$D" "$WORK" "$FILES" <<'REPLACE' || swap=$?
D=$1 WORK=$2 FILES=$3
# Keep this paired credential even if startup fails and the dex is rolled back.
mv -f "$WORK/engine.token" "$D/engine.token"
for file in $FILES; do mv -f "$WORK/$file" "$D/$file"; done
REPLACE
if [ "$swap" != 0 ]; then
  echo 'ETA_ENGINE_ERROR=STORAGE_FAILED'
  restore || { echo 'ETA_ENGINE_ERROR=ROLLBACK_FAILED'; exit 6; }
  exit "$swap"
fi
if phase START 5 sh "$D/vd.sh" install-start &&
   phase HANDSHAKE 20 sh "$D/vd.sh" install-handshake; then
  echo 'engine install verified'
  exit 0
fi
echo 'new engine failed; stopping before rollback'
phase ROLLBACK 21 sh "$D/vd.sh" stop || { echo 'ETA_ENGINE_ERROR=ROLLBACK_FAILED'; exit 6; }
restore || { echo 'ETA_ENGINE_ERROR=ROLLBACK_FAILED'; exit 6; }
echo 'previous payload restored; engine stopped'
exit 7
