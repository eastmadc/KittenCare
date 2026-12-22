# Changes

## 1.0.0

KittenCare for Paper 26.4.1 and Java 25. Install the JAR on the server. No player or pet is protected until you opt in.

- Give players individual rules for damage, death, inventory, XP, hunger loss and mob targeting. Assign by UUID or a group permission and limit a profile to selected worlds and game modes.
- Protect individual pets from ordinary damage by UUID and species. Choose from 47 types, including cats, wolves, mounts, aquatic creatures and golems. Existing persistence and invulnerability settings stay in place.
- Check active settings with `/kittencare status`. Administrators can apply edits with `/kittencare reload`. A rejected reload keeps the last working settings.

Existing single-UUID files still work. Keep a backup of your JAR and configuration together. Restore both if you return to an earlier version.

## 1.0.0-rc.3

- Set `prevent-hunger: true` in a player profile to prevent food loss. Players who are already hungry can eat to refill their food bar.
- Add individual allays and dolphins to `protected-pets` by UUID and type, optionally restricted by world. This blocks ordinary damage while preserving vanilla persistence and invulnerability settings.
- Both options are off by default. Restore your previous configuration before downgrading to RC2 or earlier.

## 1.0.0-rc.2

- Set `ignore-hostile-mobs: true` to cancel new targeting events from Paper's `Enemy` group. Use `ignore-mobs` alone or add individual types alongside the group.
- On fresh installs, `safe` covers the group and `quiet` covers creepers and drowned. Nobody is assigned by default. Existing files stay unchanged. The legacy single-UUID format still avoids creepers only.

## 1.0.0-rc.1

First standalone release candidate for Paper 26.4.1 build 79 and Java 25.

- Assign profiles by UUID or a single group permission. Limit each profile by world and game mode.
- Prevent damage and death, block player-attributed PvP damage, and attempt void rescue. Select mobs that should ignore a player.
- Keep inventory and XP independently on ordinary deaths.
- Check active settings in-game and reload a validated file without restarting Paper.
- Start with no assignments. Retain support for a single legacy UUID file.

This build is for testing. Review the interaction limits in the README before enabling it on a shared server.
