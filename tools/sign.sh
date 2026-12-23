#!/usr/bin/env bash
set +x
set -euo pipefail
umask 077
# Both inputs come from an isolated build job. No Gradle code runs here.
key=$1
pass=$2
cert=app/src/main/res/raw/release_cert.der
pin=$(sha256sum "$cert" | cut -d' ' -f1)
mkdir -p signed
for variant in modern legacy; do
    apk=signed/StroyRaschet.apk
    args=(--rotation-min-sdk-version 28 --lineage release.lineage --v2-signing-enabled false)
    sdk=28
    if [[ $variant == legacy ]]; then
        apk=signed/StroyRaschet-android8.apk
        args=(--v2-signing-enabled true)
        sdk=26
    fi
    input="unsigned/$variant.apk"
    metadata=$(aapt dump badging "$input")
    grep -Fq "package: name='app.stroyraschet' versionCode='$VERSION' " <<<"$metadata"
    grep -Fxq "sdkVersion:'$sdk'" <<<"$metadata"
    if grep -q '^application-debuggable' <<<"$metadata"; then exit 1; fi
    [[ $(unzip -p "$input" 'res/*.der' | sha256sum | cut -d' ' -f1) == "$pin" ]]
    apksigner sign --v1-signing-enabled false --v3-signing-enabled true --v4-signing-enabled false \
        "${args[@]}" --ks "$key" --ks-pass "file:$pass" --ks-key-alias release --out "$apk" "$input"
    report=$(apksigner verify --verbose --print-certs "$apk")
    grep -Fxq "Signer #1 certificate SHA-256 digest: $pin" <<<"$report"
    grep -Fxq 'Number of signers: 1' <<<"$report"
    grep -Fq 'Verified using v3 scheme (APK Signature Scheme v3): true' <<<"$report"
    java tools/SignProof.java "$key" "$pass" "$cert" "$apk"
done
