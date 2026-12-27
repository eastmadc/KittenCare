package io.github.eastmadc.kittencare;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.entity.EntityZapEvent;
import io.github.eastmadc.kittencare.Policies.Pet;
import io.github.eastmadc.kittencare.Policies.Profile;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import io.papermc.paper.event.entity.EntityPushedByEntityAttackEvent;
import io.papermc.paper.event.entity.WardenAngerChangeEvent;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Axolotl;
import org.bukkit.entity.Cod;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LightningStrike;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.MushroomCow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.Trident;
import org.bukkit.entity.Vehicle;
import org.bukkit.entity.WindCharge;
import org.bukkit.entity.Wolf;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockShearEntityEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityEnterBlockEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.LingeringPotionSplashEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerBucketFishEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

class ProtectionTest {
    private static Profile profile(String... settings) {
        String config = "schema-version: 1\npermission-profile: custom\nprofiles:\n  custom:\n    players: []\n    "
                + String.join("\n    ", settings);
        return Policies.read(new StringReader(config), type -> true).permission();
    }

    @Test
    void ghastlingCanFollowButRaidersCannotShareAnIgnoredTarget() {
        var quiet = profile("ignore-mobs: [happy_ghast]", "ignore-hostile-mobs: true");
        assertFalse(Protection.blocksTarget(quiet, TargetReason.FOLLOW_LEADER, "happy_ghast", false, false));
        assertTrue(Protection.blocksTarget(quiet, TargetReason.FOLLOW_LEADER, "pillager", true, false));
        assertTrue(Protection.blocksTarget(quiet, TargetReason.CLOSEST_PLAYER, "happy_ghast", false, false));
    }

