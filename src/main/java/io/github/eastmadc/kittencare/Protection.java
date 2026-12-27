package io.github.eastmadc.kittencare;

import com.destroystokyo.paper.event.entity.EntityZapEvent;
import io.github.eastmadc.kittencare.Policies.Pet;
import io.github.eastmadc.kittencare.Policies.Profile;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import io.papermc.paper.event.entity.EntityPushedByEntityAttackEvent;
import io.papermc.paper.event.entity.WardenAngerChangeEvent;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LightningStrike;
import org.bukkit.entity.Mob;
import org.bukkit.entity.MushroomCow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockShearEntityEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.LingeringPotionSplashEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.BoundingBox;

final class Protection implements Listener {
    private final KittenCare plugin;
    private final Map<UUID, Long> lastNotice = new HashMap<>();
    private final Set<UUID> failedRescues = new HashSet<>();
    private Entity exitingReplacement;
    private Entity replacementVehicle;

    Protection(KittenCare plugin) {
        this.plugin = plugin;
    }

    void refresh() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (needsFood(plugin.profile(player), player.getFoodLevel())) player.setFoodLevel(20);
            hideParticles(player);
        }
    }

    // Adding the same effect again changes only its visibility. Time, strength and icon stay.
    private void hideParticles(Player player) {
        Profile current = plugin.profile(player);
        if (current == null || !current.hideParticles()) return;
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect.hasParticles() && !refillsHearts(player, effect)) player.addPotionEffect(effect.withParticles(false));
        }
    }

    // Minecraft fills the yellow hearts up again when absorption is added again. Used hearts must stay used.
    private static boolean refillsHearts(Player player, PotionEffect effect) {
        return player.getAbsorptionAmount() < 4 * (effect.getAmplifier() + 1)
                && isAbsorption(effect);
    }

    static boolean isAbsorption(PotionEffect effect) {
        return effect.getType().equals(PotionEffectType.ABSORPTION);
    }

    // The effect is not on the player yet, so hide it one tick later. Beacons add theirs again every few seconds.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent event) {
        PotionEffect added = event.getNewEffect();
        if (added == null || !added.hasParticles() || !(event.getEntity() instanceof Player player)) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> hideParticles(player));
    }

    static boolean needsFood(Profile current, int level) {
        return current != null && current.fillHunger() && level < 20;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFoodChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Profile current = plugin.profile(player);
        if (current != null && current.preventsHungerLoss(player.getFoodLevel(), event.getFoodLevel())) {
            event.setCancelled(true);
        }
    }

    // Wardens choose targets by anger, independently of the usual target event.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onWardenAnger(WardenAngerChangeEvent event) {
        if (!(event.getTarget() instanceof Player player)) return;
        Profile current = plugin.profile(player);
        if (current != null && current.ignores("warden", true)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (!(event.getTarget() instanceof Player player)) return;
        Profile current = plugin.profile(player);
        var source = event.getEntity();
        if (blocksTarget(current, event.getReason(), event.getEntityType().name().toLowerCase(Locale.ROOT),
                source instanceof Enemy, protectsMob(source))) {
            event.setCancelled(true);
        } else if (source instanceof Tameable pet && pet.isTamed()) {
            // A projectile can record the owner's target before Paper asks us about damage.
            UUID id = pet.getOwnerUniqueId();
            Player owner = id == null ? null : plugin.getServer().getPlayer(id);
            if (owner != null && blocksOwnerAttack(event.getReason(), current, plugin.profile(owner))) {
                event.setCancelled(true);
            }
        }
    }

    static boolean blocksOwnerAttack(TargetReason reason, Profile victim, Profile owner) {
        return reason == TargetReason.OWNER_ATTACKED_TARGET && blocksPlayerDamage(victim, owner, true);
    }

    static boolean blocksTarget(Profile profile, TargetReason reason, String type, boolean hostile,
                                boolean protectedMob) {
        if (reason == TargetReason.TEMPT) return false;
        // Raiders also use FOLLOW_LEADER when sharing a combat target.
        if (reason == TargetReason.FOLLOW_LEADER && type.equals("happy_ghast")) return false;
        return protectedMob || (profile != null && profile.ignores(type, hostile));
    }

    // Releasing a bucketed mob can give it a new UUID and silently drop its protection.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucket(PlayerBucketEntityEvent event) {
        if (!protectsMob(event.getEntity())) return;
        event.setCancelled(true);
        notice(event.getPlayer(), Messages.BLOCKED_BUCKET);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerShear(PlayerShearEntityEvent event) {
        if (!blocksShearing(event.getEntity())) return;
        event.setCancelled(true);
        notice(event.getPlayer(), Messages.BLOCKED_SHEARS);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockShear(BlockShearEntityEvent event) {
        if (blocksShearing(event.getEntity())) event.setCancelled(true);
    }

    private boolean blocksShearing(Entity entity) {
        // Neither players nor dispensers may turn a protected mooshroom into a cow.
        return entity instanceof MushroomCow && protectsMob(entity);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMount(EntityMountEvent event) {
        var original = event.getEntity().getVehicle();
        if (original == null || event.getMount().isInWorld()) return;

        // Paper tries to move the rider before onZap, even after a refused exit.
        // Limit this to the two lightning conversions that transfer riders.
        var from = original.getType();
        var to = event.getMount().getType();
        if ((from == EntityType.PIG && to == EntityType.ZOMBIFIED_PIGLIN
                || from == EntityType.VILLAGER && to == EntityType.WITCH) && protectsMob(original)) {
            event.setCancelled(true);
        }
    }

    // Only the cancelled replacement may bypass a dismount veto during cleanup.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onVehicleExit(VehicleExitEvent event) {
        if (event.getExited() == exitingReplacement && event.getVehicle() == replacementVehicle) {
            event.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDismount(EntityDismountEvent event) {
        if (event.getEntity() == exitingReplacement && event.getDismounted() == replacementVehicle) {
            event.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onZap(EntityZapEvent event) {
        var original = event.getEntity();
        if (!protectsMob(original)) return;
        event.setCancelled(true);

        // Paper moves the team, vehicle and riders before the event, even if another plugin cancelled it.
        var replacement = event.getReplacementEntity();
        var team = plugin.getServer().getScoreboardManager().getMainScoreboard().getEntityTeam(replacement);
        if (team != null) {
            team.removeEntity(replacement);
            team.addEntity(original);
        }
        // Detach first in case another plugin refuses the remount.
        var vehicle = replacement.getVehicle();
        if (vehicle != null) {
            // A plugin can refuse the dismount. Do not save the cancelled replacement with the vehicle.
            replacement.setPersistent(false);
            exitingReplacement = replacement;
            replacementVehicle = vehicle;
            try {
                replacement.leaveVehicle();
            } finally {
                exitingReplacement = null;
                replacementVehicle = null;
            }
            vehicle.addPassenger(original);
        }
        for (Entity rider : replacement.getPassengers()) {
            rider.leaveVehicle();
            original.addPassenger(rider);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStatue(EntityChangeBlockEvent event) {
        // The minimum API predates copper golems.
        if (event.getEntityType().name().equals("COPPER_GOLEM") && event.getTo().name().endsWith("COPPER_GOLEM_STATUE")
                && protectsMob(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    // A sulfur cube is removed directly when it explodes, without taking damage.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrime(ExplosionPrimeEvent event) {
        if (protectsMob(event.getEntity())) event.setCancelled(true);
    }

    // A cancelled goat ram or nautilus charge can leave knockback for the next hit.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAttackPush(EntityPushedByEntityAttackEvent event) {
        var pusher = event.getPushedBy();
        var target = event.getEntity();
        if (pusher instanceof Player player) {
            if (blockedPair(player, target) || protectsMob(target)) event.setCancelled(true);
        } else if (pusher instanceof WindCharge shot) {
            // Paper can report the charge itself after the player leaves.
            UUID id = thrower(shot);
            if (id != null && (blocksProjectile(id, target) || protectsMob(target))) event.setCancelled(true);
        } else if (target instanceof Player && event.getCause() == EntityKnockbackEvent.Cause.ENTITY_ATTACK
                && protectsMob(pusher)) {
            event.setCancelled(true);
        } else if (event.getCause() == EntityKnockbackEvent.Cause.PUSH
                && (pusher instanceof EnderDragon || pusher instanceof Ravager) && protectsMob(target)) {
            // Wing sweeps and roars can move mobs even when the hit is cancelled.
            event.setCancelled(true);
        }
    }

    private boolean blockedPair(Player source, Entity target) {
        return source != null && target instanceof Player victim && !source.getUniqueId().equals(victim.getUniqueId())
                && blocksPlayerDamage(plugin.profile(victim), plugin.profile(source), true);
    }

    // The later damage tick may no longer identify the player who threw the potion.
    static boolean damages(Collection<PotionEffect> effects) {
        for (var effect : effects) {
            var type = effect.getType();
            if (type.equals(PotionEffectType.POISON) || type.equals(PotionEffectType.WITHER)
                    || type.equals(PotionEffectType.INSTANT_DAMAGE)) return true;
        }
        return false;
    }

    // An owner UUID alone can also belong to a mob. Remember a confirmed player
    // through logout, including when a thrown potion becomes a cloud.
    private static final NamespacedKey THROWER = NamespacedKey.fromString("kittencare:thrower");

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        Projectile shot = event.getEntity();
        // Calling getShooter here can cache the original owner across a deflection.
        UUID id = shot.getOwnerUniqueId();
        if (id != null && plugin.getServer().getPlayer(id) != null) {
            shot.getPersistentDataContainer().set(THROWER, PersistentDataType.STRING, id.toString());
        }
    }

    private static UUID thrower(Projectile shot) {
        return thrower(shot, shot.getShooter(), shot.getOwnerUniqueId());
    }

    private static UUID thrower(Entity carrier, ProjectileSource source, UUID owner) {
        if (source instanceof Player player) return player.getUniqueId();
        if (source != null) return null;
        var data = carrier.getPersistentDataContainer();
        if (!data.has(THROWER, PersistentDataType.STRING)) return null;
        UUID id = Commands.id(data.get(THROWER, PersistentDataType.STRING));
        return owner == null || owner.equals(id) ? id : null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLingering(LingeringPotionSplashEvent event) {
        var potion = event.getEntity();
        UUID id = thrower(potion);
        if (id != null) {
            event.getAreaEffectCloud().getPersistentDataContainer().set(THROWER, PersistentDataType.STRING, id.toString());
        }
    }

    boolean blocksProjectile(UUID id, Entity target) {
        if (!(target instanceof Player victim) || id.equals(victim.getUniqueId())) return false;
        Player player = plugin.getServer().getPlayer(id);
        if (player != null) return blockedPair(player, victim);
        // No reliable mode or permission group offline. Keep direct protection in the effect world.
        var direct = plugin.policies().players().get(id);
        if (direct != null && !direct.inWorld(victim.getWorld().getName())) direct = null;
        return blocksPlayerDamage(plugin.profile(victim), direct, true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent event) {
        var potion = event.getPotion();
        UUID id = thrower(potion);
        if (id == null || !damages(potion.getEffects())) return;
        for (var target : event.getAffectedEntities()) {
            if (blocksProjectile(id, target)) event.setIntensity(target, 0);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCloud(AreaEffectCloudApplyEvent event) {
        var cloud = event.getEntity();
        UUID id = thrower(cloud, cloud.getSource(), cloud.getOwnerUniqueId());
        if (id == null) return;
        var base = cloud.getBasePotionType();
        if ((base != null && damages(base.getPotionEffects())) || damages(cloud.getCustomEffects())) {
            event.getAffectedEntities().removeIf(target -> blocksProjectile(id, target));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        if (!(event.getIgnitingEntity() instanceof LightningStrike bolt)) return;
        Player player = bolt.getCausingPlayer();
        if (player == null) return;
        // Once placed, fire has no thrower. Only stop ignition in an occupied cell.
        var block = event.getBlock();
        for (var target : block.getWorld().getNearbyEntities(BoundingBox.of(block))) {
            if (blockedPair(player, target)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        var target = event.getEntity();
        var cause = event.getCause();
        // Another plugin may cancel void damage without getting the player out.
        if (cause == DamageCause.VOID && target instanceof Player player && protectedNow(player)) {
            event.setCancelled(true);
            World from = player.getWorld();
            plugin.getServer().getScheduler().runTask(plugin, () -> rescue(player, from));
            return;
        }
        if (event.isCancelled()) return;
        if (!(target instanceof Player) && !blocksMobDamage(cause, protectsMob(target))) return;

        var source = event.getDamageSource().getCausingEntity();
        if (source == null && event instanceof EntityDamageByEntityEvent hit
                && hit.getDamager() instanceof LightningStrike bolt) {
            source = bolt.getCausingPlayer();
        }
        Player attacker = source instanceof Player player && !player.getUniqueId().equals(target.getUniqueId())
                ? player : null;
        if (target instanceof Player victim) {
            // Protection can start mid-chase, and a projectile can already be in flight.
            if (source instanceof Mob mob && protectsMob(mob)) {
                event.setCancelled(true);
                if (cause == DamageCause.ENTITY_ATTACK && victim.equals(mob.getTarget())) mob.setTarget(null);
                return;
            }
            // After logout the projectile can be its own causing entity.
            if (!(source instanceof Player) && event instanceof EntityDamageByEntityEvent hit
                    && hit.getDamager() instanceof Projectile shot) {
                UUID id = thrower(shot);
                if (id != null && blocksProjectile(id, victim)) {
                    event.setCancelled(true);
                    return;
                }
            }
            Profile outgoing = attacker == null ? null : plugin.profile(attacker);
            if (!blocksPlayerDamage(plugin.profile(victim), outgoing, attacker != null)) return;
        }
        event.setCancelled(true);
        if (attacker != null && attacker.isOnline()
                && cause != DamageCause.ENTITY_SWEEP_ATTACK && cause != DamageCause.THORNS) {
            notice(attacker, Messages.BLOCKED_HIT);
        }
    }

    static boolean blocksPlayerDamage(Profile victim, Profile attacker, boolean pvp) {
        if (victim != null && victim.protect()) return true;
        return pvp && ((victim != null && victim.blockPvp()) || (attacker != null && attacker.blockPvp()));
    }

    static boolean blocksMobDamage(DamageCause cause, boolean protectedMob) {
        return protectedMob && cause != DamageCause.KILL && cause != DamageCause.VOID;
    }

    private boolean protectsMob(Entity entity) {
        if (!(entity instanceof Mob mob)) return false;
        var policies = plugin.policies();
        return coverage(policies, mob, MobOrigins.assignmentId(mob, policies)).active();
    }

    record Coverage(boolean byListing, boolean byOwner, boolean wrongType) {
        boolean active() { return byListing || byOwner; }
    }

    static Coverage coverage(Policies policies, Mob mob, UUID id) {
        var listed = policies.pets().get(id);
        UUID owner = mob instanceof Tameable animal && animal.isTamed() ? animal.getOwnerUniqueId() : null;
        if (listed == null && owner == null) return new Coverage(false, false, false);
        String type = id.equals(mob.getUniqueId()) ? mob.getType().name().toLowerCase(Locale.ROOT) : listed.type();
        return coverage(policies, listed, owner, type, mob.getWorld().getName());
    }

    static Coverage coverage(Policies policies, Pet listed, UUID owner, String type, String world) {
        boolean match = listed != null && listed.matches(type, world);
        return new Coverage(match, policies.protectsTamed(owner, world),
                listed != null && !match && !listed.type().equals(type));
    }

    private void notice(Player player, String text) {
        if (beginNotice(player.getUniqueId(), System.nanoTime())) player.sendActionBar(Component.text(text));
    }

    boolean beginNotice(UUID player, long now) {
        Long last = lastNotice.get(player);
        if (last != null && now - last < TimeUnit.SECONDS.toNanos(3)) return false;
        lastNotice.put(player, now);
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        lastNotice.remove(id);
        failedRescues.remove(id);
    }

    private boolean protectedNow(Player player) {
        Profile current = plugin.profile(player);
        return current != null && current.protect();
    }

    private void rescue(Player player, World from) {
        // The player may have changed worlds or lost the grant since the void hit.
        if (!player.isOnline() || player.isDead() || player.getWorld() != from
                || player.getY() >= from.getMinHeight() || !protectedNow(player)) return;
        Location spawn = player.getRespawnLocation();
        if (spawn == null) spawn = plugin.getServer().getWorlds().getFirst().getSpawnLocation();
        if (player.teleport(spawn)) {
            failedRescues.remove(player.getUniqueId());
            player.setFallDistance(0);
        } else {
            if (failedRescues.add(player.getUniqueId())) {
                plugin.getLogger().warning("Void rescue teleport refused for " + player.getName()
                        + ". KittenCare will retry on the next void hit.");
            }
            // Some Paper versions refuse teleports with passengers. The next void hit retries.
            player.eject();
        }
    }

    // Remove retained drops before other listeners copy them, then handle any later edits.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beforeGraves(PlayerDeathEvent event) {
        onDeath(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        var player = event.getEntity();
        applyDeathPolicy(event, plugin.profile(player), () -> player.getInventory().getContents());
    }

    static void applyDeathPolicy(PlayerDeathEvent event, Profile current, Supplier<ItemStack[]> inventory) {
        if (current == null) return;
        if (current.protect()) {
            // Direct health changes can bypass EntityDamageEvent.
            event.setReviveHealth(1.0);
            event.setCancelled(true);
            event.getDrops().clear();
        } else if (current.keepInventory() && !event.getKeepInventory()) {
            // Loot tables can add drops before LOWEST. A later listener can restore the inventory drops.
            for (var item : inventory.get()) {
                if (item != null) event.getDrops().remove(item);
            }
        }
        if (current.protect() || current.keepInventory()) {
            event.setKeepInventory(true);
        }
        if (current.protect() || current.keepXp()) {
            event.setKeepLevel(true);
            event.setDroppedExp(0);
            event.setShouldDropExperience(false);
        }
    }
}
