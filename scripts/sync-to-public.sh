#!/usr/bin/env bash
set -euo pipefail

# Exports clean GPL-3.0 Corresponding Source (excluding private agent rules, internal drafts, and secrets)
# Usage:
#   ./scripts/sync-to-public.sh --export-dir /tmp/lumo-public-staging
#   ./scripts/sync-to-public.sh --push-repo <owner/repo> --tag v2.4.0 [--token <PAT>]

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EXCLUDE_FILE="$ROOT_DIR/.public-sync-exclude"

EXPORT_DIR=""
PUSH_REPO=""
TAG_NAME=""
BRANCH="main"
TOKEN="${PUBLIC_REPO_SYNC_TOKEN:-${GH_TOKEN:-}}"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --export-dir) EXPORT_DIR="$2"; shift 2 ;;
    --push-repo) PUSH_REPO="$2"; shift 2 ;;
    --tag) TAG_NAME="$2"; shift 2 ;;
    --branch) BRANCH="$2"; shift 2 ;;
    --token) TOKEN="$2"; shift 2 ;;
    *) echo "Unknown arg: $1" >&2; exit 1 ;;
  esac
done

TMP_WORK=""
cleanup() {
  if [[ -n "$TMP_WORK" && -d "$TMP_WORK" ]]; then
    rm -rf "$TMP_WORK"
  fi
}
trap cleanup EXIT

if [[ -n "$EXPORT_DIR" ]]; then
  TARGET_DIR="$EXPORT_DIR"
  mkdir -p "$TARGET_DIR"
else
  TMP_WORK="$(mktemp -d)"
  TARGET_DIR="$TMP_WORK/public-repo"
  if [[ -z "$PUSH_REPO" ]]; then
    echo "Error: Specify either --export-dir <dir> or --push-repo <owner/repo>" >&2
    exit 1
  fi
  if [[ -n "$TOKEN" ]]; then
    REMOTE_URL="https://x-access-token:${TOKEN}@github.com/${PUSH_REPO}.git"
  else
    REMOTE_URL="https://github.com/${PUSH_REPO}.git"
  fi
  if git clone --branch "$BRANCH" --single-branch "$REMOTE_URL" "$TARGET_DIR" 2>/dev/null; then
    echo "Cloned existing public repo $PUSH_REPO ($BRANCH)"
  else
    mkdir -p "$TARGET_DIR"
    git -C "$TARGET_DIR" init -b "$BRANCH"
    git -C "$TARGET_DIR" remote add origin "$REMOTE_URL"
  fi
fi

# Sync clean corresponding source
rsync -a --delete \
  --exclude='.git' \
  --exclude-from="$EXCLUDE_FILE" \
  "$ROOT_DIR/" "$TARGET_DIR/"

# Strict secret & private artifact safety scan before any commit/push
FORBIDDEN_MATCHES="$(find "$TARGET_DIR" \( \
  -name '*.jks' -o -name '*.keystore' -o -name '*.p12' -o -name '*.enc' -o -name '*.base64' \
  -o -name 'keystore.properties' -o -name 'local.properties' -o -name 'secrets.env' \
  -o -name 'PROJECT_CONTEXT_EXPORT.md' -o -name 'lumo-demo.html' \
  -o -path '*/.agents*' -o -path '*/release.yml' -o -path '*/rollback.yml' \
\) 2>/dev/null || true)"

if [[ -n "$FORBIDDEN_MATCHES" ]]; then
  echo "SECURITY ABORT: Forbidden private/secret files detected in public export:" >&2
  echo "$FORBIDDEN_MATCHES" >&2
  exit 1
fi

# Also scan for accidental private TMDB/API key strings or key passwords
if grep -rnE 'BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY|storePassword=|LUMO_KEYSTORE_PASSWORD=' "$TARGET_DIR" --exclude='*.md' --exclude='*.sh' --exclude='*.kts' --exclude='*.yml' 2>/dev/null; then
  echo "SECURITY ABORT: Potential private key or secret material detected in public export!" >&2
  exit 1
fi

if [[ -n "$EXPORT_DIR" ]]; then
  echo "Clean GPL-3.0 public source exported and verified at: $EXPORT_DIR"
  exit 0
fi

# Commit and push to public repository
cd "$TARGET_DIR"
git config user.name "${GIT_AUTHOR_NAME:-Lumo Release Bot}"
git config user.email "${GIT_AUTHOR_EMAIL:-release-bot@users.noreply.github.com}"

git add -A
if ! git diff --cached --quiet; then
  COMMIT_MSG="chore(release): sync public GPL-3.0 source"
  [[ -n "$TAG_NAME" ]] && COMMIT_MSG="release: Lumo ${TAG_NAME}"
  git commit -m "$COMMIT_MSG"
fi

git push -u origin "$BRANCH"

if [[ -n "$TAG_NAME" ]]; then
  git tag -f -a "$TAG_NAME" -m "Lumo $TAG_NAME"
  git push -f origin "refs/tags/${TAG_NAME}"
  echo "Pushed public source & tag ${TAG_NAME} to ${PUSH_REPO}"
else
  echo "Synced public source to ${PUSH_REPO} (${BRANCH})"
fi
