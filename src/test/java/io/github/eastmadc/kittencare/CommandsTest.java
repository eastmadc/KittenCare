package io.github.eastmadc.kittencare;

import static org.junit.jupiter.api.Assertions.*;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.minecart.CommandMinecart;
import org.bukkit.event.Cancellable;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CommandsTest {
    private static final UUID A = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID B = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final Policies DATA = Policies.read(new StringReader("""
            schema-version: 1
            profiles:
              safe:
                players: ['00000000-0000-4000-8000-000000000001']
                block-pvp: true
                fill-hunger: true
                protect-tamed: true
                worlds: [world]
              keep: {players: []}
            permission-profile: safe
            protected-mobs: [{uuid: '00000000-0000-4000-8000-000000000003', type: villager}]
            """), name -> true);

    abstract static class MissingXp implements Cancellable {
        public void setReviveHealth(double health) {}
    }

    abstract static class WrongParameter extends MissingXp {
        public void setShouldDropExperience(int value) {}
    }

    abstract static class WrongResult extends MissingXp {
        public boolean setShouldDropExperience(boolean value) { return value; }
    }

    abstract static class Inherited extends MissingXp {
        public void setShouldDropExperience(boolean value) {}
    }

    static class NotCancellable {
        public void setReviveHealth(double health) {}
        public void setShouldDropExperience(boolean value) {}
    }

    @Test
    void checksTheActualDeathApiBeforeRegisteringListeners() {
        assertTrue(KittenCare.compatible(PlayerDeathEvent.class));
        assertTrue(KittenCare.compatible(Inherited.class));
        assertFalse(KittenCare.compatible(MissingXp.class));
        assertFalse(KittenCare.compatible(WrongParameter.class));
        assertFalse(KittenCare.compatible(WrongResult.class));
        assertFalse(KittenCare.compatible(NotCancellable.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"add Alex safe", "remove .Alex", "remove 00000000-0000-4000-8000-000000000001", "status Alex", "status check", "check", "list", "reload", "protect",
            "unprotect", "unprotect 00000000-0000-4000-8000-000000000003"})
    void recognizesTheAdminForms(String line) {
        var args = line.split(" ");
        assertEquals(args[0], Commands.action(args));
    }

    @ParameterizedTest
    @ValueSource(strings = {"add", "add A", "remove", "remove A safe", "unprotect a b", "status a b",
            "list a", "protect A", "check A", "reload now", "garbage"})
    void wrongArityCantAccidentallyModifyAnything(String line) {
        assertEquals("", Commands.action(line.split(" ")));
    }

    @Test
    void acceptsOnlyKnownOfflineNamesWithoutFollowingStaleAliases() {
        assertTrue(Commands.knownOffline(".emma", ".Emma", false, true));
        assertFalse(Commands.knownOffline("Emma", ".Emma", false, true));
        assertFalse(Commands.knownOffline("Emma", null, false, true));
        assertFalse(Commands.knownOffline("Emma", "Emma", true, true));
        assertFalse(Commands.knownOffline("Emma", "Emma", false, false));
    }

    @Test
    void requiresWholeUuidToRemoveUncachedPlayersOrUnloadedMobs() {
        assertEquals(A, Commands.id(A.toString()));
        assertNull(Commands.id("0-0-4000-8000-1"));
        assertNull(Commands.id("Emma"));
    }

    @Test
    void tabShowsOnlyRelevantCommandsAndDoesNotEnumeratePlayersForOrdinaryUsers() {
        assertEquals(List.of("status"), complete(false, "S"));
        assertEquals(List.of(), complete(false, "status", ""));
        assertEquals(List.of(), complete(false, "add", "Alex", ""));
        assertEquals(List.of("check"), complete(true, "Ch"));
        assertEquals(List.of(), complete(false, "Ch"));
        assertEquals(List.of(), complete(true, "check", ""));
        assertEquals(List.of("remove", "reload"), complete(true, "RE"));
        assertEquals(List.of("safe"), complete(true, "Add", "Alex", "S"));
        assertEquals(List.of(), complete(true, "protect", ""));
        assertEquals(List.of("alex", "Ash"), Commands.complete(true, new String[]{"STATUS", "a"}, DATA,
                () -> Stream.of("Bob", "Ash", "alex")));
    }

    private static List<String> complete(boolean admin, String... args) {
        return Commands.complete(admin, args, DATA, () -> fail("unnecessary name lookup"));
    }

    @Test
    void statusDistinguishesWorldModeAndDirectOwnership() {
        assertEquals(List.of("KittenCare is not active for Emma: the profile safe does not cover world_nether."),
                Messages.status("Emma", DATA, A, false, "world_nether", "survival"));
        assertEquals(List.of("KittenCare is not active for Emma: the profile safe does not cover Creative mode."),
                Messages.status("Emma", DATA, A, true, "world", "creative"));
        assertEquals(List.of("KittenCare (safe): normal damage, no PvP", "Hunger bar stays full.",
                "Tamed animals are protected."), Messages.status("Emma", DATA, A, false, "world", "survival"));
        assertEquals(List.of("KittenCare (safe): normal damage, no PvP", "Hunger bar stays full."),
                Messages.status("Emma", DATA, B, true, "world", "survival"));
    }

    @Test
    void distinguishesMovingRemovingAndNoChange() {
        var current = DATA.players().get(A);
        assertEquals("Emma now uses safe.", Messages.assigned("Emma", null, "safe"));
        assertEquals("Emma moved from safe to keep.", Messages.assigned("Emma", current, "keep"));
        assertEquals("Emma already uses safe.", Messages.assigned("Emma", current, "safe"));
        assertEquals("Emma removed from safe.", Messages.assigned("Emma", current, null));
        assertEquals("Emma has no profile to remove.", Messages.assigned("Emma", null, null));
        assertEquals("No profile has that name. Choose: safe, keep.", Messages.choices(DATA));
    }

    @Test
    void unlistingDoesNotClaimToRevokeAnOwnerGrant() {
        assertTrue(Messages.mob("wolf", true, false, true).contains("still protects"));
        assertEquals("This wolf is no longer protected.", Messages.mob("wolf", true, false, false));
        assertEquals("This wolf is now protected.", Messages.mob("wolf", false, true, false));
        assertEquals("This wolf is already protected.", Messages.mob("wolf", true, true, false));
    }

    @Test
    void listIncludesConfigEntriesAndHandlesUnknownNames() {
        assertEquals(List.of("safe: Emma", "Group profile: safe", "Protected mobs: 1", "villager 00000000-0000-4000-8000-000000000003"),
                Messages.list(DATA, id -> "Emma"));
        assertEquals("safe: " + A, Messages.list(DATA, id -> null).getFirst());
        assertEquals(List.of("Nobody and nothing is protected yet."), Messages.list(Policies.EMPTY, id -> null));
        var groupOnly = Policies.read(new StringReader("schema-version: 1\npermission-profile: safe\n"
                + "profiles: {safe: {players: []}}"), type -> true);
        assertEquals(List.of("Nobody is added by name. Players with the kittencare.profile permission get safe."),
                Messages.list(groupOnly, id -> null));
    }

    @Test
    void adminGetsLocationWithoutYamlOrFalseRetainedState() {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> Policies.yaml(new StringReader("secret: one\nsecret: two"), "assignments.yml"));
        String reason = "assignments.yml, line 2, column 1: invalid YAML or a setting written twice.";
        assertEquals(reason, failure.getMessage());
        assertEquals("KittenCare is off, nobody is protected: " + reason
                + " Fix it, then run /kittencare reload.", Messages.off(reason));
        assertEquals("Reload refused: " + reason + " The old settings work only until the next restart. "
                + "Fix it and reload again.", Messages.rejected(reason));
        assertEquals("KittenCare is off right now.", Messages.OFF);
    }

    @Test
    void onlyPermittedNonBlockSendersCanAdminister() {
        assertTrue(KittenCare.admin(sender(CommandSender.class, true)));
        assertFalse(KittenCare.admin(sender(CommandSender.class, false)));
        assertFalse(KittenCare.admin(sender(BlockCommandSender.class, true)));
        assertFalse(KittenCare.admin(sender(CommandMinecart.class, true)));
    }

    private static CommandSender sender(Class<? extends CommandSender> type, boolean permitted) {
        return (CommandSender) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> {
                    assertEquals("hasPermission", method.getName());
                    assertEquals("kittencare.admin", args[0]);
                    return permitted;
                });
    }

    @Test
    void aSpecificRepairInstructionAppearsOnce() {
        String reason = "Someone still uses the profile safe, which is gone from config.yml. "
                + "Put it back, then run /kittencare reload.";
        assertEquals("Reload refused: " + reason, Messages.rejected(reason));
        assertEquals("KittenCare is off, nobody is protected: " + reason, Messages.off(reason));
    }

    @Test
    void reloadCountsOnlyDirectPlayersAndListedMobs() {
        assertEquals("KittenCare reloaded: 0 players, 0 mobs.", Messages.reloaded(Policies.EMPTY));
        assertEquals("KittenCare reloaded: 1 player, 1 mob.", Messages.reloaded(DATA));
        assertEquals("Emma still gets safe through the kittencare.profile permission.",
                Messages.permission("Emma", DATA.permission().name()));
    }
}
