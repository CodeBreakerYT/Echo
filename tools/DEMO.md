# EchoSoul demo walkthrough (emulator only)

Files are already on the `Echo_Test` emulator in `/sdcard/Download/EchoSoul_Demo/`. To re-push them:

```bash
adb -s emulator-5556 push songs/. /sdcard/Download/EchoSoul_Demo/
adb -s emulator-5556 push videos/. /sdcard/Download/EchoSoul_Demo/
```

1. Open EchoSoul. The calm ambient loop plays on its own (not counted as a listen).
2. **Music** panel → *Import audio* → menu → *Downloads* → `EchoSoul_Demo` → long-press and select the songs → Select.
3. Tap a song and let it play for a while, skip to another, pause. Each play/pause is one logged listening session.
4. **Memory** panel → *Listening history*: total time, today, sessions, tracks, 7-day chart, most-listened track, recent listens, per-track plays and time.
5. **Music** panel → *Extract song from a video* → pick `Concert Choir - Haydn Nelson Mass Credo.mp4`. The audio is decoded on-device to a WAV and added as a track ("… (from video)"). Play it and it is tracked like any other song.

Only audio played inside EchoSoul is tracked. Licences: see `ATTRIBUTION.md`.
