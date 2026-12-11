# Wishing Well Helper (Android APK Project)

An Android overlay + vision steering helper built with Kotlin, `MediaProjection`, and `AccessibilityService`, configured to compile into an `.apk` automatically via **GitHub Actions**.

## How to Build the APK on GitHub
1. Create a new repository on GitHub and push all files in this folder (`main` branch).
2. Open the **Actions** tab in your GitHub repository.
3. Run the **Build Android APK** workflow (or wait for the automatic push build to finish).
4. Download `app-debug.apk` from **Workflow Artifacts** and install it on your Android device.

## How to Use on Your Phone
1. Open **Well Helper** and tap **Grant Overlay Permission** (`Display over other apps`).
2. Tap **Open Accessibility Settings**, find **Well Helper**, and toggle it **ON**.
3. Tap **Start Floating Helper** and approve screen capture.
4. Switch to **Wishing Well**, drag the floating pill wherever convenient, and tap **START**.
