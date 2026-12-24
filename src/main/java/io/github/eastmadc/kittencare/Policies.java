package io.github.eastmadc.kittencare;

import java.io.Reader;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;

record Policies(Map<UUID, Profile> players, Profile permission, Map<UUID, Pet> pets, Map<String, Profile> profiles) {
    static final Policies EMPTY = new Policies(Map.of(), null, Map.of(), Map.of());
    private static final Set<String> MODES = Set.of("survival", "adventure", "creative", "spectator");
    private static final Set<String> PET_TYPES = Set.of(
            "allay", "armadillo", "axolotl", "bat", "bee", "camel", "camel_husk", "cat", "chicken",
            "cod", "copper_golem", "cow", "dolphin", "donkey", "fox", "frog", "glow_squid", "goat",
            "happy_ghast", "horse", "iron_golem", "llama", "mooshroom", "mule", "nautilus",
            "ocelot", "panda", "parrot", "pig", "polar_bear", "pufferfish", "rabbit", "salmon",
            "sheep", "skeleton_horse", "sniffer", "snow_golem", "squid", "strider", "sulfur_cube",
            "tadpole", "trader_llama", "tropical_fish", "turtle", "villager", "wandering_trader",
            "wolf", "zombie_horse", "zombie_nautilus");

    record Profile(String name, boolean protect, boolean keepInventory, boolean keepXp,
                   boolean preventHunger, boolean fillHunger, boolean protectTamed, boolean blockPvp,
                   boolean ignoreHostiles, boolean hideParticles, Set<String> mobs, Set<String> worlds,
                   Set<String> modes) {
        Profile {
            preventHunger = preventHunger || fillHunger;
            blockPvp = blockPvp || protect;
        }

        boolean inWorld(String world) {
            return worlds.isEmpty() || worlds.contains(world);
        }

        boolean inMode(String mode) {
            return modes.contains(mode);
        }

        boolean preventsHungerLoss(int current, int proposed) {
            return preventHunger && proposed < current;
        }

        boolean ignores(String type, boolean hostile) {
            return (ignoreHostiles && hostile) || mobs.contains(type);
        }
    }

    record Pet(String type, Set<String> worlds) {
        boolean matches(String entityType, String world) {
            return type.equals(entityType) && (worlds.isEmpty() || worlds.contains(world));
        }
    }

    Policies {
        players = Map.copyOf(players);
        pets = Map.copyOf(pets);
        profiles = Collections.unmodifiableMap(new LinkedHashMap<>(profiles));
    }

    Profile assigned(UUID id, boolean granted) {
        // A direct assignment overrides the permission even outside its scope.
        return players.getOrDefault(id, granted ? permission : null);
    }

    Profile resolve(UUID id, boolean granted, String world, String mode) {
        Profile profile = assigned(id, granted);
        return profile != null && profile.inMode(mode) && profile.inWorld(world) ? profile : null;
    }

    boolean protectsTamed(UUID owner, String world) {
        // The owner can be offline. Only direct assignments and the animal's world apply.
        Profile profile = owner == null ? null : players.get(owner);
        return profile != null && profile.protectTamed() && profile.inWorld(world);
    }

    static boolean supported(String type) {
        return type != null && PET_TYPES.contains(type);
    }

    static boolean validName(String name) {
        return name != null && name.matches("[a-z][a-z0-9_-]{0,31}");
    }

