package io.github.eastmadc.kittencare;

import io.github.eastmadc.kittencare.Policies.Pet;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

// One immutable snapshot per successful load or edit. Only the server thread writes.
final class Assignments {
    private static final String CONFIG = "config.yml";
    private static final String FILE = "assignments.yml";
    private final Path folder;
    private final byte[] configHash;
    private final byte[] fileHash;
    private final Policies config;
    private final Policies effective;
    private final Map<UUID, String> players;
    private final Map<UUID, Pet> mobs;

    static Assignments load(Path folder, Predicate<String> isMob) throws IOException {
        String source = read(folder, CONFIG);
        var config = Policies.read(new StringReader(source), isMob);
        return new Assignments(folder, config, hash(source), read(folder, FILE));
    }

    private Assignments(Path folder, Policies config, byte[] configHash, String document) {
        this.folder = folder;
        this.config = config;
        this.configHash = configHash;
        fileHash = hash(document);
        if (document == null) {
            players = Map.of();
            mobs = Map.of();
            effective = config;
            return;
        }
        Object data = Policies.yaml(new StringReader(document), FILE);
        try {
            var root = Policies.section(data, "root", Set.of("schema-version", "players", "protected-mobs"));
            if (!Integer.valueOf(1).equals(root.get("schema-version"))
                    || !(root.get("players") instanceof Map<?, ?> entries) || !root.containsKey("protected-mobs")) {
                throw new IllegalArgumentException("Expected schema-version 1, players and protected-mobs");
            }
            var names = new HashMap<UUID, String>();
            for (var entry : entries.entrySet()) {
                UUID id = Policies.uuid(entry.getKey(), "players");
                if (!(entry.getValue() instanceof String name) || !Policies.validName(name)
                        || names.putIfAbsent(id, name) != null) {
                    throw new IllegalArgumentException("Invalid profile name or repeated player UUID");
                }
            }
            players = Map.copyOf(names);
            mobs = Map.copyOf(Policies.readPets(root, players.keySet()));
            if (mobs.values().stream().anyMatch(mob -> !mob.worlds().isEmpty())) {
                throw new IllegalArgumentException("Only config.yml supports world restrictions");
            }
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage());
        }

        // Keep shadowed entries in the command file, even if their old profile was removed.
        var assigned = new HashMap<>(config.players());
        var protectedMobs = new HashMap<>(config.pets());
        players.forEach((id, name) -> {
            if (configured(id)) return;
            var profile = config.profiles().get(name);
            if (profile == null) {
                throw new IllegalArgumentException("Someone still uses the profile " + name
                        + ", which is gone from config.yml. Put it back, then run /kittencare reload.");
            }
            assigned.put(id, profile);
        });
        mobs.forEach((id, mob) -> {
            if (!configured(id)) protectedMobs.put(id, mob);
        });
        effective = new Policies(assigned, config.permission(), protectedMobs, config.profiles());
    }

    Policies effective() {
        return effective;
    }

    int conflicts() {
        return config.players().size() + players.size() - effective.players().size()
                + config.pets().size() + mobs.size() - effective.pets().size();
    }

    boolean configured(UUID id) {
        return config.players().containsKey(id) || config.pets().containsKey(id);
    }

    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException(FILE + ": " + reason);
    }

    Assignments player(UUID id, String profile) throws IOException {
        if (id == null || configured(id) || mobs.containsKey(id)) throw invalid("UUID already reserved");
        if (profile != null && !config.profiles().containsKey(profile)) throw invalid("Unknown player profile");
        if (Objects.equals(players.get(id), profile)) return this;
        var changed = new HashMap<>(players);
        if (profile == null) changed.remove(id);
        else changed.put(id, profile);
        return save(changed, mobs);
    }

    Assignments mob(UUID id, String type) throws IOException {
        if (id == null || configured(id) || players.containsKey(id)) throw invalid("UUID already reserved");
        if (type != null && !Policies.supported(type)) throw invalid("Unsupported mob type");
        var old = mobs.get(id);
        if (Objects.equals(old == null ? null : old.type(), type)) return this;
        var changed = new HashMap<>(mobs);
        if (type == null) changed.remove(id);
        else changed.put(id, new Pet(type, Set.of()));
        return save(players, changed);
    }

    static final class StaleFile extends IOException {
        @java.io.Serial
        private static final long serialVersionUID = 1L;

        private StaleFile(String filename) {
            super(filename + " was changed. Run /kittencare reload first. Nothing changed.");
        }
    }

    void checkUnchanged() throws IOException {
        if (!Arrays.equals(configHash, hash(read(folder, CONFIG)))) throw new StaleFile(CONFIG);
        if (!Arrays.equals(fileHash, hash(read(folder, FILE)))) throw new StaleFile(FILE);
    }

    private Assignments save(Map<UUID, String> names, Map<UUID, Pet> pets) throws IOException {
        // Names and types use restricted alphabets. Quote names such as 'on' and 'null' for YAML.
        var out = new StringBuilder("schema-version: 1\nplayers:");
        if (names.isEmpty()) out.append(" {}");
        new TreeMap<>(names).forEach((id, name) -> out.append("\n  ").append(id).append(": '").append(name).append("'"));
        out.append("\nprotected-mobs:");
        if (pets.isEmpty()) out.append(" []");
        new TreeMap<>(pets).forEach((id, pet) -> out.append("\n  - {uuid: ").append(id)
                .append(", type: ").append(pet.type()).append("}"));

        Path temp = folder.resolve(FILE + ".tmp");
        // Unlink a leftover file before creating it so no other link gets truncated.
        if (Files.isRegularFile(temp, LinkOption.NOFOLLOW_LINKS)) Files.delete(temp);
        var writer = Files.newBufferedWriter(temp, StandardOpenOption.CREATE_NEW, StandardOpenOption.SYNC);
        try {
            try (writer) {
                writer.append(out).append('\n');
            }
            var next = new Assignments(folder, config, configHash, Files.readString(temp));
            if (!next.players.equals(names) || !next.mobs.equals(pets)) throw invalid("Round trip failed");
            checkUnchanged();
            Files.move(temp, folder.resolve(FILE), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return next;
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private static String read(Path folder, String file) throws IOException {
        Path path = folder.resolve(file);
        if (file.equals(FILE) && Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return null;
        try {
            // Bound the read before applying the YAML parser's one million code point limit.
            if (file.equals(FILE) && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Expected a regular file");
            }
            if (Files.size(path) > 4_000_000) throw new IOException("File exceeds 4 MB");
            return Files.readString(path);
        } catch (IOException e) {
            throw new IOException(file + " could not be read.", e);
        }
    }

    private static byte[] hash(String text) {
        if (text == null) return null;
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
