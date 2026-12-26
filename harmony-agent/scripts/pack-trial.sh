#!/usr/bin/env bash
# 打出给用户的 zip：只取已提交的文件，不带签名、测试和历史资料。用法：bash scripts/pack-trial.sh 输出.zip
set -euo pipefail
PROJECT="$(cd "$(dirname "$0")/.." && pwd)"; OUT="$(realpath -m "$1")"
REPO="$(git -C "$PROJECT" rev-parse --show-toplevel)"
work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
mkdir -p "$work/float-ball" "$work/harmony-agent"
git -C "$REPO" archive HEAD:harmony-agent AppScope entry hvigor hvigorfile.ts build-profile.json5 oh-package.json5 LICENSE THIRD_PARTY_NOTICES.md licenses | tar xf - -C "$work/harmony-agent"
git -C "$REPO" archive HEAD:harmony-agent/probes/float-ball | tar xf - -C "$work/float-ball"
for profile in "$work"/*/build-profile.json5; do
  node -e 'if (JSON.parse(require("fs").readFileSync(process.argv[1], "utf8")).app.signingConfigs.length) { console.error("工程里带着签名，不能发出去"); process.exit(1); }' "$profile"
done
if find "$work" \( -name '*.p12' -o -name '*.p7b' -o -name '*.cer' -o -name '*.pem' \) | grep .; then echo '有证书文件，不能发出去' >&2; exit 1; fi
if grep -rIlE 'pxd://[A-Za-z0-9]|pxp://[A-Za-z0-9]|sk-[A-Za-z0-9]{20}|BEGIN [A-Z ]*PRIVATE KEY' "$work"; then echo '像是有密钥或配对码，不能发出去' >&2; exit 1; fi
cp "$PROJECT/docs/device-runs/INSTALL-WINDOWS.md" "$work/1-怎么装.txt"
cp "$PROJECT/docs/device-runs/PROBE.md" "$work/2-怎么试.txt"
git -C "$REPO" rev-parse HEAD > "$work/版本.txt"
rm -f "$OUT"; (cd "$work" && python3 -c "import shutil,sys; shutil.make_archive(sys.argv[1][:-4],'zip','.')" "$OUT")
ls -la "$OUT"; sha256sum "$OUT"
