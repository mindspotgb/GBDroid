<p align="center">
  <img src="docs/banner.png" alt="GBDroid" width="100%">
</p>

<p align="center">
  <b>Turn your Anbernic RG Rotate into a real game console.</b><br>
  Light Android, made for the buttons, with Google Play included.
</p>

<p align="center">
  <a href="https://mindspotgb.github.io/GBDroid/"><b>Install in your browser</b></a> ·
  <a href="#install">How to install</a> ·
  <a href="#whats-inside">What's inside</a> ·
  <a href="#retroarch-shortcuts">RetroArch shortcuts</a> ·
  <a href="https://github.com/mindspotgb/GBHome">GBHome</a>
</p>

<p align="center">
  <img src="docs/rotate-gbhome.png" alt="GBDroid running on the RG Rotate" width="380">
</p>

<p align="center">
  <a href="https://github.com/mindspotgb/GBDroid/raw/main/docs/promo-16x9.mp4"><img src="docs/promo-poster.png" alt="Watch the GBDroid demo" width="100%"></a>
</p>

![Less system, more play: 4.71 GB on the original, 1.82 GB on GBDroid; 204 packages against 99; 24 background services turned off; about 1,550 leftover files removed](docs/compare-size.png)

![Fast to flip, ready to play: quick flip delay 800 ms on the original, 180 ms on GBDroid; 2% battery in 9 hours of standby; three performance profiles; 71 seconds to write the system](docs/compare-performance.png)

## What's inside

![Made for playing: GBHome, game menu, RetroArch, GameBeacon, easy setup, Google Play Store, smart sleep and system sounds](docs/compare-features.png)

## RetroArch shortcuts

Hold **Back** (center button) as the hotkey:

| Shortcut | Action |
|---|---|
| **Back + X** *(or Start + Select)* | Open / close RetroArch menu |
| **Back + R1** | Save state |
| **Back + L1** | Load state |
| **Back + R2** | Toggle fast-forward (4×) |
| **Back + L2** | Toggle slow motion |
| **Back + A** | Screenshot |
| **Back + B** | Quit RetroArch |
| **Back + Y** | Toggle FPS counter |
| **Back + D-Pad Up** | Previous shader |
| **Back + D-Pad Down** | Next shader |
| **Back + D-Pad Right** | Toggle shaders on / off |

Auto-save and auto-load state are enabled by default.

## Install

You need an RG Rotate with firmware V1.44 and a USB cable. You can install from a
Windows PC **or from an Android phone** (Chrome or Edge) — no app to download.

**The first install erases everything on the Rotate. Back up your data first.**

### From your browser (recommended)

1. On the Rotate, turn on **USB debugging** (Settings › About › tap *Build number*
   7 times, then System › Developer options › USB debugging).
2. Connect the Rotate by USB and open **[the installer page](https://mindspotgb.github.io/GBDroid/)**.
3. Click **Connect the Rotate**, allow the prompt on the device, choose **Update**
   or **New installation**, pick the GBDroid file, and wait. It does the rest.

When it asks for the file, pick the latest `GBDroid-*.zip` from
[Releases](../../releases/latest).

### Troubleshooting

- **Restarts right at the start (`vbmeta_b`)**: Click **Install (compatibility mode)** on the error screen (~20 min).
- **Stuck on the GBDroid logo in fastboot mode after installing**: Connect to the installer → pick **fastboot gadget** → click **Already installed and stuck in fastboot? Start GBDroid**.
- **Won't turn off to enter update mode**: Unplug USB, hold **Power + Back + Volume −** until the screen goes black, wait 5 s, then hold **Back** while plugging in.
- **Not detected on Windows**: Update mode (black screen) needs the **Unisoc serial driver (`sprdvcom`)**; fastboot mode needs the **Google USB Driver** (both linked inside the installer).

## Update

**On the Rotate:** open **GBDroid Settings › System update**. It downloads the new
version over Wi-Fi and installs it while you use the device, pausing during games.
Restart when it is ready.

**From a PC or phone:** open **[the installer page](https://mindspotgb.github.io/GBDroid/)**,
connect the Rotate, and choose **Update** (keeps your data) or **New installation**.

An update keeps your games, saves and settings. A new installation erases
everything.

## Source and credits

The code is in [`apps/`](apps), [`installer/`](installer), [`docs/`](docs) (the
browser installer), [`kernel/`](kernel) and [`keyboard/`](keyboard), under the [GPL-3.0](LICENSE). GBDroid builds on the
work of many projects: see [CREDITS.md](CREDITS.md).

GBDroid is an independent project, not affiliated with Anbernic.
