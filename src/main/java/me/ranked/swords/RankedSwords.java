package me.ranked.swords;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.*;

public final class RankedSwords extends JavaPlugin implements Listener, TabExecutor {

    // ---- Tunables ----
    private static final double STRIKE_CHANCE = 0.15;      // 15% lightning
    private static final double STRIKE_BONUS_DAMAGE = 3.0; // +3 damage
    private static final double LIFESTEAL_CHANCE = 0.20;   // 20% heal
    private static final double LIFESTEAL_HEAL = 4.0;      // 4 HP = 2 hearts
    private static final long DASH_COOLDOWN_MS = 45_000L;  // 45s
    private static final double DASH_POWER = 2.5;

    private NamespacedKey key;
    private final Map<UUID, Long> dashCooldowns = new HashMap<>();

    private static final TextColor GOLD = TextColor.color(0xFFAA00);
    private static final TextColor PINK = TextColor.color(0xFF5599);
    private static final TextColor PURPLE = TextColor.color(0x9B8CFF);
    private static final TextColor AQUA = TextColor.color(0x55FFFF);
    private static final TextColor YELLOW = TextColor.color(0xFFFF55);

    public enum SwordType { STRIKE, LIFESTEALER, DASH }

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "sword_type");
        getServer().getPluginManager().registerEvents(this, this);
        var cmd = getCommand("swords");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
    }

    // ---- Item creation ----
    private static Component line(String text, TextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static Component divider() {
        return line("--------------------", NamedTextColor.DARK_GRAY);
    }

    public ItemStack createSword(SwordType type) {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>();
        Component gray = line("RANKED SMP \u2022 LEGENDARY ARMORY", NamedTextColor.DARK_GRAY);

        switch (type) {
            case STRIKE -> {
                meta.displayName(line("STRIKE SWORD", GOLD).decorate(TextDecoration.BOLD));
                lore.add(gray);
                lore.add(Component.empty());
                lore.add(line("15% CHANCE TO STRIKE LIGHTNING", NamedTextColor.WHITE));
                lore.add(line("ON YOUR TARGET", NamedTextColor.WHITE));
                lore.add(line("+3 DAMAGE", YELLOW).append(line(" \u2022 ON HIT", YELLOW)));
                lore.add(line("PASSIVE ABILITY", NamedTextColor.DARK_GRAY));
            }
            case LIFESTEALER -> {
                meta.displayName(line("LIFESTEALER", PINK).decorate(TextDecoration.BOLD));
                lore.add(gray);
                lore.add(Component.empty());
                lore.add(line("20% CHANCE TO RESTORE 2 HEARTS", NamedTextColor.WHITE));
                lore.add(line("ON HIT", PINK));
                lore.add(line("PASSIVE ABILITY", NamedTextColor.DARK_GRAY));
            }
            case DASH -> {
                meta.displayName(line("DASH SWORD", PURPLE).decorate(TextDecoration.BOLD));
                lore.add(gray);
                lore.add(Component.empty());
                lore.add(line("SURGE IN THE DIRECTION YOU FACE", NamedTextColor.WHITE));
                lore.add(line("SNEAK + RIGHT-CLICK", AQUA));
                lore.add(line("45S COOLDOWN", NamedTextColor.DARK_GRAY));
            }
        }
        lore.add(Component.empty());
        lore.add(divider());
        meta.lore(lore);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, type.name());
        item.setItemMeta(meta);
        return item;
    }

    private SwordType getType(ItemStack item) {
        if (item == null || item.getType() != Material.NETHERITE_SWORD || !item.hasItemMeta()) return null;
        String v = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (v == null) return null;
        try { return SwordType.valueOf(v); } catch (IllegalArgumentException e) { return null; }
    }

    // ---- Passive abilities (Strike + Lifestealer) ----
    @EventHandler
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player player)) return;
        if (!(e.getEntity() instanceof LivingEntity target)) return;
        SwordType type = getType(player.getInventory().getItemInMainHand());
        if (type == null) return;

        Random r = new Random();
        if (type == SwordType.STRIKE) {
            e.setDamage(e.getDamage() + STRIKE_BONUS_DAMAGE);
            if (r.nextDouble() < STRIKE_CHANCE) {
                target.getWorld().strikeLightning(target.getLocation());
            }
        } else if (type == SwordType.LIFESTEALER) {
            if (r.nextDouble() < LIFESTEAL_CHANCE) {
                double max = player.getAttribute(Attribute.MAX_HEALTH).getValue();
                player.setHealth(Math.min(max, player.getHealth() + LIFESTEAL_HEAL));
                player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.8, 0), 6, 0.4, 0.3, 0.4);
            }
        }
    }

    // ---- Dash Sword ----
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!p.isSneaking()) return;
        if (getType(p.getInventory().getItemInMainHand()) != SwordType.DASH) return;

        long now = System.currentTimeMillis();
        long ready = dashCooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (now < ready) {
            long left = (ready - now + 999) / 1000;
            p.sendActionBar(Component.text("Dash on cooldown: " + left + "s", NamedTextColor.RED));
            return;
        }
        dashCooldowns.put(p.getUniqueId(), now + DASH_COOLDOWN_MS);
        Vector dir = p.getLocation().getDirection().normalize().multiply(DASH_POWER);
        if (dir.getY() < 0.25) dir.setY(0.25);
        p.setVelocity(dir);
        p.setFallDistance(0);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1f, 1.5f);
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 20, 0.3, 0.2, 0.3, 0.05);
        e.setCancelled(true);
    }

    // ---- /swords give <player> <sword> ----
    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length != 3 || !a[0].equalsIgnoreCase("give")) {
            s.sendMessage(Component.text("Usage: /swords give <player> <strike|lifestealer|dash>", NamedTextColor.RED));
            return true;
        }
        if (!s.hasPermission("swords.give")) {
            s.sendMessage(Component.text("You don't have permission.", NamedTextColor.RED));
            return true;
        }
        Player target = getServer().getPlayerExact(a[1]);
        if (target == null) {
            s.sendMessage(Component.text("Player not found.", NamedTextColor.RED));
            return true;
        }
        SwordType type;
        try {
            type = SwordType.valueOf(a[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            s.sendMessage(Component.text("Unknown sword. Use: strike, lifestealer, dash", NamedTextColor.RED));
            return true;
        }
        Map<Integer, ItemStack> leftover = target.getInventory().addItem(createSword(type));
        leftover.values().forEach(i -> target.getWorld().dropItemNaturally(target.getLocation(), i));
        s.sendMessage(Component.text("Gave " + type.name().toLowerCase() + " sword to " + target.getName(), NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) out.add("give");
        else if (a.length == 2) getServer().getOnlinePlayers().forEach(p -> out.add(p.getName()));
        else if (a.length == 3) out.addAll(List.of("strike", "lifestealer", "dash"));
        String last = a[a.length - 1].toLowerCase();
        out.removeIf(x -> !x.toLowerCase().startsWith(last));
        return out;
    }
}
