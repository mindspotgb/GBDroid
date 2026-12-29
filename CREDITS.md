# Credits and third-party licenses

GBDroid's own code is licensed under the GNU GPL v3.0 (see `LICENSE`). It also
builds on, bundles or modifies the third-party work listed below. Each item
keeps its own license.

## Companion project

- **GBHome** — the GBDroid launcher, a separate project:
  https://github.com/mindspotgb/GBHome

## Software in the image

- **Linux kernel** (Unisoc UMS512 / T618, from the Anbernic V1.44 firmware) —
  GPL-2.0. GBDroid changes four instructions in the boot image so the kernel
  accepts its two own modules; the change is described and reproducible from the
  stock boot image.
- **HeliBoard** (keyboard) — GPL-3.0, with parts under Apache-2.0 and
  CC-BY-SA-4.0. GBDroid ships a modified build; its source is published.
  Upstream: https://github.com/Helium314/HeliBoard
- **RetroArch 1.22.2** (emulation front end) — GPL-3.0, © the RetroArch and
  libretro teams. The official, unmodified APK, with GBDroid's own settings file
  (`apps/servico/retroarch.cfg`). No cores are included. Source for this version:
  https://github.com/libretro/RetroArch/tree/v1.22.2
- **Fulguris 2.1.3** (web browser) — MPL-2.0. The official, unmodified APK.
  Upstream: https://github.com/Slion/Fulguris

## Tools and components

- **UnisocBypass** (the bootloader-unlock patches for the UMS512) — MIT,
  © TheGammaSqueeze. GBDroid applies these patches to the device's own SPL and
  U-Boot; no third-party binary is redistributed.
- **Android SDK Platform-Tools** (`adb`, `fastboot`) — the Windows installer
  uses Google's platform-tools, under the Android Software Development Kit
  License Agreement.

## Online services

- **GameBeacon catalog** — https://gamebeacon.dev
- **Time zone lookup** — https://www.geojs.io, with https://ipapi.co as a
  fallback.
- **UnisocTools** — when the Unisoc USB driver is missing, the installer
  downloads this package from the GammaOS Next release page by TheGammaSqueeze.
  It is not redistributed here.

## Artwork

- **System icons** (Game Boy, Game Boy Color, NES, Super Nintendo, Master
  System, Mega Drive, Game Gear, Sega CD, Sega 32X, PC Engine, Neo Geo Pocket,
  WonderSwan, Atari 2600, Atari Lynx): KyleBing/retro-game-console-icons,
  CC-BY 4.0. Cropped and resized; the Game Boy Color icon was recolored.
  https://github.com/KyleBing/retro-game-console-icons
- **Other system icons:** gamebeacon.dev

## Not redistributed

The firmware's proprietary parts (Anbernic, Unisoc and, on the Play edition,
the Google apps) belong to their owners and are not covered by the license
above. Device trademarks and artwork belong to their respective owners. Keep
this notice when redistributing.
