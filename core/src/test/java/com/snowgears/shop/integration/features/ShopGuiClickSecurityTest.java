package com.snowgears.shop.integration.features;

import com.snowgears.shop.Shop;
import com.snowgears.shop.gui.CommandsWindow;
import com.snowgears.shop.gui.HomeWindow;
import com.snowgears.shop.gui.ListPlayerShopsWindow;
import com.snowgears.shop.gui.ListPlayersWindow;
import com.snowgears.shop.gui.ListSearchResultsWindow;
import com.snowgears.shop.gui.ListShopsWindow;
import com.snowgears.shop.gui.PlayerSettingsWindow;
import com.snowgears.shop.gui.ShopGUIListener;
import com.snowgears.shop.gui.ShopGuiHolder;
import com.snowgears.shop.gui.ShopGuiWindow;
import com.snowgears.shop.handler.ShopGuiHandler;
import com.snowgears.shop.testsupport.BaseMockBukkitTest;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the Shop GUI against item extraction.
 *
 * <p>A player was able to take menu icons (the close cross, the page arrows - custom ItemsAdder items that
 * must never enter the world) by re-opening the GUI while it was already open: the re-open fired an
 * {@code InventoryCloseEvent} that cleared the tracked window, after which the click guard failed open and
 * vanilla inventory mechanics took over. These tests pin the fail-closed behaviour: a click landing in a Shop
 * menu is cancelled from the inventory's {@link ShopGuiHolder} alone, never from tracking state.</p>
 */
@Tag("integration")
public class ShopGuiClickSecurityTest extends BaseMockBukkitTest {

    /** Home's bottom-centre close cross - the icon the exploit was used to extract. */
    private static final int HOME_CLOSE_SLOT = 22;
    /** A Home frame slot that always holds inert filler glass, so clicking it triggers no navigation. */
    private static final int HOME_FILLER_SLOT = 0;

    private ShopGUIListener listener() {
        return new ShopGUIListener(getPlugin());
    }

    private InventoryClickEvent clickEvent(InventoryView view, int rawSlot) {
        return new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, rawSlot,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    private InventoryDragEvent dragEvent(InventoryView view, int... rawSlots) {
        Map<Integer, ItemStack> dragged = new HashMap<>();
        for (int slot : rawSlots)
            dragged.put(slot, new ItemStack(Material.DIRT));
        return new InventoryDragEvent(view, null, new ItemStack(Material.DIRT), false, dragged);
    }

    @Test
    void reopeningGuiViaCommand_stillCancelsMenuClicks() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        PlayerMock player = server.addPlayer();

        HomeWindow window = new HomeWindow(player.getUniqueId());
        assertTrue(plugin.getGuiHandler().setWindow(player, window), "the first open must not be debounced");

        InventoryView view = player.openInventory(window.getInventory());
        assertNotNull(view);

        //Emulate the OPEN_NEW close event that /shop spam fired against the still-visible menu: this is
        //exactly what used to strip tracking and leave the menu unguarded on screen.
        plugin.getGuiHandler().clearWindowIfClosed(player, window.getInventory());

        InventoryClickEvent event = clickEvent(view, HOME_CLOSE_SLOT);
        listener().onInvClick(event);

        assertTrue(event.isCancelled(), "a click in a Shop menu must be cancelled even with nothing tracked");
        assertTrue(player.getInventory().isEmpty(), "no menu icon may end up in the player's inventory");
    }

    @Test
    void everyWindowType_carriesShopGuiHolder() {
        ServerMock server = getServer();
        //create the player first: HomeWindow.initInvContents() resolves the player while building its icons
        PlayerMock player = server.addPlayer();
        UUID uuid = player.getUniqueId();

        ShopGuiWindow[] windows = new ShopGuiWindow[]{
                new HomeWindow(uuid),
                new PlayerSettingsWindow(uuid),
                new CommandsWindow(uuid),
                new ListPlayersWindow(uuid),
                new ListShopsWindow(uuid),
                new ListPlayerShopsWindow(uuid, uuid),
                new ListSearchResultsWindow(uuid, "dirt")
        };

        for (ShopGuiWindow window : windows) {
            Inventory inventory = window.getInventory();
            assertNotNull(inventory, window.getClass().getSimpleName() + " must build an inventory");
            ShopGuiHolder holder = assertInstanceOf(ShopGuiHolder.class, inventory.getHolder(),
                    window.getClass().getSimpleName() + " must carry a ShopGuiHolder");
            assertSame(window, holder.getWindow(),
                    window.getClass().getSimpleName() + "'s holder must point back at that window");
        }
    }

    @Test
    void untrackedButHeldInventory_cancelsAndResyncs() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        PlayerMock player = server.addPlayer();

        HomeWindow window = new HomeWindow(player.getUniqueId());
        assertTrue(plugin.getGuiHandler().setWindow(player, window));
        InventoryView view = player.openInventory(window.getInventory());

        //nothing tracked at all: the holder is the only thing left identifying this menu
        plugin.getGuiHandler().clearWindow(player.getUniqueId());

        InventoryClickEvent event = clickEvent(view, HOME_FILLER_SLOT);
        listener().onInvClick(event);

        assertTrue(event.isCancelled(), "an untracked but open Shop menu must still be read-only");
        assertSame(window, plugin.getGuiHandler().getWindow(player),
                "the click guard must repair the desynced tracking from the holder");
    }

    @Test
    void rapidReopen_isDebounced() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        ShopGuiHandler guiHandler = plugin.getGuiHandler();
        PlayerMock player = server.addPlayer();

        HomeWindow first = new HomeWindow(player.getUniqueId());
        assertTrue(guiHandler.setWindow(player, first), "the first open must go through");
        assertTrue(guiHandler.hasShopMenuOpen(player), "the menu must actually be on screen");

        HomeWindow second = new HomeWindow(player.getUniqueId());
        assertFalse(guiHandler.setWindow(player, second),
                "re-opening onto a menu that is already on screen must be debounced");
        assertSame(first, guiHandler.getWindow(player), "a debounced open must not change the tracked window");
    }

    @Test
    void dragIntoMenuIsCancelled() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        PlayerMock player = server.addPlayer();

        HomeWindow window = new HomeWindow(player.getUniqueId());
        assertTrue(plugin.getGuiHandler().setWindow(player, window));
        InventoryView view = player.openInventory(window.getInventory());
        int topSize = window.getInventory().getSize();

        InventoryDragEvent intoMenu = dragEvent(view, HOME_FILLER_SLOT, topSize + 3);
        listener().onInvDrag(intoMenu);
        assertTrue(intoMenu.isCancelled(), "a drag touching any menu slot must be cancelled");

        InventoryDragEvent ownInventoryOnly = dragEvent(view, topSize + 3, topSize + 4);
        listener().onInvDrag(ownInventoryOnly);
        assertFalse(ownInventoryOnly.isCancelled(),
                "a drag confined to the player's own inventory must be left alone");
    }
}
