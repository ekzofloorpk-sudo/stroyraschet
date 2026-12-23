#!/usr/bin/env bash
# Run only on a fresh disposable emulator. All signing identities are temporary.
set +x
set -euo pipefail
umask 077
export PATH="$ANDROID_HOME/build-tools/35.0.0:$ANDROID_HOME/platform-tools:$PATH"
sdk="$ANDROID_HOME/platforms/android-34/android.jar"
repo=$PWD
work=$(mktemp -d)
cd "$work"
for id in previous next; do
    openssl rand -hex 32 > "$id.pass"
    keytool -genkeypair -alias test -storetype PKCS12 -keyalg RSA -keysize 2048 -validity 3 \
        -keystore "$id.p12" -storepass:file "$id.pass" -dname "CN=Disposable $id"
done
old=(--ks previous.p12 --ks-pass file:previous.pass)
new=(--ks next.p12 --ks-pass file:next.pass)
apksigner rotate --out lineage --old-signer "${old[@]}" --set-installed-data true \
    --set-shared-uid false --set-auth false --set-permission false --set-rollback false \
    --new-signer "${new[@]}"
curl -fsSL https://github.com/ekzofloorpk-sudo/stroyraschet/releases/download/v19/StroyRaschet.apk -o original.apk
echo 'dac84e9f880bbf8b81d5db7fe6e152521f0d3a79c8407471c870f215e41a2498  original.apk' | sha256sum -c -
apksigner sign "${old[@]}" --v3-signing-enabled false --v4-signing-enabled false --out from.apk original.apk
apksigner sign "${new[@]}" --v1-signing-enabled false --v2-signing-enabled false \
    --v4-signing-enabled false --rotation-min-sdk-version 28 --lineage lineage \
    --out to.apk "$repo/unsigned/modern.apk"
apksigner verify --verbose to.apk
apksigner sign "${old[@]}" --out rollback.apk "$repo/unsigned/modern.apk"
mkdir classes dex
javac --release 11 -cp "$sdk" -d classes "$repo/tools/rotation/Probe.java"
d8 --min-api 28 --lib "$sdk" --output dex classes/test/rotation/Probe.class
aapt package -f -M "$repo/tools/rotation/AndroidManifest.xml" -I "$sdk" -F probe.apk
(cd dex && zip -q ../probe.apk classes.dex)
zipalign -f 4 probe.apk aligned.apk
apksigner sign "${new[@]}" --out check.apk aligned.apk
adb -e install from.apk
pkg=app.stroyraschet
adb -e shell run-as "$pkg" mkdir -p files shared_prefs
adb -e shell run-as "$pkg" touch files/before-rotation
echo '<map><string name="style">crystalDay</string></map>' | adb -e shell "run-as $pkg sh -c 'cat > shared_prefs/app.xml'"
adb -e install -r to.apk
adb -e install check.apk
adb -e shell am instrument -w test.rotation/.Probe | tee result.txt
grep -q 'migration=passed' result.txt
if adb -e install -r rollback.apk > rollback.log 2>&1; then
    echo "Unexpected acceptance of former key"; exit 1
fi
grep -E 'INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match' rollback.log
adb -e shell am start -W -n "$pkg/.MainActivity"
sleep 5
adb -e shell pidof "$pkg"
