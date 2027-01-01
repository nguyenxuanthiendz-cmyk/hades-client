package com.example.dummyarena;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.UUID;

public final class ArenaPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private static final String TAG = "dummyarena_dummy";
    private static final long COMBO_GAP_MS = 1500L;
    private static final long RESPAWN_TICKS = 40L;

    private Session active;   // lượt đang chạy, chỉ một người cùng lúc
    private Session last;     // lượt gần nhất cho /arena stats
    private UUID dummyId;     // uuid của dummy hiện tại

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("arena").setExecutor(this);
    }

    @Override
    public void onDisable() {
        if (active != null) finish(active);
        removeDummy();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Lệnh này chỉ dùng trong game.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "set" -> setArena(p);
            case "start" -> start(p);
            case "stop" -> stop(p);
            case "stats" -> showStats(p);
            default -> p.sendMessage(Component.text("Dùng: /arena set | start | stop | stats", NamedTextColor.GRAY));
        }
        return true;
    }

    private void setArena(Player p) {
        if (!p.hasPermission("dummyarena.admin")) {
            p.sendMessage(Component.text("Bạn không có quyền.", NamedTextColor.RED));
            return;
        }
        Location l = p.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
        FileConfiguration c = getConfig();
        c.set("arena.world", l.getWorld().getName());
        c.set("arena.x", l.getX());
        c.set("arena.y", l.getY());
        c.set("arena.z", l.getZ());
        saveConfig();
        p.sendMessage(Component.text("Đã đặt arena tại đây. Dummy sẽ đứng ở vị trí này.", NamedTextColor.GREEN));
    }

    private Location getArena() {
        FileConfiguration c = getConfig();
        String worldName = c.getString("arena.world");
        if (worldName == null) return null;
        World w = getServer().getWorld(worldName);
        if (w == null) return null;
        return new Location(w, c.getDouble("arena.x"), c.getDouble("arena.y"), c.getDouble("arena.z"));
    }

    private void start(Player p) {
        if (active != null) {
            p.sendMessage(Component.text("Arena đang có người dùng.", NamedTextColor.RED));
            return;
        }
        Location a = getArena();
        if (a == null) {
            p.sendMessage(Component.text("Chưa có arena. Admin dùng /arena set.", NamedTextColor.RED));
            return;
        }
        active = new Session(p.getUniqueId(), p.getLocation());
        clearOldDummies(a.getChunk());
        spawnDummy(a);

        Location spot = a.clone().add(0, 0, 3);
        spot.setYaw(180f);
        spot.setPitch(0f);
        p.teleport(spot);
        p.setHealth(maxHealth(p));
        p.sendMessage(Component.text("Bắt đầu. Đánh dummy, /arena stop để kết thúc.", NamedTextColor.GREEN));
    }

    private void stop(Player p) {
        if (active == null || !active.player.equals(p.getUniqueId())) {
            p.sendMessage(Component.text("Bạn chưa vào arena.", NamedTextColor.RED));
            return;
        }
        finish(active);
    }

    private void finish(Session s) {
        s.endedAt = System.currentTimeMillis();
        active = null;
        removeDummy();
        last = s;
        Player p = getServer().getPlayer(s.player);
        if (p == null) return;
        p.teleport(s.returnTo);
        p.setHealth(maxHealth(p));
        p.sendMessage(summary(s));
    }

    private void showStats(Player p) {
        if (last == null) {
            p.sendMessage(Component.text("Chưa có lượt nào.", NamedTextColor.GRAY));
            return;
        }
        p.sendMessage(summary(last));
    }

    private void spawnDummy(Location at) {
        Entity e = at.getWorld().spawnEntity(at, EntityType.VILLAGER);
        if (e instanceof Mob mob) mob.setAware(false);          // đứng yên, không AI
        if (e instanceof LivingEntity living) living.setRemoveWhenFarAway(false);
        e.addScoreboardTag(TAG);
        e.customName(Component.text("Training Dummy", NamedTextColor.GRAY));
        e.setCustomNameVisible(true);
        dummyId = e.getUniqueId();
    }

    private void removeDummy() {
        if (dummyId == null) return;
        Entity e = getServer().getEntity(dummyId);
        if (e != null) e.remove();
        dummyId = null;
    }

    private static void clearOldDummies(Chunk chunk) {
        for (Entity e : chunk.getEntities()) {
            if (e.getScoreboardTags().contains(TAG)) e.remove();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDummyHit(EntityDamageByEntityEvent e) {
        Session s = active;
        if (s == null || dummyId == null || !e.getEntity().getUniqueId().equals(dummyId)) return;

        Player attacker = null;
        if (e.getDamager() instanceof Player p) {
            attacker = p;
        } else if (e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            attacker = shooter;
        }
        if (attacker == null || !attacker.getUniqueId().equals(s.player)) return;

        long now = System.currentTimeMillis();
        s.combo = (now - s.lastHitAt <= COMBO_GAP_MS) ? s.combo + 1 : 1;
        s.lastHitAt = now;
        s.maxCombo = Math.max(s.maxCombo, s.combo);
        s.hits++;
        s.damage += e.getFinalDamage();

        attacker.sendActionBar(Component.text(
                String.format(Locale.ROOT, "hit %d | combo %d | dmg %.1f", s.hits, s.combo, s.damage),
                NamedTextColor.YELLOW));
    }

    @EventHandler
    public void onDummyDeath(EntityDeathEvent e) {
        if (dummyId == null || !e.getEntity().getUniqueId().equals(dummyId)) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        dummyId = null;
        if (active == null) return;

        active.kills++;
        getServer().getScheduler().runTaskLater(this, () -> {
            Location a = getArena();
            if (active != null && dummyId == null && a != null) spawnDummy(a);
        }, RESPAWN_TICKS);
    }

    @EventHandler
    public void onDummyInteract(PlayerInteractEntityEvent e) {
        if (dummyId != null && e.getRightClicked().getUniqueId().equals(dummyId)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (active != null && active.player.equals(e.getPlayer().getUniqueId())) {
            finish(active);
        }
    }

    private static Component summary(Session s) {
        double secs = (s.endedAt - s.startedAt) / 1000.0;
        return Component.text(String.format(Locale.ROOT,
                "[Arena] %.1fs | hit %d | dmg %.1f | combo max %d | kill %d",
                secs, s.hits, s.damage, s.maxCombo, s.kills), NamedTextColor.GREEN);
    }

    private static double maxHealth(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
        return a == null ? 20.0 : a.getValue();
    }

    private static final class Session {
        final UUID player;
        final Location returnTo;
        final long startedAt = System.currentTimeMillis();
        long endedAt;
        long lastHitAt;
        int hits, kills, combo, maxCombo;
        double damage;

        Session(UUID player, Location returnTo) {
            this.player = player;
            this.returnTo = returnTo;
        }
    }
}
