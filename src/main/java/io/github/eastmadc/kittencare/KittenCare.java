package io.github.eastmadc.kittencare;

import io.github.eastmadc.kittencare.Policies.Profile;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.CommandMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class KittenCare extends JavaPlugin implements Listener {
    private Assignments assignments;
    private String problem;

    @Override
    public void onEnable() {
        if (!compatible(PlayerDeathEvent.class)) {
            getLogger().severe(Messages.UNSUPPORTED);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        if (!loadPolicies()) getLogger().severe(Messages.off(problem));
        var protection = new Protection(this);
        var manager = getServer().getPluginManager();
        manager.registerEvents(this, this);
        manager.registerEvents(protection, this);
        manager.registerEvents(new MobOrigins(this), this);
        getServer().getScheduler().runTaskTimer(this, protection::refresh, 1L, 100L);
        getServer().getOnlinePlayers().forEach(this::warnAdmin);
    }

    static boolean compatible(Class<?> death) {
        try {
            return org.bukkit.event.Cancellable.class.isAssignableFrom(death)
                    && death.getMethod("setReviveHealth", double.class).getReturnType() == void.class
                    && death.getMethod("setShouldDropExperience", boolean.class).getReturnType() == void.class;
        } catch (NoSuchMethodException | LinkageError unavailable) {
            return false;
        }
    }

    private boolean loadPolicies() {
        try {
            assignments = Assignments.load(getDataFolder().toPath(), KittenCare::isMob);
        } catch (IOException | IllegalArgumentException failure) {
            problem = failure.getMessage();
            if (!problem.endsWith(".")) problem += ".";
            getLogger().severe(problem + (failure.getCause() == null ? "" : " " + failure.getCause()));
            return false;
        }
        problem = null;
        if (assignments.conflicts() > 0) getLogger().warning(Messages.CONFLICT);
        var next = policies();
        getLogger().info("Loaded " + next.players().size() + " UUID assignments. Permission profile "
                + (next.permission() == null ? "disabled." : "enabled.")
                + " Loaded " + next.pets().size() + " mob assignments.");
        return true;
    }

    private static boolean isMob(String name) {
        if (!name.matches("[a-z0-9_]+")) return false;
        try {
            var type = EntityType.valueOf(name.toUpperCase(Locale.ROOT)).getEntityClass();
            return type != null && Mob.class.isAssignableFrom(type);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    Policies policies() {
        return assignments == null ? Policies.EMPTY : assignments.effective();
    }

    private boolean granted(Player player) {
        return policies().permission() != null && player.hasPermission("kittencare.profile");
    }

    Profile profile(Player player) {
        return policies().resolve(player.getUniqueId(), granted(player), player.getWorld().getName(),
                player.getGameMode().name().toLowerCase(Locale.ROOT));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        warnAdmin(event.getPlayer());
    }

    private void warnAdmin(Player player) {
        if (problem != null && player.hasPermission("kittencare.admin")) {
            player.sendPlainMessage(reloadFailure());
        }
    }

    private String reloadFailure() {
        return assignments == null ? Messages.off(problem) : Messages.rejected(problem);
    }

    static boolean admin(CommandSender sender) {
        return !(sender instanceof BlockCommandSender || sender instanceof CommandMinecart)
                && sender.hasPermission("kittencare.admin");
    }

    private static boolean visible(CommandSender sender, Player player) {
        return !(sender instanceof Player viewer) || viewer.canSee(player);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return Commands.complete(admin(sender), args, policies(), () -> getServer().getOnlinePlayers().stream()
                .filter(player -> visible(sender, player)).map(Player::getName));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean operator = admin(sender);
        if (args.length == 1 && "status".equalsIgnoreCase(args[0]) && sender instanceof Player player) {
            status(sender, player, operator);
            return true;
        }
        if (!operator) {
            sender.sendPlainMessage(Messages.SELF_ONLY);
            return true;
        }
        String action = Commands.action(args);
        if (action.equals("reload")) {
            if (loadPolicies()) sender.sendPlainMessage(Messages.reloaded(policies()));
            else sender.sendPlainMessage(reloadFailure());
            return true;
        }
        if (assignments == null) {
            sender.sendPlainMessage(Messages.off(problem));
            return true;
        }
        try {
            switch (action) {
                case "status" -> {
                    var player = getServer().getPlayerExact(args[1]);
                    if (player == null || !visible(sender, player)) sender.sendPlainMessage(Messages.NO_ONLINE);
                    else status(sender, player, true);
                }
                case "check" -> checkMob(sender);
                case "list" -> Messages.list(policies(), this::listedName)
                        .forEach(sender::sendPlainMessage);
                case "add", "remove", "protect", "unprotect" -> {
                    if (problem != null) {
                        sender.sendPlainMessage(Messages.RELOAD_FIRST);
                        return true;
                    }
                    assignments.checkUnchanged();
                    if (action.equals("add") || action.equals("remove")) assignPlayer(sender, args);
                    else assignMob(sender, args);
                }
                default -> sender.sendPlainMessage(Messages.USAGE);
            }
        } catch (Assignments.StaleFile drift) {
            sender.sendPlainMessage(drift.getMessage());
        } catch (IOException | IllegalArgumentException failure) {
            getLogger().severe(Messages.SAVE_LOG + " " + (failure.getCause() == null ? failure : failure.getCause()));
            sender.sendPlainMessage(Messages.SAVE_FAILED);
        }
        return true;
    }

    private void status(CommandSender sender, Player player, boolean operator) {
        if (assignments == null) {
            sender.sendPlainMessage(operator ? Messages.off(problem) : Messages.OFF);
            return;
        }
        Messages.status(player.getName(), policies(), player.getUniqueId(), granted(player),
                player.getWorld().getName(), player.getGameMode().name().toLowerCase(Locale.ROOT))
                .forEach(sender::sendPlainMessage);
    }

    private OfflinePlayer knownPlayer(String name) {
        if (name.isBlank() || name.contains(" ")) return null;
        var online = getServer().getPlayerExact(name);
        if (online != null) return online;
        var cached = getServer().getOfflinePlayerIfCached(name);
        return cached != null && Commands.knownOffline(name, cached.getName(), cached.isOnline(), cached.hasPlayedBefore())
                ? cached : null;
    }

    // Show the UUID if the cached name no longer resolves back to this assignment.
    private String listedName(UUID id) {
        String name = getServer().getOfflinePlayer(id).getName();
        var target = name == null ? null : knownPlayer(name);
        return target != null && id.equals(target.getUniqueId()) ? name : null;
    }

    private void assignPlayer(CommandSender sender, String[] args) throws IOException {
        String requested = args.length == 3 ? args[2] : null;
        UUID id = requested == null ? Commands.id(args[1]) : null;
        String name = args[1];
        if (id == null) {
            var target = knownPlayer(name);
            if (target == null) {
                sender.sendPlainMessage(Messages.UNKNOWN);
                return;
            }
            id = target.getUniqueId();
            name = target.getName();
        }
        var online = getServer().getPlayer(id);
        var old = policies().players().get(id);
        if (assignments.configured(id)) {
            sender.sendPlainMessage(Messages.MANUAL);
        } else if (requested != null && !policies().profiles().containsKey(requested)) {
            sender.sendPlainMessage(Messages.choices(policies()));
        } else {
            if (old != null || requested != null) assignments = assignments.player(id, requested);
            sender.sendPlainMessage(Messages.assigned(name, old, requested));
            if (requested == null && online != null && visible(sender, online) && granted(online)) {
                sender.sendPlainMessage(Messages.permission(name, policies().permission().name()));
            }
        }
    }

    private static Mob targetMob(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendPlainMessage(Messages.IN_GAME);
            return null;
        }
        var target = player.getTargetEntity(5, false);
        if (target instanceof Mob mob && mob.isValid() && !mob.isDead() && player.canSee(mob)) return mob;
        sender.sendPlainMessage(Messages.AIM);
        return null;
    }

    private void checkMob(CommandSender sender) {
        Mob mob = targetMob(sender);
        if (mob == null) return;
        UUID id = MobOrigins.assignmentId(mob, policies());
        var care = Protection.coverage(policies(), mob, id);
        sender.sendPlainMessage(Messages.check(mob.getType().name().toLowerCase(Locale.ROOT), care,
                assignments.configuredMob(id) ? id : null));
    }

    private void assignMob(CommandSender sender, String[] args) throws IOException {
        if (args.length == 2) {
            UUID id = Commands.id(args[1]);
            if (id == null) sender.sendPlainMessage(Messages.USAGE);
            else if (assignments.configured(id)) sender.sendPlainMessage(Messages.MANUAL);
            else if (!policies().pets().containsKey(id)) sender.sendPlainMessage(Messages.NOT_LISTED);
            else {
                assignments = assignments.mob(id, null);
                sender.sendPlainMessage(Messages.UNLISTED);
            }
            return;
        }
        Mob mob = targetMob(sender);
        if (mob == null) return;
        UUID id = MobOrigins.assignmentId(mob, policies());
        String type = mob.getType().name().toLowerCase(Locale.ROOT);
        boolean protect = args[0].equalsIgnoreCase("protect");
        if (assignments.configured(id)) {
            sender.sendPlainMessage(Messages.MANUAL);
        } else if (!Policies.supported(type)) {
            sender.sendPlainMessage(Messages.unsupported(type));
        } else {
            var previous = policies().pets().get(id);
            // An adult frog still refers to its original tadpole entry. Keep that type on repeat protect.
            String entryType = id.equals(mob.getUniqueId()) ? type : previous.type();
            boolean listed = previous != null && (!protect || previous.type().equals(entryType));
            boolean owner = Protection.coverage(policies(), mob, id).byOwner();
            assignments = assignments.mob(id, protect ? entryType : null);
            sender.sendPlainMessage(Messages.mob(type, listed, protect, owner));
        }
    }
}
