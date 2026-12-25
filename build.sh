#!/bin/sh
# usage: [BENCH=1] build.sh BUILD_TOOLS_DIR ANDROID_JAR AAR_DIR   (AAR_DIR: unpacked tensorflow-lite and tensorflow-lite-api 2.16.1)
set -e
umask 077
cd "$(dirname "$0")"; BT=$1 AJ=$2 A=$3 O=out$BENCH
rm -rf $O; mkdir -p $O/stubs $O/cls $O/apk/lib/arm64-v8a
J="$A/tensorflow-lite/classes.jar:$A/tensorflow-lite-api/classes.jar"; OUT=files/FaceUnlock.apk; SRC=; cp AndroidManifest.xml $O/
if [ -n "$BENCH" ]; then OUT=$O.apk; SRC="bench/BenchActivity.java bench/DemoActivity.java"; cp bench/AndroidManifest.xml $O/; fi
"$BT/aapt2" compile --dir res -o $O/res.zip
"$BT/aapt2" link -o $O/base.apk -I "$AJ" --manifest $O/AndroidManifest.xml -A assets -0 tflite --java $O/gen --custom-package local.faceunlock $O/res.zip
javac -nowarn -source 17 -target 17 -cp "$AJ" -d $O/stubs $(find stubs -name '*.java')
javac -nowarn -source 17 -target 17 -cp "$O/stubs:$AJ:$J" -d $O/cls src/faceunlock/*.java $O/gen/local/faceunlock/R.java $SRC
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 35 --lib "$AJ" --classpath $O/stubs --output $O/apk $(find $O/cls -name '*.class') "$A/tensorflow-lite/classes.jar" "$A/tensorflow-lite-api/classes.jar"
cp "$A/tensorflow-lite/jni/arm64-v8a/"*.so $O/apk/lib/arm64-v8a/
(cd $O/apk && zip -qr ../base.apk classes.dex && zip -qr0 ../base.apk lib)
"$BT/zipalign" -f -P 16 4 $O/base.apk $O/aligned.apk
[ -f key.pass ] || { openssl rand -hex 24 > key.pass; keytool -genkeypair -keystore key.jks -storepass "$(cat key.pass)" -alias k -keyalg RSA -keysize 3072 -validity 10000 -dname CN=faceunlock; }
java -jar "$BT/lib/apksigner.jar" sign --ks key.jks --ks-pass file:key.pass --out $OUT $O/aligned.apk
rm -rf $O; ls -l $OUT
