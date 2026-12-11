# Book of Dragons: Controller Companion

A separate NeoForge mod that adds controller (and touch-friendly) support to **Book of Dragons** and
**FAUNA Engine** without editing either jar.

## What it fixes

| Reported problem | Cause | Fix |
| --- | --- | --- |
| Riding a tamed dragon gets no controller input | FAUNA reads `KeyMapping.isDown()` for movement/jump, but Controlify drives `player.input` instead of those mappings | Mirrors the live `player.input` onto the movement mappings for the tick while riding |
| Taming dragon gets no controller input | Same: the rodeo QTE in `RideClientEvents.struggle()` reads the vanilla arrow keys | Same movement mirroring; the QTE now sees the stick |
| Can't get dragon sprint (same button as player sprint) | Dragon sprint is a separate key binding that a controller never presses | While riding, the mod's sprint key follows the player's sprint button/state |
| Can't get off dragon (same button as player sneak) | Dragon dismount is a separate key binding | A rising edge on the player's sneak input injects a dismount key click |
| No scrolling in book | Controlify has no virtual mouse for unknown screens, so the book gets no cursor and no scroll | Registers a Controlify screen processor that enables the virtual mouse for the book |
| Book scrolling is janky: far too fast, and it jumps from top to bottom | Controlify's virtual mouse scrolls by a fraction of a notch every frame, so a held stick sent ~60 events per second; the book treats each event as a whole wheel notch, and Controlify's 0.01 threshold let a resting stick scroll on its own | Funnels the book's scroll through `ScrollSmoother`: one notch per 90 ms, a rate-based dead zone, capped backlog. The physical wheel is passed through untouched |
| Release dragon button not touch-compatible | After the first tap the hover popup is drawn on top of the button, so the second tap lands on the popup | Suppresses that popup during the 3-second "Sure?" confirmation window |
| Flight steering ignores controller look | FAUNA's own `MouseHandler.turnPlayer` mixin snapshots the rider's rotation at HEAD and only forwards the *mouse* delta at RETURN; Controlify turns the player from its own handler, so that look never reaches flight | Reads the rotation change that happens *between* frames (the controller's) at `turnPlayer` HEAD and feeds it to the same entry points FAUNA uses, with FAUNA's own units and dt clamps. It never writes the player's rotation, so it cannot fight FAUNA's revert. A failure pauses for 10 s instead of disabling steering for the session |
| Key-only actions never fire from a controller | Both mods only handle raw keyboard events, and several dragon actions exist *only* as key bindings | Polls their key handlers once per client tick while riding or held - not while walking, because those handlers also drain the click counters of every other ride binding (grab/pet included) |
| Grab/pet, secondary ability, free camera and target lock had no controller button at all | Nothing ever produced a press for `DRAGON_GRAB_KEY`, `DRAGON_SECONDARY_ABILITY_KEY`, `DRAGON_FREE_CAMERA_KEY` or `TARGET_LOCK_KEY` | Registers five Controlify bindings (rebindable in Controlify's controller settings) and mirrors them onto those keys - held ones with `setDown`, click-only ones with a real click |

The mod also maps the dragon's primary ability to the player's attack button (left click / right
trigger).

## Why updates don't break it

* It is its own jar. Book of Dragons and FAUNA Engine are never patched, so replacing their jars
  keeps this mod installed.
* No ASM rewriting and no jar surgery. The only class-level hooks are three small Mixins
  (`MouseHandler`, `BookOfDragonsScreen` scroll, `DragonPageSpread`), each marked `require = 0`
  and the whole config is `"required": false`.
* Controller button registration goes through Controlify's own `ControlifyEntrypoint` service
  (see `META-INF/services`), which runs before Controlify locks its binding registry.
* Only the `MouseHandler` hook touches a class FAUNA also mixes into, and it injects at HEAD
  without writing the rotation, while FAUNA works at HEAD/RETURN around it.
* Everything else is done through public game/mod APIs (`KeyMapping.setDown`, the mods' own key
  handlers and key bindings) and reflection with a fallback.
* If a future Book of Dragons/FAUNA update renames one of the hook points, that piece logs a
  warning and the game keeps running; the rest of the mod keeps working. The original mods still
  behave normally on keyboard/mouse.

## Build

```sh
python3 build.py              # compiles against the installed Prism instance and writes the jar
python3 build.py --install    # also copies it into the instance's mods folder
python3 build.py --instance "My Pack"
```

The script finds Prism (Flatpak or native), its Java 21 JDK, the 1.21.1 NeoForge libraries, and the
Book of Dragons / FAUNA Engine / Controlify jars inside the instance. No Gradle, no network.

## Settings

Two ways to change the same values, stored in `config/bod_controller_companion.json`:

* **In game:** Mods → Book of Dragons: Controller Companion → Config (needs Cloth Config, which the
  pack already ships). Scrolling and flight changes apply on the next tick; the button ids are only
  read at startup, so those need a restart.
  * **Reset to defaults** puts every value back and saves.
  * **Controller input test** shows the controller Controlify currently has, then every button and
    axis it reports, live - held buttons turn green and axes show their value and a bar. The name
    next to each one is the `controlify:button/…` id the bind fields above expect.
  * The screen names the detected controller too, so a missing or wrong pad is visible immediately.
* **By hand:** edit the JSON. It is written with every key on first launch, so nothing has to be
  guessed, and edits on disk are read back within a second while the game runs - no restart. A
  half-written file (editor mid-save) leaves the running settings alone until it parses again.

| Setting | Default | What it does |
| --- | --- | --- |
| `smoothScroll` | `true` | Turns right-stick scrolling into wheel notches. Off is raw Controlify scrolling - very fast |
| `notchIntervalMs` | `90` | Minimum time between notches. Lower = faster. 90 ms is roughly a spun wheel |
| `deadZonePerSecondTenths` | `20` | Scroll speed treated as a resting stick (2.0/s). Raise it if the list creeps |
| `maxBacklogTenths` | `20` | Most scroll that can bank up while a notch is cooling down (2.0 notches) |
| `controllerFlightLook` | `true` | Feed controller look into FAUNA's flight steering |
| `flightStrengthPercent` | `100` | How much of that look reaches the dragon |
| `flightMaxStepDegrees` | `15` | Largest look change accepted in one frame; stops a respawn spinning the dragon |
| `bindGrab` … `bindDragonInventory` | `controlify:button/...` | Defaults used the first time Controlify sets up a controller |

## Requirements

* Minecraft 1.21.1, NeoForge 21.1.x
* Cloth Config (optional; only for the in-game settings screen - the JSON works without it)
* Book of Dragons 1.4.x
* FAUNA Engine 1.3.x
* Controlify 3.x (optional; only needed for the book cursor/scroll part)

## Controls

With Controlify defaults:

* Left stick: ride movement
* Right stick: look / steer
* A (south): jump / boost; in the book it is left click
* Right trigger: primary dragon ability
* Left stick click (sprint): dragon sprint
* Right stick click (sneak): dismount
* Book: left stick moves the cursor, right stick scrolls one notch at a time (like a wheel), West is right click
* Command wheel: cursor picks the card, South picks it
* Grab / pet: B (east) by default; secondary ability, free camera, target lock and dragon inventory:
  M1-M4 by default. All five appear under "Book of Dragons" in Controlify's controller settings and
  can be rebound - the extra paddles exist on handhelds like the ROG Ally, other pads will want to
  reassign them.
* Release dragon: tap Release, then tap it again within 3 seconds (the "Sure?" label); the popup no
  longer covers the button
