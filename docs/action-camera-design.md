# Action Camera — research and design (draft for approval)

Status: proposal only. No code has been changed.

## Decisions so far (2026-12-04)
- The mode is called **Action**.
- Free mode does **not** get the crosshair.
- Right shoulder by default. Default distance **4.0**, configurable.
- Mounted: plain vanilla third person.
- **Combat, then relax** is the default. You face the crosshair and strafe during combat, then face the way you walk after **5 s** with no clicks. "Combat" means your own clicks only.
- **Scroll-wheel zoom is removed**, from Free mode too. Distance is now only a config setting, with one per mode: `freeCameraDistance` and `actionDistance`. Vanilla third person stays untouched.
- **Free Look is dropped.**
- **Lock-on is dropped.**
- **Cutscenes:** Wynncraft handles most cutscenes itself. Our spectator → first-person override only covers older quests that still use spectator mode. No change is needed for Action mode.
- **Pending:** the distance cap. The proposal is 1.5–6 for both modes, which lowers Free mode's old 12-block maximum.

---

## 1. Camera styles compared

| Style | Games | Where attacks go | Which way the character faces | Fit for Wynncraft |
|---|---|---|---|---|
| Orbit + tab-target | WoW, FFXIV | The selected target | Toward the target when casting, otherwise the movement direction | Poor. Wynncraft has no targets; the server only knows where you look. |
| **Action reticle, over the shoulder** | **GW2 Action Camera, New World, TERA, ESO, BDO** | **The centre crosshair (a ray from the camera)** | **The camera direction** | **Best.** "Look = aim", the same as Wynncraft. |
| Isometric, top-down | Lost Ark, Diablo IV, Path of Exile | The mouse cursor on the ground | Turns toward the cursor for each cast | Poor. Breaks look = aim, and pitch-based spells (Teleport, Totem) stop making sense. |
| Lock-on | Souls-likes, Monster Hunter Focus Camera | The locked target | Pinned to the target, with strafing movement | Risky. The mod would pick the target, which is aim assist under Wynncraft's rules. |
| Auto-follow, cinematic | Genshin, FFXIV Legacy, MH Target Camera | Facing plus soft auto-target | The movement direction; the camera swings behind | Poor for combos. Any automatic camera turn during R-L-R moves the aim between clicks. |

What the existing **Free** mode is: "orbit + face the movement direction" (FFXIV Legacy or Genshin without auto-recentering), with a snap-to-crosshair on click. It is good for exploring. In combat, though, the player is usually *not* facing the aim until they click, and that gap is why we needed the packet-hook workarounds.

Why the action reticle fits best:
- Wynncraft spells, the Mage beam, Archer arrows, Assassin dagger rays and Warrior cones all go where the server thinks you look. A camera where the body *always* faces the crosshair matches that exactly.
- It never turns the camera by itself, so a 3-click combo cannot drift between clicks.
- Wynncraft's rules name **Shoulder Surfing** as an allowed example of "limited player camera perspective displacement", and this is the same style.

Useful details borrowed from other games:
- GW2: "Horizontal position" (shoulder offset) and a "collision sensitivity" setting. The camera turns off automatically in menus and dialogue.
- WoW: swap shoulders by flipping the offset's sign. "Only when moving" recentering is a reasonable idea for exploring, but it must never run during combat.
- Unreal spring arm:
  - the shoulder offset (`SocketOffset`) rotates with the camera;
  - the collision probe shortens the arm;
  - optional **position** lag, capped by a max distance;
  - **never rotation lag while aiming**, because lagging rotation moves the aim.
- Collision in games that handle it well snaps the camera in fast and eases back out slowly.
- New World: a hold-to-free-look key that leaves the character's facing alone.

---

## 2. Recommended mode: **Action** (over-the-shoulder action camera)

### 2.1 The core idea
- The camera sits behind and slightly to one side of the player (right shoulder by default), about 3 blocks back.
- The mouse turns the camera, as in Free mode (EntityMixin cancels `Entity.turn`).
- A crosshair is drawn in the centre of the screen. Vanilla hides it in third person: `Gui.renderCrosshair` checks `CameraType.isFirstPerson()`, which I confirmed in the 1.21.11 bytecode.
- **Every tick the player turns to face whatever is under the crosshair.** This is not only on clicks. It reuses Free mode's `faceCrosshair`: a ray from the camera through the crosshair, then the rotation from the player's **eyes** to the hit point. This corrects the shoulder offset (parallax), so close targets are hit too.
- Movement keys are relative to the camera, so you strafe. W goes where the camera looks, A/D strafe, and S backs up while still facing the crosshair. This is still needed even though the body faces the crosshair: at close range, the eye-to-target angle can differ from the camera angle by a lot.

