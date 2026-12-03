# chroma

chroma turns the whole screen into a colour you dial in yourself: any hue, any saturation,
any value, at any output level from barely lit to full. Where a night light only needs to be
dim and red, chroma is a small adjustable light source — a coloured fill light for a photo or
a video call, a wash of ambience on a wall, a known colour to check a camera or a display
against, or still a night light when you want one.

Built on [gloomy](https://github.com/mority/gloomy); see [Upstream](#upstream) below.

<p>
<img src="screenshots/02-hue-wheel.jpg" width="240">
<img src="screenshots/03-output-wheel.jpg" width="240">
<img src="screenshots/05-presets.jpg" width="240">
</p>

## Controls

The screen is one flat colour. Every control is a gesture on it, and every control stays
hidden until you reach for it.

| Where | Gesture | What it does |
|---|---|---|
| Top fifth of the screen | drag | spins the **hue wheel** in from the top edge |
| Bottom fifth of the screen | drag | spins the **output wheel** in from the bottom edge |
| Middle of the screen | drag left / right | **saturation** — toward grey or toward pure colour |
| Middle of the screen | drag up / down | **value** — the colour's own lightness |
| anywhere | volume up / down | output level, 5% per press, repeats while held |
| middle | double tap | back to the gloomy night light: pure red, 15% output |
| preset row | tap | recall that colour and output level |
| preset row | long press | store the current colour and output level there |

The middle is a two-axis pad: a diagonal drag moves saturation and value together. Drags are
relative, so touching the screen never makes the colour jump — useful when the light is
already lighting something.

While you are adjusting, a readout shows `H / S / V`, the hex of the configured colour, and
the output level. A small ring marks where the colour sits on the pad. Both fade out about
1.6 s after the last interaction, leaving a clean screen.

## Two brightnesses, on purpose

chroma keeps **value** and **output level** separate, because they are different things:

* **Value** (the V in HSV) is a property of the colour. A dark red is still red. It is what
  the middle pad's vertical axis drives.
* **Output level** is how much of that colour actually leaves the screen. It drives the
  backlight *and* scales the colour itself. It is what the bottom wheel and the volume keys
  drive.

Folding them into one control would mean you could not hold a colour and dim it, which is
most of what a light source is for. The readout prints them separately (`V` and `OUT`) so the
difference is visible.

## Brightness range

* **Below the system minimum.** The window backlight goes to 0.01 (0 turns the backlight off
  outright on some devices) and the colour is scaled down to 5% on top of that, so the dimmest
  setting is well under what the brightness slider can reach.
* **Not above the system maximum.** Output 100% is `screenBrightness = 1.0`, the normal system
  maximum. chroma extends the range downward only. Note that Android caps *window* brightness
  outside high brightness mode (0.599 on a Fairphone 5), so in direct sunlight the system
  slider can still go brighter than chroma can.

## Presets

Six slots. Long press stores the current hue, saturation, value **and** output level; tap
recalls all. Slots are written to storage immediately on save.

<p>
<img src="screenshots/06-recall.jpg" width="240">
<img src="screenshots/01-night.jpg" width="240">
<img src="screenshots/04-saturation-value.jpg" width="240">
</p>

## Quick settings tile

A toggleable tile opens chroma straight from the lock screen without unlocking the phone, and
closes it again on a second tap. It shows as active while chroma is on screen.

<img src="screenshots/07-tile.jpg" width="300">

## Others

* Portrait, screen kept on, status and navigation bars hidden while open.
* Edge swipes are left to the system: the gesture area is inset out of the touch surface, so
  swiping out of the app or pulling down notifications does not change the colour.
* Remembers the last colour, output level and all six presets.
* No permissions, no network access, no ads, no tracking.

## Upstream

chroma **integrates and derives from [gloomy](https://github.com/mority/gloomy)** by mority,
MIT licensed. Carried over, with modifications:

New in chroma: the HSV colour model, the two edge wheels, the saturation/value pad, the
readout, the preset slots, and the double-tap return to the upstream night setting.

Full attribution and the upstream licence text are in [NOTICE](NOTICE). chroma itself is MIT
licensed; see [LICENSE](LICENSE).
