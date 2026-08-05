package com.snowgears.shop.gui;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.view.AnvilView;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives the keyword-search text input.
 *
 * <p>The primary input is Paper's native anvil menu (opened by {@link ShopGuiHandler#openAnvilSearch}).
 * When the player clicks the anvil's result slot, the typed rename text becomes the search keyword.
 * If the native anvil cannot be opened, {@link ShopGuiHandler#openChatSearchPrompt} registers a
 * one-shot chat prompt handled here instead.</p>
 */
public class AnvilSearchListener implements Listener {

    private static final int ANVIL_RESULT_SLOT = 2;
    private static final String CANCEL_KEYWORD = "cancel";

    private final Shop plugin;
    //players currently viewing a search anvil
    private final Map<UUID, Session> anvilSessions = new ConcurrentHashMap<>();
    //players prompted to type their search in chat (native-anvil fallback)
    private final Map<UUID, Session> chatSessions = new ConcurrentHashMap<>();

    public AnvilSearchListener(Shop plugin) {
        this.plugin = plugin;
    }

    /**
     * Tracks the window to return to when the input is cancelled, the inventory the session belongs to,
     * plus whether a search was confirmed.
     */
    private static final class Session {
        private final ShopGuiWindow returnWindow;
        /** The anvil's top inventory, or null for a chat prompt (which owns no inventory). */
        private final Inventory topInventory;
        private boolean confirmed;

        private Session(ShopGuiWindow returnWindow, Inventory topInventory) {
            this.returnWindow = returnWindow;
            this.topInventory = topInventory;
        }
    }

    public void beginSession(Player player, ShopGuiWindow returnWindow, Inventory anvilTop) {
        anvilSessions.put(player.getUniqueId(), new Session(returnWindow, anvilTop));
    }

    public void beginChatPrompt(Player player, ShopGuiWindow returnWindow) {
        chatSessions.put(player.getUniqueId(), new Session(returnWindow, null));
    }

    public void clearSession(UUID uuid) {
        anvilSessions.remove(uuid);
        chatSessions.remove(uuid);
    }

    /**
     * Empties the search anvil's slots (result + both inputs). Called on every exit path so the native
     * anvil never hands the (ghost-tagged) prompt item back to the player. The Shop has no staged item to
     * refund, so a plain clear is always correct.
     */
    private void clearAnvil(Inventory top) {
        if (top == null)
            return;
        int size = top.getSize();
        for (int slot = 0; slot <= ANVIL_RESULT_SLOT && slot < size; slot++) {
            top.setItem(slot, null);
        }
    }

    /**
     * The anvil result slot is only clickable when it holds an item, so mirror the input icon into it
     * (renamed to whatever the player has typed). No repair cost is applied - this is a text field.
     */
    @EventHandler(ignoreCancelled = true)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!(event.getView().getPlayer() instanceof Player player))
            return;
        if (!anvilSessions.containsKey(player.getUniqueId()))
            return;

        ItemStack input = event.getInventory().getItem(0);
        ItemStack result = (input == null) ? null : input.clone();
        event.setResult(result);
        event.getView().setRepairCost(0);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player))
            return;
        Session session = anvilSessions.get(player.getUniqueId());
        if (session == null)
            return;
        if (session.topInventory != null && !session.topInventory.equals(event.getView().getTopInventory()))
            return; //a different inventory: not our search anvil

        //a search anvil is a text field, never real storage - block EVERY click in this view unconditionally,
        //for all slots, before any other logic. This cancellation stays in force until the view actually closes.
        event.setCancelled(true);

        //already confirmed a search: keep cancelling clicks during the close gap, but never re-trigger.
        if (session.confirmed)
            return;

        if (event.getRawSlot() != ANVIL_RESULT_SLOT)
            return;
        if (!(event.getView() instanceof AnvilView anvilView))
            return;

        String keyword = ShopGuiHandler.cleanSearchKeyword(anvilView.getRenameText());
        if (keyword.isEmpty())
            return; //nothing typed yet: leave the anvil open

        //mark consumed but KEEP the session so re-clicks during the close gap stay fully cancelled.
        //Session state is only cleared in onClose (or on quit).
        session.confirmed = true;
        final Inventory anvilTop = anvilView.getTopInventory();
        plugin.getFoliaLib().getScheduler().runAtEntity(player, task -> {
            if (!player.isOnline())
                return;
            //clear the prompt item BEFORE closing so the vanilla close-return has nothing to hand back
            clearAnvil(anvilTop);
            player.closeInventory();
            plugin.getGuiHandler().openSearchResults(player, keyword, session.returnWindow);
        });
    }

    /** Block every drag inside an active search anvil so items can never be smeared in or out. */
    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player))
            return;
        Session session = anvilSessions.get(player.getUniqueId());
        if (session == null)
            return;
        if (session.topInventory != null && !session.topInventory.equals(event.getView().getTopInventory()))
            return; //a different inventory: not our search anvil
        event.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player))
            return;
        Session session = anvilSessions.get(player.getUniqueId());
        if (session == null)
            return;
        //only consume the session when the inventory being closed is the one the session belongs to
        if (session.topInventory != null && !session.topInventory.equals(event.getInventory()))
            return;
        anvilSessions.remove(player.getUniqueId(), session);

        //ALWAYS clear the anvil's slots before the vanilla close-return can hand the prompt item back to the
        //player - on every path (confirm, Esc, cancel), regardless of confirmed/returnWindow state.
        clearAnvil(event.getInventory());

        //closed without confirming a search: return to the window the player came from
        if (session.confirmed || session.returnWindow == null)
            return;
        plugin.getFoliaLib().getScheduler().runAtEntity(player, task -> {
            if (player.isOnline())
                plugin.getGuiHandler().setWindow(player, session.returnWindow);
        });
    }

    /** Fallback path: the player was asked to type their keyword in chat. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Session session = chatSessions.remove(player.getUniqueId());
        if (session == null)
            return;

        event.setCancelled(true); //consume the message so it is not broadcast
        //serialize to legacy text, then cleanSearchKeyword strips any formatting codes
        String raw = LegacyComponentSerializer.legacySection().serialize(event.message());
        String keyword = ShopGuiHandler.cleanSearchKeyword(raw);

        plugin.getFoliaLib().getScheduler().runAtEntity(player, task -> {
            if (!player.isOnline())
                return;
            if (keyword.isEmpty() || raw.trim().equalsIgnoreCase(CANCEL_KEYWORD)) {
                if (session.returnWindow != null)
                    plugin.getGuiHandler().setWindow(player, session.returnWindow);
                return;
            }
            plugin.getGuiHandler().openSearchResults(player, keyword, session.returnWindow);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        //if a search anvil is still open on disconnect, clear it so the prompt item isn't returned/dropped
        if (anvilSessions.containsKey(player.getUniqueId()))
            clearAnvil(player.getOpenInventory().getTopInventory());
        clearSession(player.getUniqueId());
    }
}
