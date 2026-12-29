# Kernel changes

The RG Rotate runs a Linux kernel (Unisoc UMS512 / T618) that ships inside the
Anbernic V1.44 firmware under **GPL-2.0**. Anbernic/Unisoc do not publish the
kernel source for this device, so GBDroid cannot ship a full source tree. What
GBDroid changes is documented here in full, and is reproducible from the stock
`boot.img`.

GBDroid applies **four instruction patches** to the stock `boot_b` image so the
kernel accepts GBDroid's two own modules (touch and panel/RAM) without turning
off any other protection. The ramdisk and the rest of the kernel are unchanged.

Offsets are into the kernel image inside `boot.img` (the tool adds the 4096-byte
header at apply time). Values are little-endian AArch64 instructions.

| Offset (code) | Stock | Patched | Purpose |
|---|---|---|---|
| `0x2d0208` | `c8000190` | `00008052` | `is_module_sig_enforced()` returns 0 (1/2) |
| `0x2d020c` | `00414d39` | `c0035fd6` | `is_module_sig_enforced()` returns 0 (2/2, `ret`) |
| `0x2d0de0` | `29008052` | `09008052` | `set_module_sig_enforced()` neutered |
| `0x22e8350` | `01000000` | `00000000` | module-signature-enforced initial value |

`boot.py` in this folder is the script that applies these patches and re-signs
the image's AVB footer. It runs as part of the GBDroid image build and is not
standalone; it is included here as the authoritative record of the change.

No Magisk, no `su`, no root is added — the patched boot only relaxes kernel
module signing so the two GBDroid modules load.
