# Snapmaker U1 Android widget

A read-only Android home-screen widget for Snapmaker U1/Moonraker. Shows print progress, ETA, layer and a slicer thumbnail. Version 1.4 colors the progress bar and accents from the thumbnail while preserving warning colors; the optional notification remains native Android.

## Build

Use JDK 17+ and Android SDK platform 35 and Build Tools 35 with `aapt2`, `d8`, `zipalign` and `apksigner`. Also install Python 3, OpenSSL and zip. Set at least one endpoint:

```sh
export JAVA_HOME=/path/to/jdk
export ANDROID_SDK_ROOT=/path/to/android-sdk
export U1_LAN_URL=http://192.168.1.50:7125   # replace with your Moonraker URL
# Optional, if running bridge.py:
# export U1_TAILNET_URL=https://your-private-host.example/u1-widget
bash android/build.sh
```

The output is `android/out/snapmaker-u1-widget.apk`. On first build the script creates a local signing key if one isn't present. Keep the key and password outside Git; reinstalling over an existing APK needs the same signing key. HTTP cleartext is allowed only for the configured LAN host.

## Optional read-only Tailscale bridge

Run `bridge.py` with `MOONRAKER_URL` set to your printer's URL and `TS_OWNER` set to your Tailscale login. Place it behind private Tailscale Serve; only the trusted proxy may reach the backend because it supplies the identity header. Do not expose port 8080 directly or use Funnel. The app expects the private URL with the `/u1-widget` prefix.

Version 1.5 shows configured spool colors. Optionally set `SPOOLMAN_URL` on the bridge for approximate remaining weight. A weight is displayed only for a unique non-archived inventory match by brand, material and exact color, and only if no second slot shares the match. This is not a measurement or RFID binding. Slots without a match show a dash. The bridge never writes to the printer or Spoolman.

## Palette test

```sh
cd android
mkdir -p out/palette-test
javac -d out/palette-test src/ModelPalette.java test/ModelPaletteCheck.java
java -ea -cp out/palette-test net.gordpool.u1widget.ModelPaletteCheck
```

## Waste calendar row (1.6)

The existing printer widget also shows the next date for each bin. Tap the bottom row to set a private HTTPS calendar endpoint (for example `https://your-private-host.example/waste/api/v1/pickups`). You can prefill it locally with the optional `WASTE_API_URL` build variable. No household address or dates are stored in the repository.

Enable native reminders in the calendar settings and grant Android notification permission. The app caches the dates and schedules local reminders around 19:00 Europe/Riga, two days and one day before pickup. Android can delay inexact alarms during battery saving. The last synced schedule is usable offline; turn on Tailscale for updates. Disable browser notifications on that phone if you want to avoid receiving both copies.


## Remaining time from Home Assistant (1.7)

Configure the existing bridge with `HA_URL` (the existing private/local Home Assistant URL),
`HA_TOKEN` (an authorized HA access token kept only in the bridge's private environment),
and `HA_REMAINING_ENTITY` (the verified U1 Card duration sensor, unit minutes). The bridge
uses only a GET to that specific state entity; the token is never returned to the phone.
It rejects unavailable, old or previous-job estimates. The Android widget and its print
notification show the same estimate, rounded to minutes. If HA is unavailable, the
estimate is omitted; progress/layer and other features still work, including direct LAN.
No new services, ports, routing rules, printer writes, or HA restart are required.
