#!/usr/bin/env bash
# One-time setup: creates the release signing key. Run this once, keep the output safe, and never
# run it again — a second key would make Android treat the app as a different one, so no one's
# install could ever update again.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -f release.jks ]; then
  echo "release.jks already exists here — delete it first only if you are certain you want a NEW key"
  echo "(doing that breaks updates for everyone who already installed the app)."
  exit 1
fi

read -rsp "New keystore password (used twice, remember it): " PW; echo
keytool -genkeypair -v \
  -keystore release.jks -alias rustyfiles \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass "$PW" -keypass "$PW" \
  -dname "CN=rustyfiles for Android, OU=, O=, L=, S=, C="

cat > keystore.properties <<PROPS
storeFile=release.jks
storePassword=$PW
keyAlias=rustyfiles
keyPassword=$PW
PROPS

echo
echo "Made release.jks and keystore.properties. Both are gitignored — do not commit them."
echo
echo "For GitHub Actions to sign releases, add these as repo secrets"
echo "(Settings > Secrets and variables > Actions > New repository secret):"
echo "  RELEASE_KEYSTORE_B64      = $(base64 -w0 release.jks)"
echo "  RELEASE_KEYSTORE_PASSWORD = $PW"
echo "  RELEASE_KEY_ALIAS         = rustyfiles"
echo "  RELEASE_KEY_PASSWORD      = $PW"
echo
echo "Back up release.jks somewhere safe outside this repo (a password manager's file"
echo "attachments, an encrypted drive). If it is lost, nobody who installed the app"
echo "can ever get an update again without uninstalling first."
