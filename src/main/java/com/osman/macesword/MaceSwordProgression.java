
package com.osman.macesword;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;
import java.util.UUID;

public class MaceSwordProgression extends JavaPlugin implements Listener {

    private NamespacedKey levelKey;
    private NamespacedKey typeKey;

    private final String[] swordEnchants = {
        "sharpness", "fire_aspect", "looting", "knockback"
    };

    private final String[] maceEnchants = {
        "density", "breach", "wind_burst"
    };

    @Override
    public void onEnable() {
        levelKey = new NamespacedKey(this, "level");
        typeKey = new NamespacedKey(this, "type");

        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);

        getLogger().info("MaceSwordProgression enabled!");
    }

    private int getLevel(UUID id, String type) {
        return getConfig().getInt("players." + id + "." + type, 0);
    }

    private void setLevel(UUID id, String type, int level) {
        getConfig().set("players." + id + "." + type, level);
        saveConfig();
    }

    private Enchantment enchant(String name) {
        return Registry.ENCHANTMENT.get(
            NamespacedKey.minecraft(name)
        );
    }

    private boolean isSword(ItemStack item) {
        return item != null &&
            item.getType().name().endsWith("_SWORD");
    }

    private void upgrade(Player player, ItemStack weapon, boolean sword) {
        String type = sword ? "sword" : "mace";
        int level = Math.min(getLevel(player.getUniqueId(), type) + 1, 10);

        setLevel(player.getUniqueId(), type, level);

        ItemMeta meta = weapon.getItemMeta();
        if (meta == null) return;

        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(levelKey, PersistentDataType.INTEGER, level);
        data.set(typeKey, PersistentDataType.STRING, type);

        weapon.setItemMeta(meta);

        applyProgression(weapon, sword, level);

        player.sendMessage("§6Your " + type +
            " reached level §e" + level + "§6!");
    }

    private void applyProgression(ItemStack weapon, boolean sword, int level) {
        String[] enchants = sword ? swordEnchants : maceEnchants;

        for (String name : enchants) {
            Enchantment e = enchant(name);
            if (e != null) weapon.removeEnchantment(e);
        }

        if (sword) {
            add(weapon, "sharpness", Math.min(level, 10));
            if (level >= 4) add(weapon, "fire_aspect", 1);
            if (level >= 6) add(weapon, "looting", 1);
            if (level >= 7) add(weapon, "fire_aspect", 2);
            if (level >= 9) add(weapon, "knockback", 1);
        } else {
            if (level >= 1) add(weapon, "density", Math.min(level, 5));
            if (level >= 2) add(weapon, "breach", Math.min(level / 2, 4));
            if (level >= 4) add(weapon, "wind_burst", Math.min(level / 4, 3));
        }
    }

    private void add(ItemStack item, String name, int level) {
        Enchantment e = enchant(name);
        if (e != null) item.addUnsafeEnchantment(e, level);
    }

    @EventHandler
    public void onKill(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;

        Player killer = victim.getKiller();
        if (killer == null) return;

        ItemStack weapon = killer.getInventory().getItemInMainHand();

        if (isSword(weapon)) {
            upgrade(killer, weapon, true);
        } else if (weapon.getType() == Material.MACE) {
            upgrade(killer, weapon, false);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombat(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof Player target)) return;

        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null) return;

        PersistentDataContainer data = meta.getPersistentDataContainer();
        Integer level = data.get(levelKey, PersistentDataType.INTEGER);
        String type = data.get(typeKey, PersistentDataType.STRING);

        if (level == null || type == null) return;

        if (type.equals("mace")) {
            if (level >= 7 && target.isBlocking()) {
                target.setCooldown(Material.SHIELD, 100);
                attacker.sendMessage("§cShield Breaker activated!");
            }

            if (level >= 5 && hasArmor(target)) {
                event.setDamage(event.getDamage() + 1.0);
            }
        }

        if (type.equals("sword")) {
            if (level >= 6 &&
                attacker.getHealth() < attacker.getAttribute(Attribute.MAX_HEALTH).getValue()) {
                attacker.setHealth(Math.min(
                    attacker.getHealth() + 1.0,
                    attacker.getAttribute(Attribute.MAX_HEALTH).getValue()
                ));
            }

            if (level >= 8) {
                target.addPotionEffect(new PotionEffect(
                    PotionEffectType.SLOWNESS, 40, 0
                ));
            }
        }
    }

    private boolean hasArmor(Player player) {
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (armor != null && armor.getType() != Material.AIR) return true;
        }
        return false;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        UUID id = player.getUniqueId();

        setLevel(id, "sword", 0);
        setLevel(id, "mace", 0);

        for (ItemStack item : player.getInventory().getContents()) {
            restore(item);
        }

        for (ItemStack item : event.getDrops()) {
            restore(item);
        }

        player.sendMessage("§cYou died! Your sword and mace progress has reset.");
    }

    private void restore(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return;

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        PersistentDataContainer data = meta.getPersistentDataContainer();
        if (!data.has(levelKey, PersistentDataType.INTEGER)) return;

        Integer level = data.get(levelKey, PersistentDataType.INTEGER);
        String type = data.get(typeKey, PersistentDataType.STRING);

        if (type != null) {
            String[] enchants = type.equals("sword")
                ? swordEnchants : maceEnchants;

            for (String name : enchants) {
                Enchantment e = enchant(name);
                if (e != null) item.removeEnchantment(e);
            }
        }

        data.remove(levelKey);
        data.remove(typeKey);
        item.setItemMeta(meta);
    }

    @Override
    public boolean onCommand(
        CommandSender sender,
        Command command,
        String label,
        String[] args
    ) {
        if (!command.getName().equalsIgnoreCase("msp")) return false;

        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            if (!(sender instanceof Player player)) return true;

            sender.sendMessage("§6Your progression:");
            sender.sendMessage("§eSword: §f" +
                getLevel(player.getUniqueId(), "sword") + "/10");
            sender.sendMessage("§eMace: §f" +
                getLevel(player.getUniqueId(), "mace") + "/10");
            return true;
        }

        if (args[0].equalsIgnoreCase("reset")) {
            if (!sender.hasPermission("msp.admin")) {
                sender.sendMessage("§cNo permission.");
                return true;
            }

            if (args.length < 2) {
                sender.sendMessage("§cUsage: /msp reset <player>");
                return true;
            }

            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage("§cPlayer not online.");
                return true;
            }

            setLevel(target.getUniqueId(), "sword", 0);
            setLevel(target.getUniqueId(), "mace", 0);

            for (ItemStack item : target.getInventory().getContents()) {
                restore(item);
            }

            sender.sendMessage("§aReset progression for " + target.getName());
            target.sendMessage("§cYour progression was reset by an admin.");
            return true;
        }

        sender.sendMessage("§e/msp status");
        sender.sendMessage("§e/msp reset <player>");
        return true;
    }
}
