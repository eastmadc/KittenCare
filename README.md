![KittenCare — Player protection for your server](branding/header.png)

# KittenCare

Give one player a gentler survival game while everyone else plays by the usual rules. Save a builder's inventory, have most monsters ignore a beginner or protect a favorite mob. **Nobody starts protected.**

For **Paper 1.21.8 through 1.21.11 and 26.1.1 through 26.4.1**. Use Java 21 for Minecraft 1.21.x and Java 25 for 26.x. Players need no client mod.

Tested on Paper, Purpur and Leaf. Other servers based on Paper may work, but are not tested. The Paper team itself still updates only 26.3 and 26.4.1 (December 2026). KittenCare does not run on Spigot or CraftBukkit. Folia is not supported.

**NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.**

To update, stop the server, move the old KittenCare JAR out of `plugins`, add the new one and start again.

## Protect a player and their dog

1. Download the JAR from the [releases page](https://github.com/eastmadc/KittenCare/releases). With the server stopped, put one KittenCare JAR in `plugins`. Start Paper and let the player join.
2. You need to be an operator or have the permission `kittencare.admin`. The protected player needs no permission.
3. Run `/kittencare add Emma safe`. When Emma is online, check with `/kittencare status Emma`. Use the player's exact name on your server. A Bedrock name can start with an extra character, such as `.Emma`.
4. To protect Emma's dog too, stand within five blocks with a clear view, aim at the dog and run `/kittencare protect`. Keep looking at the dog and run `/kittencare check` to see what protects it.

To undo both changes, run `/kittencare remove Emma` and aim at the dog for `/kittencare unprotect`. Each works independently.

| Starting profile | What changes |
| --- | --- |
| `safe` | Blocks damage, death and player hits in both directions, with [exceptions](#between-two-players-when-hits-are-blocked). Most hostile mobs ignore the player. Most effect swirls are hidden. Hunger still goes down. |
| `keep` | The player keeps inventory and XP on death. |
| `quiet` | Creepers and drowned do not start chasing the player. Damage and drops stay normal. |

## Commands

Anyone can check their own settings with `/kittencare status`. The commands below need `kittencare.admin`, granted to operators by default. Command blocks and command minecarts cannot use them.

| After `/kittencare` | Action |
| --- | --- |
| `add <name> <profile>` | Add a player or move them to another profile. The player must have joined this server before. If a Bedrock player links a Java account later, check `status`. If it shows no profile, run `add` again with the name shown then. |
| `remove <name>` or `remove <UUID>` | Remove a command assignment. Use the UUID from `list` if the name is missing. A group profile may apply again. |
| `status <name>` | Check an online player's active settings or why their profile doesn't apply. |
| `check` | Look at a mob within five blocks to see what protects it here. Only you see the answer. It flags a wrong mob type. For a mob listed in `config.yml`, it shows the UUID and whether that entry excludes this world. |
| `protect` or `unprotect` | Protect or unprotect the mob you are looking at. A mob protected this way is protected in every world. |
| `unprotect <UUID>` | Remove a missing mob's entry, even from the console. |
| `list` | Show added players, the group profile and each protected mob. It does not show group members or tamed animals covered by `protect-tamed`. |
| `reload` | Check both files, apply the settings and report player and mob counts. |

## Customize a profile

Edit [`plugins/KittenCare/config.yml`](src/main/resources/config.yml), save, then run `/kittencare reload`. Under `profiles` → `safe`, change `protect-tamed` to `true` to cover Emma's tamed animals. This affects everyone assigned directly to `safe`. Change the line that is already there. If a setting is written twice, KittenCare refuses the file.

For a new profile, add a section like this **under `profiles`**. A name has at most 32 characters. It starts with a lowercase letter and uses only lowercase letters, digits, underscores or hyphens. Put quotes around names such as `'on'`, `'off'`, `'yes'` or `'no'`.

```yaml
  builder:
    players: []
    worlds: [world, world_nether]
    modes: [survival]
    keep-inventory: true
    ignore-mobs: [polar_bear, wolf]
```

Every profile needs `players`. To assign by file, use `players: ['00000000-0000-4000-8000-000000000001']` with the player's hyphenated UUID from this server's `whitelist.json` or `usercache.json`. Use each UUID once.

Omitting `worlds` or using `[]` covers every world. Otherwise use exact, case-sensitive world names. The `modes` list defaults to `[survival, adventure]`. You can also choose `creative` or `spectator`. A player on `safe` has no protection in Creative by default.

For a group, set the top-level `permission-profile` to a profile name, run `/kittencare reload` and give the group `kittencare.profile`. Use `''` to turn this off. Nobody has `kittencare.profile` by default, not even operators. In LuckPerms, `*` and `kittencare.*` include `kittencare.profile`. Set it to false for staff who should play normally. A profile given by command or UUID always wins over the group profile, even in a world or game mode where it does nothing.

### Player settings

A true or false setting that you leave out is off. Only `hide-particles` is on when `protect` is on.

| Setting | Effect |
| --- | --- |
| `protect` | Blocks damage and death. Includes `block-pvp`. If another plugin sets the player's health to zero, the player survives with half a heart. |
| `block-pvp` | Blocks damage between this player and other players, both ways. See [the table below](#between-two-players-when-hits-are-blocked). Your own damage still hurts. So do tamed animals that are already attacking, unless they are protected. |
| `keep-inventory` | Keeps inventory on death. Items on the cursor or in an open crafting grid can still drop, as with Minecraft's own keep-inventory rule. Extra drops such as player heads can fall too. |
| `keep-xp` | Keeps experience and prevents XP drops. |
| `prevent-hunger` | Stops the hunger bar going down. Eat to refill it. A player at zero food can take starvation damage, unless `protect` is on. |
| `fill-hunger` | Stops the hunger bar going down and refills it within about five seconds. In Survival, ordinary food needs room in the hunger bar, so while it is full you can only eat special food such as golden apples. Healing gets slower after a while. |
| `hide-particles` | Hides the swirls of potion and beacon effects from everyone, also on an invisible player. This can take five seconds. The effects and icons stay. On with `protect`. With `false`, new effects show swirls again. If you've used any yellow Absorption hearts, KittenCare leaves that effect's swirls alone so you don't get the hearts back. |
| `ignore-hostile-mobs` | Hostile mobs, such as zombies, slimes, endermen and piglins, do not start chasing the player. |
| `ignore-mobs` | Names more mobs that do not start chasing the player. Use the game's exact names, such as `polar_bear`. `zombie` does not include `drowned` or `husk`. KittenCare refuses the file if a name is unknown. Animals still follow food in your hand. |

### What players will notice

#### Between two players when hits are blocked

| What one player does | What happens to the other |
| --- | --- |
| Sword, arrow, trident, firework | No damage, also after the shooter logs out |
| Potion with poison, wither or harming | Nothing, not even its other effects |
| Slowness or weakness potion | Still works |
| Trident lightning | No damage, no fire on their block |
| Wind charge, spear, mace | No knockback. A Wind Burst mace still knocks back. A spear charge can still knock them off a mount or boat. |
| Walking into them, fishing rod, moving or breaking their boat or minecart, moving the animal they sit on | Still possible |
| Lava, fire, beds, respawn anchors, TNT lit by redstone, and TNT or trident lightning from a player who then logs out | Still hurts, but not a player with `protect` |

You see “KittenCare blocked that hit.” when you hit a protected mob, or a player while hits are blocked, at most every three seconds and not for sweep attacks or Thorns. Fire and effects someone already has stay. The group profile of a player who has logged out does not count.

- `safe` stops damage. Mobs can still knock the player back and give slowness, blindness or mining fatigue. The player loses no health. Wardens ignore the player, but they still come close and the screen gets dark. A warden that was already angry stays angry for up to about a minute.
- A blocked hit can wake a sleeping player. Nearby monsters still prevent sleep.
- When hits between two players are blocked, their tamed wolves do not start attacking the other player. Wolves still help you against mobs.
- Mobs that are already chasing may keep going. Creakings and the ender dragon can still chase. Hoglins and zoglins can fight back when the player hits them. Without `protect`, slimes, magma cubes and pufferfish can hurt on contact. Nearby friends may also be ignored and farms where mobs must chase a player may stop working.
- A player with `protect` who falls below the world is moved to their respawn point or, without one, to the main world's spawn. Make sure both places are safe to stand in. If teleporting fails, KittenCare writes a warning to the server log, tries to dismount passengers and retries on the next void hit. Unprotected riders can die in the void. Other plugins can prevent rescue. If a protected player is stuck in the void, teleport them. `/kill` does not work on them.
- For each player, let only one plugin decide what is kept on death. A graves plugin that copies the inventory can duplicate items. Another plugin that changes keep-inventory after KittenCare can make items disappear. With AxGraves, leave its settings `override-keep-inventory` and `override-keep-level` off. With them on, kept items go into the grave and kept XP is lost.

## Protect mobs

A mob is any creature in the game, such as a cow, a villager or a golem. Only mobs available in your Minecraft version can be protected.

**Tamed animals:** with `protect-tamed` on, the tamed animals of a player added by command or UUID are protected. It works while the owner is offline and in any game mode. The animal must be in one of the profile's `worlds`. Where the owner is does not matter. The group profile does not count. Foals are covered once tamed.

**Single mobs:** you can also protect one mob at a time. Do this for foxes, allays, camels, happy ghasts, pigs, striders and most skeleton horses, which normally have no owner.

| Group | Supported types | Watch out |
| --- | --- | --- |
| Companions | `allay`, `cat`, `fox`, `parrot`, `rabbit`, `wolf` | Untamed cats can despawn. |
| Mounts and pack animals | `camel`, `camel_husk`, `donkey`, `happy_ghast`, `horse`, `llama`, `mule`, `nautilus`, `pig`, `skeleton_horse`, `strider`, `trader_llama`, `zombie_horse`, `zombie_nautilus` | Trader llamas leave with their trader. |
| Water and shore | `axolotl`, `cod`, `dolphin`, `frog`, `glow_squid`, `pufferfish`, `salmon`, `squid`, `tadpole`, `tropical_fish`, `turtle` | Wild dolphins, squid and fish can despawn. |
| Other mobs | `armadillo`, `bat`, `bee`, `chicken`, `cow`, `goat`, `mooshroom`, `ocelot`, `panda`, `polar_bear`, `sheep`, `sniffer`, `sulfur_cube` | Bats can despawn. |
| Traders | `villager`, `wandering_trader` | A wandering trader still leaves. |
| Golems | `copper_golem`, `iron_golem`, `snow_golem` | |

To restrict a mob to a world, replace the top-level `protected-mobs: []` with a list. Aim at the mob, type `/minecraft:data get entity` followed by a space and press Tab for its UUID. Substitute it below and reload. Omit `worlds` for all worlds.

```yaml
protected-mobs:
  - uuid: '00000000-0000-4000-8000-000000000002'
    type: dolphin
    worlds: [world]
```

Check the UUID and exact type. `list` and `reload` also count mobs that no longer exist. Protection goes with a bee into its hive and out again, and with a tadpole to its frog. `list` still shows the old UUID, and `tadpole` for the frog. To unprotect it, aim at the mob, or run `unprotect` with that UUID. Protect a mob again if its UUID or type changes in another way.

- A protected mob takes no damage from monsters, falls, fire, drowning or players, even in Creative. Players cannot knock it back with a wind charge, a spear or a mace without Wind Burst, but can still ride, lead or take it. A protected copper golem does not become a statue. Riders and mounts need separate protection.
- Nobody, admins included, can pick up a protected mob with a bucket or shear a protected mooshroom. A short message above your hotbar explains why. This and blocked hits share a three-second pause between messages. Unprotect the mob first and protect it again afterwards.
- A protected mob and players cannot hurt each other, no matter who owns it. It still fights monsters and other mobs. If its owner attacks another player's unprotected mob, it can join in. Want a guard against players? Leave that mob unprotected.
- The ender dragon does not knock back a protected mob, but nothing rescues it from the void. Void damage, `/kill`, direct health changes and despawning can still remove mobs. A name tag helps with ordinary despawning. Wandering traders still leave when their time runs out.
- A protected sulfur cube holding TNT does not explode. Its fuse burns down and goes out. On a powered block it lights again. Cut the power and wait for the fuse before you shear the TNT out. A lit protected sulfur cube is lost if the game rule for TNT explosions is off when its fuse ends.
- Lightning does not turn a protected villager into a witch or a protected pig into a zombified piglin. It can still destroy a boat or minecart carrying them, or change the colour of a protected mooshroom.
- A player on `safe` can still hit unprotected villagers, which raises their prices. KittenCare blocks hits on a protected villager, including zombie attacks.

## Files and recovery

Back up the JAR, `config.yml` and `assignments.yml` together. Commands save to `assignments.yml`. KittenCare writes this file itself. It must be a normal file, not a link. KittenCare also stores player UUIDs on their projectiles and lingering potion clouds, and the original mob UUID on listed bees entering a hive and frogs that grew from listed tadpoles.

After editing `config.yml`, run `/kittencare reload` before changing assignments by command. Do this even if you only changed a comment. Manual entries take priority. Removing one can reveal an older command assignment. To rename a profile, add it under the new name and reload. Move its players with `add` and change `permission-profile` if it uses the old name. Then delete the old profile and reload.

**If reload fails, fix the file and reload before restarting.** Only a running server keeps the previous settings. If either file has a mistake at startup, no player and no mob is protected. Admins see the reason on join and in the log. Restore any missing profile under its original name. Check the counts after reload. If `assignments.yml` is missing, KittenCare loads without command entries. Restore it from backup and reload.

To remove KittenCare, stop the server and delete the JAR. All protection ends. Delete the folder `plugins/KittenCare` too if you no longer need the settings.

## Support and builds

[Report a problem](https://github.com/eastmadc/KittenCare/issues) with versions, steps and expected behavior. Remove player names, UUIDs, server addresses and private settings.

With JDK 25, run `./gradlew clean build --warning-mode fail` or `.\gradlew.bat clean build --warning-mode fail`. Find the JAR in `build/libs`.

[Test plan](TESTING.md) · [Release checklist](RELEASE.md) · [MIT](LICENSE) · eastmadc
