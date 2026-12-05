# Nimble ReWynnded

![NimbleReWynndedBanner](https://github.com/user-attachments/assets/4a9b2df8-17ce-4775-9976-2f2a0a54b2f8)

Wynncraft-specific camera utilities, inspired by the mod Nimble. Fixes weird third-person bugs during Wynncraft cutscenes and adds many features from the famous [Nimble](https://modrinth.com/mod/nimble) mod by Snownee. Still early in development, and made for my modpack [World of Wynncraft](https://modrinth.com/modpack/world-of-wynncraft)

## What's Up
- Automatically switches to third-person view when mounting horses, boats, or minecarts
- Switches back to your original perspective when dismounting
- The third-person front view now requires holding Left Alt
- Fixes third person view bugs during Wynncraft cutscenes and death animations
- Optional free third person view: the camera orbits you freely and you run in the direction you move. Attacking or casting (including Wynntils spell macros) turns you towards the crosshair so spells go where you aim, the camera stops at walls, and you can scroll to zoom. Turn it on with the Third Person Mode setting
- Vanilla's Toggle Perspective key (F5 by default) now just switches between first person and the behind view, skipping the front view
- Configurable front view keybind

## Installation
1. Make sure you have Fabric Loader, Fabric API and [Perspective API](https://modrinth.com/mod/perspective-api) installed
2. Download the latest version of Nimble Rewynnded from the versions page
3. Place the downloaded .jar file in your Minecraft mods folder
4. Ride off into the Wynncraft sunset

## Future Features
- Smooth camera transitions will be added once Nimble updates to 1.21
- More robust Wynncraft cutscene detection
- Suggest features on the GitHub issues page!

## Configuration
Toggling perspective uses vanilla's normal "Toggle Perspective" keybind, so rebind it there if you want a different key. The front view key is in this mod's own section of the keybinds menu.

Settings are saved in `config/nimblerewynnded.json`. If you have [Mod Menu](https://modrinth.com/mod/modmenu) and [Cloth Config](https://modrinth.com/mod/cloth-config) installed you can change them in game; neither is required.

- **Third Person Mode**: `VANILLA` (default) or `FREE`. Picks which camera the Toggle Perspective key switches to. Vanilla third person is always used while riding.
- **Free third person**: starting distance, scroll to zoom, turn speed, and how long you keep facing the crosshair after attacking.

Camera switching goes through Perspective API, so it plays nicely with other camera mods. Nimble adds its own "Nimble Toggle" switcher there and selects it the first time you launch; you can pick a different switcher in Perspective API's settings at any time.


## Usage
- Mount a horse, boat, or minecart to automatically switch to third-person view.
- Dismount to return to your previous perspective.
- Set your Keybinds.
- Enjoy seamless first-person views during Wynncraft cutscenes.
- Death is so much better than you ever thought it could be!

## Requirements
- Minecraft 1.21
- Fabric Loader 0.16.0 or higher
- Fabric API
- [Perspective API](https://modrinth.com/mod/perspective-api) 1.5.0-beta or higher

## Go Ham
- I don't know nothing about java so if you wanna fork this and fix it up go ham.
- Feel free to use this in your modpack
  
## Acknowledgments
- Thanks to the original Nimble mod creator Snownee
- Thanks to the Wynncraft team

## Support and My Mods
Please report any bugs or feature suggestions on the Github Issues page, I'll be updating this frequently with community feedback and ideas! You can also [join my discord](https://discord.gg/jqFF64rXZZ) if you need direct support, or want to stay updated with all of my mods.
### Check out all my projects!
>   [World of Wynncraft Modpack](https://modrinth.com/modpack/world-of-wynncraft)

>   [WynnVista](https://modrinth.com/mod/wynnvista)

>   [Wynn Weapon Bigger](https://modrinth.com/mod/wynnweaponbigger)

>   [Nimble ReWynnded](https://modrinth.com/mod/nimble-rewynnded)

>   [Class Keybind Profiles](https://modrinth.com/mod/class-keybind-profiles)

>   [WynnBubbles](https://modrinth.com/mod/wynnbubbles)
