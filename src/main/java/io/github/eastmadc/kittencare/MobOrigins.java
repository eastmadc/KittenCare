package io.github.eastmadc.kittencare;

import java.util.UUID;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityEnterBlockEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.persistence.PersistentDataType;

final class MobOrigins implements Listener {
    private final KittenCare plugin;

    MobOrigins(KittenCare plugin) {
        this.plugin = plugin;
    }

    // Hives recreate bees and metamorphosis creates a frog. Keep the assignment as
    // the only authority so a reload or unprotect also applies to the replacement.
    private static final NamespacedKey ORIGIN = NamespacedKey.fromString("kittencare:origin");

    static UUID assignmentId(Mob mob, Policies policies) {
        UUID id = mob.getUniqueId();
        if (policies.pets().containsKey(id)) return id;
        var type = mob.getType();
        if (type != EntityType.BEE && type != EntityType.FROG) return id;
        var data = mob.getPersistentDataContainer();
        if (!data.has(ORIGIN, PersistentDataType.STRING)) return id;
        UUID origin = Commands.id(data.get(ORIGIN, PersistentDataType.STRING));
        if (origin == null) return id;
        var entry = policies.pets().get(origin);
        return entry != null && entry.type().equals(type == EntityType.BEE ? "bee" : "tadpole") ? origin : id;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHive(EntityEnterBlockEvent event) {
        if (!(event.getEntity() instanceof Mob bee) || bee.getType() != EntityType.BEE) return;
        var listed = plugin.policies().pets().get(bee.getUniqueId());
        if (listed != null && listed.type().equals("bee")) {
            bee.getPersistentDataContainer().set(ORIGIN, PersistentDataType.STRING, bee.getUniqueId().toString());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMetamorphosis(EntityTransformEvent event) {
        if (event.getTransformReason() != EntityTransformEvent.TransformReason.METAMORPHOSIS) return;
        UUID id = event.getEntity().getUniqueId();
        var listed = plugin.policies().pets().get(id);
        if (listed != null && listed.type().equals("tadpole")) {
            event.getTransformedEntity().getPersistentDataContainer().set(ORIGIN, PersistentDataType.STRING, id.toString());
        }
    }
}
