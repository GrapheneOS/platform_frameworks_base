# GraphiumOS Dynamic Island

A themed pill at the top of the screen that shows what is going on: calls, media, timers and
alarms, charging, camera/microphone/location use, screen recording and ongoing notifications.
Code: `packages/SystemUI/src/com/android/systemui/dynamicisland/`.

## Settings

All in `Settings.Secure` (`ExtSettings.DYNAMIC_ISLAND_*`), written only by Settings:

| Key | Default | Meaning |
|-----|---------|---------|
| `dynamic_island_enabled` | on | master switch |
| `dynamic_island_calls` | on | ongoing call |
| `dynamic_island_media` | on | playing media |
| `dynamic_island_timer_alarm` | on | timers, stopwatch, alarms |
| `dynamic_island_charging` | on | charger plugged in |
| `dynamic_island_privacy_recording` | on | camera, microphone, location, screen recording |
| `dynamic_island_notifications` | on | promoted ongoing notifications (navigation) |

Settings > Graphium > Dynamic Island has the switches. They are part of the Graphium backup.

## How it looks

The island lives in the status bar: it is exactly as tall as the status bar and only as wide as its
content. It grows out of a dot in the middle, in height and width together, into a small pill
(icon, title, timer). New activities show their details for a moment (the subtitle too, so a wider
pill), then it goes back to the small pill. A tap shows the details and the buttons (still the
same height, only wider); a second tap, a swipe up or 8 seconds of nothing closes it; a long press
opens the app. When it goes away it shrinks back into the middle the same way.
A camera cutout in the middle of the top edge gets room inside the pill: title on one side of the
camera, timer on the other.

## Appearance (Settings > Graphium > Dynamic Island)

All in `Settings.Secure`, written only by Settings, followed live (also after a rotation):

| Key | Default | Range | Meaning |
|-----|---------|-------|---------|
| `dynamic_island_animation` | 70 | 0-100 | 0 calm and soft, 100 quick and very bouncy |
| `dynamic_island_width` | 100 | 70-140 | percent of the normal width |
| `dynamic_island_height` | 100 | 80-140 | percent of the status bar height |
| `dynamic_island_offset_x` | 0 | -30..30 | percent of the screen width from the middle |
| `dynamic_island_offset_y` | 0 | 0-48 | dp down from the top |

"Preview" in Settings shows a sample and then a second one, so the drop shows too; "Reset appearance"
puts the defaults back. Every opened card has the same size (as tall as a notification), whatever it
shows.

When something new is added while the island is showing, a small drop (a circle a bit smaller than
the pill, with the icon of the new thing) comes out of the island on the right, bouncing, and goes
back into it after about 3 seconds.

## How it works

- `IslandSource` implementations (`data/source/`) each publish a list of `IslandContent`.
- `DynamicIslandInteractor` merges them (master and per-source switches, priority), and turns that
  into `IslandUiState` with a level: compact, peek (details) or full (details and buttons). It hides
  the island while the screen is off and keeps notification content off a locked lock screen.
- `DynamicIslandWindowController` adds a small overlay window, as wide as the screen and as tall as
  the status bar, while there is something to show; only the island itself takes touches.
- `DynamicIslandChipFilter` removes the status bar chips for what the island shows, so nothing
  appears twice (calls, screen recording, timers, ongoing notifications). Other chips stay.
- The privacy indicator dot is not touched by any of this.

## Testing on the emulator

On a debuggable build (the real switch can only be written by Settings):

    adb shell cmd statusbar island demo calls|media|timer|charging|privacy|notifications
    adb shell cmd statusbar island expand | collapse | hide <type> | clear | off
    adb shell cmd statusbar island appearance <animation> <width%> <height%> <x%> <ydp>   (no arguments resets)

`script/island-test.sh` runs through all of them and saves screenshots. To see the cutout layout:
`adb shell cmd overlay enable com.android.internal.display.cutout.emulation.hole`.

## Not done yet

- Real-device check on `frankel`.
- Several sources at once only show as "+N" in the compact pill.
- Stop-recording and answer/end-call actions.
