package com.snowgears.shop.integration.features;

import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.shop.ShopType;
import com.snowgears.shop.testsupport.BaseMockBukkitTest;
import com.snowgears.shop.util.OfflineTransactions;
import com.snowgears.shop.util.PlaceholderContext;
import com.snowgears.shop.util.ShopMessage;
import com.snowgears.shop.util.UtilMethods;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The login "shop sales while offline" summary must only name shops that were actually traded with
 * during the offline window and can no longer fulfil another order.
 * <p>
 * The real H2 async round trip does not complete under MockBukkit, so this exercises the selection
 * logic directly by marking traded shops on the {@link OfflineTransactions} object.
 */
@Tag("integration")
public class OfflineOutOfStockNotificationTest extends BaseMockBukkitTest {

    private static final String OUT_OF_STOCK_WORDING = "Out Of Stock Shop";
    private static final String OUT_OF_FUNDS_WORDING = "Out Of Funds Shop";

    private ServerMock server;
    private WorldMock world;
    private PlayerMock owner;

    @BeforeEach
    void setup() {
        server = getServer();
        world = addSimpleWorldPatched("world");
        owner = server.addPlayer();
        owner.setOp(true);
        owner.setSneaking(false);
        setConfig("usePerms", false);
    }

    @Test
    void emptyShopTradedWhileOffline_isListed() {
        AbstractShop shop = createSellShopAt(new Location(world, 10, 65, 10));
        assertEquals(0, shop.getStock(), "Test precondition: the shop cannot fulfil an order");

        OfflineTransactions transactions = freshOfflineTransactions();
        markTraded(transactions, shop);

        String rendered = renderOutOfStockSection(transactions);
        assertTrue(rendered.contains(OUT_OF_STOCK_WORDING), "Expected out-of-stock wording, got: " + rendered);
        assertTrue(rendered.contains(locationText(shop)), "Expected the shop's location, got: " + rendered);
    }

    @Test
    void emptyShopNotTradedWhileOffline_isNotListed() {
        AbstractShop shop = createSellShopAt(new Location(world, 20, 65, 10));
        assertEquals(0, shop.getStock(), "Test precondition: the shop cannot fulfil an order");

        // Nothing was bought here while the owner was away, so it is not news on login.
        OfflineTransactions transactions = freshOfflineTransactions();

        String rendered = renderOutOfStockSection(transactions);
        assertFalse(rendered.contains(OUT_OF_STOCK_WORDING), "A shop with no offline activity must not be reported: " + rendered);
        assertFalse(rendered.contains(locationText(shop)), "A shop with no offline activity must not be reported: " + rendered);
    }

    @Test
    void stockedShopTradedWhileOffline_isNotListed() {
        AbstractShop shop = createSellShopAt(new Location(world, 30, 65, 10));
        shop.getChestLocation().getChunk().load(true);
        shop.getInventory().addItem(new ItemStack(Material.DIRT, 640));
        shop.updateStock();
        assertTrue(shop.getStock() > 0, "Test precondition: the shop can still fulfil an order");

        OfflineTransactions transactions = freshOfflineTransactions();
        markTraded(transactions, shop);

        String rendered = renderOutOfStockSection(transactions);
        assertFalse(rendered.contains(locationText(shop)), "A still-stocked shop must not be reported: " + rendered);
    }

    @Test
    void buyShopOutOfFundsTradedWhileOffline_isListedAsOutOfFunds() {
        // A BUY shop's stock is floor(ownerFunds / price), so an empty chest means the owner has run
        // out of currency to buy with - not that the chest is short of items.
        AbstractShop shop = createBuyShopAt(new Location(world, 40, 65, 10));
        assertEquals(0, shop.getStock(), "Test precondition: the buy shop has no funds left");

        OfflineTransactions transactions = freshOfflineTransactions();
        markTraded(transactions, shop);

        String rendered = renderOutOfStockSection(transactions);
        assertTrue(rendered.contains(OUT_OF_FUNDS_WORDING), "Expected out-of-funds wording, got: " + rendered);
        assertFalse(rendered.contains(OUT_OF_STOCK_WORDING), "A buy shop must not be worded as out of stock: " + rendered);
        assertTrue(rendered.contains(locationText(shop)), "Expected the shop's location, got: " + rendered);
    }

    @Test
    void contextWithoutOfflineTransactions_rendersEmpty() {
        AbstractShop shop = createSellShopAt(new Location(world, 50, 65, 10));
        assertEquals(0, shop.getStock(), "Test precondition: the shop cannot fulfil an order");

        // The legacy serializer always emits a leading colour code, so compare on visible text only.
        String rendered = renderOutOfStockSection(null);
        assertEquals("", ChatColor.stripColor(rendered),
                "Without offline data there is nothing to report, got: " + rendered);
    }

    // ---------- helpers ----------

    private OfflineTransactions freshOfflineTransactions() {
        OfflineTransactions transactions = new OfflineTransactions(owner.getUniqueId(), 0L);
        server.getScheduler().waitAsyncTasksFinished();
        return transactions;
    }

    private static void markTraded(OfflineTransactions transactions, AbstractShop shop) {
        Location sign = shop.getSignLocation();
        transactions.addTradedShop(sign.getWorld().getName(), sign.getBlockX(), sign.getBlockY(), sign.getBlockZ());
    }

    private String renderOutOfStockSection(OfflineTransactions transactions) {
        PlaceholderContext context = new PlaceholderContext();
        context.setPlayer(owner);
        context.setOfflineTransactions(transactions);
        return ShopMessage.format("[shops out of stock]", context).toLegacyText();
    }

    private static String locationText(AbstractShop shop) {
        return UtilMethods.getCleanLocation(shop.getSignLocation(), false);
    }

    private AbstractShop createSellShopAt(Location chestLoc) {
        return ShopCreationChestTest.createShop(server, getPlugin(), owner, world, chestLoc,
                new ItemStack(Material.DIRT), "sell", 8, "10");
    }

    /**
     * Builds a BUY shop by hand: the chat-driven creation helper asserts sell-worded messages.
     */
    private AbstractShop createBuyShopAt(Location signLoc) {
        BlockFace facing = BlockFace.NORTH;

        Block signBlock = world.getBlockAt(signLoc);
        signBlock.setType(Material.OAK_WALL_SIGN);
        WallSign wallSign = (WallSign) signBlock.getBlockData();
        wallSign.setFacing(facing);
        world.setBlockData(signLoc, wallSign);

        Location chestLoc = signBlock.getRelative(facing.getOppositeFace()).getLocation();
        world.getBlockAt(chestLoc).setType(Material.CHEST);

        AbstractShop shop = AbstractShop.create(signLoc, owner.getUniqueId(), 10, 0, 8, false, ShopType.BUY, facing);
        assertNotNull(shop);
        shop.setItemStack(new ItemStack(Material.DIRT));
        assertTrue(shop.load(), "Shop.load() should succeed with a valid sign + chest");
        getPlugin().getShopHandler().addShop(shop);
        return shop;
    }
}
