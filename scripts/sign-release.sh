#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tag=${1:?Expected a tag such as v2.1}
[[ $tag =~ ^v[0-9]+(\.[0-9]+){1,2}$ ]] || { echo "Invalid tag" >&2; exit 1; }
tools="${ANDROID_HOME:?}/build-tools/35.0.0"
input=app/build/outputs/apk/release/app-release-unsigned.apk
badging=$("$tools/aapt" dump badging "$input")
[[ $badging == "package: name='dev.roomy' "*"versionName='${tag#v}' "* ]] || {
    echo "Roomy package or version does not match $tag" >&2
    exit 1
}
for name in ANDROID_KEYSTORE_BASE64 ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_ALIAS ANDROID_KEY_PASSWORD; do
    [[ -n ${!name:-} ]] || { echo "Missing signing secret $name" >&2; exit 1; }
done
umask 077
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
printf '%s' "$ANDROID_KEYSTORE_BASE64" | base64 --decode > "$tmp/key.jks"
unset ANDROID_KEYSTORE_BASE64
apk="Roomy-${tag#v}.apk"
"$tools/zipalign" -c -P 16 4 "$input"
"$tools/apksigner" sign --ks "$tmp/key.jks" --ks-key-alias "$ANDROID_KEY_ALIAS" \
    --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD \
    --v4-signing-enabled false --out "$tmp/$apk" "$input"
unset ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_PASSWORD
cert=$("$tools/apksigner" verify --print-certs "$tmp/$apk")
expected=172a293ef4062b33fd01185390a9503f72f9010b52742dc1a720252a48074b68
grep -Fxq "Signer #1 certificate SHA-256 digest: $expected" <<< "$cert" || {
    echo "Unexpected signing certificate" >&2
    exit 1
}
mkdir -p app/build/distribution
mv "$tmp/$apk" app/build/distribution/
cd app/build/distribution
sha256sum "$apk" > "$apk.sha256"
sha256sum --check "$apk.sha256"
