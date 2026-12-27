package io.github.eastmadc.kittencare;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

final class Commands {
    private static final List<String> ADMIN = List.of("add", "remove", "protect", "unprotect",
            "check", "list", "status", "reload");

    private Commands() {}

    static String action(String[] args) {
        if (args.length == 0) return "";
        String verb = args[0].toLowerCase(Locale.ROOT);
        boolean valid = switch (verb) {
            case "add" -> args.length == 3;
            case "status", "remove" -> args.length == 2;
            case "protect", "check", "list", "reload" -> args.length == 1;
            case "unprotect" -> args.length <= 2;
            default -> false;
        };
        return valid ? verb : "";
    }

    static boolean knownOffline(String requested, String cached, boolean online, boolean played) {
        return !online && played && requested.equalsIgnoreCase(cached);
    }

    static UUID id(String text) {
        try {
            UUID id = UUID.fromString(text);
            return id.toString().equalsIgnoreCase(text) ? id : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    static List<String> complete(boolean admin, String[] args, Policies policies, Supplier<Stream<String>> names) {
        if (args.length == 0) return List.of();
        String verb = args[0].toLowerCase(Locale.ROOT);
        Stream<String> choices;
        if (args.length == 1) choices = admin ? ADMIN.stream() : Stream.of("status");
        else if (!admin) return List.of();
        else if (args.length == 2 && (verb.equals("status") || verb.equals("add") || verb.equals("remove"))) {
            choices = names.get().sorted(String.CASE_INSENSITIVE_ORDER);
        } else if (args.length == 3 && verb.equals("add")) choices = policies.profiles().keySet().stream();
        else return List.of();
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return choices.filter(choice -> choice.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }
}
