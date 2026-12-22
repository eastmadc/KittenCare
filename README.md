![KittenCare — Player protection for your server](branding/header.png)

# KittenCare

Give one player a gentler survival game while everyone else keeps playing by the server's usual rules. A player can avoid damage, prevent hunger loss, keep items or experience after death, or avoid attention from selected mobs. Operators can also protect individual pets. All assignments start empty.

**For Paper 26.4.1 with Java 25.** Install on the server. Players need no client mod.

On an isolated Paper 26.4.1 build 79 server, all 47 supported pet types took damage without an assignment and kept their health with one. The test used generic damage and checked health immediately after each hit.

An earlier build with two pet types passed player protection, death, inventory, XP, targeting, reload and restart checks on Paper 79 and Purpur 26.4.1 build 2668. Purpur remains experimental. The 47-type build has not been qualified on Purpur.

Use a test copy before installing on another build. Spigot and CraftBukkit lack the cancellable death event this plugin needs. A successful startup alone cannot establish that death protection works. Folia is unsupported.

**NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.**

## First player

1. On a test copy, put the standalone JAR in `plugins` and start Paper. Keep only one copy.
2. Edit `plugins/KittenCare/config.yml`. Find the UUID in your server's whitelist or user cache. Use the identifier from **this server**, especially with a proxy or offline-mode setup.
3. Under one profile, replace `players: []` with a list such as `players: ['00000000-0000-4000-8000-000000000001']`, substituting the player's UUID. Save the file.
4. Run `/kittencare reload` and check `/kittencare status PlayerName` with the player online in the intended world and game mode. Check a second player too.

| Starting profile | What changes |
| --- | --- |
| `safe` | Cancels incoming damage and death, tries to rescue a fall into the void, blocks player-attributed PvP damage in both directions and cancels new targeting events from Paper's enemies. |
| `keep` | Death and respawn still happen. Inventory and XP stay with the player. |
| `quiet` | Cancels new targeting events from creepers and drowned. Damage, death and drops follow server rules. |

The [bundled configuration](src/main/resources/config.yml) contains all three examples. Set a profile's player list back to `[]` to remove its direct grants. Check permission grants as well.

## Make your own profile

Add entries under `profiles`. Use lowercase names starting with a letter, up to 32 letters, digits, underscores or hyphens. Quote YAML names like `'on'` or `'off'`. Use each UUID once. Choose generic profile names. Players see their own profile name, and error messages can include it. A complete file for a group of builders and a player who wants to keep XP only looks like this.

```yaml
schema-version: 1
permission-profile: builders
profiles:
  builders:
    players: []
    worlds: [world, world_nether]
    modes: [survival]
    ignore-mobs: [creeper, zombie]
  learner:
    players: ['00000000-0000-4000-8000-000000000001']
    keep-xp: true
```

Grant `kittencare.use` to the builders using your permissions system. UUID assignments work without a permissions plugin. The directly assigned learner always uses their own profile, even with the group permission. Outside that profile's scope, the learner gets no protection. Profiles never stack.

| Setting | Default and meaning |
| --- | --- |
| `players` | Required list of hyphenated UUIDs. Empty means no direct assignments. |
| `permission-profile` | Top-level profile name. Empty string or omitted disables permission-based grants. `kittencare.use` defaults to false. |
| `worlds` | Empty or omitted covers all worlds. Otherwise use exact, case-sensitive Bukkit world names. For example, the default Nether can be `world_nether`. Check the active profile in each world. A typo may simply match no world. |
| `modes` | Defaults to `[survival, adventure]`. Pick at least one of `survival`, `adventure`, `creative`, `spectator`. |
| `protect` | False. True cancels damage and death. An attempted direct death revives the player at 1 HP. Retention settings apply only when death proceeds. |
| `keep-inventory` | False. True keeps inventory and clears the entire death drop list. |
| `keep-xp` | False. True keeps experience and suppresses XP drops. |
| `prevent-hunger` | False. True cancels decreases in the food bar reported by Paper. Players can still eat to refill it. |
| `ignore-hostile-mobs` | False. True covers every mob Paper classifies as an `Enemy`. |
| `ignore-mobs` | Empty. List exact lowercase Bukkit mob types. Each type is separate, so `zombie` does not include `drowned` or `husk`. |

False and omitted flags leave existing rules alone. Profiles are selected at the time of the event. Changing permissions, worlds or modes requires no rejoin.

Paper's `Enemy` group includes slimes, ghasts, phantoms, shulkers, hoglins and bosses. It also includes mobs that attack only in some circumstances, such as endermen and piglins. Polar bears, bees, wolves and iron golems are outside the group.

To include polar bears defending cubs and wolves retaliating after a hit, put both settings inside the player's profile.

```yaml
ignore-hostile-mobs: true
ignore-mobs: [polar_bear, wolf]
```

For creepers and drowned alone, leave the flag off and use `ignore-mobs: [creeper, drowned]`. Choose the mob that throws a projectile, such as `drowned` for a trident.

### Playing without hunger loss

Set `prevent-hunger: true` in the player's profile, reload and check `/kittencare status` for “Hunger loss prevented”. If the bar is low, eat enough to fill it. **At zero, starvation can continue until you eat** unless damage protection is active.

KittenCare leaves saturation, exhaustion and hunger effects alone. A full food bar can help with sprinting and natural healing, so consider limiting the profile to cooperative worlds. Removing the setting restores normal food loss on the next successful reload. Other plugins can change food levels directly.

## Protect an individual pet

Choose one exact `type` from this list. Each entry protects only the mob with the matching UUID. Ownership and taming are never inferred. Players, bosses and hostile combat mobs such as creepers are excluded.

