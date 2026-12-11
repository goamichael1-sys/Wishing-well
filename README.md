# Well Helper

Auto-steers the bucket in Wishing Well: dodges rocks, grabs everything else. For fun only.

## Build (GitHub)
1. Create a repo, push this folder to `main`.
2. Actions tab -> "Build APK" runs automatically. Download the APK from the run's Artifacts,
   or from Releases -> "Latest APK".

## Install and use
1. Install the APK (allow "install unknown apps").
2. Android 13+: App info -> Well Helper -> menu (...) -> "Allow restricted settings".
3. Open Well Helper -> "1. Enable accessibility service" -> turn on Well Helper.
4. "2. Start screen capture" -> allow.
5. Switch "Auto-steer" ON (or use the floating BOT button), open the game, tap "Tap to drop".

## Tuning (if steering feels off)
- `Controller.kt`: LOOK_ROCK, LOOK_GEM, MOVE_COST, DEADZONE
- `CaptureService.kt`: SWIPE_GAIN (raise if the bucket under-moves, lower if it overshoots)
