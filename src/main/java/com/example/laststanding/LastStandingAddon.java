package com.example.laststanding;

import dev.giqnt.leafpvp.duel.api.Addon;
import dev.giqnt.leafpvp.duel.api.AddonContext;
import dev.giqnt.leafpvp.duel.api.Minigame;
import java.util.List;

public class LastStandingAddon implements Addon {
    private final LastStanding lastStanding = new LastStanding();

    @Override
    public List<Minigame> minigames() {
        return List.of(lastStanding);
    }

    @Override
    public void enable(AddonContext context) {
        if (context.role() != AddonContext.ServerRole.GAME) return;
        context.plugin().getServer().getPluginManager().registerEvents(lastStanding, context.plugin());
    }
}
