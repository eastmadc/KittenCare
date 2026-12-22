package io.github.eastmadc.kittencare;

import io.github.eastmadc.kittencare.Policies.Profile;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class KittenCare extends JavaPlugin implements Listener {
    private Policies policies = Policies.EMPTY;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!loadPolicies()) getLogger().severe("Protection inactive. Fix config.yml and run /kittencare reload.");
        getServer().getPluginManager().registerEvents(this, this);
    }

    private boolean loadPolicies() {
        Policies next;
        try (var reader = Files.newBufferedReader(getDataFolder().toPath().resolve("config.yml"))) {
            next = Policies.read(reader, KittenCare::isMob);
        } catch (IOException e) {
            getLogger().severe("Cannot read config.yml");
            return false;
        } catch (IllegalArgumentException e) {
            getLogger().severe(e.getMessage());
            return false;
        }
        policies = next;
        getLogger().info("Loaded " + next.players().size() + " UUID assignments. Permission profile "
                + (next.permission() == null ? "disabled." : "enabled.")
                + " Loaded " + next.pets().size() + " pet assignments.");
        return true;
    }

    private static boolean isMob(String name) {
        if (!name.matches("[a-z0-9_]+")) return false;
        try {
            var type = EntityType.valueOf(name.toUpperCase(Locale.ROOT)).getEntityClass();
            return type != null && Mob.class.isAssignableFrom(type);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private Profile profile(Player player) {
        boolean granted = policies.permission() != null && player.hasPermission("kittencare.use");
        return policies.resolve(player.getUniqueId(), granted, player.getWorld().getName(),
                player.getGameMode().name().toLowerCase(Locale.ROOT));
    }

    private boolean protectedNow(Player player) {
        Profile current = profile(player);
        return current != null && current.protect();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFoodChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Profile current = profile(player);
        if (current != null && current.preventsHungerLoss(player.getFoodLevel(), event.getFoodLevel())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (!(event.getTarget() instanceof Player player)) return;
        Profile current = profile(player);
        if (current != null && current.ignores(event.getEntityType().name().toLowerCase(Locale.ROOT),
                event.getEntity() instanceof Enemy)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            protectPet(event);
            return;
        }
        // Another plugin may cancel void damage without getting the player out.
        if (event.isCancelled() && event.getCause() != EntityDamageEvent.DamageCause.VOID) return;
        if (protectedNow(victim)) {
            event.setCancelled(true);
            if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
                World from = victim.getWorld();
                getServer().getScheduler().runTask(this, () -> rescue(victim, from));
            }
        } else if (event.getDamageSource().getCausingEntity() instanceof Player attacker && protectedNow(attacker)) {
            event.setCancelled(true);
        }
    }

    private void protectPet(EntityDamageEvent event) {
        if (policies.pets().isEmpty() || event.isCancelled()
                || event.getCause() == EntityDamageEvent.DamageCause.KILL
                || event.getCause() == EntityDamageEvent.DamageCause.VOID) return;
        var entity = event.getEntity();
        var pet = policies.pets().get(entity.getUniqueId());
        if (pet != null && pet.matches(entity.getType().name().toLowerCase(Locale.ROOT), entity.getWorld().getName())) {
            event.setCancelled(true);
        }
    }

    private void rescue(Player player, World from) {
        // The player may have changed worlds or lost the grant since the void hit.
        if (!player.isOnline() || player.isDead() || player.getWorld() != from
                || player.getY() >= from.getMinHeight() || !protectedNow(player)) return;
        Location spawn = player.getRespawnLocation();
        if (spawn == null) spawn = getServer().getWorlds().getFirst().getSpawnLocation();
        if (player.teleport(spawn)) player.setFallDistance(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Profile current = profile(event.getEntity());
        if (current == null) return;
        if (current.protect()) {
            // Direct health changes can bypass EntityDamageEvent.
            event.setReviveHealth(1.0);
            event.setCancelled(true);
            return;
        }
        if (current.keepInventory()) {
            event.setKeepInventory(true);
            event.getDrops().clear();
        }
        if (current.keepXp()) {
            event.setKeepLevel(true);
            event.setDroppedExp(0);
            event.setShouldDropExperience(false);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = sender.hasPermission("kittencare.admin");
        if (args.length == 1 && args[0].equalsIgnoreCase("reload") && admin) {
            sender.sendMessage(loadPolicies() ? "KittenCare reloaded."
                    : "Reload rejected. Previous settings retained. Check the server log.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("status") && sender instanceof Player player) {
            status(sender, player);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("status") && admin) {
            Player target = getServer().getPlayerExact(args[1]);
            if (target == null) sender.sendMessage("Player is offline.");
            else status(sender, target);
        } else {
            sender.sendMessage(admin ? "/kittencare status [player] | /kittencare reload" : "/kittencare status");
        }
        return true;
    }

    private void status(CommandSender sender, Player player) {
        Profile current = profile(player);
        if (current == null) {
            sender.sendMessage("No active KittenCare profile.");
            return;
        }
        sender.sendMessage("KittenCare " + current.name() + " | " + (current.protect()
                ? "Damage and death prevented, player-attributed PvP damage blocked"
                : "Keep inventory " + current.keepInventory() + ", keep XP " + current.keepXp())
                + " | Avoid new targets from " + avoidedMobs(current)
                + (current.preventHunger() ? " | Hunger loss prevented" : ""));
    }

    private static String avoidedMobs(Profile profile) {
        if (!profile.ignoreHostiles()) return profile.mobs().isEmpty() ? "none" : profile.mobs().toString();
        return profile.mobs().isEmpty() ? "all Paper enemies" : "all Paper enemies and " + profile.mobs();
    }
}
