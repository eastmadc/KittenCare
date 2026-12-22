# Paper acceptance checks

Use a private, disposable Paper server with synthetic accounts. Keep the world, game rules, server version, player state and test inputs the same between controls and candidate runs. Never test deaths on a production player.

1. Record the Paper build, Java version, source revision, plugin checksum and config. Establish a control without KittenCare. With keepInventory off, both players should take damage, die, leave drops and lose XP. A creeper should select each player in a separate trial.
2. Boot with the packaged defaults. Check an ordinary player and an operator. Both start without a profile. Confirm a non-admin cannot reload or inspect another player.
3. Assign only player A to `safe`. Check damage, kill and direct health zero. Check actual held items, equipment, storage, XP, dropped items and orbs, including after restart. Compare B under normal rules. Test melee and arrows in both directions and ordinary PvE.
4. Run the targeting checks below with A and B separately. Prevent blast damage to the test world.
5. Exercise void recovery with and without a personal spawn. Repeat with an earlier listener cancelling void damage and a cancelled death that sets its own revive health. Verify that changing scope before the deferred rescue prevents stale movement. Exercise teleport denial and later recovery.
6. With protection off, run all four inventory and XP combinations. Check hotbar, armor, offhand, XP and ground drops after actual death and respawn. Repeat with global keepInventory enabled. Ensure no items or XP duplicate.
7. Test permissions, game modes and world changes on connected players. Grant and revoke group membership. Assign a direct profile outside its scope and confirm the permission profile does not take over. Check the status command in each world.
8. Test a bad edit while running, an invalid cold boot, correction and reload. Check missing values, duplicated identifiers and keys, bad YAML and unknown mob types. No rejected value should appear in the plugin's error text.
9. Repeat relevant tests on a copy with the intended plugin set. Have an operator and a player verify the instructions and recovery plan. Keep private settings, raw logs, probes and test player files outside the distributed JAR.

## Targeting checks

- Establish natural pursuit without the plugin for each mob and player. Test drowned in water. Use fresh mobs for each trial and record the target and event cancellation separately from damage.
- With only A on `safe`, check creepers, drowned and an `Enemy` outside `Monster`, such as a slime. Check retaliation. B should still be targetable.
- Switch A to `quiet`. Check that creepers and drowned skip A while ordinary zombies can target A and deal damage. Try `ignore-mobs: [zombie]` alone and verify that drowned can target A.
- Combine `ignore-hostile-mobs: true` and `ignore-mobs: [wolf]`. Check a provoked wild wolf with and without the list entry. Check that a rejected edit, such as a quoted boolean or `trident` in the list, retains the working policy.
- Compare a polar bear defending a cub with a lone bear retaliating after a hit. Check all hostiles alone, all hostiles plus `polar_bear` and the explicit type alone. Verify a second player remains targetable.
- Compare the single-key file with the README migration example across all four modes. Check status and creeper-only scope. Separately observe an existing target across reload, a forced target and a projectile already in flight.

## Hunger checks

- Start with two synthetic players in Survival. Give only A `prevent-hunger: true`, with `protect` off. Drain saturation, cause exhaustion and compare actual food levels with B. Check falling, unchanged, rising and already-cancelled events. Verify eating still raises a low bar. Check zero food separately for starvation damage.
- Check status, permission changes, world and mode changes, a rejected reload and a successful removal. Confirm that granting the option never fills a partial bar and that direct food edits stay in place. Test normal hunger on the legacy and packaged profiles.

## Pet checks

- Before supporting a new Minecraft version, compare `PET_TYPES` with Paper's `EntityType` constants. Review new species individually and update the README and tests together. For each supported type, confirm ordinary damage succeeds with `protected-pets: []` and is blocked after assigning its UUID.
- Use fresh allays and dolphins with known UUIDs and vanilla invulnerability off. Include unlisted twins with identical names and tags. Compare damage events and health after ordinary damage, a Creative hit and dolphin drying. Account for allay regeneration.
- Repeat with a companion, a mount, an aquatic mob and a golem. Check that a rider receives no protection from a listed mount. After a tadpole becomes a frog, verify that its old entry no longer protects it and that an updated UUID and type work after reload.
- Check a mismatched species and an excluded world. Test a world transition, unload and reload, restart and revocation. Inspect persistence and invulnerability flags before and after. Check invalid and duplicate entries leave the previous working policy in effect.
- On disposable mobs only, confirm void damage, `/kill` and direct health changes bypass pet protection. Confirm ordinary player protection, permissions and targeting remain independent.

Record results and untested cases for each candidate.
