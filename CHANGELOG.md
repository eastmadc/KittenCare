# Changes

## 1.1.0

- Admins can look at a mob and run `/kittencare check` to see whether it's protected here and what protects it. The command changes nothing.
- If KittenCare blocks your bucket or shears, you'll see why above your hotbar.

No settings changed.

To update, stop the server, move the old KittenCare JAR out of `plugins`, add the new one and start again.

## 1.0.0

KittenCare for Paper 1.21.8 through 1.21.11 and 26.1.1 through 26.4.1. Use Java 21 for Minecraft 1.21.x and Java 25 for 26.x. Tested on Paper, Purpur and Leaf. Other servers based on Paper may work, but are not tested. Install it on the server. Players need no client mod. Nobody starts protected.

- Give a player the `safe`, `keep` or `quiet` profile, or create your own. Choose the worlds and game modes it covers. Assign players by command or UUID, or a whole group with `permission-profile` and the `kittencare.profile` permission.
- Block damage and death, block player hits in both directions or choose which mobs ignore the player. Stop hunger loss or refill the bar and keep it full. Where hits between two players are blocked, so are poison, wither and harming potions, trident lightning and the knockback of a wind charge, a spear or a mace without Wind Burst. This still holds for the potions, arrows and tridents of a player who has logged out. If that player had the profile only through the group permission, only the profile of the one who is hit counts then. Slowness and weakness potions still work. A Wind Burst mace still knocks players and mobs back. A spear charge can still knock a player off a mount or boat. What a player places or sets off can still hurt other players: lava, fire, exploding beds and respawn anchors, TNT lit by redstone, and TNT or trident lightning from a player who then logs out. A player with `protect`, as in `safe`, takes no damage from these.
- Hide the particles of potion and beacon effects on a player. This is on with `protect`, and `hide-particles: false` shows them.
- Keep items and XP independently on death. Items on the cursor or in an open crafting grid and extra drops such as player heads can still fall.
- Protect single mobs from the supported list, such as a dog, a villager or an iron golem. A protected mob and players cannot hurt each other. It still fights monsters and other mobs. Nobody can pick up a protected mob with a bucket or shear a protected mooshroom. Only mobs available in your Minecraft version can be protected. Optionally cover the tamed animals of players added by command or UUID, even while the owner is offline.
- Check your settings with `/kittencare status`. Admins can manage assignments in game and reload both files with `/kittencare reload`. If a reload fails, correct the settings before restarting.

**Good to know:** some mobs, such as the ender dragon, can still chase a protected player. With `safe`, mobs can still knock the player back or slow them, but the player loses no health. Protected mobs can still be lost in the void, through `/kill` or by despawning. A graves plugin beside `keep-inventory` can copy or lose items. For AxGraves see the full guide.

[First steps and all settings](https://github.com/eastmadc/KittenCare#readme) · [Report a problem](https://github.com/eastmadc/KittenCare/issues)
