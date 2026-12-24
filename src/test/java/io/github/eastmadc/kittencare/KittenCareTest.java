package io.github.eastmadc.kittencare;

import static org.junit.jupiter.api.Assertions.*;

import io.github.eastmadc.kittencare.Policies.Profile;
import java.io.StringReader;
import java.util.List;
import org.bukkit.event.entity.EntityTargetEvent.TargetReason;
import org.junit.jupiter.api.Test;

class KittenCareTest {
    private static Profile profile(String name, String... settings) {
        String config = "schema-version: 1\npermission-profile: " + name
                + "\nprofiles:\n  " + name + ":\n    players: []\n    " + String.join("\n    ", settings);
        return Policies.read(new StringReader(config), type -> true).permission();
    }

    private static List<String> status(Profile current) {
        return Messages.statusLines(current, true);
    }

    @Test
    void safeShowsActiveSettingsInSeparateLines() {
        var safe = profile("safe", "protect: true", "keep-inventory: true", "keep-xp: true",
                "ignore-hostile-mobs: true", "ignore-mobs: [wolf, polar_bear]", "prevent-hunger: true");
        assertEquals(List.of("KittenCare (safe): no damage or death, no PvP",
                "Usually ignored by: hostile mobs, polar bear, wolf",
                "Hunger bar won't go down. Eat to refill it."), status(safe));
    }

    @Test
    void tellsWhenParticlesDifferFromProtect() {
        assertEquals(List.of("KittenCare (seen): no damage or death, no PvP", "Effect particles are visible."),
                status(profile("seen", "protect: true", "hide-particles: false")));
        assertEquals(List.of("KittenCare (calm): normal damage", "Effect particles are hidden."),
                status(profile("calm", "hide-particles: true")));
    }

    @Test
    void listsOnlyTheChosenMobGroups() {
        assertEquals(List.of("KittenCare (quiet): normal damage", "Usually ignored by: creeper, drowned"),
                status(profile("quiet", "ignore-mobs: [drowned, creeper]")));
        assertEquals(List.of("KittenCare (custom): normal damage", "Usually ignored by: hostile mobs"),
                status(profile("custom", "ignore-hostile-mobs: true")));
    }

    @Test
    void onlyShowsWhatIsKeptAfterDeath() {
        String header = "KittenCare (keep): normal damage";
        assertEquals(List.of(header), status(profile("keep")));
        assertEquals(List.of(header, "Keeps items after death"),
                status(profile("keep", "keep-inventory: true")));
        assertEquals(List.of(header, "Keeps XP after death"),
                status(profile("keep", "keep-xp: true")));
        assertEquals(List.of(header, "Keeps items and XP after death"),
                status(profile("keep", "keep-inventory: true", "keep-xp: true")));
    }

    @Test
    void inactiveStatusNamesThePlayer() {
        assertEquals(List.of("KittenCare has no profile for Alex."),
                Messages.status("Alex", Policies.EMPTY, java.util.UUID.randomUUID(), false, "world", "survival"));
    }

    @Test
    void repeatedHostileSettingIsInvalid() {
        assertThrows(IllegalArgumentException.class,
                () -> profile("safe", "ignore-hostile-mobs: true", "ignore-hostile-mobs: true"));
    }

    @Test
    void listedAnimalsCanFollowFoodWithoutLosingTargetProtection() {
        var quiet = profile("quiet", "ignore-mobs: [chicken, goat]", "ignore-hostile-mobs: true");
        assertFalse(Protection.blocksTarget(quiet, TargetReason.TEMPT, "chicken", false, false));
        assertFalse(Protection.blocksTarget(quiet, TargetReason.TEMPT, "goat", false, false));
        assertTrue(Protection.blocksTarget(quiet, TargetReason.TARGET_ATTACKED_ENTITY, "goat", false, false));
        assertTrue(Protection.blocksTarget(quiet, TargetReason.CLOSEST_PLAYER, "creeper", true, false));
        assertFalse(Protection.blocksTarget(quiet, TargetReason.CLOSEST_PLAYER, "wolf", false, false));
    }
}
