#!/usr/bin/env bash
set -euo pipefail
umask 077

# Run from any directory; the output path is relative to the caller.
if [[ $# -ne 1 ]]; then
    echo "Usage: sign-release.sh OUTPUT.apk" >&2
    exit 2
fi
output=$(realpath -m -- "$1")
project=$(cd -- "$(dirname -- "$0")" && pwd)
keystore=$(realpath -e -- "${EVAKA_KEYSTORE:?Set EVAKA_KEYSTORE to the private PKCS12 path}")
password=$(realpath -e -- "${EVAKA_STORE_PASS_FILE:?Set EVAKA_STORE_PASS_FILE to the private password file}")
for secret in "$keystore" "$password"; do
    if [[ $secret == "$(dirname "$project")/"* ]]; then
        echo "Store signing secrets outside the source tree." >&2
        exit 1
    fi
done
if [[ $output != *.apk || -e $output || -L $output ]]; then
    echo "Choose an unused .apk output path." >&2
    exit 1
fi

cd -- "$project"
expected=$(cat release-cert.sha256)
[[ $expected =~ ^[0-9a-f]{64}$ ]]
actual=$(keytool -exportcert -storetype PKCS12 -alias evaka-release -keystore "$keystore" \
    -storepass:file "$password" | sha256sum | cut -d' ' -f1)
if [[ $actual != "$expected" ]]; then
    echo "Keystore certificate does not match release-cert.sha256." >&2
    exit 1
fi

tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
./gradlew :app:assembleRelease
unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
"$tools/zipalign" -c -P 16 4 "$unsigned"
tmp=$(mktemp -d -- "$(dirname -- "$output")/.evaka-sign.XXXXXXXX")
trap 'rm -rf -- "$tmp"' EXIT
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias evaka-release \
    --ks-pass "file:$password" --v4-signing-enabled false \
    --out "$tmp/signed.apk" "$unsigned"
verified=$("$tools/apksigner" verify --verbose --print-certs "$tmp/signed.apk")
signers=$(printf '%s\n' "$verified" | sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p')
[[ $signers == "$expected" ]] || { echo "Unexpected APK signer." >&2; exit 1; }
"$tools/aapt" dump badging "$tmp/signed.apk" > "$tmp/package.txt"
grep -q "^package: name='fi.evakavahti.android' " "$tmp/package.txt"
ln -- "$tmp/signed.apk" "$output"
printf 'Verified release APK: %s\nCertificate SHA-256: %s\n' "$output" "$expected"
