#!/bin/bash
set -e

echo "============================================="
echo " Skrip Kompilasi TeleDrive Uploader - Debian "
echo "                 Made by rick                "
echo "============================================="

# 1. Instalasi prasyarat (Java, unzip, wget, curl)
echo "📦 Menginstal prasyarat sistem (Java, unzip, wget, curl)..."
if command -v sudo &> /dev/null; then
    sudo apt-get update
    sudo apt-get install -y openjdk-17-jdk-headless unzip wget curl
else
    apt-get update
    apt-get install -y openjdk-17-jdk-headless unzip wget curl
fi

# 2. Persiapan direktori Android SDK
export ANDROID_HOME=$HOME/Android/Sdk
if [ ! -d "$ANDROID_HOME/cmdline-tools/latest/bin" ]; then
    echo "⬇️ Mengunduh Android Command Line Tools..."
    mkdir -p $ANDROID_HOME/cmdline-tools
    cd $ANDROID_HOME/cmdline-tools
    wget -q https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -O cmdline-tools.zip
    unzip -q cmdline-tools.zip
    rm cmdline-tools.zip
    mv cmdline-tools latest
    cd - > /dev/null
fi

export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin

# 3. Menyetujui lisensi SDK
echo "📝 Menerima semua lisensi Android SDK..."
yes | sdkmanager --licenses > /dev/null 2>&1

# 4. Instalasi Gradle 8.7 (Standalone, untuk menghindari error wrapper)
# Note: AGP 8.x biasanya menggunakan Gradle 8.7, dan kita akan mem-bypass gradlew
echo "⬇️ Mengunduh dan menyiapkan Gradle secara mandiri..."
GRADLE_VERSION="9.3.1"
GRADLE_DIR=$HOME/gradle-$GRADLE_VERSION
if [ ! -d "$GRADLE_DIR" ]; then
    wget -q https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip -O gradle.zip
    unzip -q gradle.zip -d $HOME
    rm gradle.zip
fi
export PATH=$PATH:$GRADLE_DIR/bin

echo "🚀 Memulai proses kompilasi..."
echo "⏳ Gradle akan mengunduh Android NDK, CMake, dan SDK secara otomatis (mungkin butuh waktu)..."

# Jalankan gradle standalone (tanpa wrapper) untuk meminimalisir error corrupted jar
gradle assembleRelease

echo "============================================="
if [ -f "app/build/outputs/apk/debug/app-debug.apk" ]; then
    echo "✅ Kompilasi Berhasil!"
    echo "📦 File APK kamu siap dan berada di direktori berikut:"
    echo "   app/build/outputs/apk/debug/app-debug.apk"
else
    echo "❌ Kompilasi sepertinya gagal. File APK tidak ditemukan."
fi
echo "============================================="
