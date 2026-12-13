# TJ Measurement v1.0

Offline Android walking measurement for rooms and land. No GPS, Internet, mobile network, Wi-Fi, camera or root required. The optional Android step detector uses physical activity recognition; otherwise the accelerometer estimates steps.

## Usage
1. Select straight distance or land/room boundary.
2. Walk a known straight test distance (preferably 10–30 m), tap Calibrate step length, enter actual metres, then reset.
3. Hold the phone flat, with its top pointing in your walking direction.
4. Start at one corner. Walk each straight edge, mark corner, turn, and resume. Compass mode locks the bearing per leg. Manual angle mode works without a compass; use bearings 0 up, 90 right, 180 down, 270 left for a rectangle.
5. Return to the exact starting point, finish and inspect the closure gap. Save a named local record or copy the report.

Metres, feet, km, square metres, square feet, acres, hectares. The app pauses when backgrounded. Area is the shoelace estimate of the vertices with a straight closing line. Large closure gaps, crossing edges, changing step lengths and slopes make results unreliable. Not for legal property surveys or precise construction.

## Build / install
Use the [Android APK workflow](https://github.com/Tammarjan/TJ-measurement-app/actions/workflows/android.yml). Download the artifact from a successful run and extract the APK. Or build locally with JDK 17, Android SDK 35 and Gradle 8.9: `gradle assembleDebug`. Debug signing keys can differ across build runners, requiring uninstall/reinstall; copy records before uninstalling.
