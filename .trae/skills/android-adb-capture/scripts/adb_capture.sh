#!/usr/bin/env bash
set -euo pipefail

# 查找可用的 adb：PATH、环境变量、device/local.properties、常见安装位置。
resolve_adb() {
  if command -v adb >/dev/null 2>&1; then
    command -v adb
    return 0
  fi

  local script_dir repo_root sdk_dir candidate
  script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  repo_root="$(cd "$script_dir/../../../.." && pwd)"

  local candidates=()
  [[ -n "${ANDROID_HOME:-}" ]] && candidates+=("$ANDROID_HOME/platform-tools/adb")
  [[ -n "${ANDROID_SDK_ROOT:-}" ]] && candidates+=("$ANDROID_SDK_ROOT/platform-tools/adb")

  if [[ -f "$repo_root/device/local.properties" ]]; then
    sdk_dir="$(sed -n 's/^sdk\.dir=//p' "$repo_root/device/local.properties" | head -n 1)"
    [[ -n "$sdk_dir" ]] && candidates+=("$sdk_dir/platform-tools/adb")
  fi

  candidates+=(
    "/opt/homebrew/share/android-commandlinetools/platform-tools/adb"
    "$HOME/Library/Android/sdk/platform-tools/adb"
  )

  for candidate in "${candidates[@]}"; do
    if [[ -x "$candidate" ]]; then
      echo "$candidate"
      return 0
    fi
  done

  echo "adb not found. Set ANDROID_HOME or add platform-tools to PATH." >&2
  return 127
}

ADB_BIN="$(resolve_adb)"
if [[ -n "${ANDROID_SERIAL:-}" ]]; then
  ADB=("$ADB_BIN" -s "$ANDROID_SERIAL")
else
  ADB=("$ADB_BIN")
fi

# 提前失败：没有设备或未授权时给出明确错误。
"${ADB[@]}" get-state >/dev/null

OUTPUT="${1:-/tmp/meditag-screen-$(date +%Y%m%d-%H%M%S).png}"
"${ADB[@]}" exec-out screencap -p > "$OUTPUT"

if [[ ! -s "$OUTPUT" ]]; then
  echo "screenshot is empty: $OUTPUT" >&2
  exit 1
fi

echo "$OUTPUT"
if command -v sips >/dev/null 2>&1; then
  sips -g pixelWidth -g pixelHeight "$OUTPUT" | tail -n 2
fi