    static Object yaml(Reader input, String filename) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setCodePointLimit(1_000_000);
        try {
            return new Yaml(new SafeConstructor(options)).load(input);
        } catch (RuntimeException e) {
            // YAML syntax and scalar conversion errors can both contain player identifiers.
            if (e instanceof MarkedYAMLException marked && marked.getProblemMark() != null) {
                var mark = marked.getProblemMark();
                filename += ", line " + (mark.getLine() + 1) + ", column " + (mark.getColumn() + 1);
            }
            throw new IllegalArgumentException(filename + ": invalid YAML or a setting written twice.");
        }
    }

    static Policies read(Reader input, Predicate<String> isMob) {
        Object data = yaml(input, "config.yml");
        if (data instanceof Map<?, ?> map && map.containsKey("protected-pets")) {
            throw new IllegalArgumentException(
                    "Rename protected-pets to protected-mobs in config.yml, then run /kittencare reload.");
        }
        Map<?, ?> root = section(data, "config.yml",
                Set.of("schema-version", "profiles", "permission-profile", "protected-mobs"));
        require(Integer.valueOf(1).equals(root.get("schema-version")), "Expected schema-version 1");
        Object choice = root.containsKey("permission-profile") ? root.get("permission-profile") : "";
        require(choice instanceof String, "Expected permission-profile name or ''");
        if (!(root.get("profiles") instanceof Map<?, ?> definitions)) {
            throw new IllegalArgumentException("Expected profiles mapping");
        }
        Map<UUID, Profile> players = new HashMap<>();
        Map<String, Profile> profiles = new LinkedHashMap<>();
        for (var entry : definitions.entrySet()) {
            if (!(entry.getKey() instanceof String name) || !validName(name)) {
                throw new IllegalArgumentException("Invalid profile name");
            }
            String path = "profiles." + name;
            var values = section(entry.getValue(), path, Set.of("players", "protect", "keep-inventory",
                    "keep-xp", "prevent-hunger", "fill-hunger", "protect-tamed", "block-pvp",
                    "ignore-hostile-mobs", "hide-particles", "ignore-mobs", "worlds", "modes"));
            var mobs = strings(values, "ignore-mobs", path, Set.of());
            require(mobs.stream().allMatch(isMob), path + ".ignore-mobs contains an unknown mob");
            var modes = strings(values, "modes", path, Set.of("survival", "adventure"));
            require(!modes.isEmpty() && MODES.containsAll(modes), path + ".modes requires valid game modes");
            var profile = new Profile(name, flag(values, "protect", path), flag(values, "keep-inventory", path),
                    flag(values, "keep-xp", path), flag(values, "prevent-hunger", path),
                    flag(values, "fill-hunger", path), flag(values, "protect-tamed", path),
                    flag(values, "block-pvp", path), flag(values, "ignore-hostile-mobs", path),
                    flag(values, values.containsKey("hide-particles") ? "hide-particles" : "protect", path), mobs,
                    strings(values, "worlds", path, Set.of()), modes);
            profiles.put(name, profile);
            if (!(values.get("players") instanceof List<?> ids)) {
                throw new IllegalArgumentException(path + ".players must be a list");
            }
            for (Object value : ids) {
                UUID id = uuid(value, path + ".players");
                require(players.putIfAbsent(id, profile) == null, path + ".players repeats an assigned UUID");
            }
        }
        Profile permission = profiles.get(choice);
        require("".equals(choice) || permission != null, "Unknown permission-profile");
        return new Policies(players, permission, readPets(root, players.keySet()), profiles);
    }

    static Map<UUID, Pet> readPets(Map<?, ?> root, Set<UUID> players) {
        if (!root.containsKey("protected-mobs")) return Map.of();
        if (!(root.get("protected-mobs") instanceof List<?> entries)) {
            throw new IllegalArgumentException("protected-mobs must be a list");
        }
        Map<UUID, Pet> pets = new HashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            String path = "protected-mobs[" + i + "]";
            var entry = section(entries.get(i), path, Set.of("uuid", "type", "worlds"));
            UUID id = uuid(entry.get("uuid"), path + ".uuid");
            require(!players.contains(id) && !pets.containsKey(id), path + ".uuid repeats an assigned UUID");
            if (!(entry.get("type") instanceof String type) || !supported(type)) {
                throw new IllegalArgumentException(path + ".type must be a supported mob type (see README)");
            }
            pets.put(id, new Pet(type, strings(entry, "worlds", path, Set.of())));
        }
        return pets;
    }

    static Map<?, ?> section(Object value, String path, Set<String> keys) {
        if (!(value instanceof Map<?, ?> map)) throw new IllegalArgumentException("Expected mapping at " + path);
        require(map.keySet().stream().allMatch(key -> key instanceof String && keys.contains(key)),
                "Unknown key at " + path);
        return map;
    }

    private static boolean flag(Map<?, ?> map, String key, String path) {
        if (!map.containsKey(key)) return false;
        if (map.get(key) instanceof Boolean value) return value;
        throw new IllegalArgumentException("Expected boolean at " + path + "." + key);
    }

    private static Set<String> strings(Map<?, ?> map, String key, String path, Set<String> fallback) {
        if (!map.containsKey(key)) return fallback;
        String error = "Expected a list of unique names at " + path + "." + key;
        if (!(map.get(key) instanceof List<?> list)) throw new IllegalArgumentException(error);
        Set<String> result = new HashSet<>();
        for (Object value : list) {
            require(value instanceof String s && !s.isBlank() && s.equals(s.strip()) && result.add(s), error);
        }
        return Set.copyOf(result);
    }

    static UUID uuid(Object value, String path) {
        if (value instanceof String s && s.matches("(?i)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            return UUID.fromString(s);
        }
        throw new IllegalArgumentException("Expected hyphenated UUID at " + path);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }
}
