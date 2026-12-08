# AirRadius

AirRadius is an Android app for viewing a map, drawing custom geographical zones, and eventually monitoring aircraft in relation to those zones.

## Current milestone: v0.1 foundation

- Native Android app written in Kotlin.
- MapLibre Native for Android with OpenFreeMap's Liberty style.
- Domain-level geographic points and polygon validation kept independent of the map SDK.
- Minimum Android version: Android 6.0 (API 23).
- Package name: `com.airradius.app`.

## Build

The Gradle project is being scaffolded. The Gradle Wrapper will be added before the first automated APK build.

## Map data and attribution

The app currently uses the OpenFreeMap Liberty style. Map tiles and style data are provided by OpenFreeMap and its upstream data sources. Keep the provider configuration centralised so it can be changed later. Display the required map attribution in the app before public release.

## Project principles

- Keep geographic calculations independent from MapLibre.
- Store coordinates internally as latitude/longitude; convert explicitly at the map/GeoJSON boundary.
- Validate polygons before saving or using them.
- Never commit signing keys, passwords, or local machine configuration.
