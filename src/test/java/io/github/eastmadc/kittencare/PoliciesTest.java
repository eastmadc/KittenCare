package io.github.eastmadc.kittencare;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PoliciesTest {
    private static final UUID DIRECT = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000000");
    private static final UUID OTHER = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000");
    private static final String MIXED = """
            schema-version: 1
            permission-profile: family
            profiles:
              family:
                players: []
                protect: true
                ignore-mobs: [creeper, zombie]
              anchor:
                players: [BBBBBBBB-0000-0000-0000-000000000000]
                worlds: [Home]
                modes: [survival]
                keep-inventory: true
            """;

    private static Policies parse(String yaml) {
        return Policies.read(new StringReader(yaml), Set.of("creeper", "zombie", "drowned", "wolf")::contains);
    }

    @Test
    void petAssignmentsNeverGrantPlayerProfiles() {
        var pets = parse("schema-version: 1\nprofiles: {}\nprotected-pets: [{uuid: " + DIRECT + ", type: allay}]");
        assertNull(pets.resolve(DIRECT, true, "world", "survival"));
        assertTrue(pets.players().isEmpty());
        assertTrue(pets.pets().get(DIRECT).matches("allay", "world_nether"));
        assertNull(pets.pets().get(OTHER));
        assertThrows(UnsupportedOperationException.class, pets.pets()::clear);
    }

    @Test
    void petScopeIsIndependentOfPlayerPermissionsAndRecheckedAfterWorldChanges() {
        var policy = parse(MIXED + """
                protected-pets:
                  - {uuid: AAAAAAAA-0000-0000-0000-000000000000, type: dolphin, worlds: [Home, Ocean]}
                  - {uuid: '00000000-0000-4000-8000-000000000002', type: allay, worlds: []}
                """);
        assertEquals(2, policy.pets().size());
        assertNull(policy.pets().get(DIRECT));
        assertEquals("anchor", policy.resolve(DIRECT, true, "Home", "survival").name());
        var pet = policy.pets().get(OTHER);
        assertTrue(pet.matches("dolphin", "Home"));
        assertFalse(pet.matches("dolphin", "home"));
        assertFalse(pet.matches("dolphin", "world_nether"));
        assertFalse(pet.matches("allay", "Home"));
        assertFalse(pet.matches("player", "Home"));
        assertTrue(pet.matches("dolphin", "Ocean"));
        assertThrows(UnsupportedOperationException.class, pet.worlds()::clear);
        assertTrue(policy.pets().get(UUID.fromString("00000000-0000-4000-8000-000000000002"))
                .matches("allay", "world_the_end"));
        assertTrue(parse(MIXED).pets().isEmpty());
        assertTrue(parse(MIXED + "protected-pets: []").pets().isEmpty());
        assertTrue(parse("player-uuid: " + DIRECT).pets().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "allay", "armadillo", "axolotl", "bat", "bee", "camel", "camel_husk", "cat", "chicken",
            "cod", "copper_golem", "cow", "dolphin", "donkey", "fox", "frog", "glow_squid", "goat",
            "happy_ghast", "horse", "iron_golem", "llama", "mooshroom", "mule", "nautilus",
            "ocelot", "panda", "parrot", "pig", "polar_bear", "pufferfish", "rabbit", "salmon",
            "sheep", "skeleton_horse", "sniffer", "snow_golem", "squid", "strider", "sulfur_cube",
            "tadpole", "trader_llama", "tropical_fish", "turtle", "wolf", "zombie_horse",
            "zombie_nautilus"
    })
    void petProtectionRequiresTheAssignedIdTypeAndWorld(String type) {
        var policy = parse(MIXED + "protected-pets: [{uuid: " + OTHER + ", type: " + type + ", worlds: [Home]}]");
        assertNull(policy.pets().get(DIRECT));
        var pet = policy.pets().get(OTHER);
        assertTrue(pet.matches(type, "Home"));
        assertFalse(pet.matches(type.equals("cat") ? "wolf" : "cat", "Home"));
        assertFalse(pet.matches(type, "Ocean"));
        assertNull(policy.resolve(OTHER, false, "Home", "survival"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "null", "true", "{}", "[null]", "[{}]", "[{type: dolphin}]", "[{uuid: ID}]",
            "[{uuid: 1-2-3-4-5, type: allay}]", "[{uuid: ID, type: player}]", "[{uuid: ID, type: creeper}]",
            "[{uuid: ID, type: warden}]", "[{uuid: ID, type: wither}]", "[{uuid: ID, type: ender_dragon}]",
            "[{uuid: ID, type: villager}]", "[{uuid: ID, type: arrow}]", "[{uuid: ID, type: minecraft:cat}]",
            "[{uuid: ID, type: '*'}]", "[{uuid: ID, type: Cat}]", "[{uuid: ID, type: kitten}]",
            "[{uuid: ID, type: zombie}]", "[{uuid: ID, type: Allay}]", "[{uuid: ID, type: [allay]}]",
            "[{uuid: ID, type: dolphin, type: allay}]", "[{uuid: ID, type: allay, tag: pet}]",
            "[{uuid: ID, type: dolphin, name: friend}]", "[{uuid: ID, type: allay, worlds: null}]",
            "[{uuid: ID, type: dolphin, worlds: [Home, Home]}]", "[{uuid: ID, type: dolphin, worlds: ['']}]",
            "[{uuid: ID, type: dolphin}, {uuid: AAAAAAAA-0000-0000-0000-000000000000, type: allay}]",
            "[{uuid: bbbbbbbb-0000-0000-0000-000000000000, type: dolphin}]"
    })
    void invalidPetRejectsWholeDocumentWithoutExposingIdentifiers(String value) {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> parse(MIXED + "protected-pets: " + value.replace("ID", OTHER.toString())));
        assertFalse(failure.getMessage().contains(OTHER.toString()));
        assertFalse(failure.getMessage().contains(DIRECT.toString()));
    }

    @Test
    void packagedDefaultsAffectNobodyEvenWithPermission() throws Exception {
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            var defaults = Policies.read(reader, Set.of("creeper", "drowned")::contains);
            assertEquals(Policies.EMPTY, defaults);
            assertNull(defaults.resolve(DIRECT, true, "world", "survival"));
        }
    }

    @Test
    void hungerPreventionOnlyStopsLossAndFollowsProfileScope() {
        var policy = parse(MIXED.replace("protect: true", "prevent-hunger: true"));
        var active = policy.resolve(OTHER, true, "world", "survival");
        assertFalse(active.protect());
        assertTrue(active.preventsHungerLoss(20, 19));
        assertTrue(active.preventsHungerLoss(6, 0));
        assertFalse(active.preventsHungerLoss(6, 6));
        assertFalse(active.preventsHungerLoss(0, 0));
        assertFalse(active.preventsHungerLoss(0, 6));
        assertFalse(active.preventsHungerLoss(14, 20));
        assertNull(policy.resolve(OTHER, false, "world", "survival"));
        assertNull(policy.resolve(OTHER, true, "world", "creative"));
        assertFalse(policy.resolve(DIRECT, true, "Home", "survival").preventsHungerLoss(10, 9));
        assertNull(policy.resolve(DIRECT, true, "world", "survival"));
        assertFalse(parse(MIXED).resolve(OTHER, true, "world", "survival").preventsHungerLoss(20, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"'true'", "'false'", "0", "null", "[]", "{}"})
    void rejectsInvalidHungerFlags(String value) {
        assertThrows(IllegalArgumentException.class,
                () -> parse(MIXED.replace("protect: true", "prevent-hunger: " + value)));
    }

    @Test
    void hostileGroupCanBeCombinedWithNamedMobs() {
        var policy = parse(MIXED.replace("ignore-mobs: [creeper, zombie]",
                "ignore-hostile-mobs: true\n    ignore-mobs: [wolf]"));
        var group = policy.resolve(OTHER, true, "world", "survival");
        assertEquals(Set.of("wolf"), group.mobs());
        assertTrue(group.ignores("wolf", false));
        assertTrue(group.ignores("drowned", true));
        assertFalse(group.ignores("bee", false));
        assertFalse(policy.resolve(DIRECT, true, "Home", "survival").ignores("creeper", true));
        assertNull(policy.resolve(DIRECT, true, "wrong", "survival"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"'false'", "1", "null", "[]", "[creeper]"})
    void rejectsInvalidHostileFlags(String value) {
        assertThrows(IllegalArgumentException.class,
                () -> parse(MIXED.replace("protect: true", "ignore-hostile-mobs: " + value)));
    }

    @Test
    void packagedProfilesRequireAssignmentAndHaveDistinctTargetingRules() throws Exception {
        String config;
        try (var stream = getClass().getResourceAsStream("/config.yml")) {
            config = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var safe = assigned(config, "safe");
        assertTrue(safe.protect());
        assertFalse(safe.preventHunger());
        assertTrue(safe.ignores("drowned", true));
        assertTrue(safe.ignores("ghast", true));
        assertFalse(safe.ignores("wolf", false));
        var quiet = assigned(config, "quiet");
        assertFalse(quiet.protect());
        assertFalse(quiet.preventHunger());
        assertTrue(quiet.ignores("drowned", true));
        assertTrue(quiet.ignores("creeper", true));
        assertFalse(quiet.ignores("zombie", true));
        var keep = assigned(config, "keep");
        assertFalse(keep.preventHunger());
        assertTrue(keep.keepInventory() && keep.keepXp());
        assertFalse(keep.ignores("drowned", true));
    }

    private static Policies.Profile assigned(String config, String name) {
        var policy = parse(config.replace("permission-profile: ''", "permission-profile: " + name));
        assertNull(policy.resolve(DIRECT, false, "world", "survival"));
        return policy.resolve(DIRECT, true, "world", "survival");
    }

    @Test
    void explicitAssignmentDoesNotInheritGroupEvenOutsideItsScope() {
        var policy = parse(MIXED);
        var direct = policy.resolve(DIRECT, true, "Home", "survival");
        assertEquals("anchor", direct.name());
        assertTrue(direct.keepInventory());
        assertFalse(direct.protect());
        assertFalse(direct.keepXp());
        assertTrue(direct.mobs().isEmpty());
        assertNull(policy.resolve(DIRECT, true, "home", "survival"));
        assertNull(policy.resolve(DIRECT, true, "Home", "adventure"));
        assertSame(direct, policy.resolve(DIRECT, false, "Home", "survival"));
    }

    @Test
    void permissionChangesAndScopeAreEvaluatedEachTime() {
        var policy = parse(MIXED);
        assertNull(policy.resolve(OTHER, false, "anywhere", "adventure"));
        var group = policy.resolve(OTHER, true, "anywhere", "adventure");
        assertEquals(Set.of("zombie", "creeper"), group.mobs());
        assertTrue(group.protect());
        assertSame(group, policy.resolve(OTHER, true, "world", "survival"));
        assertNull(policy.resolve(OTHER, true, "world", "creative"));
        assertNull(policy.resolve(OTHER, true, "world", "spectator"));
        assertNull(policy.resolve(OTHER, false, "world", "survival"));
        assertThrows(UnsupportedOperationException.class, policy.players()::clear);
        assertThrows(UnsupportedOperationException.class, group.mobs()::clear);
    }

    @Test
    void legacyConfigurationIsNarrowAndNeverExtendsToPermissionGrants() {
        var old = parse("player-uuid: " + DIRECT);
        var profile = old.resolve(DIRECT, false, "world_the_end", "creative");
        assertTrue(profile.protect());
        assertFalse(profile.preventHunger());
        assertEquals(Set.of("creeper"), profile.mobs());
        assertTrue(profile.ignores("creeper", true));
        assertFalse(profile.ignores("drowned", true));
        assertNull(old.resolve(OTHER, true, "world", "survival"));
        assertThrows(IllegalArgumentException.class, () -> parse("player-uuid: " + DIRECT + "\n" + MIXED));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "null", "[false]", "schema-version: 1", "schema-version: '1'\nprofiles: {}",
            "schema-version: 2\nprofiles: {}", "schema-version: 1\nprofiles: null",
            "schema-version: 1\npermission-profile: null\nprofiles: {}",
            "schema-version: 1\npermission-profile: missing\nprofiles: {}",
            "schema-version: 1\nprofiles: {}\nplayers: []", "player-uuid: 1-2-3-4-5",
            "schema-version: 1\nschema-version: 1\nprofiles: {}",
            "schema-version: 1\nprofiles: {bad: {players: [], protect: false, protect: true}}",
            "schema-version: 1\nprofiles: {bad: &one {players: []}, extra: *one}",
            "schema-version: 1\nprofiles: {}\n---\nprofiles: {}",
            "schema-version: 1\nprofiles: {SAFE: {players: []}}",
            "schema-version: 1\nprofiles: {safe: {players: []}, safe: {players: []}}"
    })
    void rejectsInvalidDocuments(String input) {
        assertThrows(IllegalArgumentException.class, () -> parse(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{players: [1]}", "{players: [null]}", "{players: anyone}", "{players: null}",
            "{players: [], protect: 'false'}", "{players: [], keep-xp: null}", "{players: [], ignore-mobs: creeper}",
            "{players: [], ignore-mobs: [player]}", "{players: [], ignore-mobs: [creeper, creeper]}",
            "{players: [], keeep-inventory: true}", "{players: [], modes: []}",
            "{players: [], modes: [hardcore]}", "{players: [], worlds: true}", "{players: [], worlds: [' ']}",
            "{players: [], worlds: ['typo ']}", "{players: [], modes: [null]}", "{players: [], worlds: [1]}"
    })
    void rejectsWholeFileIfOneProfileIsInvalid(String object) {
        assertThrows(IllegalArgumentException.class, () -> parse(MIXED + "  extra: " + object));
    }

    @Test
    void malformedYamlScalarCannotExposePlayerIdentifiers() {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> parse("player-uuid: !!float " + DIRECT));
        assertFalse(failure.getMessage().contains(DIRECT.toString()));
    }

    @Test
    void rejectsDuplicatesRegardlessOfCaseWithoutLoggingIdentity() {
        var failure = assertThrows(IllegalArgumentException.class,
                () -> parse(MIXED + "  extra: {players: [" + DIRECT + "]}"));
        assertFalse(failure.getMessage().contains(DIRECT.toString()));
        var malformed = assertThrows(IllegalArgumentException.class, () -> parse("player-uuid: [" + DIRECT));
        assertFalse(malformed.getMessage().contains(DIRECT.toString()));
    }
}
