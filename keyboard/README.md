# Keyboard (HeliBoard fork)

GBDroid ships a modified build of **HeliBoard 4.2**, a privacy-friendly
open-source keyboard under **GPL-3.0** (with parts under Apache-2.0 and
CC-BY-SA-4.0).

- Upstream, unmodified: https://github.com/Helium314/HeliBoard (tag/release 4.2)

GBDroid's change makes the keyboard fully usable with the RG Rotate's physical
controls (D-pad and buttons) instead of touch only. The files in this folder are
those changes:

- `GamepadNavigator.kt` — gamepad/D-pad navigation added to the keyboard UI.
- `aplica.py` — applies the change onto a clean HeliBoard 4.2 checkout.

To reproduce: check out HeliBoard 4.2 from upstream, run `aplica.py` against it,
then build. The rest of the keyboard source is upstream's and is not duplicated
here.
