# Mastery SMP

Fresh implementation on branch `mastery-smp-v2`. Java 25, Gradle and Paper 26.2 target.

## Build

Use JDK 25 and Gradle 9+: `gradle clean build`. The plugin JAR is in `build/libs/`; the companion resource pack is generated at `build/resourcepack/MasterySMP_ResourcePack.zip`.

## Install

1. Copy `MasterySMP.jar` to the Paper server's `plugins/` directory (rename the built versioned JAR if desired).
2. Restart. The plugin creates `config.yml` and `players.yml` in `plugins/MasterySMP/`. `config.yml` is the active settings file; unused draft YAML templates are no longer copied into the live plugin folder.
3. Upload `MasterySMP_ResourcePack.zip` to a HTTPS file host and configure the URL/hash in Paper's server resource-pack settings. Players may decline; gameplay still functions with vanilla UI fallbacks. The plugin applies custom mastery GUI models and HUD bitmap glyphs only after Paper confirms that the pack loaded (including the `server.properties` status check); clients without the pack keep vanilla icons and text, preventing missing-model purple/black checkerboards.

## Commands

- `/mastery` opens the profile menu.
- `/mastery info` and `/mastery stats` show your profile and progression.
- `/mastery ability` activates your active ability; `/mastery ultimate` activates your ultimate when charged.
- `/mastery admin assign <player> <sword|axe|bow|shield|survival>`
- `/mastery admin reset <player>`, `reload`, `givexp <player> <amount>`

Permission: `masterysmp.use` (default true); `masterysmp.admin` (default op).

## Masteries

Sword: combo passive, forward rift slash active, radial Eclipse ultimate.
Axe: heavy-hit passive, Quake knockback pulse, Cataclysm shockwave.
Bow: ranged passive, target-seeking-free Phantom Volley (three aimed-direction projectiles), Starfall burst.
Shield: damage reduction while actively blocking, Aegis Pulse and Bastion resistance.
Survival: low-health damage mitigation, Second Wind heal/speed, Wildheart recovery.

Ultimate charge comes from combat and kills. XP and assignments persist in a YAML player store. Combat visuals are selected centrally by the event owner's assigned mastery; attacker and defender effects are dispatched independently.

## Notes

Paper API compatibility is enforced by the Gradle dependency and CI build. The HUD and inventory icons use vanilla-safe fallbacks, so gameplay remains readable even when the optional pack is not installed or is declined. The companion pack contains original mastery icon art, correctly sized bitmap glyph assets, GUI panels, effect artwork, and 26.2-format item definitions. Resource pack textures are generated as original pixel-art assets by the included Python standard-library script. Resource-pack acceptance is optional.
