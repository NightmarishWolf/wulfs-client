# Changelog

## 0.7.1
- Instant turn no longer slows you down. It used to keep units facing the cursor all the time, so units that move slower while shooting sideways were always slowed. Now they face the cursor only while shooting, and face where they move otherwise.
- Tile history: the hover card updates while you look at it (new entries and the "ago" times), instead of only after you hover something else.
- Tile history: setting a block to the same thing it already had is no longer logged as "configured".

## 0.7.0
- Android: the mod now runs the client by itself on phones, no game swap needed. Tools that used the mouse use the last spot you tapped on the map, so tap the map first and then the tool (inspector, tile history, markers, go to).
- PC: you can also run the client as a plain mod without changing the game (Settings > Wülfs Client Installer > Run as a mod, or the button in the install window). Handy for trying it out; the full install is still the way to get everything.
- On phones the dock sits right under the wave panel on any screen size.
- Chat commands starting with ! and signed chat now also work when you host the game yourself in mod mode.

## 0.6.2
- Auto boost no longer rubberbands you on servers. The client used to decide to boost after it had already told the server you weren't boosting, so the server walked your mech into walls and snapped you back. Instant turn had the same timing and is fixed too.

## 0.6.1
- Installing or updating on Windows no longer opens a console window. Closing that window used to close the game too.
- The game now starts again the same way as a double click, from its own folder.

## 0.6.0
- The installer now looks for new client versions on GitHub when the game starts and offers to update. Turn it off, or check by hand, in Settings > Wülfs Client Installer.
- The install window also lists versions found online.

## 0.5.3
- The tool dock wraps into rows (2 by default) and folds away properly.
- The cog at the end of the dock picks which buttons it shows, their order and the number of rows.

## 0.5.2
- Installer: updates now finish on the standalone Windows build, and the game starts again by itself.

## 0.5.1
- Theme colour squares show their real colours.

## 0.5.0
- Themes: Nyfalis, Vanilla, Midnight, Ember, Frost, Amethyst, Sakura, High contrast, Terminal and Custom, plus panel opacity.
- Settings page split into sections, with many new options for graphics, movement, warnings and chat.
- Markers, signed chat, player list, mod checker, profiler and clip recorder.

## 0.4.0
- Sprite rule check, terrain recipes, named paths map tool, live shader reload.

## 0.3.0
- The Mapping Editor, Sprite Editor and Shaders & Editor are built in. Atlas viewer, live sprite reload, override export.

## 0.2.0
- Navigation, auto mine, auto build, inspector, debug overlays, sandbox.

## 0.1.0
- Tool dock, ranges, info corner, block timers, tile history, chat commands, warnings, log console, Nyfalis UI style.
