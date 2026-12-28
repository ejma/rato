#!/bin/bash
# Compila Rato sin Gradle. En Ubuntu/Debian: sudo apt install openjdk-21-jdk aapt zipalign apksigner dalvik-exchange
# lib/: android.jar de las plataformas 33 (recursos) y 35 (código), del SDK de Android.
# Uso: VERSION=5 FIRMA=ruta/firma.jks ./build.sh
set -euo pipefail
cd "$(dirname "$0")"; VERSION=${VERSION:-1}; FIRMA=${FIRMA:-firma.jks}
[ -f "$FIRMA" ] || { echo "Falta la clave de firma: $FIRMA"; exit 1; }
rm -rf out; mkdir -p out/{classes,gen}
aapt2 compile --dir app/res -o out/res.zip
aapt2 link -o out/base.apk -I lib/android-33.jar --manifest app/AndroidManifest.xml -A app/assets --java out/gen --auto-add-overlay \
  --replace-version --version-code "$VERSION" --version-name "1.$((VERSION-1))" out/res.zip
javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath lib/android-35.jar -d out/classes $(find app/src out/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
(cd out && zip -q base.apk classes.dex)
zipalign -f -p 4 out/base.apk out/aligned.apk
apksigner sign --ks "$FIRMA" --ks-pass pass:ratolocal --out out/Rato.apk out/aligned.apk
echo "Listo: out/Rato.apk, versión 1.$((VERSION-1))"
