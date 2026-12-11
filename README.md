# Well Helper (v3: no screen sharing)

Steers the bucket in Wishing Well: dodges rocks, grabs gems. Just for fun. Needs Android 11+.

## Build
Push this folder to `main` on GitHub. Actions builds the APK (Artifacts, or Releases -> "Latest APK").

## Use
1. Install the APK. Android 13+: App info -> Well Helper -> menu -> "Allow restricted settings".
2. Open Well Helper -> "1. Enable accessibility service" -> turn it on.
3. Turn "2. Bot armed" on, open Wishing Well, tap "Tap to drop".
   A small BOT button shows only inside the game (tap = pause/resume).
   "Bot armed" off = button gone everywhere.

## Tuning
- Controller.kt: BUCKET_HALF, CLEAR_PAD (more room around rocks), BUCKET_SPEED, MOVE_COST
- BotService.kt: SEG_MS
