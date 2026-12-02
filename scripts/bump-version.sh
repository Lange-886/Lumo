#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VER_FILE="$ROOT_DIR/version.properties"
CHANGELOG_FILE="$ROOT_DIR/CHANGELOG.md"

if [[ ! -f "$VER_FILE" ]]; then
  echo "Error: $VER_FILE not found" >&2
  exit 1
fi

MODE="${1:-patch}"
CUR_CODE="$(grep '^VERSION_CODE=' "$VER_FILE" | cut -d= -f2 | tr -d '[:space:]')"
CUR_NAME="$(grep '^VERSION_NAME=' "$VER_FILE" | cut -d= -f2 | tr -d '[:space:]')"

if ! [[ "$CUR_CODE" =~ ^[0-9]+$ ]]; then
  echo "Error: Invalid VERSION_CODE '$CUR_CODE' in $VER_FILE" >&2
  exit 1
fi

NEXT_CODE=$((CUR_CODE + 1))

BASE_SEMVER="${CUR_NAME%%-*}"
IFS='.' read -r MAJOR MINOR PATCH <<< "$BASE_SEMVER"
MAJOR="${MAJOR:-0}"
MINOR="${MINOR:-0}"
PATCH="${PATCH:-0}"

case "$MODE" in
  patch)
    NEXT_NAME="${MAJOR}.${MINOR}.$((PATCH + 1))"
    ;;
  minor)
    NEXT_NAME="${MAJOR}.$((MINOR + 1)).0"
    ;;
  major)
    NEXT_NAME="$((MAJOR + 1)).0.0"
    ;;
  *)
    if ! [[ "$MODE" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]]; then
      echo "Usage: $0 [patch|minor|major|<semver e.g. 2.5.0 or 2.5.0-rc.1>]" >&2
      exit 1
    fi
    NEXT_NAME="$MODE"
    ;;
esac

python3 - "$VER_FILE" "$NEXT_CODE" "$NEXT_NAME" <<'PY'
import pathlib, re, sys
p = pathlib.Path(sys.argv[1])
code, name = sys.argv[2], sys.argv[3]
text = p.read_text(encoding="utf-8")
text = re.sub(r"^VERSION_CODE=.*$", f"VERSION_CODE={code}", text, flags=re.M)
text = re.sub(r"^VERSION_NAME=.*$", f"VERSION_NAME={name}", text, flags=re.M)
p.write_text(text, encoding="utf-8")
PY

if [[ -f "$CHANGELOG_FILE" ]] && ! grep -q "^## \[v${NEXT_NAME}\]" "$CHANGELOG_FILE"; then
  TODAY="$(date +%Y-%m-%d)"
  python3 - "$CHANGELOG_FILE" "$NEXT_NAME" "$NEXT_CODE" "$TODAY" <<'PY'
import pathlib, sys
p = pathlib.Path(sys.argv[1])
ver, code, today = sys.argv[2], sys.argv[3], sys.argv[4]
content = p.read_text(encoding="utf-8")
marker = "## [Unreleased]"
entry = (
    f"## [Unreleased]\n\n"
    f"## [v{ver}] - {today} (Build {code})\n\n"
    f"### 新增\n- 待补充\n\n"
    f"### 优化与修复\n- 待补充\n"
)
if marker in content:
    content = content.replace(marker, entry, 1)
else:
    content = entry + "\n" + content
p.write_text(content, encoding="utf-8")
PY
fi

echo "Bumped version: v${CUR_NAME} (Build ${CUR_CODE}) -> v${NEXT_NAME} (Build ${NEXT_CODE})"
echo "Remember to fill in release notes in CHANGELOG.md before tagging v${NEXT_NAME}."
