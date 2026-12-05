package com.snowgears.shop.hook;

import com.snowgears.shop.Shop;
import com.snowgears.shop.shop.AbstractShop;
import com.sk89q.worldguard.bukkit.event.block.UseBlockEvent;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Lets a player the owner has trusted with {@code /shop trust} open the owner's shop chests inside
 * WorldGuard regions where only members may open containers (for example AdvancedRegionMarket shop plots).
 *
 * <p>WorldGuard checks a chest twice: on the right-click ({@link PlayerInteractEvent}) and again when the
 * inventory opens ({@link InventoryOpenEvent}). Both go through WorldGuard's own {@link UseBlockEvent}, so
 * pre-allowing that event (before WorldGuard's region listener runs) covers both and also stops WorldGuard's
 * "you can't open that here" message.
 *
 * <p>It only ever allows the open when every block of the check is the chest of a player shop whose owner
 * trusts the player, the player isn't the owner, the shop isn't an admin shop, and the <em>owner</em> could
 * open a chest at that spot themselves. Everything else is left to WorldGuard.
 */
public class WorldGuardTrustListener implements Listener {

    private final Shop plugin;
    private final BiPredicate<UUID, Location> ownerCanOpen;

    /**
     * @param plugin       the Shop plugin
     * @param ownerCanOpen whether the shop owner (by UUID, possibly offline) may open containers at a location
     */
    public WorldGuardTrustListener(Shop plugin, BiPredicate<UUID, Location> ownerCanOpen) {
        this.plugin = plugin;
        this.ownerCanOpen = ownerCanOpen;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onWorldGuardUseBlock(UseBlockEvent event) {
        if (event.getResult() == Event.Result.ALLOW) {
            return;
        }
        if (!isContainerOpen(event.getOriginalEvent())) {
            return;
        }
        Player player = event.getCause().getFirstPlayer();
        if (player == null) {
            return;
        }
        List<Block> blocks = event.getBlocks();
        if (blocks == null || blocks.isEmpty()) {
            return;
        }
        for (Block block : blocks) {
            if (!isTrustedShopChest(player, block)) {
                return;
            }
        }
        event.setAllowed(true);
    }

    private static boolean isContainerOpen(Event original) {
        if (original instanceof PlayerInteractEvent) {
            return ((PlayerInteractEvent) original).getAction() == Action.RIGHT_CLICK_BLOCK;
        }
        return original instanceof InventoryOpenEvent;
    }

    boolean isTrustedShopChest(Player player, Block block) {
        if (block == null || !plugin.getShopHandler().isChest(block)) {
            return false;
        }
        AbstractShop shop = plugin.getShopHandler().getShopByChest(block);
        if (shop == null || shop.isAdmin()) {
            return false;
        }
        UUID owner = shop.getOwnerUUID();
        if (owner == null || owner.equals(player.getUniqueId())) {
            return false;
        }
        if (!plugin.getGuiHandler().isTrustedBy(owner, player.getUniqueId())) {
            return false;
        }
        try {
            return ownerCanOpen.test(owner, block.getLocation());
        } catch (RuntimeException | NoClassDefFoundError e) {
            plugin.getLogger().warning("WorldGuard owner access check failed at " + block.getLocation() + ": " + e);
            return false;
        }
    }
}
