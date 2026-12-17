package com.example.laststanding;

import dev.giqnt.leafpvp.duel.api.MinigameContext;
import dev.giqnt.leafpvp.duel.api.MinigameMatch;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

class LastStandingMatch implements MinigameMatch {
    private enum Status {
        WAITING,
        PLAYING,
        ENDED
    }

    private static final double SPAWN_RADIUS = 5;

    private final MinigameContext context;
    private final Set<UUID> alive = new HashSet<>();
    private Status status = Status.WAITING;

    LastStandingMatch(MinigameContext context) {
        this.context = context;
    }

    @Override
    public void onJoin(Player player) {
        reset(player);
        player.teleport(spawnOf(teamOf(player.getUniqueId())));
    }

    @Override
    public void onReady(Set<UUID> present) {
        alive.addAll(present);
        context.startCountdown(this::begin);
    }

    @Override
    public void onQuit(Player player) {
        eliminate(player);
    }

    @Override
    public void onEnd() {
        status = Status.ENDED;
    }

    void onDeath(Player player) {
        player.setGameMode(GameMode.SPECTATOR);
        eliminate(player);
    }

    boolean allowsDamage(Player victim, Entity attacker) {
        if (status != Status.PLAYING || !alive.contains(victim.getUniqueId())) return false;
        return !(attacker instanceof Player player)
                || player.equals(victim)
                || teamOf(player.getUniqueId()) != teamOf(victim.getUniqueId());
    }

    private void begin() {
        status = Status.PLAYING;
        for (UUID uuid : alive) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) player.getInventory().addItem(new ItemStack(Material.IRON_SWORD));
        }
    }

    private void eliminate(Player player) {
        if (!alive.remove(player.getUniqueId())) return;
        context.world().sendMessage(Component.text(player.getName() + " 탈락!"));
        List<Integer> teams = alive.stream().map(this::teamOf).distinct().toList();
        if (teams.size() <= 1) {
            context.end(teams.isEmpty() ? null : teams.getFirst());
        }
    }

    private int teamOf(UUID uuid) {
        List<List<UUID>> teams = context.teams();
        for (int i = 0; i < teams.size(); i++) {
            if (teams.get(i).contains(uuid)) return i;
        }
        return -1;
    }

    private Location spawnOf(int team) {
        double angle = 2 * Math.PI * team / context.teams().size();
        Location center = context.world().getSpawnLocation();
        Location spawn = center.clone().add(Math.cos(angle) * SPAWN_RADIUS, 0, Math.sin(angle) * SPAWN_RADIUS);
        return spawn.setDirection(center.toVector().subtract(spawn.toVector()));
    }

    private static void reset(Player player) {
        player.setGameMode(GameMode.SURVIVAL);
        player.getInventory().clear();
        player.clearActivePotionEffects();
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        player.setFoodLevel(20);
        player.setFireTicks(0);
        player.setFallDistance(0);
    }
}
