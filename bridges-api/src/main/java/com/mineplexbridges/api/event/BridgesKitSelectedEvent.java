package com.mineplexbridges.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** A player picks a kit. Cancel it to keep the previous kit. */
public final class BridgesKitSelectedEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String kitId;
    private boolean cancelled;

    public BridgesKitSelectedEvent(Player player, String kitId) {
        this.player = player;
        this.kitId = kitId;
    }

    public Player getPlayer() {
        return player;
    }

    public String getKitId() {
        return kitId;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
