#!/usr/bin/env bash
# Run after npm ci. Use the actual bridge from a fetched Git revision, without checking it out over the app.
set -euo pipefail
cd "$(dirname "$0")/.."
root="$(git rev-parse --show-toplevel)"
ref="${1:-origin/claude/deepseek-mobile-sync-j54ub0}"
commit="$(git rev-parse --verify --end-of-options "$ref^{commit}")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
git -C "$root" archive --format=tar "$commit" dsh-bridge | tar -xf - -C "$work"
echo "Testing dsh-bridge from $commit"
node --import tsx tests/pang/desktop/bridge.e2e.mjs "$work/dsh-bridge"
