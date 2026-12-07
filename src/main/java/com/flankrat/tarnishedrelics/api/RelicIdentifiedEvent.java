package com.flankrat.tarnishedrelics.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.Event;

/**
 * Fired on the Forge event bus after a smith identifies a relic for a player: the player has paid and now holds the
 * real item. Not fired for /tarnishedrelics identify. Other mods can reward the player here (a skill or levelling mod
 * giving XP for it, for example); the smith level says how hard the relic was (rarer relics need a higher one).
 */
public class RelicIdentifiedEvent extends Event {

    private final ServerPlayer player;
    private final Villager smith;
    private final ItemStack stack;
    private final int smithLevel;
    private final int cost;

    public RelicIdentifiedEvent(ServerPlayer player, Villager smith, ItemStack stack, int smithLevel, int cost) {
        this.player = player;
        this.smith = smith;
        this.stack = stack;
        this.smithLevel = smithLevel;
        this.cost = cost;
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public Villager getSmith() {
        return smith;
    }

    /** The identified (real) item, now in the player's hand. */
    public ItemStack getStack() {
        return stack;
    }

    /** The villager level the relic needed, 1 (Novice) to 5 (Master). */
    public int getSmithLevel() {
        return smithLevel;
    }

    /** Emeralds the player paid (0 in creative, where nothing is taken). */
    public int getCost() {
        return cost;
    }
}