The big benefit of turning every tick: the server *already* has the right rotation before any click happens. Problems that are hard in Free mode mostly go away in Action mode:
- the macro-thread race;
- Archer's first L click;
- Wynntils features that read `player.getLookAngle()`, such as Hades ping, hovered player, totem direction and the debuff label.

### 2.2 Behaviour per state
| State | Behaviour |
|---|---|
| Exploring | Shoulder camera. After 5 s without clicks (default, configurable), the body faces the movement direction as in Free mode. The first click snaps it back to the crosshair. Turning off "relaxed exploring" means you always face the crosshair. |
| Combat | Same as the default exploring behaviour. The camera never moves by itself: no recentering, no rotation lag, no FOV change. |
| Casting a combo | Nothing special. Each click uses the current aim, exactly like first person. Wynntils macros are covered in 2.4. |
| Mounted | Unavailable. `isAvailable()` is false while riding, so the riding override shows vanilla third person, as in Free mode. Wynncraft disables attacks and spells while mounted anyway. A later option could add a shoulder view on mounts that follows the player's own rotation. |
| Cutscene | Unchanged. Most Wynncraft cutscenes are handled by Wynncraft itself. The existing spectator → first-person override (3000) covers the older quests that still use spectator mode. |
| NPC dialogue / screens | Nothing special is needed. While a screen is open the mouse doesn't turn anything. Wynncraft's dialogue is chat- or overlay-based. |
| Holding the front-view key | Unchanged: the 2000 override wins. |
| Near walls | Collision pulls the camera in at once and eases back out over a short time. The shoulder offset shrinks first when there is a wall to that side. |

### 2.3 Facing control (summary)
- The camera owns its own yaw and pitch. The player's yaw and pitch are always *derived* from the aim point.
- In "Relaxed exploring", the player turns toward the movement direction at a limited speed, which is Free mode's code. The aim path then works exactly as in Free mode: snap on click, then hold for N ticks.
- The "aim point" ray starts level with the player, as it does now, so mobs and blocks between the camera and the player are ignored.
- When nothing is hit, the aim point is 64 blocks out. At that distance the shoulder parallax is under 1°.
- Wanted: a **minimum aim distance**, about 1 block from the eyes along the ray. Without it, sweeping the crosshair across a block right next to you makes the head twitch. This needs in-game testing.

### 2.4 Working with Wynntils macros (the lessons applied)
What Wynntils does (checked in its source):
- **Spell casting (Quick Cast) and Auto Attack** both use the `Wynntils-SpellCaster` worker thread, roughly 100 ms between clicks.
  - Right clicks are `ServerboundUseItemPacket` carrying `player.getYRot()/getXRot()`, read on the worker thread.
  - Left clicks are `player.swing()`. That sends `ServerboundSwingPacket` with no rotation inside it, so the server uses the last rotation it was sent.
- **The Wynntils mount key** sends a use-item packet one tick after switching hotbar slot. Aim doesn't matter for that.
- **Auto-skip cutscenes** sends a swap-hands packet, which has no rotation.
- Wynntils never sets the player's rotation and has no camera mixins.

How the Action mode handles it:
1. **Every tick (client thread):** turn the player to the crosshair aim. Vanilla's `sendPosition` then sends it. So when the worker thread fires, the server normally already has the right rotation, and `player.getYRot()` read on the worker thread is already correct.
2. **The packet hook stays (`ClientCommonPacketListenerMixin`).**
   - Swing and use-item packets from other threads use `crosshairRotation`, which is computed once per tick on the client thread.
   - The hook sends a `Rot` packet only if the rotation differs from the last one sent, then rebuilds the use-item packet.
   - The hook is still needed in Relaxed exploring mode, and for mouse movement within the same tick.
