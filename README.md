# Wülfs Client

A modified Mindustry build with tools for players and mod makers. On PC it is installed into the game; on Android (and on PC if you prefer) it runs as a plain mod.

This repository holds both parts:
- **The installer** (`mod.hjson`, `installer/`): a small mod that puts the client into your game. This is what the in-game mod browser installs.
- **The client** (`client/`): the client's own code, plus three game classes with small hooks.

## Install
1. Install **Wülfs Client** from the in-game mod browser. You can also download `wulfs-client-installer.jar` from [Releases](../../releases) and put it in your mods folder.
2. Start the game and press **Install**. The game closes, swaps in the client, and starts again by itself.

Before it changes anything, the installer keeps a copy of your original game next to it. To go back to vanilla, use **Settings > Wülfs Client Installer > Restore the vanilla game**.

Each client version is made for one exact game version (see `GAME_BUILD`). The installer only offers versions that match your game.

### Android, or PC without changing the game
On phones there's nothing to install: once the mod is enabled, the client runs straight from it after a restart. Tools that used the mouse use the last spot you tapped on the map, so tap the map first and then the tool.

On PC you can do the same with **Run as a mod** (in the install window or in **Settings > Wülfs Client Installer**). The tools are the same; it's an easy way to try the client out.

### Updates
When the game starts, the installer checks this repository's releases for a newer client and asks before updating. You can turn this off, or check by hand, in **Settings > Wülfs Client Installer**.

## What's in it
- **Player tools:**
  - tool dock and search
  - range overlay, info corner, block timers, tile history
  - navigation and follow, auto mine, auto build
  - markers, signed chat, player list, warnings
  - `!` chat commands, which only you see
- **Modder tools:**
  - inspector with live edits in single player, debug overlays, sandbox
  - Mapping Editor, Sprite Editor and Shaders & Editor built in
  - atlas viewer, live sprite and shader reload
  - sprite rule check, mod checker, profiler, clip recorder
- **Themes:** Nyfalis, Vanilla, Midnight, Ember, Frost, Amethyst, Sakura, High contrast, Terminal and Custom.

The sandbox and live edits only work in single player. Test content for the Sprite Editor comes in a separate mod, [Wülfs Proving Grounds](https://github.com/NightmarishWolf/wulfs-proving-grounds). It's kept separate so you can still join vanilla servers.

## Building
You need JDK 17 or newer, and curl.

```
./build.sh
```

This downloads the official `Mindustry.jar` for the game build in `GAME_BUILD`, then builds:
- `client/out/wulfs-client-overlay.jar`: the client's files only. This is what the installer merges into the game.
- `client/out/Mindustry-wulfs.jar`: the full game with the client, for testing (`java -jar client/out/Mindustry-wulfs.jar`).
- `installer/out/wulfs-client-installer-<version>.jar`: the installer mod, carrying that overlay.

## Releasing
1. Set the same version in three places:
   - `mod.hjson`
   - `WulfsClient.version` in `client/src/wulfsclient/WulfsClient.java`
   - the last entry of `bundled` in `installer/src/wulfsinstaller/WulfsInstaller.java`

   `./check-versions.sh` checks that they agree.
2. Add a `## <version>` section to `CHANGELOG.md`. It becomes the release notes, which the installer shows.
3. Push to main (or push a tag such as `v0.6.0`). When that version has no release yet, GitHub Actions builds everything and publishes a release with two files:
   - `wulfs-client-installer.jar`
   - `wulfs-client-overlay-<version>-<game build>.zip`, which the installer downloads to update

   The overlay is a `.zip` on purpose: the mod browser installs the first `.jar` of a release, and that must be the installer.

For a new game version:
1. Update `GAME_BUILD`.
2. Bring the files in `client/patches/` in line with that version's sources.
3. Release.

## License
GPL-3.0. The files in `client/patches/` are modified copies of Mindustry's own source, which is GPL-3.0, so the client is too.

Wülfs Client is a fan project and isn't made by or affiliated with Anuke.
