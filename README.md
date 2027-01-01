# Prayer Times Pro

Android application built with Kotlin and Android Views.

## Build
Requires JDK 17 and Gradle 8.2 or newer.

```bash
gradle --no-daemon :app:assembleDebug
```

The current implementation requests location permission and retrieves daily prayer timings from the AlAdhan API using the Muslim World League calculation method. An internet connection and an available last-known device location are required.

## Important
Prayer calculation conventions differ by country and authority. The calculation method and local offsets should be configurable before treating results as an official local timetable.
