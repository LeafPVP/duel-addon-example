package com.example.laststanding;

import dev.giqnt.leafpvp.duel.api.Minigame;
import dev.giqnt.leafpvp.duel.api.MinigameContext;
import dev.giqnt.leafpvp.duel.api.MinigameMatch;
import dev.giqnt.leafpvp.duel.api.PartyRule;
import dev.giqnt.leafpvp.duel.api.QueueRule;
import dev.giqnt.leafpvp.duel.api.TeamRule;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.ItemStack;

public class LastStanding implements Minigame, Listener {
    private final Map<World, LastStandingMatch> matches = new HashMap<>();

    @Override
    public String id() {
        return "last_standing";
    }

    @Override
    public String name() {
        return "<red><bold>마지막 생존</bold></red>";
    }

    @Override
    public ItemStack icon() {
        return new ItemStack(Material.IRON_SWORD);
    }

    @Override
    public TeamRule teamRule() {
        return TeamRule.range(2, 8).withFfa().defaultTeams(0);
    }

    @Override
    public QueueRule queueRule() {
        return QueueRule.fixed(2);
    }

    @Override
    public PartyRule partyRule() {
        return PartyRule.of(PartyRule.min(2), PartyRule.max(16));
    }

    @Override
    public boolean supportsRounds() {
        return true;
    }

    @Override
    public MinigameMatch start(MinigameContext context) {
        LastStandingMatch match = new LastStandingMatch(context);
        matches.put(context.world(), match);
        return match;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnload(WorldUnloadEvent event) {
        matches.remove(event.getWorld());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        LastStandingMatch match = matches.get(victim.getWorld());
        if (match != null && !match.allowsDamage(victim, event.getDamageSource().getCausingEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        LastStandingMatch match = matches.get(event.getPlayer().getWorld());
        if (match == null) return;
        event.setCancelled(true);
        match.onDeath(event.getPlayer());
    }
}
