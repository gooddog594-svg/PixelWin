#!/usr/bin/env bash
# Sign a verified CI package locally. Keep the key directory outside the checkout.
set -euo pipefail
umask 077
: "${PIXELWIN_KEY_DIR:?Set PIXELWIN_KEY_DIR to a private directory outside the repository}"
dir=$(realpath -m "$PIXELWIN_KEY_DIR")
case "$dir/" in "$(git rev-parse --show-toplevel)/"*) echo "Refusing in-repository key storage" >&2; exit 1;; esac
if [[ ${1:-} == --init ]]; then
    mkdir -m 700 "$dir"
    openssl rand -hex 32 > "$dir/password"
    keytool -genkeypair -keystore "$dir/preview.p12" -storetype PKCS12 -storepass:file "$dir/password" \
        -alias pixelwin -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=PixelWin Local Preview"
    exit
fi
[[ $# == 2 && -f "$dir/preview.p12" && -f "$dir/password" ]] || {
    echo "Expected existing key and input.apk output.apk. Only use --init for a new identity." >&2
    exit 1
}
apksigner verify "$1"
apksigner sign --ks "$dir/preview.p12" --ks-pass "file:$dir/password" --ks-key-alias pixelwin \
    --v4-signing-enabled false --out "$2" "$1"
apksigner verify --print-certs "$2"