| Group | Supported types |
| --- | --- |
| Companions | `allay`, `cat`, `fox`, `parrot`, `rabbit`, `wolf` |
| Mounts and pack animals | `camel`, `camel_husk`, `donkey`, `happy_ghast`, `horse`, `llama`, `mule`, `nautilus`, `pig`, `skeleton_horse`, `strider`, `trader_llama`, `zombie_horse`, `zombie_nautilus` |
| Water and shore | `axolotl`, `cod`, `dolphin`, `frog`, `glow_squid`, `pufferfish`, `salmon`, `squid`, `tadpole`, `tropical_fish`, `turtle` |
| Other creatures | `armadillo`, `bat`, `bee`, `chicken`, `cow`, `goat`, `mooshroom`, `ocelot`, `panda`, `polar_bear`, `sheep`, `sniffer`, `sulfur_cube` |
| Golems | `copper_golem`, `iron_golem`, `snow_golem` |

1. As an operator, aim at the loaded mob. Type `/minecraft:data get entity` followed by a space and use Tab to select its hyphenated UUID. Check the target with `/minecraft:data get entity <uuid> Pos` if needed. Copy the UUID from the command line. The mob's name, owner and tags grant no protection.
2. Replace the top-level `protected-pets: []` with the list below, substituting the actual mob UUIDs and removing any unused entries. For an existing schema 1 file, add the list alongside `profiles`. Use each UUID only once across pets and players.

   ```yaml
   protected-pets:
     - uuid: '00000000-0000-4000-8000-000000000002'
       type: dolphin
     - uuid: '00000000-0000-4000-8000-000000000003'
       type: allay
       worlds: [world]
   ```

3. Run `/kittencare reload` and check the count of pet assignments in the server log. The count confirms the configuration loaded. It cannot confirm that a UUID matches a living pet. The status command covers players only.

KittenCare checks the mob's UUID, exact type and current world whenever Paper reports damage. A pet can be unloaded during reload. Omit `worlds` or use `[]` to follow the same pet across portals. With a world list, protection stops outside the listed worlds. If a pet changes type or UUID, replace its entry and reload. For example, a tadpole needs a new entry after becoming a frog.

Protected mobs can still hurt players and other mobs. Choose carefully around farms and shared areas, especially for wolves and golems. Riders and passengers receive no protection from a mount's entry.

Normal damage, including hits from operators and Creative players, is blocked. Void damage, `/kill`, direct health changes, removal and despawning can still cause loss. Keep dolphins in a suitable habitat. KittenCare never changes persistence or invulnerability flags. To revoke protection, remove the entry and reload. Any existing vanilla flags remain in effect until an administrator changes them separately.

## Administration

- Players can check themselves with `/kittencare status`. Console or anyone with `kittencare.admin` (default op) can check an online player by name and run `/kittencare reload`. Admin permission alone grants no protection.
- A reload replaces all settings together. An invalid edit leaves the in-memory settings in effect. Fix the file before restarting. An invalid file at startup leaves everyone unprotected by KittenCare until a successful reload. The plugin never rewrites an existing file.
- To remove KittenCare, stop the server and move the JAR out of `plugins`. Keep a private copy of your configuration. No player records, effects or global game rules need reverting.

### Upgrading an existing file

If you downgrade, restore the configuration saved with that JAR. RC3 accepts only `allay` and `dolphin` in `protected-pets`. Other pet types cause RC3 to reject the entire file. RC2 and earlier reject `protected-pets` and `prevent-hunger`, even when empty or false. RC1 also rejects `ignore-hostile-mobs`.

Existing profiles keep their settings. A file containing only `player-uuid` still grants protection in every world and mode, blocks player-attributed PvP in both directions and avoids creepers only. To migrate without broadening targeting, back up that file and replace it with the following, substituting the same server UUID. Then reload and check status.

```yaml
schema-version: 1
permission-profile: ''
profiles:
  legacy:
    players: ['00000000-0000-4000-8000-000000000001']
    protect: true
    keep-inventory: true
    keep-xp: true
    ignore-mobs: [creeper]
    worlds: []
    modes: [survival, adventure, creative, spectator]
```

## Limits to check before enabling

- Avoidance cancels new targeting events that Paper sends. Mobs can retry. A reload does not clear existing targets or remove projectiles in flight. Forced targets, special boss attacks and explosions triggered by others can bypass avoidance. Use `protect` separately for damage prevention.
- A protected player can still attack unprotected mobs. PvP blocking covers damage attributed by Paper to a player **at impact**. Traps, pets, fire, effects, theft and world edits may lie outside that rule. Exclude competitive worlds. Damage protection alone allows hunger loss and tool wear.
- Void recovery tries a personal respawn point, then the primary world's spawn when no personal point exists. Keep these safe. Another plugin can suppress the event, deny teleportation or change the outcome. A cancelled hit alone does not guarantee a successful rescue.
- Check grave, custom loot, PvP, economy and respawn plugins together on a copy. Inventory retention clears drops added by earlier plugins too. Avoid multiple owners for the same death rewards. Earlier cancelled deaths are respected.
- UUID assignments stay in the local configuration. KittenCare has no telemetry, database or runtime downloads. Keep server configuration and logs private.

## Support

[Open an issue](https://github.com/eastmadc/KittenCare/issues) with your KittenCare version, Paper build, Java version, steps to reproduce and what you expected to happen. Use made-up UUIDs and remove player names, server addresses and private settings from examples.

## Build and verify

Use a JDK 25 environment. Run `./gradlew clean build --warning-mode fail` or `.\gradlew.bat clean build --warning-mode fail` from this directory. The JAR is in `build/libs`. Gradle runs the configuration tests. See [server checks](TESTING.md) for the separate Paper acceptance tests.

[Release checklist](RELEASE.md) · [MIT](LICENSE) · eastmadc
