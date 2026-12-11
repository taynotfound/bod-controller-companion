![Book of Dragons: Controller Companion](docs/images/banner.png)

# Book of Dragons: Controller Companion

A client add-on for **Book of Dragons** + **FAUNA Engine** on NeoForge 1.21.1 that makes riding,
taming and flying dragons work with a controller through **Controlify**. Built for a handheld
(ROG Ally), works with any gamepad. It does not modify either mod's jar, so updating them keeps it installed.

## Requirements

| | Version tested |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.x |
| Book of Dragons | 1.4.2 |
| FAUNA Engine | 1.3 |
| Controlify | 3.0.1 |
| Cloth Config | any for 1.21.1 |

## Install

Download `bod_controller_companion-<version>.jar` from [Releases](../../releases) and put it in your
instance's `mods` folder, then set the dragon buttons in Controlify (see [Dragon buttons](#dragon-buttons)).

Version 2.0.1 also writes `[BoD flight]` diagnostic lines to `latest.log` (setting `flightDiagnostics`),
used to track down a rare "flight stops responding" report.

A separate NeoForge mod that makes Book of Dragons and FAUNA Engine work with a controller
(Controlify) without editing either jar. Updating BoD / FAUNA keeps it installed.

## Screenshots

![What it does](docs/images/features.png)

![Dragon buttons on a controller](docs/images/controls.png)

| Settings (Mods > this mod > Config) | Controller input test |
| --- | --- |
| ![Flight settings](docs/images/config.png) | ![Controller input test](docs/images/test.png) |

The two screens are renders of the mod's own screens, not in-game captures.

![Nosedive in 1.0 vs 2.0, from FlightSimTest](docs/images/nosedive.png)

## What 2.0 fixes (vs. the 1.0 DeepSeek build, kept in `backup/deepseek-1.0.0`)

| Problem | Cause in 1.0 | 2.0 |
| --- | --- | --- |
| Dragon constantly nosediving | The look bridge counted *any* rotation change as stick input, including FAUNA's own camera sync to the dragon. Dragon dips, camera follows, that was fed back as "pitch down". A 4 deg/s sag became a vertical dive in under 2 s (reproduced in `FlightSimTest`) | Controlify's look call is held back and replayed *inside* `MouseHandler.turnPlayer`, the same window FAUNA reads the mouse from. FAUNA handles the stick with its own mouse code. Only values Controlify produced can steer |
| Flight steering / camera broken, inverted feel | Same feedback loop fighting FAUNA's camera | Same fix. Free camera, climbing and hand-hold lock also go through FAUNA's own branches |
| Dragon stalls / brakes | Player sprint was copied onto the dragon sprint key, which FAUNA uses as the flight **brake**. With Controlify toggle-sprint on, one L3 press held the brake forever | Removed. Controlify's own binding for dragon sprint is used (hold L3 = brake in flight, sprint on ground) |
| Mid-air dismount without confirmation | Extra dismount click injected on sneak on top of Controlify's own dismount button = two clicks, skipping FAUNA's "press again" | Removed. Controlify's dismount binding only |

## What the mod does

* **Look**: while riding a FAUNA creature, the right stick reaches FAUNA exactly like mouse movement
  (flight, climbing, free camera). If `turnPlayer` doesn't run in a frame, the look goes straight to
  FAUNA's steering API instead. Mixins: `ControlifyLookMixin` (redirects Controlify's `player.turn`),
  `MouseTurnMixin` (replays it at vanilla's `player.turn` inside `turnPlayer`, plus a TAIL fallback).
* **Movement keys**: while riding or held, the live stick input is mirrored onto the arrow/jump
  mappings for one tick, because the taming QTE and flight boost read those with `isDown()`.
* **Key polling**: FAUNA and BoD only run their ride-key handlers from raw keyboard events, which a
  controller never sends, so they are polled once per tick while riding.
* **Book**: Controlify cursor + wheel-like right-stick scrolling in the dragon book and command wheel,
  and the Release button popup no longer covers the button (unchanged from 1.0).

## Dragon buttons

These are **Controlify's own bindings**: Controlify > Controller > Controls, "Book of Dragons" section.
Set them once there. The author's setup: inventory = Y/north, primary = LT, secondary = RT, grab = D-pad left,
free camera = X/west (shared with Veinminer), dragon sprint/brake = L3, dismount = R3.
Target lock is unbound, set it there if you want it.

## Settings (`config/bod_controller_companion.json`, or Mods > this mod > Config)

| Setting | Default | |
| --- | --- | --- |
| `controllerFlightLook` | `true` | Route the stick into FAUNA. Off = stick only turns your head |
| `flightStrengthPercent` | `100` | Stick speed while flying/climbing (100 = same as on foot) |
| `invertFlightPitch` | `false` | On = stick up is nose down (plane style) |
| `smoothScroll`, `notchIntervalMs`, `deadZonePerSecondTenths`, `maxBacklogTenths` | | Book scrolling |

## Build and test

```sh
python3 build.py --test            # build + run all tests
python3 build.py --test --install  # install into the Prism instance only if tests pass
```

`build.py` compiles against the jars of a Prism Launcher instance (Java 21 JDK, no Gradle or downloads).

Tests (`test/`, no game launch, no downloads):

* `LookRouterTest`, `MoveMirrorTest`: the routing and key-mirror logic. Compiled without Minecraft on
  the classpath.
* `FlightSimTest`: frame-by-frame model of Controlify look + FAUNA's turnPlayer HEAD/RETURN hook +
  FAUNA's tick camera sync. Reproduces the 1.0 nosedive and checks 2.0: no invented input, stick ==
  mouse, stick up = nose up, camera never fought, fallback path works.
* `ContractTest`: reads the *installed* jars with ASM. Every method/field the mod uses must exist
  with that signature, every mixin target and injection point must exist, and the FAUNA/Controlify
  behaviour the design relies on must still be there. **Run it after updating BoD/FAUNA/Controlify**:
  a failure names exactly what changed.

Not covered by tests: actually playing. That needs an in-game check.

## License

MIT, see [LICENSE](LICENSE). Not affiliated with the Book of Dragons, FAUNA Engine or Controlify teams.
