# Face Unlock for LineageOS

Unlock an Android phone by looking at it and blinking, on ROMs that have no face unlock of their own. No root, Magisk or Xposed on the running system, and everything stays on the phone.

Built for and tested on **one phone**: a Xiaomi Redmi S2 (ysl) with unofficial LineageOS 22.2 (Android 15). It may work on other Android 15 ROMs where you can write to `/system`.

> **This is a convenience, not strong security.** It uses an ordinary front camera. Someone can hold the phone up to your face, and a video of you could probably unlock it. If that matters to you, use only a PIN.

## How it works

1. When the locked phone's screen turns on, the front camera runs for up to 10 seconds.
2. The app follows your face and waits for a blink while your head stays nearly still.
3. It runs face recognition on the frame where your eyes open again, so the face that blinked and the face that is recognized are the same one.
4. If the face matches, the app renews trust through Android's trust agent API, and the phone unlocks.

Android stays in charge of security:

- The app can only *renew* an unlock you made with your PIN. Android withdraws trust when the screen turns off, and ends the renewal period after its own time limits.
- You need your PIN after a restart, after an app update, and after five scans that see the wrong face.
- Setting up a face needs your PIN. The app never sees or stores it.
- The app has no internet permission. It stores lists of numbers describing your face, not pictures.

It only unlocks the lock screen. Other apps can't use it in place of a fingerprint.

## Test results

Small tests on one phone, with one enrolled person:

| Test | Result |
|---|---|
| Different people wrongly matched, sample photos | 0 of 262 pairs |
| Same person missed, sample photos | 1 of 38 pairs |
| Still photos moved around in software, mistaken for a blink | 0 of 82 runs |
| A real photo held up to the locked phone | Did not unlock (one try) |
| Real lock screen scans | 3 of 4 unlocked |

The limits were tuned on some of this same data, so expect worse results in general use. Video replay, masks, and lookalikes such as twins were not tested.

## Build

You need Linux, JDK 17 or later, `curl`, `unzip`, `zip` and `openssl`. There is no Gradle project. Run these from the project folder:

```sh
mkdir -p deps && cd deps
curl -fLO https://dl.google.com/android/repository/build-tools_r35.0.1_linux.zip
curl -fLO https://dl.google.com/android/repository/platform-35_r02.zip
unzip -q build-tools_r35.0.1_linux.zip && unzip -q platform-35_r02.zip
for a in tensorflow-lite tensorflow-lite-api; do
  curl -fLO https://repo1.maven.org/maven2/org/tensorflow/$a/2.16.1/$a-2.16.1.aar
  unzip -q $a-2.16.1.aar -d $a
done
cd ..

# Face recognition model (47 MB), not included in this repository
curl -fLo assets/facenet_512.tflite https://raw.githubusercontent.com/AxionAOSP/android_packages_apps_AxFaceUnlock/379cde464a3518e8cb26d760a540a0ab228a4306/assets/facenet_512.tflite
echo "f0dede2fdf5fd10248aad1d85393d2d40e3494464440bd8fccb2c957baa430b7  assets/facenet_512.tflite" | sha256sum -c

./build.sh "$PWD/deps/android-15" "$PWD/deps/android-35/android.jar" "$PWD/deps"
```

The result is `files/FaceUnlock.apk`. The first build creates your signing key, `key.jks`, and its password, `key.pass`. **Keep both private and backed up**: you need them to update the app, and `.gitignore` keeps them out of Git.

## Install

> **This changes the system partition and can stop the phone from starting.** Back up your data first and know how to use your recovery. If Android enforces privileged permissions, the phone won't boot when the app is present without its permission file.

Download `face-unlock-v2.3.zip` from [Releases](https://github.com/devolskii/face-unlock/releases) and unzip it, or [build the app](#build) yourself first. The source code alone doesn't include the app.

1. Set a screen lock PIN.
2. In Developer options, turn on **USB debugging** and **Rooted debugging**.
3. Connect the phone, run `./install.sh`, then restart it with `adb reboot`.
4. Unlock with your PIN, open **Face Unlock** and tap **Set up Face Unlock**.
5. Turn both debugging options off again.

`install.sh` adds the app, its permission file, and an `addon.d` script meant to keep them through ROM updates. That script has not been tested with a real update.

To update later, raise `versionCode` in `AndroidManifest.xml`, build, and run `adb install -r files/FaceUnlock.apk`. Then unlock once with your PIN.

To remove it, turn the two debugging options on, run `./uninstall.sh` and restart. If you installed updates with `adb install`, also run `adb uninstall local.faceunlock`.

## If it doesn't unlock

- **After a restart or an update:** unlock once with your PIN.
- **It misses blinks:** hold the phone upright at about 30 cm, keep your head still and blink a little slowly.
- **It says it's blocked:** turn on Face Unlock under Trust agents in the phone's security settings.
- **To see why a scan failed:** run `adb logcat -s FaceUnlock`. Each scan logs counts such as frames without a face and blinks rejected for movement.

The blink limits are at the top of `src/faceunlock/Blink.java`, and the match limit is in `src/faceunlock/Store.java`. Looser limits make it easier to fool: moving photos began to pass when `TURN` reached 0.11.

## Project layout

| Path | What it is |
|---|---|
| `src/faceunlock/Agent.java` | Trust agent: decides when to scan and renews trust |
| `src/faceunlock/ScanService.java` | One lock screen scan |
| `src/faceunlock/Engine.java`, `Models.java`, `Blink.java` | Camera, face models and blink detection |
| `src/faceunlock/MainActivity.java`, `CameraActivity.java` | Settings and camera screens |
| `bench/` | Demo app for the photo-movement test and for viewing screens without a camera (`BENCH=1 ./build.sh ...`) |
| `stubs/` | Compile-time stand-ins for Android's trust agent API |
| `files/` | Permission file and `addon.d` script |

## Credits and licenses

This project is licensed under the [Apache License 2.0](LICENSE). The face models and TensorFlow Lite are separate works with their own terms.

- Detection and recognition code is adapted from [AxFaceUnlock](https://github.com/AxionAOSP/android_packages_apps_AxFaceUnlock) by AxionOS, under Apache-2.0. See `LICENSE-AxFaceUnlock`.
- `blaze_face_short_range.tflite` and `face_landmark.tflite` are face models from Google's [MediaPipe](https://github.com/google-ai-edge/mediapipe).
- `facenet_512.tflite` is the Facenet512 model from [DeepFace](https://github.com/serengil/deepface_models), converted to TensorFlow Lite. All of its weight layers match the original. DeepFace and [facenet](https://github.com/davidsandberg/facenet), which it credits, are both under the MIT license. The model was trained on photos of people collected by others, and the terms for those photos are less clear, so check them yourself before any commercial use.
- [TensorFlow Lite](https://www.tensorflow.org/) is downloaded at build time.

The full notices are in `THIRD_PARTY_NOTICES.txt`. Include that file, `LICENSE` and `LICENSE-AxFaceUnlock` with any APK you share.