3. **The "known race"** (vanilla's own rotation update landing between our `Rot` packet and the click) becomes harmless. Both updates now come from the *same* aim source, so they agree, and the worst case is an aim one tick old.
4. **Attack and use keys on the client thread:** `beforeHandleKeybinds` aims and sends immediately, then runs `gameRenderer.pick(1f)`, unchanged. This still matters because the mouse can move between the last tick and this click.

### 2.5 Perspective API: what goes in the perspective and what goes in a modifier
How the pipeline works (from the source):

perspective `computeCameraState` → modifiers (global chain, lowest priority first) → switch transition → camera → `afterCameraStateResolved`

Modifiers run for **every** perspective, including first person and other mods' perspectives, unless their `isAvailable()` says no. They also run **after** our collision check.

- **Belongs in the perspective:** orbit angles, shoulder offset, distance and zoom, collision, collision recovery, position smoothing.
  - Collision must be computed *after* the offset and lag. If a modifier moved the camera after collision, it could push the camera into a wall, and that would effectively be seeing through walls.
- **Modifiers:** none are needed in v1. Possible later uses:
  - a FOV-only effect;
  - small screen shake.

  Both are safe because they don't move the camera's position. Each one must check `PerspectiveAPI.isCurrent(...)` in `isAvailable()`.
- **Transition:** it is global, with a 260 ms ease-out by default, and it already smooths the 1st ↔ 3rd person toggle. Leave it alone, because changing it would affect other mods. Smoothing a shoulder swap is done inside the perspective.
- **Orthographic projection:** not for this mode. It removes depth, breaks look = aim, and is marked experimental. A possible isometric "ARPG" mode would be a separate project.
- **Traits:** declare `third_person`, `controllable`, plus a mod-specific trait `nimblerewynnded:crosshair_aim` on both Free and Action. The shared aim code checks the current perspective's trait instead of a hard-coded ID. This is a clean way to say "this perspective needs click aiming".

### 2.6 Code shared with FreeThirdPersonPerspective
Extract from `FreeThirdPersonPerspective`, with no behaviour change:
- **`CrosshairAim`**:
  - stores the last camera position and forward direction (fed from `afterCameraStateResolved`);
  - `computeCrosshairRotation`, `findCrosshairTarget`;
  - the volatile `crosshairRotation`, updated each tick;
  - `aimAndSendRotation`, `applyAim`;
  - the logic of `beforeHandleKeybinds` and `beforePacketSent`.
  - Answers "what is the current aim target / rotation?"
- **`CameraCollision.clearDistance(level, entity, from, direction, max)`**: the 8-ray check, generalised so it can also check from the eyes sideways to the shoulder.
- **Scroll zoom is removed.** That deletes `MouseHandlerMixin`, `freeCameraScrollZoom`, and the zoom state and smoothing. Distance is read straight from the config.
- **`CameraRelativeMovement`**: the "world direction → player-relative move vector" maths from `remapMovement`.
- **A small `DetachedCamera` interface** (`onMouseTurn`, `onInputTick`, `aimsContinuously()`). The mixins call "the current detached camera" instead of `FreeThirdPersonPerspective` directly.

### 2.7 New settings (Gson, `nimblerewynnded.json`), with defaults
`thirdPersonMode`: `VANILLA` (default) | `FREE` | **`ACTION`**

New category "Action Camera":
| JSON key | Default | Range | Meaning |
|---|---|---|---|
| `actionDistance` | 4.0 | 1.5 – 6 (proposed) | Camera distance. The cap is kept low because the rules say "limited" displacement. Free mode's `freeCameraDistance` gets the same range. |
| `actionShoulderOffset` | 0.75 | 0 – 1.5 | Sideways offset in blocks. |
| `actionHeightOffset` | 0.2 | -0.5 – 1.0 | Up/down offset in blocks. |
| `actionShoulder` | `RIGHT` | `LEFT`/`RIGHT` | Which shoulder. The swap key flips it and saves the choice. |
| `actionShowCrosshair` | true | | Draw the crosshair in this mode. |
| `actionRelaxedExploring` | true | | Face the movement direction when not fighting. |
| `actionCombatSeconds` | 5.0 | 0.5 – 30 | Seconds after the last click before relaxed facing starts. |
| `actionTurnSpeed` | 30 | 5 – 180 | Turn speed for relaxed facing (same meaning as Free mode's). |
| `actionSmoothingMs` | 0 | 0 – 200 | Optional position lag half-life. 0 = off. |
| `actionCollisionRecoveryMs` | 150 | 0 – 500 | How slowly the camera moves back out after a wall. |

New key bindings, unbound by default:
- **Swap Shoulder**;
- Free Look: dropped.

### 2.8 Wynncraft rules risks
Source: the official "Game & Forum Rules" forum thread, with clarifications.

**Allowed:** "Limited player camera perspective displacement during gameplay", with the example "Shoulder Surfing, ViveCraft". The mod must not use banned features like "reach increase, aimbot/assist".

**Banned:**
- freecam, X-ray and entity tracers or radar;
- removing blindness or darkness;
- macros that queue or loop through different spells;
- "Not mentioned ≠ legal".

| Idea | Risk | Notes |
|---|---|---|
| Shoulder offset, crosshair, turning to the crosshair hit point | Low | This is what Shoulder Surfing does. We never *pick* a target; the player aims. |
| Camera collision | Required | Must not be possible to turn off. A camera inside a wall is X-ray. |
| Distance cap ~5 blocks | Low | "Limited" isn't defined. **Free mode's existing 12-block max is the bigger risk.** Consider lowering it. |
| Free-look hold | Low–medium | Vanilla distance, collision kept. No explicit ruling. |
| Relaxed exploring | Low | Same as Free mode. |
| Lock-on / target picker | **High** | Picking or tracking a mob for the player is "aimbot/assist". **Not in this plan.** |
| Soft "friction" (slowing the mouse over mobs, as in ESO/New World) | **High** | This is aim assist. Don't do it. |
| Target highlight / marker | Medium–high | Close to tracers/radar if it shows through walls. Don't do it. |
| Any camera outside the darkness / light radius (Nameless Anomaly) | Medium | Collision plus a short distance keeps it about the same as vanilla third person. Don't add anything that brightens or extends vision. |
| Extra click or rotation packets | Low | We only send *rotation* packets before clicks that already exist. We never add, queue or repeat clicks. |

If lock-on is still wanted later: ask Wynncraft staff in writing first.

### 2.9 Other Wynntils interactions to know about
- **Mount key**: its "switch to third person on mount" option calls `options.setCameraType(THIRD_PERSON_BACK)` and restores it later. This needs an in-game test with Perspective API, which may simply override it.
- **Character-selection utilities** cancel the Toggle Perspective key and force first person on the class selection screen. That's fine.
- **Invert Attack Keybinds** (on by default for Archer) swaps the attack and use keys through `KeyMapping.click`. Our "is attack or use pressed" check looks at both keys, so it's unaffected.
- **Fix Crosshair Position** only acts in vanilla first person. Our crosshair in Action mode would be drawn by us, so test both together.

---

## 3. Implementation plan
Each step builds and can be tested in-game by itself.

1. **Remove scroll zoom from Free mode.**
   - Delete `MouseHandlerMixin` and the `freeCameraScrollZoom` setting.
   - Distance comes straight from `freeCameraDistance`, clamped to the new cap.
   - Existing configs with a larger value are pulled down by `sanitize()`.
   - *Test:* scrolling changes the hotbar slot again; the distance setting applies.
2. **Refactor only.** Pull `CrosshairAim`, `CameraCollision`, `CameraRelativeMovement` and the `DetachedCamera` routing out of `FreeThirdPersonPerspective`, and add the `nimblerewynnded:crosshair_aim` trait.
   - *Test:* Free mode feels identical: melee, all four spells by hand, Wynntils Quick Cast, Auto Attack, the mount key.
3. **Action mode, centred.**
   - Add the `ACTION` enum value, config fields, language keys and the Cloth category.
   - Add `ActionThirdPersonPerspective` with no shoulder offset yet: the camera behind the eyes, mouse turns the camera, player faces the aim every tick, camera-relative strafing, riding → unavailable.
   - *Test:* every class's spells by hand and by macro. Mage Teleport distance with pitch; Archer Escape goes backward from the camera; Shaman Totem lands at the crosshair; Assassin dagger and Mage beam at close range.
4. **Crosshair in Action mode only.** A small `Gui` mixin makes vanilla's first-person check inside `renderCrosshair` pass while Action is active. Free mode doesn't get it.
   - Wynntils fires its crosshair event at the start of `renderCrosshair`, before that check, so Hide Crosshair in Cutscenes and the crosshair overlays keep working with no Wynntils hook.
   - Wynntils' powder special bar is drawn with the action bar, not the crosshair, so it already shows in every perspective.
   - *Test:* the crosshair appears in Action only; F1 hides it; Wynntils hides it in cutscenes; the powder bar isn't crowded under it.
5. **Combat, then relax** (default on). Combat lasts `actionCombatSeconds` after your last click, then you face the way you walk, reusing Free mode's movement turning.
   - *Test:* the first click after exploring snaps to the crosshair, by hand and by Wynntils macro.
6. **Shoulder offset and collision.** Done like Shoulder Surfing: one 8-ray check from the eyes along the whole back/side/up offset, so a wall beside you pulls the camera in too. It snaps in and eases out (100 ms half-life). This replaced the planned two-stage check. Steps 4–7 are implemented; the collision recovery time is a constant, not a setting.
   - *Test:* the Nest of the Grootslangs tunnels, standing in a corner, the right shoulder against a wall.
7. **Swap Shoulder key** (unbound), sliding smoothly between sides, with the choice saved.
8. **Aim polish**: minimum aim distance, and checking parallax at close range.
   - Done: blocks (or air) under the crosshair are aimed at no closer than 2 blocks along the crosshair ray; mobs no closer than 1 block, so melee on an adjacent mob still aims at it.
   - Reported in testing, not yet explained: spells land slightly below the crosshair.
   - *Test:* melee against a mob right next to you, aiming past a block edge.
9. **Vertical smoothing** (done, off by default): `actionVerticalSmoothingMs` (0–200 ms half-life). Only the camera's height eases after the eyes, at most 1 block behind, snapping after jumps over 3 blocks (teleports); the pivot never goes into a floor or ceiling. Side-to-side movement and rotation are never smoothed.
10. **Hide the player when the camera is close** (done). The player model isn't drawn while the camera is within 0.8 blocks of the eyes, shown again past 1.0 (`actionHidePlayerWhenClose`, on). A true fade was skipped: on 1.21.11 Shoulder Surfing needs about eight rendering mixins for it.

---

## 4. Open questions
1. Distance range 1.5–6 for both Free and Action?
2. Test Wynntils' "switch to third person on mount" option together with Nimble's riding override (an in-game check during step 2).

---

## Appendix: research notes

### Wynncraft combat (wynncraft.wiki.gg class pages, plus forum testing)
- **Combos:** R-L-R, R-R-R, R-L-L, R-R-L. Archer's are reversed (L-R-L, L-L-L, L-R-R, L-L-R), and the bow attack is a left click.
- **Depends on yaw and pitch:**
  - Mage Teleport: 16 blocks; pitch shortens it.
  - Mage Ice Snake and the wand beam.
  - Archer Arrow Storm, Arrow Bomb, Grappling Hook, and the bow arrow (gravity).
  - Archer Escape: launches *away* from where you face.
  - Warrior Charge (Flying Kick can be dodged by looking up).
  - Assassin Dash and Multihit (horizontal only unless Blade Fury). The dagger is a 3-block ray along the full look vector, against Wynncraft's enlarged mob hitboxes.
  - Shaman Totem: the throw arc follows pitch.
  - Haul: toward the totem you look at.
  - Uproot, Relik: 3 bolts in a fan.
- **Placed at the crosshair:** Mage Meteor (18 blocks, snaps up to 2 blocks to a nearby enemy, done by the server).
- **Self-centred (no aim):** Mage Heal, Warrior War Scream (base), Archer Arrow Shield, Assassin Spin (a 7.2-block cube), Shaman Aura (centred on the totem).
- **Frontal cones:** Warrior Bash, Uppercut, spear attack.
- **Raids and camera needs:**
  - Grootslangs: narrow tunnels and slime parkour.
  - Orphion: a vertical tower, invisible platforms, a restricted-light room.
  - Canyon Colossus: a huge boss over floating platforms.
  - Nameless Anomaly: darkness with a light radius, void holes.
  - → Collision matters, pitch freedom matters, and the camera must not extend vision.
- **Entities:** Wynncraft 2.1 nameplates and labels are `TextDisplay` entities, parsed by Wynntils' `LabelHandler`. Ability visuals are `ItemDisplay` passengers. The focused mob's health comes from a boss bar. Players are v4 UUIDs; NPCs are v2 UUIDs or have a blank scoreboard name. Only relevant if lock-on were ever done.

### Sources
- Wynncraft rules: https://forums.wynncraft.com/threads/game-forum-rules.111874/
- GW2 Action Camera: https://guildwars2.com/en/news/introducing-the-action-camera
- WoW CVars: https://warcraft.wiki.gg/wiki/Console_variables
- FFXIV config: https://na.finalfantasyxiv.com/game_manual/config/
- Unreal spring arm: https://dev.epicgames.com/documentation/en-us/unreal-engine/API/Runtime/Engine/USpringArmComponent
- MH Wilds camera: https://game8.co/games/Monster-Hunter-Wilds/archives/500371
- Elden Ring camera toggle: https://www.neowin.net/news/elden-ring-update-has-a-camera-auto-rotate-toggle-colossal-weapon-buffs-and-more/
- Wynntils: https://github.com/Wynntils/Wynntils (`models/spells/SpellCasterModel`, `utils/mc/MouseUtils`, `models/mount/MountModel`, `handlers/labels/LabelHandler`)
- Note: details for BDO, TERA and some New World items came from memory and reviews, not official docs.
