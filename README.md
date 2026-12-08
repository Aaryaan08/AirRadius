# AirRadius

AirRadius is an Android app for viewing a map, drawing custom geographical zones, and eventually monitoring aircraft in relation to those zones.

## Current milestone: v0.1 foundation

- Native Android app written in Kotlin.
- MapLibre Native for Android (`13.8.0`, OpenGL ES backend for broad device compatibility).
- OpenFreeMap Liberty style for the initial map.
- Domain-level geographic points and polygon validation kept independent of the map SDK.
- Versioned JSON storage in the app's private files directory.
- Minimum Android version: Android 6.0 (API 23).
- Package name: `com.airradius.app`.

## Build locally

Use JDK 17 and the committed Gradle Wrapper:

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at:

`app/build/outputs/apk/debug/app-debug.apk`

## Automated build

GitHub Actions runs unit tests and builds a debug APK on pushes to `main`, pull requests targeting `main`, or manual workflow dispatch. The APK is uploaded as a workflow artifact.

## Map data and attribution

The app currently uses the OpenFreeMap Liberty style. Map tiles and style data are provided by OpenFreeMap and its upstream data sources. Keep the provider configuration centralised so it can be changed later. Display the required map attribution in the app before public release.

## Project principles

- Keep geographic calculations independent from MapLibre.
- Store coordinates internally as latitude/longitude; convert explicitly at the map/GeoJSON boundary.
- Validate polygons before saving or using them.
- Never commit signing keys, passwords, or local machine configuration.

## Not implemented yet

- Drawing and editing zones on the map.
- Saving and reloading zones through the UI.
- Aircraft data integration.
- Zone-entry alerts and background monitoring.
- Persistent release/debug signing configuration for repeat APK upgrades.
