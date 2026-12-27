package io.github.eastmadc.kittencare;

import io.github.eastmadc.kittencare.Policies.Profile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

final class Messages {
    static final String BLOCKED_HIT = "KittenCare blocked that hit.";
    static final String BLOCKED_BUCKET = "KittenCare protects this mob from buckets.";
    static final String BLOCKED_SHEARS = "KittenCare protects this mooshroom from shears.";
    static final String UNSUPPORTED = "KittenCare needs Paper. This server lacks functions it depends on, so KittenCare stays off.";
    static final String CONFLICT = "Ignoring conflicting assignments.yml entries because config.yml takes precedence.";
    static final String MANUAL = "That is set in config.yml. Change it there, then run /kittencare reload.";
    static final String SELF_ONLY = "You can only check yourself, with /kittencare status. Other options are for admins.";
    static final String USAGE = "Players: /kittencare add <name> <profile>, remove <name>, status <name>. "
            + "Mobs: look at one, then check, protect or unprotect. Also: list, reload.";
    static final String UNKNOWN = "This server does not know that player. They must join once first.";
    static final String NO_ONLINE = "No online player has that name.";
    static final String IN_GAME = "Use this in the game while looking at the mob.";
    static final String AIM = "Stand within 5 blocks, look straight at the mob and try again.";
    static final String NOT_LISTED = "No protected mob has that UUID.";
    static final String UNLISTED = "That mob is no longer listed. Its owner's profile may still protect it.";
    static final String OFF = "KittenCare is off right now.";
    static final String RELOAD_FIRST = "The last reload was refused. Fix the file and reload, then try again.";
    static final String SAVE_FAILED = "Could not save. Nothing changed. Check the server log.";
    static final String SAVE_LOG = "Cannot update assignments.yml. Check the files, permissions and disk space, then reload.";

    private Messages() {}

    static String reloaded(Policies policies) {
        int players = policies.players().size();
        int mobs = policies.pets().size();
        return "KittenCare reloaded: " + players + (players == 1 ? " player, " : " players, ")
                + mobs + (mobs == 1 ? " mob." : " mobs.");
    }

    static String off(String problem) {
        return "KittenCare is off, nobody is protected: " + problem
                + (problem.endsWith("/kittencare reload.") ? "" : " Fix it, then run /kittencare reload.");
    }

    static String rejected(String problem) {
        // A missing profile or renamed setting already explains how to recover.
        if (problem.endsWith("/kittencare reload.")) return "Reload refused: " + problem;
        return "Reload refused: " + problem
                + " The old settings work only until the next restart. Fix it and reload again.";
    }

    static String assigned(String name, Profile old, String requested) {
        if (requested == null) {
            return name + (old == null ? " has no profile to remove." : " removed from " + old.name() + ".");
        }
        if (old == null) return name + " now uses " + requested + ".";
        if (old.name().equals(requested)) return name + " already uses " + requested + ".";
        return name + " moved from " + old.name() + " to " + requested + ".";
    }

    static String choices(Policies policies) {
        if (policies.profiles().isEmpty()) return "Add a profile to config.yml first.";
        return "No profile has that name. Choose: " + String.join(", ", policies.profiles().keySet()) + ".";
    }

    static String permission(String name, String profile) {
        return name + " still gets " + profile + " through the kittencare.profile permission.";
    }

    static String unsupported(String type) {
        String article = "aeiou".indexOf(type.charAt(0)) >= 0 ? "an " : "a ";
        return "KittenCare cannot protect " + article + type.replace('_', ' ') + ".";
    }

