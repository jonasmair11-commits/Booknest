#!/usr/bin/env bash
# Build or sign a Booknest update using the existing private signing identity.
# Example: tools/build-update.sh ../output/Booknest-1.1.apk ../output
set -euo pipefail
umask 077
if [[ $# != 2 ]]; then
  echo "Usage: $0 PREVIOUS_SIGNED_APK OUTPUT_DIRECTORY" >&2
  exit 2
fi
previous=$(realpath "$1")
mkdir -p "$2"
out=$(realpath "$2")
cd "$(dirname "$0")/.."
project=$PWD
work=$(realpath -m "${BOOKNEST_WORK:-$project/../work}")
sign=${BOOKNEST_SIGN_DIR:-$work/sign}
bt=${BOOKNEST_BUILD_TOOLS:-$work/tools/android-15}
if [[ ! -x "$bt/apksigner" && -n "${ANDROID_HOME:-}" ]]; then
  bt="$ANDROID_HOME/build-tools/35.0.0"
fi
abort(){ echo "$*" >&2; exit 1; }
[[ -x "$bt/apksigner" ]] || abort "Set BOOKNEST_BUILD_TOOLS to the Android build tools directory."
[[ -s $sign/booknest.jks && -s $sign/pass ]] || abort "Restore the original key and pass file to BOOKNEST_SIGN_DIR. Never generate a replacement for an update."
[[ -s $previous ]] || abort "Supply the APK of the last published version."
fingerprint='b2bf9d283950ebcb03c6499be3ff5579e6d6558ed8362df8c71b7bafaa9125a8'
verify(){
  local cert
  cert=$("$bt/apksigner" verify --print-certs "$1" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
  [[ $cert == "$fingerprint" ]] || abort "Wrong signing key. Refusing to publish an incompatible APK."
}
version(){
  "$bt/aapt" dump badging "$1" | sed -n "s/^package: name='app[.]booknest[.]shelf' versionCode='\([0-9]*\)'.*/\1/p"
}
verify "$previous"
old=$(version "$previous")
code=$(awk '$1=="versionCode"{print $2}' app/build.gradle)
name=$(awk '$1=="versionName"{print $2}' app/build.gradle | tr -d "'\"")
[[ $old && $code =~ ^[0-9]+$ && $name =~ ^[0-9.]+$ ]] || abort "Check the application ID and version fields."
((code>old)) || abort "Increase versionCode in app/build.gradle above $old before building an update."
mkdir -p "$work"
tmp=$(mktemp -d "$work/update.XXXXXXXX")
trap 'rm -rf -- "$tmp"' EXIT
if [[ -n "${BOOKNEST_UNSIGNED_APK:-}" ]]; then
  # The normal Gradle release build can be passed in on a fresh machine.
  cp "$BOOKNEST_UNSIGNED_APK" "$tmp/unsigned.apk"
else
  # SDK-only build for the current Java app and its single ZXing dependency.
  sdk="$work/tools/android-35/android.jar"
  zxing="$work/tools/core-3.5.3.jar"
  [[ -f $sdk && -f $zxing ]] || abort "Build :app:assembleRelease and set BOOKNEST_UNSIGNED_APK to its output."
  echo "8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82  $zxing" | sha256sum --check
  src=app/src/main
  mkdir -p "$tmp"/{classes,gen,dex}
  sed 's/<manifest /<manifest package="app.booknest.shelf" /' "$src/AndroidManifest.xml" >"$tmp/AndroidManifest.xml"
  "$bt/aapt2" compile --dir "$src/res" -o "$tmp/res.zip"
  "$bt/aapt2" link -I "$sdk" --manifest "$tmp/AndroidManifest.xml" -o "$tmp/unsigned.apk" --java "$tmp/gen" \
      --min-sdk-version 26 --target-sdk-version 35 --version-code "$code" --version-name "$name" "$tmp/res.zip"
  mapfile -d '' sources < <(find "$src/java" "$tmp/gen" -name '*.java' -print0)
  java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -bootclasspath "$sdk" \
      -cp "$zxing:$bt/core-lambda-stubs.jar" -d "$tmp/classes" "${sources[@]}"
  (cd "$tmp/classes"; zip -q -r ../app.jar .)
  "$bt/d8" --min-api 26 --lib "$sdk" --release --output "$tmp/dex" "$tmp/app.jar" "$zxing"
  (cd "$tmp/dex"; zip -q -j ../unsigned.apk classes*.dex)
fi
[[ $(version "$tmp/unsigned.apk") == "$code" ]] || abort "Incorrect package name or version code."
"$bt/zipalign" -f 4 "$tmp/unsigned.apk" "$tmp/aligned.apk"
"$bt/apksigner" sign --ks "$sign/booknest.jks" --ks-pass "file:$sign/pass" --v4-signing-enabled false \
    --out "$tmp/signed.apk" "$tmp/aligned.apk"
verify "$tmp/signed.apk"
"$bt/zipalign" -c 4 "$tmp/signed.apk"
target="$out/Booknest-$name.apk"
[[ $target != "$previous" ]] || abort "Use a new versionName to avoid overwriting the previous APK."
cp "$tmp/signed.apk" "$target"
echo "Verified app.booknest.shelf update $old -> $code ($name)"
sha256sum "$target"
