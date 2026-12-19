#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$PWD/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"
bt=$(dirname "$(find "${ANDROID_SDK_ROOT:-$PWD/sdk}" -name aapt2 -print -quit)")
jar=$(find "${ANDROID_SDK_ROOT:-$PWD/sdk}" -name android.jar -print -quit)
test -x "$bt/aapt2"; test -f "$jar"; test -x "$JAVA_HOME/bin/java"
mkdir -p out/{gen,classes,dex}
rm -rf out/build-res
cp -r res out/build-res
python3 - <<'CONFIG'
import json
import os
from pathlib import Path
from urllib.parse import urlsplit
from xml.etree import ElementTree as ET

values = {k: os.environ.get("U1_" + k + "_URL", "").rstrip("/") for k in ("LAN", "TAILNET")}
if not any(values.values()):
    raise SystemExit("Set U1_LAN_URL, U1_TAILNET_URL, or both (see README).")
for key, value in values.items():
    if not value:
        continue
    url = urlsplit(value)
    schemes = ("http", "https") if key == "LAN" else ("https",)
    if url.scheme not in schemes or not url.hostname or url.username or url.password or url.query or url.fragment:
        raise SystemExit("Invalid U1_" + key + "_URL.")
waste = os.environ.get("WASTE_API_URL", "").strip()
if waste:
    u = urlsplit(waste)
    if u.scheme != "https" or not u.hostname or not u.path or u.username or u.password or u.query or u.fragment:
        raise SystemExit("Invalid WASTE_API_URL.")
values["WASTE"] = waste
lan = urlsplit(values["LAN"])
config = Path("out/build-res/xml/network_security.xml")
tree = ET.parse(config)
if lan.scheme == "http":
    tree.find(".//domain").text = lan.hostname
else:
    tree.getroot().remove(tree.find("domain-config"))
tree.write(config, encoding="utf-8")
Path("out/gen/Endpoints.java").write_text(
    "package net.gordpool.u1widget; final class Endpoints {"
    + "".join("static final String " + k + "=" + json.dumps(v) + ";" for k, v in values.items())
    + "}", encoding="utf-8")
CONFIG
"$bt/aapt2" compile --dir out/build-res -o out/res.zip
"$bt/aapt2" link -I "$jar" --manifest AndroidManifest.xml --java out/gen -o out/unsigned.apk out/res.zip
javac -encoding UTF-8 --release 8 -classpath "$jar" -d out/classes src/*.java out/gen/Endpoints.java "$(find out/gen -name R.java -print -quit)"
"$bt/d8" --min-api 26 --lib "$jar" --output out/dex $(find out/classes -name '*.class' -print)
zip -jq out/unsigned.apk out/dex/classes.dex
"$bt/zipalign" -f -p 4 out/unsigned.apk out/aligned.apk
umask 077
if [[ ! -f signing.p12 ]]; then
  openssl rand -hex 24 >signing.pass
  keytool -genkeypair -keystore signing.p12 -storetype PKCS12 -storepass:file signing.pass -alias snapmaker-u1 -dname 'CN=Snapmaker U1 Widget' -keyalg RSA -keysize 3072 -validity 3650 -noprompt
fi
"$bt/apksigner" sign --ks signing.p12 --ks-pass file:signing.pass --ks-key-alias snapmaker-u1 --out out/snapmaker-u1-widget.apk out/aligned.apk
"$bt/apksigner" verify --verbose out/snapmaker-u1-widget.apk
"$bt/aapt2" dump badging out/snapmaker-u1-widget.apk |grep -E '^(package:|sdkVersion:|targetSdkVersion:|launchable-activity:)'
ls -lh out/snapmaker-u1-widget.apk
sha256sum out/snapmaker-u1-widget.apk
