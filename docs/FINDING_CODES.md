# Finding the IR codes for your device

Every remote button sends a code: a short pattern of infrared flashes. The phone needs the right code for each button. A phone cannot learn codes from your existing remote, because its IR blaster can only send. So the codes come from a code library or from typing them in.

## The easiest source: Flipper-IRDB

[Flipper-IRDB](https://github.com/logickworkshop/Flipper-IRDB) is a free community library of IR codes in the Flipper Zero `.ir` format, which this app reads directly. It is sorted by device type, then brand, for example `TVs`, `Projectors` and `ACs`.

To get a file onto your phone:

1. Open the library on your phone's browser and go into the folder for your device type and brand.
2. Open the `.ir` file closest to your model.
3. Tap the **Download raw file** button (a downward arrow near the top right of the file view).
4. In the app, tap **Add a device from a .ir code file** and choose the downloaded file.

If the first file does not work, try another one for the same brand. Makers reuse code sets across many models, so a file for a different model of the same brand often works.

## Other formats the app accepts

You can paste any of these into **Type a code**:

| Format | Example | Where you see it |
|---|---|---|
| Protocol, address, command | `NEC 0x04 0x08` | Code lists, forums, device manuals |
| Pronto hex | `0000 006D 0022 0002 0157 00AC ...` | Older remote-control sites and universal-remote software |
| Raw timings | `RAW 38000 9000 4500 560 1690 ...` | Frequency in Hz, then on/off times in microseconds |
| Flipper block | lines with `type:`, `protocol:`, `address:`, `command:` | A single button copied from a `.ir` file |

Supported protocols: NEC, NECext, Samsung32, SIRC, SIRC15, SIRC20, RC5, RC5X and RC6. Numbers can be written as `0x` hex (`0x1F`), with an `h` suffix (`1Fh`) or as plain decimal (`31`).

Some `.ir` files use protocols the app does not support yet, such as Kaseikyo (used by some Panasonic devices) or RCA. The app skips those buttons and names the protocol. Raw-timing versions of the same buttons, if the file has them, still work.

## Sharing codes that work

Once a device works, open its page and tap **Share these buttons as a .ir file**. Other people with the same device can import that file. You can also contribute it to Flipper-IRDB so everyone can find it.
