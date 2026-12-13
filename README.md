# TJ Measurement v2.0 — experimental visual ground tracking

No GPS, step count, Internet, Wi-Fi, root or ARCore. Uses the rear camera, OpenCV optical flow, gravity alignment and a planar ground model. The initial measured lens-to-ground height supplies metric scale. Horizontal displacement is distinct from vertical height; the latter is estimated by image scale. The phone can move without walking.

## Setup / use
- Set actual lens height in metres using a tape (0.15–2.5 m).
- Aim rear camera straight down, screen upward, over textured flat ground in good light. Wait for LIVE before moving. Keep near level, move slowly and maintain view overlap.
- Distance mode shows net horizontal displacement, right X and forward Y relative to initial orientation. Going back reduces net distance.
- Boundary mode: mark every corner with good tracking, return to start, Finish. Area is computed from the marked polygon, closed by a straight line. A big closure gap makes the result suspect.
- Lost tracking freezes the estimate and marks it invalid; reset rather than guessing missing movement. No resuming through missing frames.
- Copy result/report to retain results. V1's step-based code and stored records are not accessible through V2's new interface.

## Limitations
No guarantee of 1 cm or 100% accuracy. Camera FOV is estimated from reported view angles; actual lens distortion, focus, poor texture, shadows, moving objects, uneven or sloping ground and noisy gravity can cause errors. Vertical-only movement is mathematically excluded in the ideal planar model, but real measurements can still show leakage. Drift accumulates over long distances; not suitable for legal surveys or exact construction. Keep the app foreground. Do not walk while looking only at the screen.

## Build
GitHub Actions: [Android APK](https://github.com/Tammarjan/TJ-measurement-app/actions/workflows/android.yml). Extract the APK from the successful V2 artifact. Debug signing may vary by runner; if Android reports a signing mismatch, copy old records before uninstalling V1. Build requires Internet for dependency download; running the app does not.
