![EchoSoul](docs/cover.png)

# EchoSoul (Echo project)

Interactive 3D music room for Android: an anime companion (pink-haired **Unagirl**) lives in a
Filament-rendered room, dances to music played in the app (live FFT analysis), reacts while you record,
and keeps a Room-backed library of listening history and recordings. Fully offline, no ARCore, no cloud.

## Run
1. Open this folder in Android Studio, let Gradle sync (AGP 9.3, Kotlin 2.2, SceneView 4.18, Media3 1.8, Room 2.8).
2. Create/use an emulator (Pixel 6a API 36+). **Set Graphics to "Hardware" (host GPU).** The software
   renderer (SwiftShader) limits vertex uniforms to 256 and cannot compile the skinned character shaders.
3. Run the `app` configuration.

## Use
- **Import music:** Music tab (or Room mini-player) -> *Import audio* -> pick files (system file picker).
- **Play:** tap a track; speakers/turntable in the room also toggle playback. Only audio played in EchoSoul is tracked.
- **Record:** Record tab -> mic button (grants RECORD_AUDIO on first use) -> pause/resume/stop. Emulator: Extended
  controls (...) -> Microphone -> enable "Virtual microphone uses host audio input" to hear real input.
- **Library:** history (plays, listened time, last played) and recordings (rename, tags, notes, delete, play), with search, sort, date filter.
- **Profile:** animation intensity, idle animation, music reactions, room theme, custom character.

## Storage
- Recordings: `<app files>/recordings/rec_<timestamp>.wav` (app-private, 16-bit mono 44.1 kHz).
- Imported music is referenced by persisted SAF URIs (not copied). Metadata: Room DB `echo.db`; settings: DataStore.

## Character asset
- Source: `tools/vrm_to_glb.py` (converter) (VRM 0.x, pink hair), copied from `X G.I.R.L.S/assets`.
- App asset: `app/src/main/assets/models/character.glb`, produced by `tools/vrm_to_glb.py`
  (`python vrm_to_glb.py Unagirl.vrm character.glb`): fixes escaped mime types so textures load, swaps
  `KHR_materials_unlit` for lit PBR, and lowers the arms out of the T-pose. The VRM has no animations, so motion is procedural
  (see `scene/RoomScene.kt`: idle breathing/sway, beat bounce, recording lean, tap reaction).

## Replace the character
- Quick: Profile -> *Choose model (.glb)*, pick a Blender GLB export (+Z forward, meters, feet at origin).
- Permanent: overwrite `app/src/main/assets/models/character.glb` (bundled model is rotated 180 degrees because VRM 0.x faces -Z;
  change `yaw` in `RoomScene.kt` if yours faces +Z). If it is a VRM, run it through `vrm_to_glb.py` first.

## Known limitations
- Needs hardware GPU emulation (see above); skinned alpha-masked materials fail on SwiftShader.
- Toon (MToon) shading is approximated with PBR; no facial blendshapes/blinking (VRM expressions are not driven).
- Emulator microphone is silent unless host audio input is enabled, so the live waveform is flat by default.
- Screen-reader/long-form QA not done; Library/Record screens tested on a 1080x2400 emulator only.


## Repo layout
- `app/` Android app (Kotlin, Compose, SceneView, Media3, Room)
- `blender/Enemies.blend` source of the Shroomper companion (glass-pink body, headphones, listening animation)
- `tools/` asset scripts (`make_ambient.py` generates the calm loop, `vrm_to_glb.py` converts VRM models) and the demo script
- `docs/` cover and screenshots
