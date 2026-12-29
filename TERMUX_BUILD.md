# Building Vesper On-Device via Termux

Vesper is a pure Kotlin + Jetpack Compose Android project with zero proprietary binary dependencies, designed to stay easy to build on-device in Termux.

## 1. Install Required Termux Packages

```bash
pkg update && pkg upgrade -y
pkg install -y openjdk-17 gradle wget unzip git aapt2
```

## 2. Install Android SDK Command-Line Tools

```bash
mkdir -p "$HOME/android-sdk/cmdline-tools"
cd "$HOME/android-sdk/cmdline-tools"
wget https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip commandlinetools-linux-11076708_latest.zip
mv cmdline-tools latest
rm commandlinetools-linux-11076708_latest.zip
```

Add to `~/.bashrc`:

```bash
export ANDROID_SDK_ROOT="$HOME/android-sdk"
export PATH="$ANDROID_SDK_ROOT/cmdline-tools/latest/bin:$ANDROID_SDK_ROOT/platform-tools:$PATH"
```

Reload and install SDK components:

```bash
source ~/.bashrc
yes | sdkmanager --licenses
sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"
```

## 3. Configure AAPT2 Override for ARM64 Termux

Inside `gradle.properties` (on Termux only, do not commit):

```properties
android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2
```

## 4. Build Debug APK

```bash
gradle :app:assembleDebug
```

Output APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`
