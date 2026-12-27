package io.github.eastmadc.kittencare;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MobCheckTest {
    private final KittenCare plugin = mock(KittenCare.class, CALLS_REAL_METHODS);
    private final Player admin = mock(Player.class);
    private final Tameable cat = mock(Tameable.class);
    private final UUID id = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    @TempDir Path folder;

    @BeforeEach
    void setup() {
        doReturn(folder.toFile()).when(plugin).getDataFolder();
        doReturn(Logger.getAnonymousLogger()).when(plugin).getLogger();
        when(admin.hasPermission("kittencare.admin")).thenReturn(true);
        when(cat.getUniqueId()).thenReturn(id);
        aim(cat, EntityType.CAT);
    }

    private void aim(Mob mob, EntityType type) {
        when(admin.getTargetEntity(5, false)).thenReturn(mob);
        when(admin.canSee(mob)).thenReturn(true);
        when(mob.isValid()).thenReturn(true);
        when(mob.getType()).thenReturn(type);
        World world = mock(World.class);
        when(world.getName()).thenReturn("farm");
        when(mob.getWorld()).thenReturn(world);
    }

    private void load(String pets) throws IOException {
        Files.writeString(folder.resolve("config.yml"), """
                schema-version: 1
                permission-profile: safe
                profiles:
                  safe: {players: ['%s'], protect-tamed: true, worlds: [farm]}
                protected-mobs: %s
                """.formatted(owner, pets));
        plugin.onCommand(admin, null, "kittencare", new String[]{"reload"});
        assertTrue(plugin.policies().players().containsKey(owner));
    }

    private void check(String expected) {
        clearInvocations(admin);
        plugin.onCommand(admin, null, "kittencare", new String[]{"check"});
        verify(admin).sendPlainMessage(expected);
        verify(admin, times(1)).sendPlainMessage(anyString());
    }

    @Test
    void checkingTwiceLeavesTheListingAndBothFilesAlone() throws IOException {
        load("[]");
        plugin.onCommand(admin, null, "kittencare", new String[]{"protect"});
        var config = folder.resolve("config.yml");
        var file = folder.resolve("assignments.yml");
        var before = Files.readAllBytes(config);
        var entries = Files.readAllBytes(file);
        var active = plugin.policies();
        assertTrue(active.pets().containsKey(id));
        check("This cat is protected by /kittencare protect.");
        check("This cat is protected by /kittencare protect.");
        when(cat.isTamed()).thenReturn(true);
        when(cat.getOwnerUniqueId()).thenReturn(owner);
        check("This cat is protected by /kittencare protect and its owner's profile.");
        when(cat.isTamed()).thenReturn(false);
        when(cat.getUniqueId()).thenReturn(UUID.randomUUID());
        check("This cat is not protected.");
        when(cat.getUniqueId()).thenReturn(owner);
        check("This cat is not protected.");
        assertSame(active, plugin.policies());
        assertArrayEquals(before, Files.readAllBytes(config));
        assertArrayEquals(entries, Files.readAllBytes(file));
    }

    @Test
    void wrongTypesNeedDifferentFixesForManualAndCommandListings() throws IOException {
        load("[{uuid: '" + id + "', type: wolf}]");
        check("This cat is not protected. Wrong mob type in config.yml (" + id + ").");
        load("[]");
        plugin.onCommand(admin, null, "kittencare", new String[]{"protect"});
        when(cat.getType()).thenReturn(EntityType.WOLF);
        check("This wolf is not protected. Wrong mob type on file. Run /kittencare protect again.");
        plugin.onCommand(admin, null, "kittencare", new String[]{"protect"});
        check("This wolf is protected by /kittencare protect.");
    }

    @Test
    void staleCommandListingDoesNotSuggestProtectForAnUnsupportedMob() throws IOException {
        load("[]");
        plugin.onCommand(admin, null, "kittencare", new String[]{"protect"});
        Mob zombie = mock(Mob.class);
        when(zombie.getUniqueId()).thenReturn(id);
        aim(zombie, EntityType.ZOMBIE);
        check("This zombie is not protected. Wrong mob type on file. KittenCare cannot protect a zombie.");
    }

    @Test
    void distinguishesListingFromDirectOwnerEvenAfterRejectedReload() throws IOException {
        load("[{uuid: '" + id + "', type: cat, worlds: [town]}]");
        check("This cat is not protected. The config.yml (" + id + ") entry excludes this world.");
        when(cat.isTamed()).thenReturn(true);
        when(cat.getOwnerUniqueId()).thenReturn(owner);
        Files.writeString(folder.resolve("config.yml"), "invalid");
        plugin.onCommand(admin, null, "kittencare", new String[]{"reload"});
        check("This cat is protected by its owner's profile. The config.yml (" + id + ") entry excludes this world.");
        when(cat.getWorld().getName()).thenReturn("town");
        check("This cat is protected by config.yml (" + id + ").");
        when(cat.getWorld().getName()).thenReturn("farm");
        load("[{uuid: '" + id + "', type: cat}]");
        check("This cat is protected by config.yml (" + id + ") and its owner's profile.");
        when(cat.getUniqueId()).thenReturn(UUID.randomUUID());
        check("This cat is protected by its owner's profile.");
        when(cat.getOwnerUniqueId()).thenReturn(UUID.randomUUID());
        check("This cat is not protected.");
        assertFalse(Files.exists(folder.resolve("assignments.yml")));
    }

    @ParameterizedTest
    @CsvSource({"BEE,bee", "FROG,tadpole"})
    void configUsesTheListedIdAfterReplacement(EntityType type, String listed) throws IOException {
        load("[{uuid: '" + id + "', type: " + listed + "}]");
        var data = mock(PersistentDataContainer.class);
        var key = NamespacedKey.fromString("kittencare:origin");
        when(data.has(key, PersistentDataType.STRING)).thenReturn(true);
        when(data.get(key, PersistentDataType.STRING)).thenReturn(id.toString());
        var replacement = mock(Mob.class);
        aim(replacement, type);
        when(replacement.getPersistentDataContainer()).thenReturn(data);
        when(replacement.getUniqueId()).thenReturn(UUID.randomUUID());
        check("This " + type.name().toLowerCase(Locale.ROOT) + " is protected by config.yml (" + id + ").");
        when(replacement.getWorld().getName()).thenReturn("town");
        load("[{uuid: '" + id + "', type: " + listed + ", worlds: [farm]}]");
        check("This " + type.name().toLowerCase(Locale.ROOT) + " is not protected. The config.yml (" + id + ") entry excludes this world.");
    }

    @Test
    void requiresAnAdminInGameAndAVisibleLivingTarget() throws IOException {
        load("[]");
        CommandSender console = mock(CommandSender.class);
        when(console.hasPermission("kittencare.admin")).thenReturn(true);
        plugin.onCommand(console, null, "kittencare", new String[]{"check"});
        verify(console).sendPlainMessage(Messages.IN_GAME);
        when(admin.canSee(cat)).thenReturn(false);
        check(Messages.AIM);
        when(admin.canSee(cat)).thenReturn(true);
        when(cat.isDead()).thenReturn(true);
        check(Messages.AIM);
        when(admin.getTargetEntity(5, false)).thenReturn(null);
        check(Messages.AIM);
        when(admin.hasPermission("kittencare.admin")).thenReturn(false);
        check(Messages.SELF_ONLY);
        verify(admin, never()).getTargetEntity(5, false);
    }
}
