# BioShock 2 Remastered Fork Changelog (`bioshock2-nx-shadercache`)

Fork of [igawa6/peanuts-native](https://github.com/igawa6/peanuts-native) (base `0.2.3`, commit `a6bf0d89`) for BioShock 2 Remastered (`01002620102C6000`), installed side-by-side as `dev.nxnative.android.peanutsbs2` ("Peanuts Native BS2").

## App Releases

### `v0.2.3-bs2.2` (2026-12-31, `versionCode = 2`)
- **FPS touch mode** (opt-in, **default OFF** so the existing overlay is untouched unless enabled):
  - Toggle switch **"FPS touch mode"** directly under the existing overlay settings in both the in-game Controls panel (`SidePanel`) and Settings / Game settings › On-screen controller (`TouchPage`).
  - When ON, hides both on-screen joysticks while keeping all buttons visible and fully customizable in the layout editor.
  - **Left half (open space)**: floating/relative drag mapped to the left stick (finger-down point = center; up = forward, down = back, left/right = strafe; analog with radial dead zone and comfortable full-deflection radius).
  - **Right half (open space)**: FPS-style touch look mapped to the right stick (per-frame drag deltas with response curve, decaying exponentially to exact 0 when stopped or lifted for zero drift).
  - **Look sensitivity** integer slider `1–10` (default `5`) and **Invert Y (FPS look)** toggle (default OFF), persisted globally and per-game.
  - Multi-touch safe: move + look + buttons work simultaneously via independent pointer IDs; touches starting on a button/D-pad always go to the button.
- **Save free-space fix** (`engine/host/hle_fs.c`):
  - `nn::fs::GetSaveDataSize` now reports a `16 MiB` journal instead of `256 MiB` (matching `GetFreeSpaceSize`'s `256 MiB`). BioShock 2 Remastered (`main+0xc7d5d4`) computes `available = free - journal`, which previously evaluated to `0` ("no room in application data") and now reports `240 MiB`.

### `v0.2.3-bs2.1` (2026-12-31, `versionCode = 1`, commit `af1720e3` / local `85946550`)
- Added streaming chunked-zlib `.nx` DNBC shader cache reader (`packer/formats/ssr_nxsc.py`, registered in `packer/shader_readers.py`) and `shaders.nx-dnbc` feature flag in `crates/android-pack-jni/src/lib.rs` so BioShock 2 Remastered's `startupshadercache.nx` and `shadercache.nx` extract all 20,376 shaders / 2,095 pairs.

## Build Kit Versions (`01002620102C6000`, local unsigned `.pnk`)
- **`0.1.0`**: Initial provisional profile from survey (empty shader tables).
- **`0.1.1`**: Added shader tables from `ssr_nxsc` (20,376 shaders, 2,095 pairs).
- **`0.1.2`**: Set `mem_used = 0x4800000` (72 MiB) so `SetHeapSize` passes the 3285 MiB Switch application pool check in `nninitStartup`.
- *(No `0.1.3` kit required for the save-space issue — the fix lives in the host's `GetSaveDataSize` journal value in `v0.2.3-bs2.2`.)*
