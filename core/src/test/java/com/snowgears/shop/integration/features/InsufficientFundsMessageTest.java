package com.snowgears.shop.integration.features;

import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.testsupport.BaseMockBukkitTest;
import com.snowgears.shop.util.CurrencyType;
import com.snowgears.shop.util.InventoryUtils;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;
import org.mockito.Mockito;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A well stocked shop must never tell a buyer it is out of stock just because the buyer cannot
 * afford a full order. Uses a controllable Vault economy because
 * {@link BaseMockBukkitTest#setupEconomy()} hard-codes a 10,000 balance.
 */
@Tag("integration")
public class InsufficientFundsMessageTest extends BaseMockBukkitTest {

    private static final String INSUFFICIENT_FUNDS = "§cYou do not have sufficient funds to buy from this shop.";

    // The shop sells 8 DIRT for 10, and the chest holds 80 whole orders.
    private static final int SHOP_AMOUNT = 8;
    private static final String SHOP_PRICE = "10";
    private static final int ITEMS_IN_CHEST = 640;
    private static final int EXPECTED_STOCK = ITEMS_IN_CHEST / SHOP_AMOUNT;

    private ServerMock server;
    private WorldMock world;
    private PlayerMock owner;
    private Map<UUID, Double> balances;

    @BeforeEach
    void setup() {
        server = getServer();
        world = addSimpleWorldPatched("world");
        owner = server.addPlayer();
        owner.setOp(true);
        owner.setSneaking(false);

        balances = new HashMap<>();
        setConfig("currencyType", CurrencyType.VAULT);
        setConfig("usePerms", false);
        setPluginField("econ", mockEconomy(balances));
        balances.put(owner.getUniqueId(), 1_000_000.0);
    }

    @Test
    void noPartialSales_buyerCannotAffordAFullOrder_blamesTheBuyerNotTheShop() {
        setConfig("allowPartialSales", false);
        AbstractShop shop = stockedSellShopAt(new Location(world, 54, 65, 10));

        // 5 buys 4 of the 8 items, which rounds down to zero whole orders.
        PlayerMock buyer = addBuyer(5.0);

        assertEquals(INSUFFICIENT_FUNDS, clickSign(shop, buyer), "Buyer should be told they are short, not that the shop is empty");
        assertNull(owner.nextMessage(), "Owner must not be alerted about a shop that is fully stocked");
        assertEquals(EXPECTED_STOCK, shop.getStock(), "Shop stock must be untouched");
    }

    @Test
    void noPartialSales_buyerCannotAffordEvenOneItem_blamesTheBuyer() {
        setConfig("allowPartialSales", false);
        AbstractShop shop = stockedSellShopAt(new Location(world, 60, 65, 10));

        PlayerMock buyer = addBuyer(0.5);

        assertEquals(INSUFFICIENT_FUNDS, clickSign(shop, buyer));
        assertNull(owner.nextMessage(), "Owner must not be alerted about a shop that is fully stocked");
        assertEquals(EXPECTED_STOCK, shop.getStock(), "Shop stock must be untouched");
    }

    @Test
    void partialSalesAllowed_buyerWithPartialFunds_stillCompletesTheSale() {
        setConfig("allowPartialSales", true);
        AbstractShop shop = stockedSellShopAt(new Location(world, 66, 65, 10));

        PlayerMock buyer = addBuyer(5.0);

        String message = clickSign(shop, buyer);
        assertTrue(message.startsWith("§7You bought §f4 "), "Expected a purchase confirmation, got: " + message);
        assertEquals(4, InventoryUtils.getAmount(buyer.getInventory(), new ItemStack(Material.DIRT)));
        assertEquals(0.0, balances.get(buyer.getUniqueId()), 0.001);
    }

    // ---------- helpers ----------

    private AbstractShop stockedSellShopAt(Location chestLoc) {
        AbstractShop shop = ShopCreationChestTest.createShop(server, getPlugin(), owner, world, chestLoc,
                new ItemStack(Material.DIRT), "sell", SHOP_AMOUNT, SHOP_PRICE);
        // chest location is null if the chunk is not loaded under MockBukkit
        shop.getChestLocation().getChunk().load(true);
        shop.getInventory().addItem(new ItemStack(Material.DIRT, ITEMS_IN_CHEST));
        shop.updateStock();
        assertEquals(EXPECTED_STOCK, shop.getStock(), "Test precondition: the shop should be well stocked");
        return shop;
    }

    private PlayerMock addBuyer(double balance) {
        PlayerMock buyer = server.addPlayer();
        buyer.setOp(false);
        balances.put(buyer.getUniqueId(), balance);
        return buyer;
    }

    private String clickSign(AbstractShop shop, PlayerMock buyer) {
        Block signBlock = shop.getSignLocation().getBlock();
        PlayerInteractEvent event = new PlayerInteractEvent(buyer, Action.RIGHT_CLICK_BLOCK,
                buyer.getInventory().getItemInMainHand(), signBlock, BlockFace.NORTH, EquipmentSlot.HAND);
        server.getPluginManager().callEvent(event);
        return waitForNextMessage(buyer);
    }

    /** A Vault economy backed by a map so each test can control exact balances. */
    private static Economy mockEconomy(Map<UUID, Double> balances) {
        Economy economy = Mockito.mock(Economy.class);

        Mockito.when(economy.getBalance(Mockito.any(OfflinePlayer.class)))
                .thenAnswer(invocation -> balanceOf(balances, invocation.getArgument(0)));

        Mockito.when(economy.withdrawPlayer(Mockito.any(OfflinePlayer.class), Mockito.anyDouble()))
                .thenAnswer(invocation -> {
                    OfflinePlayer party = invocation.getArgument(0);
                    double amount = invocation.getArgument(1);
                    double balance = balanceOf(balances, party);
                    if (balance < amount) {
                        return new EconomyResponse(0, balance, ResponseType.FAILURE, "insufficient funds");
                    }
                    balances.put(party.getUniqueId(), balance - amount);
                    return new EconomyResponse(amount, balance - amount, ResponseType.SUCCESS, null);
                });

        Mockito.when(economy.depositPlayer(Mockito.any(OfflinePlayer.class), Mockito.anyDouble()))
                .thenAnswer(invocation -> {
                    OfflinePlayer party = invocation.getArgument(0);
                    double amount = invocation.getArgument(1);
                    double balance = balanceOf(balances, party) + amount;
                    balances.put(party.getUniqueId(), balance);
                    return new EconomyResponse(amount, balance, ResponseType.SUCCESS, null);
                });

        return economy;
    }

    private static double balanceOf(Map<UUID, Double> balances, OfflinePlayer party) {
        if (party == null) { return 0.0; }
        return balances.getOrDefault(party.getUniqueId(), 0.0);
    }
}