    static String check(String type, Protection.Coverage care, UUID manual) {
        String source = manual == null ? "/kittencare protect" : "config.yml (" + manual + ")";
        StringJoiner active = new StringJoiner(" and ");
        if (care.byListing()) active.add(source);
        if (care.byOwner()) active.add("its owner's profile");
        String subject = "This " + type.replace('_', ' ');
        String result = care.active() ? " is protected by " + active + "." : " is not protected.";
        if (care.wrongType()) {
            if (manual != null) return subject + result + " Wrong mob type in " + source + ".";
            return subject + result + " Wrong mob type on file. "
                    + (Policies.supported(type) ? "Run /kittencare protect again." : unsupported(type));
        }
        return subject + result + (manual != null && !care.byListing()
                ? " The " + source + " entry excludes this world." : "");
    }

    static String mob(String type, boolean listed, boolean protect, boolean owner) {
        String subject = "This " + type.replace('_', ' ');
        if (protect) return subject + (listed ? " is already protected." : " is now protected.");
        if (owner) return subject + " is off the list, but its owner's profile still protects it.";
        return subject + (listed ? " is no longer protected." : " is not protected.");
    }

    static List<String> list(Policies policies, Function<UUID, String> playerName) {
        if (policies.players().isEmpty() && policies.pets().isEmpty()) {
            return List.of(policies.permission() == null ? "Nobody and nothing is protected yet."
                    : "Nobody is added by name. Players with the kittencare.profile permission get "
                            + policies.permission().name() + ".");
        }
        var groups = new TreeMap<String, List<String>>();
        policies.players().forEach((id, profile) -> {
            String name = playerName.apply(id);
            groups.computeIfAbsent(profile.name(), unused -> new ArrayList<>()).add(name == null ? id.toString() : name);
        });
        List<String> lines = new ArrayList<>();
        groups.forEach((profile, players) -> {
            players.sort(String.CASE_INSENSITIVE_ORDER);
            lines.add(profile + ": " + String.join(", ", players));
        });
        if (policies.permission() != null) lines.add("Group profile: " + policies.permission().name());
        lines.add("Protected mobs: " + policies.pets().size());
        policies.pets().entrySet().stream().map(entry -> entry.getValue().type() + " " + entry.getKey())
                .sorted().forEach(lines::add);
        return lines;
    }

    static List<String> status(String name, Policies policies, UUID id, boolean granted, String world, String mode) {
        Profile current = policies.assigned(id, granted);
        if (current == null) return List.of("KittenCare has no profile for " + name + ".");
        String prefix = "KittenCare is not active for " + name + ": the profile " + current.name() + " does not cover ";
        if (!current.inWorld(world)) return List.of(prefix + world + ".");
        if (!current.inMode(mode)) {
            return List.of(prefix + mode.substring(0, 1).toUpperCase(Locale.ROOT) + mode.substring(1) + " mode.");
        }
        return statusLines(current, policies.players().containsKey(id));
    }

    static List<String> statusLines(Profile current, boolean direct) {
        List<String> lines = new ArrayList<>();
        lines.add("KittenCare (" + current.name() + "): "
                + (current.protect() ? "no damage or death" : "normal damage")
                + (current.blockPvp() ? ", no PvP" : ""));
        if (!current.protect()) {
            StringJoiner kept = new StringJoiner(" and ");
            if (current.keepInventory()) kept.add("items");
            if (current.keepXp()) kept.add("XP");
            if (kept.length() > 0) lines.add("Keeps " + kept + " after death");
        }
        StringJoiner mobs = new StringJoiner(", ");
        if (current.ignoreHostiles()) mobs.add("hostile mobs");
        current.mobs().stream().map(type -> type.replace('_', ' ')).sorted().forEach(mobs::add);
        if (mobs.length() > 0) lines.add("Usually ignored by: " + mobs);
        if (current.fillHunger()) lines.add("Hunger bar stays full.");
        else if (current.preventHunger()) lines.add("Hunger bar won't go down. Eat to refill it.");
        if (direct && current.protectTamed()) lines.add("Tamed animals are protected.");
        if (current.hideParticles() != current.protect()) {
            lines.add("Effect particles are " + (current.hideParticles() ? "hidden." : "visible."));
        }
        return lines;
    }
}
