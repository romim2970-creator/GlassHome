# GlassHome TV — Singer ATBR1 (Android TV 9 / API 28)

Lightweight glass home screen launcher built with Kotlin + classic Android Views + RecyclerView.

- Zero Compose, zero ads, zero tracking, zero external cloud requests
- Includes built-in **Local Wi-Fi Wallpaper Sync** (`http://<TV_IP>:8787`) to upload wallpapers straight from your phone over home Wi-Fi (uses `INTERNET` permission strictly for this local LAN server)
- Target APK size: ~2–4 MB (verified < 15 MB in CI)
- Supports 720p & 1080p, D-pad/OK/Back/Home remote only, Bangla & English

## Build APK with GitHub Actions
1. Create a new GitHub repository and upload this project folder.
2. Open the **Actions** tab → **Build GlassHome TV APK** → **Run workflow**.
3. Download `GlassHomeTV-APK` artifact (`GlassHomeTV-release.apk`), copy to a FAT32 USB drive, and install on the TV.

## Grant Permissions via ADB (if TV Settings hides them)
```bash
# Connect to your Singer TV over Wi-Fi (enable ADB Debugging in Developer Options)
adb connect <TV_IP>:5555

# 1. Grant Accessibility Service
adb shell settings put secure enabled_accessibility_services com.glasshome.tv/com.glasshome.tv.HomeGuardAccessibilityService
adb shell settings put secure accessibility_enabled 1

# 2. Grant Overlay (draw over other apps)
adb shell appops set com.glasshome.tv SYSTEM_ALERT_WINDOW allow

# 3. Grant Storage & Unknown Apps install
adb shell pm grant com.glasshome.tv android.permission.READ_EXTERNAL_STORAGE
adb shell pm grant com.glasshome.tv android.permission.WRITE_EXTERNAL_STORAGE
adb shell appops set com.glasshome.tv REQUEST_INSTALL_PACKAGES allow

# 4. Safe cache trim (no root needed)
adb shell pm trim-caches 1G
```

## Safely Finding & Disabling the Stock Launcher (Optional)
**Only do this AFTER testing GlassHome TV thoroughly.**
```bash
# Step 1: Find the stock launcher package name
adb shell cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN

# Step 2: Set GlassHome TV as default home first
adb shell cmd package set-home-activity com.glasshome.tv/.MainActivity

# Step 3 (ONLY after confirming Home button works): Disable stock launcher
# Replace <STOCK_PKG> with the exact package name from Step 1
adb shell pm disable-user --user 0 <STOCK_PKG>

# UNDO / Restore original launcher immediately
adb shell pm enable <STOCK_PKG>
adb shell cmd package set-home-activity <STOCK_PKG>
```