    private static Player distinctPlayer() {
        var player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    private static EntityDamageByEntityEvent boltHit(Entity damager, Player victim) {
        var source = mock(DamageSource.class);
        var hit = mock(EntityDamageByEntityEvent.class);
        when(hit.getEntity()).thenReturn(victim);
        when(hit.getDamageSource()).thenReturn(source);
        when(hit.getDamager()).thenReturn(damager);
        when(hit.getCause()).thenReturn(DamageCause.LIGHTNING);
        return hit;
    }

    @Test
    void channelingCountsTheThrowerEvenAfterLogoutButNotSelfOrNaturalLightning() {
        var plugin = mock(KittenCare.class);
        var listener = new Protection(plugin);
        var victim = distinctPlayer();
        var thrower = distinctPlayer();
        var bolt = mock(LightningStrike.class);
        var hit = boltHit(bolt, victim);
        when(plugin.profile(victim)).thenReturn(profile("block-pvp: true"));
        listener.onDamage(hit);
        when(bolt.getCausingPlayer()).thenReturn(victim);
        listener.onDamage(hit);
        verify(hit, never()).setCancelled(true);
        when(bolt.getCausingPlayer()).thenReturn(thrower);
        listener.onDamage(hit);
        verify(hit).setCancelled(true);
        when(plugin.profile(victim)).thenReturn(null);
        var other = boltHit(bolt, victim);
        listener.onDamage(other);
        verify(other, never()).setCancelled(true);
        when(plugin.profile(thrower)).thenReturn(profile("protect: true"));
        listener.onDamage(other);
        verify(other).setCancelled(true);
    }

    @Test
    void channelingBlocksOnlyNewIgnitionInAnOccupiedPlayerCell() {
        var plugin = mock(KittenCare.class);
        var listener = new Protection(plugin);
        var thrower = distinctPlayer();
        var victim = distinctPlayer();
        var bolt = mock(LightningStrike.class);
        var event = mock(BlockIgniteEvent.class);
        var block = mock(Block.class);
        var world = mock(World.class);
        when(block.getWorld()).thenReturn(world);
        when(block.getX()).thenReturn(-7);
        when(block.getY()).thenReturn(62);
        when(block.getZ()).thenReturn(12);
        when(event.getBlock()).thenReturn(block);
        when(event.getIgnitingEntity()).thenReturn(bolt);
        var cell = new BoundingBox(-7, 62, 12, -6, 63, 13);
        when(world.getNearbyEntities(cell)).thenReturn(List.of(victim));
        when(plugin.profile(thrower)).thenReturn(profile("block-pvp: true"));
        listener.onIgnite(event);
        when(bolt.getCausingPlayer()).thenReturn(thrower);
        when(world.getNearbyEntities(cell)).thenReturn(List.of(thrower));
        listener.onIgnite(event);
        when(world.getNearbyEntities(cell)).thenReturn(List.of());
        listener.onIgnite(event);
        verify(event, never()).setCancelled(true);
        when(world.getNearbyEntities(cell)).thenReturn(List.of(thrower, victim));
        listener.onIgnite(event);
        verify(event).setCancelled(true);
    }

    @Test
    void amongMobPushersOnlyDragonsAndRavagersAreBlocked() {
        var sheep = mock(Sheep.class);
        var listener = new Protection(withListedMob(sheep, EntityType.SHEEP));
        var push = mock(EntityPushedByEntityAttackEvent.class);
        when(push.getCause()).thenReturn(EntityKnockbackEvent.Cause.PUSH);
        when(push.getEntity()).thenReturn(sheep);
        when(push.getPushedBy()).thenReturn(mock(Wolf.class));
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);
        when(push.getPushedBy()).thenReturn(mock(EnderDragon.class));
        listener.onAttackPush(push);
        when(push.getPushedBy()).thenReturn(mock(Ravager.class));
        listener.onAttackPush(push);
        verify(push, times(2)).setCancelled(true);
        clearInvocations(push);
        when(sheep.getWorld().getName()).thenReturn("town");
        listener.onAttackPush(push);
        var player = distinctPlayer();
        when(push.getEntity()).thenReturn(player);
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);
    }

    private static final NamespacedKey ORIGIN = NamespacedKey.fromString("kittencare:origin");

    private static PersistentDataContainer dataFor(Mob mob) {
        var data = mock(PersistentDataContainer.class);
        when(mob.getPersistentDataContainer()).thenReturn(data);
        return data;
    }

    private static void remember(PersistentDataContainer data, String id) {
        when(data.has(ORIGIN, PersistentDataType.STRING)).thenReturn(true);
        when(data.get(ORIGIN, PersistentDataType.STRING)).thenReturn(id);
    }

    @Test
    void beeKeepsItsOriginalEntryAcrossTwoHiveVisitsAndHonoursRemoval() {
        var bee = mock(Mob.class);
        var plugin = withListedMob(bee, EntityType.BEE);
        var listener = new Protection(plugin);
        var data = dataFor(bee);
        var origins = new MobOrigins(plugin);
        var enter = mock(EntityEnterBlockEvent.class);
        when(enter.getEntity()).thenReturn(bee);
        origins.onHive(enter);
        var id = bee.getUniqueId().toString();
        verify(data).set(ORIGIN, PersistentDataType.STRING, id);
        remember(data, id);
        when(bee.getUniqueId()).thenReturn(UUID.randomUUID());
        verify(bucket(listener, bee)).setCancelled(true);
        origins.onHive(enter);
        verify(data, times(1)).set(any(), any(), any());
        verify(enter, never()).setCancelled(true);
        when(bee.getWorld().getName()).thenReturn("town");
        verify(bucket(listener, bee), never()).setCancelled(true);
        when(bee.getWorld().getName()).thenReturn("farm");
        when(plugin.policies()).thenReturn(Policies.EMPTY);
        verify(bucket(listener, bee), never()).setCancelled(true);
    }

    @Test
    void frogUsesOnlyTheListedTadpoleAndItsWorld() {
        var tadpole = mock(Mob.class);
        var plugin = withListedMob(tadpole, EntityType.TADPOLE);
        var listener = new Protection(plugin);
        var frog = mock(Mob.class);
        when(frog.getUniqueId()).thenReturn(UUID.randomUUID());
        var farm = tadpole.getWorld();
        when(frog.getWorld()).thenReturn(farm);
        when(frog.getType()).thenReturn(EntityType.FROG);
        var data = dataFor(frog);
        var transform = mock(EntityTransformEvent.class);
        when(transform.getEntity()).thenReturn(tadpole);
        when(transform.getTransformedEntity()).thenReturn(frog);
        when(transform.getTransformReason()).thenReturn(EntityTransformEvent.TransformReason.METAMORPHOSIS);
        new MobOrigins(plugin).onMetamorphosis(transform);
        var id = tadpole.getUniqueId().toString();
        verify(data).set(ORIGIN, PersistentDataType.STRING, id);
        verify(transform, never()).setCancelled(true);
        remember(data, id);
        verify(bucket(listener, frog)).setCancelled(true);
        when(frog.getWorld().getName()).thenReturn("town");
        verify(bucket(listener, frog), never()).setCancelled(true);
        when(frog.getWorld().getName()).thenReturn("farm");
        when(frog.getType()).thenReturn(EntityType.BEE);
        verify(bucket(listener, frog), never()).setCancelled(true);
        when(frog.getType()).thenReturn(EntityType.FROG);
        remember(data, "not-an-id");
        verify(bucket(listener, frog), never()).setCancelled(true);
    }

    private static final NamespacedKey THROWER = NamespacedKey.fromString("kittencare:thrower");

    @Test
    void launchRecordsOnlyOnlinePlayerOwnersWithoutResolvingTheShooter() {
        var thrower = distinctPlayer();
        var listener = withOnlineThrower(thrower);
        var potion = mock(ThrownPotion.class);
        var data = mock(PersistentDataContainer.class);
        when(potion.getPersistentDataContainer()).thenReturn(data);
        var launch = mock(ProjectileLaunchEvent.class);
        when(launch.getEntity()).thenReturn(potion);
        doReturn(thrower.getUniqueId()).when(potion).getOwnerUniqueId();
        listener.onLaunch(launch);
        verify(data).set(THROWER, PersistentDataType.STRING, thrower.getUniqueId().toString());
        clearInvocations(data);
        when(potion.getOwnerUniqueId()).thenReturn(UUID.randomUUID());
        listener.onLaunch(launch);
        when(potion.getOwnerUniqueId()).thenReturn(null);
        listener.onLaunch(launch);
        verifyNoInteractions(data);
        verify(potion, never()).getShooter();
    }

    @Test
    void bottleIdentifiesTheOfflinePlayerBeforeApplyingEffects() {
        var plugin = mock(KittenCare.class);
        when(plugin.policies()).thenReturn(Policies.EMPTY);
        var listener = new Protection(plugin);
        var potion = mock(ThrownPotion.class);
        var data = mock(PersistentDataContainer.class);
        var id = UUID.randomUUID();
        when(potion.getPersistentDataContainer()).thenReturn(data);
        when(potion.getOwnerUniqueId()).thenReturn(id);
        var splash = mock(PotionSplashEvent.class);
        when(splash.getPotion()).thenReturn(potion);
        listener.onSplash(splash);
        verify(potion, never()).getEffects();
        when(data.has(THROWER, PersistentDataType.STRING)).thenReturn(true);
        when(data.get(THROWER, PersistentDataType.STRING)).thenReturn(id.toString());
        listener.onSplash(splash);
        verify(potion).getEffects();
        verify(splash, never()).getAffectedEntities();
    }

    @Test
    void lingeringPotionPreservesItsPlayerEvenWhenOwnerLookupFailsAtImpact() {
        var plugin = mock(KittenCare.class);
        when(plugin.policies()).thenReturn(Policies.EMPTY);
        var listener = new Protection(plugin);
        var potion = mock(ThrownPotion.class);
        var data = mock(PersistentDataContainer.class);
        var id = UUID.randomUUID();
        when(potion.getPersistentDataContainer()).thenReturn(data);
        when(data.has(THROWER, PersistentDataType.STRING)).thenReturn(true);
        when(data.get(THROWER, PersistentDataType.STRING)).thenReturn(id.toString());
        var event = mock(LingeringPotionSplashEvent.class);
        var cloud = mock(AreaEffectCloud.class);
        var carried = mock(PersistentDataContainer.class);
        when(cloud.getPersistentDataContainer()).thenReturn(carried);
        when(event.getAreaEffectCloud()).thenReturn(cloud);
        when(event.getEntity()).thenReturn(potion);
        listener.onLingering(event);
        verify(carried).set(THROWER, PersistentDataType.STRING, id.toString());
    }

    @Test
    void cloudWithoutSourceUsesMatchingThrowerOnly() {
        var plugin = mock(KittenCare.class);
        when(plugin.policies()).thenReturn(Policies.EMPTY);
        var listener = new Protection(plugin);
        var cloud = mock(AreaEffectCloud.class);
        var data = mock(PersistentDataContainer.class);
        when(cloud.getPersistentDataContainer()).thenReturn(data);
        var event = mock(AreaEffectCloudApplyEvent.class);
        when(event.getEntity()).thenReturn(cloud);
        var id = UUID.randomUUID();
        when(data.has(THROWER, PersistentDataType.STRING)).thenReturn(true);
        when(data.get(THROWER, PersistentDataType.STRING)).thenReturn(id.toString());
        when(cloud.getOwnerUniqueId()).thenReturn(UUID.randomUUID());
        listener.onCloud(event);
        verify(cloud, never()).getCustomEffects();
        when(cloud.getOwnerUniqueId()).thenReturn(id);
        listener.onCloud(event);
        verify(cloud).getCustomEffects();
        verify(event, never()).getAffectedEntities();
    }

    @Test
    void offlinePotionsUseTheEffectWorldAndDirectAssignmentRegardlessOfMode() {
        var plugin = mock(KittenCare.class);
        var server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        var victim = distinctPlayer();
        var world = mock(World.class);
        when(victim.getWorld()).thenReturn(world);
        when(world.getName()).thenReturn("farm");
        var listener = new Protection(plugin);
        var id = UUID.randomUUID();
        var direct = profile("protect: true", "worlds: [farm]", "modes: [creative]");
        var rules = new Policies(Map.of(id, direct), direct, Map.of(), Map.of());
        when(plugin.policies()).thenReturn(rules);
        assertTrue(listener.blocksProjectile(id, victim));
        when(world.getName()).thenReturn("town");
        assertFalse(listener.blocksProjectile(id, victim));
        assertFalse(listener.blocksProjectile(UUID.randomUUID(), victim));
        when(plugin.profile(victim)).thenReturn(profile("block-pvp: true"));
        assertTrue(listener.blocksProjectile(id, victim));
        assertFalse(listener.blocksProjectile(victim.getUniqueId(), victim));
        assertFalse(listener.blocksProjectile(id, mock(Mob.class)));
    }

    @Test
    void aPlayerShotArrowAndTridentAreMarkedAtLaunch() {
        var player = distinctPlayer();
        var listener = withOnlineThrower(player);
        for (var shot : List.of(mock(Arrow.class), mock(Trident.class))) {
            var data = mock(PersistentDataContainer.class);
            when(shot.getPersistentDataContainer()).thenReturn(data);
            doReturn(player.getUniqueId()).when(shot).getOwnerUniqueId();
            var launch = mock(ProjectileLaunchEvent.class);
            when(launch.getEntity()).thenReturn(shot);
            listener.onLaunch(launch);
            verify(shot, never()).getShooter();
            verify(data).set(THROWER, PersistentDataType.STRING, player.getUniqueId().toString());
        }
    }

    @Test
    void projectilesKeepTheBlockedPairAfterLogoutAndLeaveUnrelatedHitsAlone() {
        var plugin = mock(KittenCare.class);
        var server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        var victim = distinctPlayer();
        var world = mock(World.class);
        when(world.getName()).thenReturn("farm");
        when(victim.getWorld()).thenReturn(world);
        var owner = UUID.randomUUID();
        var direct = profile("block-pvp: true");
        var assigned = new Policies(Map.of(owner, direct), null, Map.of(), Map.of());
        var listener = new Protection(plugin);
        for (var shot : List.of(mock(Arrow.class), mock(Trident.class))) {
            var data = mock(PersistentDataContainer.class);
            when(shot.getPersistentDataContainer()).thenReturn(data);
            when(shot.getOwnerUniqueId()).thenReturn(owner);
            var source = mock(DamageSource.class);
            when(source.getCausingEntity()).thenReturn(shot);
            var hit = mock(EntityDamageByEntityEvent.class);
            when(hit.getEntity()).thenReturn(victim);
            when(hit.getDamager()).thenReturn(shot);
            when(hit.getDamageSource()).thenReturn(source);
            when(hit.getCause()).thenReturn(DamageCause.PROJECTILE);
            when(plugin.policies()).thenReturn(assigned);
            when(plugin.profile(victim)).thenReturn(null);
            listener.onDamage(hit);
            verify(hit, never()).setCancelled(true);
            when(data.has(THROWER, PersistentDataType.STRING)).thenReturn(true);
            when(data.get(THROWER, PersistentDataType.STRING)).thenReturn(owner.toString());
            listener.onDamage(hit);
            verify(hit).setCancelled(true);
            clearInvocations(hit);
            when(plugin.policies()).thenReturn(Policies.EMPTY);
            listener.onDamage(hit);
            verify(hit, never()).setCancelled(true);
            when(plugin.profile(victim)).thenReturn(direct);
            listener.onDamage(hit);
            verify(hit).setCancelled(true);
            clearInvocations(hit);
            when(shot.getShooter()).thenReturn(mock(Skeleton.class));
            listener.onDamage(hit);
            verify(hit, never()).setCancelled(true);
        }
    }
    @Test
    void splashSkipsOnlyTheBlockedPlayer() {
        var plugin = mock(KittenCare.class);
        var server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        var thrower = distinctPlayer();
        when(server.getPlayer(thrower.getUniqueId())).thenReturn(thrower);
        var victim = distinctPlayer();
        var bystander = distinctPlayer();
        when(plugin.profile(victim)).thenReturn(profile("block-pvp: true"));
        var event = mock(PotionSplashEvent.class);
        var potion = mock(ThrownPotion.class);
        when(event.getPotion()).thenReturn(potion);
        when(potion.getShooter()).thenReturn(thrower);
        when(potion.getEffects()).thenReturn(List.of());
        when(event.getAffectedEntities()).thenReturn(List.of(victim, bystander, thrower));
        var listener = new Protection(plugin);
        // The potion registry needs a running server. Stub only the contents check.
        try (var contents = mockStatic(Protection.class, CALLS_REAL_METHODS)) {
            contents.when(() -> Protection.damages(List.of())).thenReturn(true);
            listener.onSplash(event);
        }
        verify(event).setIntensity(victim, 0);
        verify(event, never()).setIntensity(bystander, 0);
        verify(event, never()).setIntensity(thrower, 0);
    }

    @Test
    void cloudKeepsTheBystanderAndTheThrower() {
        var plugin = mock(KittenCare.class);
        var server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        var thrower = distinctPlayer();
        when(server.getPlayer(thrower.getUniqueId())).thenReturn(thrower);
        var victim = distinctPlayer();
        var bystander = distinctPlayer();
        when(plugin.profile(victim)).thenReturn(profile("block-pvp: true"));
        var cloud = mock(AreaEffectCloud.class);
        when(cloud.getSource()).thenReturn(thrower);
        when(cloud.getCustomEffects()).thenReturn(List.of());
        var event = mock(AreaEffectCloudApplyEvent.class);
        when(event.getEntity()).thenReturn(cloud);
        var affected = new ArrayList<LivingEntity>(List.of(victim, bystander, thrower));
        when(event.getAffectedEntities()).thenReturn(affected);
        var listener = new Protection(plugin);
        try (var contents = mockStatic(Protection.class, CALLS_REAL_METHODS)) {
            contents.when(() -> Protection.damages(List.of())).thenReturn(true);
            listener.onCloud(event);
        }
        assertEquals(List.of(bystander, thrower), affected);
    }

    @Test
    void aimingAtAFrogKeepsAndThenRemovesTheTadpoleEntry(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("config.yml"), "schema-version: 1\nprofiles: {}\n");
        var plugin = mock(KittenCare.class, CALLS_REAL_METHODS);
        doReturn(folder.toFile()).when(plugin).getDataFolder();
        doReturn(Logger.getAnonymousLogger()).when(plugin).getLogger();
        var admin = distinctPlayer();
        when(admin.hasPermission("kittencare.admin")).thenReturn(true);
        var command = mock(Command.class);
        plugin.onCommand(admin, command, "kittencare", new String[]{"reload"});
        var tadpole = mock(Mob.class);
        var id = UUID.randomUUID();
        when(tadpole.getUniqueId()).thenReturn(id);
        when(tadpole.getType()).thenReturn(EntityType.TADPOLE);
        when(tadpole.isValid()).thenReturn(true);
        when(admin.canSee(tadpole)).thenReturn(true);
        when(admin.getTargetEntity(5, false)).thenReturn(tadpole);
        plugin.onCommand(admin, command, "kittencare", new String[]{"protect"});
        var original = Map.of(id, new Pet("tadpole", Set.of()));
        assertEquals(original, plugin.policies().pets());

        var frog = mock(Mob.class);
        when(frog.getUniqueId()).thenReturn(UUID.randomUUID());
        when(frog.getType()).thenReturn(EntityType.FROG);
        when(frog.isValid()).thenReturn(true);
        var world = mock(World.class);
        when(world.getName()).thenReturn("farm");
        when(frog.getWorld()).thenReturn(world);
        remember(dataFor(frog), id.toString());
        when(admin.canSee(frog)).thenReturn(true);
        when(admin.getTargetEntity(5, false)).thenReturn(frog);
        plugin.onCommand(admin, command, "kittencare", new String[]{"protect"});
        assertEquals(original, plugin.policies().pets());
        plugin.onCommand(admin, command, "kittencare", new String[]{"unprotect"});
        assertTrue(plugin.policies().pets().isEmpty());
        plugin.onCommand(admin, command, "kittencare", new String[]{"reload"});
        assertTrue(plugin.policies().pets().isEmpty());
    }
    @Test
    void projectileFireAndMobOriginHandlersAreRegistered() {
        assertAll(
                () -> checkHandler("onLaunch", ProjectileLaunchEvent.class, EventPriority.MONITOR, true),
                () -> checkHandler("onLingering", LingeringPotionSplashEvent.class, EventPriority.MONITOR, true),
                () -> checkHandler("onSplash", PotionSplashEvent.class, EventPriority.HIGHEST, true),
                () -> checkHandler("onCloud", AreaEffectCloudApplyEvent.class, EventPriority.HIGHEST, true),
                () -> checkHandler("onIgnite", BlockIgniteEvent.class, EventPriority.HIGHEST, true),
                () -> checkHandler(MobOrigins.class, "onHive", EntityEnterBlockEvent.class, EventPriority.MONITOR, true),
                () -> checkHandler(MobOrigins.class, "onMetamorphosis", EntityTransformEvent.class, EventPriority.MONITOR, true));
    }

    private static Protection withOnlineThrower(Player player) {
        var plugin = mock(KittenCare.class);
        var server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPlayer(player.getUniqueId())).thenReturn(player);
        return new Protection(plugin);
    }

    @Test
    void playerShovesAreBlockedOnlyInTheProtectedWorld() {
        var sheep = mock(Sheep.class);
        var listener = new Protection(withListedMob(sheep, EntityType.SHEEP));
        var push = mock(EntityPushedByEntityAttackEvent.class);
        var attacker = distinctPlayer();
        when(push.getPushedBy()).thenReturn(attacker);
        when(push.getEntity()).thenReturn(sheep);
        for (var cause : List.of(EntityKnockbackEvent.Cause.EXPLOSION, EntityKnockbackEvent.Cause.PUSH,
                EntityKnockbackEvent.Cause.ENTITY_ATTACK)) {
            when(push.getCause()).thenReturn(cause);
            listener.onAttackPush(push);
            verify(push).setCancelled(true);
            clearInvocations(push);
        }
        when(sheep.getWorld().getName()).thenReturn("town");
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);
    }

    @Test
    void playerShovesRespectBothProfilesAndAllowSelfJumps() {
        var plugin = mock(KittenCare.class);
        var listener = new Protection(plugin);
        var source = distinctPlayer();
        var target = distinctPlayer();
        var push = mock(EntityPushedByEntityAttackEvent.class);
        when(push.getCause()).thenReturn(EntityKnockbackEvent.Cause.EXPLOSION);
        when(push.getPushedBy()).thenReturn(source);
        when(push.getEntity()).thenReturn(target);
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);
        when(plugin.profile(target)).thenReturn(profile("block-pvp: true"));
        listener.onAttackPush(push);
        verify(push).setCancelled(true);
        clearInvocations(push);
        when(push.getPushedBy()).thenReturn(target);
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);
        when(push.getEntity()).thenReturn(source);
        listener.onAttackPush(push);
        verify(push).setCancelled(true);
    }

    @Test
    void aWindChargeStillHasToRespectTheRuleAfterLogout() {
        var sheep = mock(Sheep.class);
        var plugin = withListedMob(sheep, EntityType.SHEEP);
        when(plugin.getServer()).thenReturn(mock(Server.class));
        var listener = new Protection(plugin);
        var shot = mock(WindCharge.class);
        var id = UUID.randomUUID();
        var data = mock(PersistentDataContainer.class);
        when(shot.getOwnerUniqueId()).thenReturn(id);
        when(shot.getPersistentDataContainer()).thenReturn(data);
        var push = mock(EntityPushedByEntityAttackEvent.class);
        when(push.getCause()).thenReturn(EntityKnockbackEvent.Cause.EXPLOSION);
        when(push.getPushedBy()).thenReturn(shot);
        when(push.getEntity()).thenReturn(sheep);
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);
        when(data.has(THROWER, PersistentDataType.STRING)).thenReturn(true);
        when(data.get(THROWER, PersistentDataType.STRING)).thenReturn(id.toString());
        listener.onAttackPush(push);
        verify(push).setCancelled(true);
        clearInvocations(push);
        var victim = distinctPlayer();
        when(plugin.profile(victim)).thenReturn(profile("block-pvp: true"));
        when(push.getEntity()).thenReturn(victim);
        listener.onAttackPush(push);
        verify(push).setCancelled(true);
        clearInvocations(push);
        when(shot.getOwnerUniqueId()).thenReturn(UUID.randomUUID());
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);
    }

    @Test
    void onlyStatueConversionOfAProtectedGolemIsBlocked() {
        var change = mock(EntityChangeBlockEvent.class);
        var sheep = mock(Sheep.class);
        var listener = new Protection(withListedMob(sheep, EntityType.SHEEP));
        when(change.getEntityType()).thenReturn(EntityType.SHEEP);
        when(change.getEntity()).thenReturn(sheep);
        when(change.getTo()).thenReturn(Material.DIRT);
        listener.onStatue(change);
        verify(change, never()).setCancelled(true);
        // Copper golems did not exist on the minimum API.
        for (var type : EntityType.values()) {
            if (!type.name().equals("COPPER_GOLEM")) continue;
            var golem = mock(Mob.class);
            listener = new Protection(withListedMob(golem, type));
            when(change.getEntityType()).thenReturn(type);
            when(change.getEntity()).thenReturn(golem);
            listener.onStatue(change);
            verify(change, never()).setCancelled(true);
            when(change.getTo()).thenReturn(Material.valueOf("OXIDIZED_COPPER_GOLEM_STATUE"));
            listener.onStatue(change);
            verify(change).setCancelled(true);
            clearInvocations(change);
            when(golem.getWorld().getName()).thenReturn("town");
            listener.onStatue(change);
            verify(change, never()).setCancelled(true);
        }
    }

    private KittenCare withListedMob(Mob mob, EntityType type) {
        UUID id = UUID.randomUUID();
        World world = mock(World.class);
        when(world.getName()).thenReturn("farm");
        when(mob.getWorld()).thenReturn(world);
        when(mob.getType()).thenReturn(type);
        when(mob.getUniqueId()).thenReturn(id);
        String config = """
                schema-version: 1
                profiles: {}
                protected-mobs: [{uuid: '%s', type: %s, worlds: [farm]}]
                """.formatted(id, type.name().toLowerCase(Locale.ROOT));
        var plugin = mock(KittenCare.class);
        when(plugin.policies()).thenReturn(Policies.read(new StringReader(config), ignored -> true));
        return plugin;
    }

    private static PlayerBucketEntityEvent bucket(Protection listener, Mob mob) {
        var event = mock(PlayerBucketEntityEvent.class);
        when(event.getEntity()).thenReturn(mob);
        doReturn(distinctPlayer()).when(event).getPlayer();
        listener.onBucket(event);
        return event;
    }

    @Test
    void onlyTheClickingPlayerGetsOneNoticeAcrossBothTools() {
        var mob = mock(MushroomCow.class);
        var plugin = withListedMob(mob, EntityType.MOOSHROOM);
        var listener = new Protection(plugin);
        var first = distinctPlayer();
        var second = distinctPlayer();
        var hand = mock(PlayerShearEntityEvent.class);
        when(hand.getEntity()).thenReturn(mob);
        when(hand.getPlayer()).thenReturn(first);
        listener.onPlayerShear(hand);
        listener.onPlayerShear(hand);
        verify(hand, times(2)).setCancelled(true);
        verify(first).sendActionBar(Component.text("KittenCare protects this mooshroom from shears."));

        var animal = mock(Axolotl.class);
        var active = withListedMob(animal, EntityType.AXOLOTL).policies();
        when(plugin.policies()).thenReturn(active);
        var bucket = mock(PlayerBucketEntityEvent.class);
        when(bucket.getEntity()).thenReturn(animal);
        when(bucket.getPlayer()).thenReturn(first, second);
        listener.onBucket(bucket);
        listener.onBucket(bucket);
        verify(bucket, times(2)).setCancelled(true);
        verify(first, never()).sendActionBar(Component.text("KittenCare protects this mob from buckets."));
        verify(second).sendActionBar(Component.text("KittenCare protects this mob from buckets."));
    }

    @Test
    void ordinaryToolUseStaysQuiet() {
        var mob = mock(MushroomCow.class);
        var listener = new Protection(withListedMob(mob, EntityType.MOOSHROOM));
        when(mob.getWorld().getName()).thenReturn("town");
        var hand = mock(PlayerShearEntityEvent.class);
        when(hand.getEntity()).thenReturn(mob);
        listener.onPlayerShear(hand);
        verify(hand, never()).getPlayer();
        var animal = mock(Axolotl.class);
        when(animal.getUniqueId()).thenReturn(UUID.randomUUID());
        verify(bucket(listener, animal), never()).getPlayer();
    }

    @Test
    void bucketProtectionFollowsTheIndividualAndWorld() {
        var listed = mock(Axolotl.class);
        var listener = new Protection(withListedMob(listed, EntityType.AXOLOTL));
        verify(bucket(listener, listed)).setCancelled(true);
        var other = mock(Axolotl.class);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        verify(bucket(listener, other), never()).setCancelled(true);
        when(listed.getWorld().getName()).thenReturn("town");
        verify(bucket(listener, listed), never()).setCancelled(true);
    }

    @Test
    @SuppressWarnings("deprecation") // Paper still emits this subtype for fish.
    void fishUseTheSameBucketListener() {
        assertSame(PlayerBucketEntityEvent.getHandlerList(), PlayerBucketFishEvent.getHandlerList());
        var cod = mock(Cod.class);
        var listener = new Protection(withListedMob(cod, EntityType.COD));
        var event = mock(PlayerBucketFishEvent.class);
        when(event.getEntity()).thenReturn(cod);
        doReturn(distinctPlayer()).when(event).getPlayer();
        listener.onBucket(event);
        verify(event).setCancelled(true);
    }

    private static void checkShearing(Protection listener, Mob mob, boolean blocked) {
        var hand = mock(PlayerShearEntityEvent.class);
        when(hand.getEntity()).thenReturn(mob);
        doReturn(distinctPlayer()).when(hand).getPlayer();
        listener.onPlayerShear(hand);
        var dispenser = mock(BlockShearEntityEvent.class);
        when(dispenser.getEntity()).thenReturn(mob);
        listener.onBlockShear(dispenser);
        verify(hand, blocked ? times(1) : never()).setCancelled(true);
        verify(dispenser, blocked ? times(1) : never()).setCancelled(true);
    }

    @Test
    void onlyProtectedMooshroomsResistShearsByHandOrDispenser() {
        var listed = mock(MushroomCow.class);
        var listener = new Protection(withListedMob(listed, EntityType.MOOSHROOM));
        checkShearing(listener, listed, true);
        var ordinary = mock(MushroomCow.class);
        when(ordinary.getUniqueId()).thenReturn(UUID.randomUUID());
        checkShearing(listener, ordinary, false);
        when(listed.getWorld().getName()).thenReturn("town");
        checkShearing(listener, listed, false);
        var sheep = mock(Sheep.class);
        checkShearing(new Protection(withListedMob(sheep, EntityType.SHEEP)), sheep, false);
    }

    private static Scoreboard mainBoard(KittenCare plugin) {
        var server = mock(Server.class);
        var manager = mock(ScoreboardManager.class);
        var board = mock(Scoreboard.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScoreboardManager()).thenReturn(manager);
        when(manager.getMainScoreboard()).thenReturn(board);
        return board;
    }

    @Test
    void lightningCannotCopyARiderFromAProtectedPig() {
        var pig = mock(Mob.class);
        var listener = new Protection(withListedMob(pig, EntityType.PIG));
        verify(mount(listener, pig, EntityType.ZOMBIFIED_PIGLIN, false)).setCancelled(true);
        verify(mount(listener, pig, EntityType.WITCH, false), never()).setCancelled(true);
        verify(mount(listener, pig, EntityType.ZOMBIFIED_PIGLIN, true), never()).setCancelled(true);
    }

    @Test
    void lightningCannotCopyARiderFromAProtectedVillager() {
        var villager = mock(Mob.class);
        var listener = new Protection(withListedMob(villager, EntityType.VILLAGER));
        verify(mount(listener, villager, EntityType.WITCH, false)).setCancelled(true);
        verify(mount(listener, villager, EntityType.ZOMBIFIED_PIGLIN, false), never()).setCancelled(true);
    }

    @Test
    void allowedDismountsAndOtherAnimalsKeepNormalMounting() {
        var pig = mock(Mob.class);
        var listener = new Protection(withListedMob(pig, EntityType.PIG));
        verify(mount(listener, null, EntityType.ZOMBIFIED_PIGLIN, false), never()).setCancelled(true);
        var other = mock(Mob.class);
        when(other.getType()).thenReturn(EntityType.PIG);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        verify(mount(listener, other, EntityType.ZOMBIFIED_PIGLIN, false), never()).setCancelled(true);
        when(pig.getWorld().getName()).thenReturn("town");
        verify(mount(listener, pig, EntityType.ZOMBIFIED_PIGLIN, false), never()).setCancelled(true);
    }

    private static EntityMountEvent mount(Protection listener, Entity previous, EntityType type, boolean inWorld) {
        var event = mock(EntityMountEvent.class);
        var rider = mock(Player.class);
        var next = mock(Mob.class);
        when(event.getEntity()).thenReturn(rider);
        when(rider.getVehicle()).thenReturn(previous);
        when(event.getMount()).thenReturn(next);
        when(next.getType()).thenReturn(type);
        when(next.isInWorld()).thenReturn(inWorld);
        listener.onMount(event);
        return event;
    }

    @Test
    void onlyTheCancelledReplacementMayLeaveTheSeatDespiteAVeto() {
        var villager = mock(Mob.class);
        var plugin = withListedMob(villager, EntityType.VILLAGER);
        mainBoard(plugin);
        var listener = new Protection(plugin);
        var witch = mock(Mob.class);
        var camel = mock(Vehicle.class);
        var zap = mock(EntityZapEvent.class);
        when(zap.getEntity()).thenReturn(villager);
        when(zap.getReplacementEntity()).thenReturn(witch);
        when(witch.getVehicle()).thenReturn(camel);
        when(witch.leaveVehicle()).thenAnswer(call -> {
            checkExit(listener, villager, camel, false);
            checkExit(listener, witch, mock(Vehicle.class), false);
            checkExit(listener, witch, camel, true);
            return true;
        });

        listener.onZap(zap);
        verify(witch).leaveVehicle();
        checkExit(listener, witch, camel, false);
    }

    private static void checkExit(Protection listener, Mob rider, Vehicle vehicle, boolean allow) {
        var exit = mock(VehicleExitEvent.class);
        when(exit.isCancelled()).thenReturn(true);
        when(exit.getExited()).thenReturn(rider);
        when(exit.getVehicle()).thenReturn(vehicle);
        var dismount = mock(EntityDismountEvent.class);
        when(dismount.isCancelled()).thenReturn(true);
        when(dismount.getEntity()).thenReturn(rider);
        when(dismount.getDismounted()).thenReturn(vehicle);

        listener.onVehicleExit(exit);
        listener.onDismount(dismount);
        verify(exit, times(allow ? 1 : 0)).setCancelled(false);
        verify(dismount, times(allow ? 1 : 0)).setCancelled(false);
    }

    @Test
    void wardensIgnorePlayersSelectedByMobOrHostileRule() {
        var plugin = mock(KittenCare.class);
        var listener = new Protection(plugin);
        var player = mock(Player.class);
        when(plugin.profile(player)).thenReturn(profile("ignore-mobs: [warden]"));
        verify(anger(listener, player)).setCancelled(true);
        when(plugin.profile(player)).thenReturn(profile("ignore-hostile-mobs: true"));
        verify(anger(listener, player)).setCancelled(true);
    }

    @Test
    void wardensStillReactToOtherPlayersAndMobs() {
        var plugin = mock(KittenCare.class);
        var listener = new Protection(plugin);
        var player = mock(Player.class);
        verify(anger(listener, player), never()).setCancelled(true);
        when(plugin.profile(player)).thenReturn(profile("ignore-hostile-mobs: false", "ignore-mobs: [creeper]"));
        verify(anger(listener, player), never()).setCancelled(true);
        verify(anger(listener, mock(Mob.class)), never()).setCancelled(true);
    }

    private static WardenAngerChangeEvent anger(Protection listener, Entity target) {
        var event = mock(WardenAngerChangeEvent.class);
        when(event.getTarget()).thenReturn(target);
        listener.onWardenAnger(event);
        return event;
    }

    @Test
    void lightningPreventsSavingTheWitchWhenLeaveReportsSuccess() {
        checkLightningPassenger(true);
    }

    @Test
    void lightningPreventsSavingTheWitchWhenLeaveReportsFailure() {
        checkLightningPassenger(false);
    }

    private void checkLightningPassenger(boolean reportedSuccess) {
        var villager = mock(Mob.class);
        var plugin = withListedMob(villager, EntityType.VILLAGER);
        mainBoard(plugin);
        var zap = mock(EntityZapEvent.class);
        var witch = mock(Mob.class);
        var camel = mock(Mob.class);
        when(zap.getEntity()).thenReturn(villager);
        when(zap.getReplacementEntity()).thenReturn(witch);
        when(witch.getVehicle()).thenReturn(camel);
        // Paper can report success even when another plugin keeps the witch seated.
        when(witch.leaveVehicle()).thenReturn(reportedSuccess);

        new Protection(plugin).onZap(zap);

        verify(zap).setCancelled(true);
        var order = org.mockito.Mockito.inOrder(witch, camel);
        order.verify(witch).setPersistent(false);
        order.verify(witch).leaveVehicle();
        order.verify(camel).addPassenger(villager);
        verify(villager, never()).setPersistent(false);
        verify(camel, never()).setPersistent(false);
    }

    @Test
    void lightningReturnsOnlyTheTransferredRiderAndTeam() {
        var pig = mock(Mob.class);
        var plugin = withListedMob(pig, EntityType.PIG);
        var listener = new Protection(plugin);
        var board = mainBoard(plugin);
        var team = mock(Team.class);

        var zap = mock(EntityZapEvent.class);
        var replacement = mock(Mob.class);
        var rider = mock(Player.class);
        when(zap.getEntity()).thenReturn(pig);
        when(zap.getReplacementEntity()).thenReturn(replacement);
        when(replacement.getPassengers()).thenReturn(List.of(rider));
        when(board.getEntityTeam(replacement)).thenReturn(team);
        listener.onZap(zap);

        // A bolt can call back with another replacement that inherited nothing.
        when(zap.getReplacementEntity()).thenReturn(mock(Mob.class));
        listener.onZap(zap);
        verify(zap, times(2)).setCancelled(true);
        verify(team).removeEntity(replacement);
        verify(team).addEntity(pig);
        var order = org.mockito.Mockito.inOrder(rider, pig);
        order.verify(rider).leaveVehicle();
        order.verify(pig).addPassenger(rider);
        verify(rider).leaveVehicle();

        var other = mock(Mob.class);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        when(zap.getEntity()).thenReturn(other);
        clearInvocations(zap);
        listener.onZap(zap);
        verify(zap, never()).setCancelled(true);
        verify(zap, never()).getReplacementEntity();
    }

    private static ExplosionPrimeEvent prime(Protection listener, Entity entity) {
        var event = mock(ExplosionPrimeEvent.class);
        when(event.getEntity()).thenReturn(entity);
        listener.onPrime(event);
        return event;
    }

    @Test
    void onlyAProtectedMobInItsWorldIsPreventedFromExploding() {
        // Use a listed mob available on the minimum API, which predates sulfur cubes.
        Wolf listed = mock(Wolf.class);
        var listener = new Protection(withListedMob(listed, EntityType.WOLF));
        verify(prime(listener, listed)).setCancelled(true);

        Wolf ordinary = mock(Wolf.class);
        when(ordinary.getUniqueId()).thenReturn(UUID.randomUUID());
        verify(prime(listener, ordinary), never()).setCancelled(true);
        verify(prime(listener, mock(TNTPrimed.class)), never()).setCancelled(true);
        when(listed.getWorld().getName()).thenReturn("town");
        verify(prime(listener, listed), never()).setCancelled(true);

        // The minimum API has no sulfur cube.
        for (var type : EntityType.values()) {
            if (type.name().equals("SULFUR_CUBE")) {
                var cube = mock(Mob.class);
                var protection = new Protection(withListedMob(cube, type));
                checkShearing(protection, cube, false);
                verify(prime(protection, cube)).setCancelled(true);
                verify(bucket(protection, cube)).setCancelled(true);
            }
        }
    }

    @Test
    void protectedBiteStopsBeforePlayerRulesAndEndsTheChase() {
        Wolf wolf = mock(Wolf.class);
        var plugin = withListedMob(wolf, EntityType.WOLF);
        Player player = mock(Player.class);
        when(wolf.getTarget()).thenReturn(player);
        DamageSource source = mock(DamageSource.class);
        when(source.getCausingEntity()).thenReturn(wolf);
        var hit = mock(EntityDamageEvent.class);
        when(hit.getDamageSource()).thenReturn(source);
        when(hit.getCause()).thenReturn(DamageCause.ENTITY_ATTACK);
        when(hit.getEntity()).thenReturn(player);

        var listener = new Protection(plugin);
        listener.onDamage(hit);

        verify(hit).setCancelled(true);
        verify(wolf).setTarget(null);
        verify(plugin, never()).profile(player);

        clearInvocations(hit);
        Wolf ordinary = mock(Wolf.class);
        when(ordinary.getUniqueId()).thenReturn(UUID.randomUUID());
        when(source.getCausingEntity()).thenReturn(ordinary);
        listener.onDamage(hit);
        verify(hit, never()).setCancelled(true);
    }

    @Test
    void protectedAttackCannotPushAPlayerButPassiveBumpsStillWork() {
        Wolf wolf = mock(Wolf.class);
        var listener = new Protection(withListedMob(wolf, EntityType.WOLF));
        var push = mock(EntityPushedByEntityAttackEvent.class);
        Player player = mock(Player.class);
        when(push.getEntity()).thenReturn(player);
        when(push.getPushedBy()).thenReturn(wolf);
        when(push.getCause()).thenReturn(EntityKnockbackEvent.Cause.PUSH);
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);

        when(push.getCause()).thenReturn(EntityKnockbackEvent.Cause.ENTITY_ATTACK);
        listener.onAttackPush(push);
        verify(push).setCancelled(true);

        clearInvocations(push);
        Wolf ordinary = mock(Wolf.class);
        when(ordinary.getUniqueId()).thenReturn(UUID.randomUUID());
        when(push.getPushedBy()).thenReturn(ordinary);
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);

        when(push.getPushedBy()).thenReturn(wolf);
        when(push.getEntity()).thenReturn(ordinary);
        listener.onAttackPush(push);
        verify(push, never()).setCancelled(true);
    }

    @Test
    void protectedMobsCannotTargetEvenAPlayerWithoutAProfile() {
        for (var reason : List.of(TargetReason.OWNER_ATTACKED_TARGET, TargetReason.TARGET_ATTACKED_OWNER,
                TargetReason.CLOSEST_PLAYER, TargetReason.TARGET_ATTACKED_ENTITY)) {
            assertTrue(Protection.blocksTarget(null, reason, "wolf", false, true));
            assertFalse(Protection.blocksTarget(null, reason, "wolf", false, false));
        }
        assertFalse(Protection.blocksTarget(null, TargetReason.TEMPT, "goat", false, true));
        assertFalse(Protection.blocksTarget(null, TargetReason.FOLLOW_LEADER, "happy_ghast", false, true));
        assertTrue(Protection.blocksTarget(null, TargetReason.FOLLOW_LEADER, "wolf", false, true));
    }

    @Test
    void onlyAnActiveRefillGrantTopsUpALowBar() {
        var fill = profile("fill-hunger: true");
        assertTrue(Protection.needsFood(fill, 0));
        assertTrue(Protection.needsFood(fill, 19));
        assertFalse(Protection.needsFood(fill, 20));
        assertFalse(Protection.needsFood(profile("prevent-hunger: true"), 5));
        assertFalse(Protection.needsFood(null, 5));
    }

    @Test
    void pvpIsBlockedInEitherDirectionWithoutBlockingSelfOrEnvironmentalDamage() {
        var pvp = profile("block-pvp: true");
        var normal = profile("keep-inventory: true");
        assertTrue(Protection.blocksPlayerDamage(pvp, null, true));
        assertTrue(Protection.blocksPlayerDamage(null, pvp, true));
        assertFalse(Protection.blocksPlayerDamage(normal, normal, true));
        assertFalse(Protection.blocksPlayerDamage(null, null, true));
        assertFalse(Protection.blocksPlayerDamage(pvp, pvp, false));
        assertFalse(Protection.blocksPlayerDamage(pvp, null, false));
    }

    @Test
    void fullProtectionAlsoStopsSelfDamageAndOutgoingHits() {
        var safe = profile("protect: true");
        assertTrue(Protection.blocksPlayerDamage(safe, null, false));
        assertTrue(Protection.blocksPlayerDamage(null, safe, true));
        assertTrue(Protection.blocksPlayerDamage(safe, null, true));
    }

    @Test
    void blockedShotsDoNotSendTheOwnersWolvesInEitherDirection() {
        for (var grant : List.of(profile("block-pvp: true"), profile("protect: true", "protect-tamed: true"))) {
            assertTrue(Protection.blocksOwnerAttack(TargetReason.OWNER_ATTACKED_TARGET, grant, null));
            assertTrue(Protection.blocksOwnerAttack(TargetReason.OWNER_ATTACKED_TARGET, null, grant));
            assertFalse(Protection.blocksOwnerAttack(TargetReason.TARGET_ATTACKED_OWNER, grant, grant));
            assertFalse(Protection.blocksOwnerAttack(TargetReason.TEMPT, grant, null));
        }
        assertFalse(Protection.blocksOwnerAttack(TargetReason.OWNER_ATTACKED_TARGET, null, null));
    }

    @Test
    void tamingAndListingAreIndependentAndFollowTheCurrentOwnerAndWorld() {
        UUID owner = UUID.randomUUID();
        var config = """
                schema-version: 1
                profiles:
                  custom:
                    players: [%s]
                    protect-tamed: true
                    worlds: [garden]
                """.formatted(owner);
        var policies = Policies.read(new StringReader(config), type -> true);
        var listed = new Pet("wolf", Set.of("farm"));
        assertTrue(Protection.coverage(policies, null, owner, "cat", "garden").active());
        assertTrue(Protection.coverage(policies, listed, owner, "wolf", "garden").active());
        assertFalse(Protection.coverage(policies, listed, UUID.randomUUID(), "wolf", "garden").active());
        assertFalse(Protection.coverage(policies, null, owner, "cat", "farm").active());
        assertTrue(Protection.coverage(policies, listed, null, "wolf", "farm").active());
        assertFalse(Protection.coverage(policies, listed, null, "cat", "farm").active());
        assertFalse(policies.players().get(owner).blockPvp());
    }

    @Test
    void protectedMobsTakeNoNormalDamageButCanStillBeRemoved() {
        assertTrue(Protection.blocksMobDamage(DamageCause.ENTITY_ATTACK, true));
        assertFalse(Protection.blocksMobDamage(DamageCause.ENTITY_ATTACK, false));
        assertFalse(Protection.blocksMobDamage(DamageCause.KILL, true));
        assertFalse(Protection.blocksMobDamage(DamageCause.VOID, true));
    }

    @ParameterizedTest
    @CsvSource({"0, 4.0", "1, 8.0"})
    void hidingParticlesNeverRestoresSpentAbsorption(int amplifier, double full) {
        var plugin = mock(KittenCare.class);
        var server = mock(Server.class);
        var player = distinctPlayer();
        var hearts = mock(PotionEffect.class);
        var quiet = mock(PotionEffect.class);
        when(plugin.getServer()).thenReturn(server);
        doReturn(List.of(player)).when(server).getOnlinePlayers();
        when(plugin.profile(player)).thenReturn(profile("protect: true"));
        when(player.getActivePotionEffects()).thenReturn(List.of(hearts));
        when(hearts.hasParticles()).thenReturn(true);
        when(hearts.getAmplifier()).thenReturn(amplifier);
        when(hearts.withParticles(false)).thenReturn(quiet);
        var listener = new Protection(plugin);
        // A real PotionEffectType needs Paper's registry.
        // refillsHearts must stay private so the static mock runs the real amount check.
        try (var types = mockStatic(Protection.class)) {
            types.when(() -> Protection.isAbsorption(hearts)).thenReturn(true);
            when(player.getAbsorptionAmount()).thenReturn(full - 0.5, full, 0.0);
            listener.refresh();
            verify(player, never()).addPotionEffect(any());
            listener.refresh();
            verify(player).addPotionEffect(quiet);
            listener.refresh();
            verify(player).addPotionEffect(quiet);

            types.when(() -> Protection.isAbsorption(hearts)).thenReturn(false);
            listener.refresh();
            verify(player, times(2)).addPotionEffect(quiet);
        }
    }

    @Test
    void hidesOnlyTheParticlesOfNewAndEarlierEffects() {
        var plugin = mock(KittenCare.class);
        var server = mock(Server.class);
        var scheduler = mock(BukkitScheduler.class);
        var player = distinctPlayer();
        var swirls = mock(PotionEffect.class);
        var quiet = mock(PotionEffect.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        doReturn(List.of(player)).when(server).getOnlinePlayers();
        when(swirls.hasParticles()).thenReturn(true);
        when(swirls.withParticles(false)).thenReturn(quiet);
        when(player.getActivePotionEffects()).thenReturn(List.of(swirls, quiet));
        when(player.getAbsorptionAmount()).thenReturn(4.0); // no used hearts, so the effect type does not matter
        when(player.getFoodLevel()).thenReturn(20);
        var listener = new Protection(plugin);
        var event = mock(EntityPotionEffectEvent.class);
        when(event.getEntity()).thenReturn(player);

        listener.onEffect(event); // an effect ends
        when(event.getNewEffect()).thenReturn(quiet);
        listener.onEffect(event); // the plugin's own change must not start another one
        verifyNoInteractions(scheduler);

        when(event.getNewEffect()).thenReturn(swirls);
        listener.onEffect(event);
        var later = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).runTask(any(), later.capture());
        for (var current : new Profile[] {null, profile("block-pvp: true"), profile("protect: true", "hide-particles: false")}) {
            when(plugin.profile(player)).thenReturn(current);
            later.getValue().run();
            listener.refresh();
        }
        verify(player, never()).addPotionEffect(any());

        when(plugin.profile(player)).thenReturn(profile("protect: true"));
        later.getValue().run();
        verify(player).addPotionEffect(quiet);
        listener.refresh(); // effects from before the profile
        verify(player, times(2)).addPotionEffect(quiet);
        verify(player, never()).removePotionEffect(any());
    }

    @Test
    void noticesArePerPlayerAndSuppressedHitsDoNotRestartTheTimer() {
        var listener = new Protection(null);
        var attacker = UUID.randomUUID();
        assertTrue(listener.beginNotice(attacker, 0));
        assertFalse(listener.beginNotice(attacker, 0));
        assertTrue(listener.beginNotice(UUID.randomUUID(), 0));
        assertFalse(listener.beginNotice(attacker, 2_999_999_999L));
        assertTrue(listener.beginNotice(attacker, 3_000_000_000L));
    }

    @Test
    void sweepsAndThornsNeverNotifyOrConsumeTheCooldown() {
        var mob = mock(Mob.class);
        var listener = new Protection(withListedMob(mob, EntityType.CAT));
        var attacker = distinctPlayer();
        when(attacker.isOnline()).thenReturn(true);
        var source = mock(DamageSource.class);
        when(source.getCausingEntity()).thenReturn(attacker);
        var hit = mock(EntityDamageByEntityEvent.class);
        when(hit.getDamageSource()).thenReturn(source);
        when(hit.getEntity()).thenReturn(mob);
        when(hit.getCause()).thenReturn(DamageCause.ENTITY_SWEEP_ATTACK, DamageCause.THORNS, DamageCause.ENTITY_ATTACK);
        listener.onDamage(hit);
        listener.onDamage(hit);
        verify(attacker, never()).sendActionBar(any(Component.class));
        listener.onDamage(hit);
        verify(attacker).sendActionBar(Component.text(Messages.BLOCKED_HIT));
    }

    @Test
    void voidRescueMovesThePlayerToTheSpawnAndRetriesWhenRefused() {
        var plugin = mock(KittenCare.class);
        var server = mock(Server.class);
        var scheduler = mock(BukkitScheduler.class);
        var log = mock(Logger.class);
        var world = mock(World.class);
        var spawn = new Location(world, 1, 70, 1);
        var player = distinctPlayer();
        var hit = mock(EntityDamageEvent.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(log);
        when(plugin.profile(player)).thenReturn(profile("protect: true"));
        when(server.getScheduler()).thenReturn(scheduler);
        when(world.getMinHeight()).thenReturn(-64);
        when(player.isOnline()).thenReturn(true);
        when(player.getWorld()).thenReturn(world);
        when(player.getRespawnLocation()).thenReturn(spawn);
        when(hit.getEntity()).thenReturn(player);
        when(hit.getCause()).thenReturn(DamageCause.VOID);

        new Protection(plugin).onDamage(hit);
        verify(hit).setCancelled(true);
        var rescue = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).runTask(any(), rescue.capture());

        when(player.getY()).thenReturn(-64.0);
        rescue.getValue().run(); // already out of the void
        verify(player, never()).teleport(spawn);

        when(player.getY()).thenReturn(-65.0);
        rescue.getValue().run();
        rescue.getValue().run(); // refused twice: passengers off each time, one warning
        verify(player, times(2)).eject();
        verify(log).warning(any(String.class));
        verify(player, never()).setFallDistance(0);

        when(player.teleport(spawn)).thenReturn(true);
        rescue.getValue().run();
        verify(player).setFallDistance(0);
        verify(player, times(2)).eject();
    }

    @Test
    void listenerOrderPreservesVoidRescueAndRespectsOtherCancellations() throws NoSuchMethodException {
        checkHandler("beforeGraves", PlayerDeathEvent.class, EventPriority.LOWEST, true);
        checkHandler("onDeath", PlayerDeathEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onDamage", EntityDamageEvent.class, EventPriority.HIGHEST, false);
        checkHandler("onBucket", PlayerBucketEntityEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onPlayerShear", PlayerShearEntityEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onBlockShear", BlockShearEntityEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onWardenAnger", WardenAngerChangeEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onVehicleExit", VehicleExitEvent.class, EventPriority.HIGHEST, false);
        checkHandler("onDismount", EntityDismountEvent.class, EventPriority.HIGHEST, false);
        checkHandler("onMount", EntityMountEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onZap", EntityZapEvent.class, EventPriority.HIGHEST, false);
        checkHandler("onStatue", EntityChangeBlockEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onPrime", ExplosionPrimeEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onAttackPush", EntityPushedByEntityAttackEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onTarget", EntityTargetLivingEntityEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onFoodChange", FoodLevelChangeEvent.class, EventPriority.HIGHEST, true);
        checkHandler("onEffect", EntityPotionEffectEvent.class, EventPriority.MONITOR, true);
    }

    private static void checkHandler(String method, Class<?> event, EventPriority priority, boolean ignoreCancelled)
            throws NoSuchMethodException {
        checkHandler(Protection.class, method, event, priority, ignoreCancelled);
    }

    private static void checkHandler(Class<?> owner, String method, Class<?> event, EventPriority priority,
            boolean ignoreCancelled) throws NoSuchMethodException {
        var handler = owner.getMethod(method, event).getAnnotation(EventHandler.class);
        assertNotNull(handler, method);
        assertEquals(priority, handler.priority(), method);
        assertEquals(ignoreCancelled, handler.ignoreCancelled(), method);
    }

    // Stand in for server-backed ItemStack equality, including count and metadata.
    private static final class Stack extends ItemStack {
        private final String contents;

        Stack(String contents) {
            this.contents = contents;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Stack stack && contents.equals(stack.contents);
        }

        @Override public int hashCode() {
            return contents.hashCode();
        }
    }

    // The Paper event stores real flags and drops. The revive setter needs a live player's attributes.
    private static final class Death extends PlayerDeathEvent {
        double revive;

        Death() {
            super(null, null, new ArrayList<>(), 35, (Component) null, true);
            getDrops().add(new Stack("diamonds x5"));
            setShouldDropExperience(true);
        }

        void apply(Profile profile) {
            Protection.applyDeathPolicy(this, profile, () -> new ItemStack[]{null, new Stack("diamonds x5")});
        }

        @Override
        public void setReviveHealth(double health) {
            revive = health;
        }
    }

    @Test
    void cancellingDirectDeathAlsoHidesBothRewardsFromCopyingListeners() {
        var event = new Death();
        event.getDrops().add(new Stack("head"));
        event.apply(profile("protect: true"));
        assertTrue(event.isCancelled());
        assertEquals(1.0, event.revive);
        assertNoRewards(event);
    }

    @Test
    void retainedStacksAreRemovedOnceAndBonusDropsSurviveBothPasses() {
        var event = new Death();
        var keep = profile("keep-inventory: true", "keep-xp: true");
        event.apply(keep);
        assertNoRewards(event);
        var bonus = List.of(new Stack("diamonds x5"), new Stack("emeralds x7"));
        event.getDrops().addAll(bonus);
        event.setDroppedExp(8);
        event.setShouldDropExperience(true);
        event.setKeepLevel(false);
        event.apply(keep);
        assertFalse(event.isCancelled());
        assertTrue(event.getKeepInventory());
        assertEquals(bonus, event.getDrops());
        assertTrue(event.getKeepLevel());
        assertFalse(event.shouldDropExperience());
        assertEquals(0, event.getDroppedExp());
    }

    @Test
    void restoringInventoryDropsAndResettingKeepDoesNotDuplicateItems() {
        var event = new Death();
        var keep = profile("keep-inventory: true");
        event.apply(keep);
        assertTrue(event.getDrops().isEmpty());
        event.setKeepInventory(false);
        event.getDrops().add(new Stack("diamonds x5"));
        event.getDrops().add(new Stack("emeralds x7"));
        event.apply(keep);
        assertTrue(event.getKeepInventory());
        assertEquals(List.of(new Stack("emeralds x7")), event.getDrops());
    }

    @Test
    void removesOneExactMatchPerOccupiedSlotAndLeavesOtherLoot() {
        var event = new Death();
        var keep = profile("keep-inventory: true");
        event.getDrops().addAll(List.of(new Stack("helmet"), new Stack("shield"), new Stack("diamonds x5")));
        var loot = List.of(new Stack("head"), new Stack("enchanted helmet"), new Stack("diamonds x2"),
                new Stack("diamonds x5"));
        event.getDrops().addAll(loot);
        var slots = new ItemStack[41];
        slots[0] = new Stack("diamonds x5");
        slots[12] = new Stack("diamonds x5");
        slots[39] = new Stack("helmet");
        slots[40] = new Stack("shield");
        Protection.applyDeathPolicy(event, keep, () -> slots);
        assertEquals(loot, event.getDrops());
        assertSame(loot.getLast(), event.getDrops().getLast());
    }

    @Test
    void vanillaKeepAlreadyExcludedTheInventoryFromDrops() {
        var event = new Death();
        var keep = profile("keep-inventory: true");
        event.setKeepInventory(true);
        event.apply(keep);
        event.apply(keep);
        assertTrue(event.getKeepInventory());
        assertEquals(List.of(new Stack("diamonds x5")), event.getDrops());
    }

    private static void assertNoRewards(PlayerDeathEvent event) {
        assertTrue(event.getKeepInventory());
        assertTrue(event.getDrops().isEmpty());
        assertTrue(event.getKeepLevel());
        assertFalse(event.shouldDropExperience());
        assertEquals(0, event.getDroppedExp());
    }

    @Test
    void eitherRewardCanStillDropIndependently() {
        var xp = new Death();
        xp.apply(profile("keep-inventory: true"));
        assertTrue(xp.getDrops().isEmpty());
        assertFalse(xp.getKeepLevel());
        assertTrue(xp.shouldDropExperience());
        assertEquals(35, xp.getDroppedExp());

        var items = new Death();
        items.apply(profile("keep-xp: true"));
        assertFalse(items.getKeepInventory());
        assertEquals(1, items.getDrops().size());
        assertEquals(0, items.getDroppedExp());

        var ordinary = new Death();
        ordinary.apply(null);
        assertFalse(ordinary.isCancelled());
        assertEquals(1, ordinary.getDrops().size());
        assertEquals(35, ordinary.getDroppedExp());
    }
}
