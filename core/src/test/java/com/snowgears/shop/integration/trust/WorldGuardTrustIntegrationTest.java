package com.snowgears.shop.integration.trust;

import com.sk89q.worldguard.bukkit.cause.Cause;
import com.sk89q.worldguard.bukkit.event.block.UseBlockEvent;
import com.snowgears.shop.Shop;
import com.snowgears.shop.hook.WorldGuardTrustListener;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.testsupport.BaseMockBukkitTest;
import com.snowgears.shop.testsupport.ShopCreationFlowTestUtil;
import com.snowgears.shop.testsupport.ShopSpyTestUtil;
import org.bukkit.block.Chest;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.InventoryView;
import org.mockito.Mockito;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * /shop trust inside WorldGuard regions: WorldGuard's UseBlockEvent is pre-allowed only for a trusted
 * player opening a player shop's chest where the owner could open it.
 */
@Tag("integration")
public class WorldGuardTrustIntegrationTest extends BaseMockBukkitTest {

    private record Fixture(AbstractShop shop, PlayerMock owner, PlayerMock friend, Block chest) {}

    private Fixture shopWithFriend(int x, boolean trust) {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        World world = server.getWorld("world") != null ? server.getWorld("world") : server.addSimpleWorld("world");
        PlayerMock owner = server.addPlayer();
        AbstractShop shop = ShopCreationFlowTestUtil.createShopViaChestFlow(
                server, plugin, owner, world, new Location(world, x, 65, 10),
                new ItemStack(Material.DIRT), "sell", 8, "1", true);
        assertNotNull(shop, "Precondition: shop should be created for owner");
        owner.setOp(false);
        PlayerMock friend = server.addPlayer();
        friend.setOp(false);
        if (trust) {
            assertTrue(plugin.getGuiHandler().getPlayerSettings(owner.getUniqueId()).addTrusted(friend.getUniqueId()));
        }
        return new Fixture(shop, owner, friend, shop.getChestLocation().getBlock());
    }

    private Event.Result fire(PlayerMock player, Block chest, Action action, BiPredicate<UUID, Location> ownerCanOpen) {
        WorldGuardTrustListener listener = new WorldGuardTrustListener(getPlugin(), ownerCanOpen);
        getServer().getPluginManager().registerEvents(listener, getPlugin());
        try {
            PlayerInteractEvent click = new PlayerInteractEvent(player, action,
                    player.getInventory().getItemInMainHand(), chest, BlockFace.NORTH, EquipmentSlot.HAND);
            UseBlockEvent use = new UseBlockEvent(click, Cause.create(player), chest);
            getServer().getPluginManager().callEvent(use);
            return use.getResult();
        } finally {
            HandlerList.unregisterAll(listener);
        }
    }

    @Test
    void trustedFriend_openingOwnersShopChest_isPreAllowed() {
        Fixture f = shopWithFriend(10, true);
        AtomicReference<UUID> askedFor = new AtomicReference<>();
        Event.Result result = fire(f.friend(), f.chest(), Action.RIGHT_CLICK_BLOCK, (owner, loc) -> {
            askedFor.set(owner);
            return true;
        });
        assertEquals(Event.Result.ALLOW, result);
        assertEquals(f.owner().getUniqueId(), askedFor.get(), "The owner's own access must be checked");
    }

    @Test
    void untrustedPlayer_isLeftToWorldGuard() {
        Fixture f = shopWithFriend(14, false);
        assertNotEquals(Event.Result.ALLOW, fire(f.friend(), f.chest(), Action.RIGHT_CLICK_BLOCK, (o, l) -> true));
    }

    @Test
    void trustedFriend_whereOwnerHasNoAccess_isLeftToWorldGuard() {
        Fixture f = shopWithFriend(18, true);
        assertNotEquals(Event.Result.ALLOW, fire(f.friend(), f.chest(), Action.RIGHT_CLICK_BLOCK, (o, l) -> false));
    }

    @Test
    void leftClick_isNotAnOpen_andIsLeftToWorldGuard() {
        Fixture f = shopWithFriend(22, true);
        assertNotEquals(Event.Result.ALLOW, fire(f.friend(), f.chest(), Action.LEFT_CLICK_BLOCK, (o, l) -> true));
    }

    @Test
    void owner_isLeftToWorldGuard_evenIfOnTheirOwnTrustList() {
        Fixture f = shopWithFriend(26, true);
        // Without the owner check this would pass through isTrustedBy: prove the owner path is refused.
        getPlugin().getGuiHandler().getPlayerSettings(f.owner().getUniqueId()).addTrusted(f.owner().getUniqueId());
        assertNotEquals(Event.Result.ALLOW, fire(f.owner(), f.chest(), Action.RIGHT_CLICK_BLOCK, (o, l) -> true));
    }

    @Test
    void ordinaryChest_isLeftToWorldGuard() {
        Fixture f = shopWithFriend(30, true);
        Block plain = f.chest().getWorld().getBlockAt(40, 65, 40);
        plain.setType(Material.CHEST);
        assertNotEquals(Event.Result.ALLOW, fire(f.friend(), plain, Action.RIGHT_CLICK_BLOCK, (o, l) -> true));
    }

    @Test
    void ownerCheckThrowing_failsClosed() {
        Fixture f = shopWithFriend(34, true);
        assertNotEquals(Event.Result.ALLOW, fire(f.friend(), f.chest(), Action.RIGHT_CLICK_BLOCK, (o, l) -> {
            throw new IllegalStateException("boom");
        }));
    }

    @Test
    void trustedFriend_inventoryOpenPath_isPreAllowed() {
        Fixture f = shopWithFriend(38, true);
        WorldGuardTrustListener listener = new WorldGuardTrustListener(getPlugin(), (o, l) -> true);
        getServer().getPluginManager().registerEvents(listener, getPlugin());
        try {
            InventoryView view = f.friend().openInventory(((Chest) f.chest().getState()).getInventory());
            UseBlockEvent use = new UseBlockEvent(new InventoryOpenEvent(view), Cause.create(f.friend()), f.chest());
            getServer().getPluginManager().callEvent(use);
            assertEquals(Event.Result.ALLOW, use.getResult());
        } finally {
            HandlerList.unregisterAll(listener);
        }
    }

    @Test
    void adminShop_isLeftToWorldGuard() {
        Fixture f = shopWithFriend(42, true);
        AbstractShop spy = ShopSpyTestUtil.spyAndReplace(getPlugin(), f.shop());
        Mockito.doReturn(true).when(spy).isAdmin();
        assertNotEquals(Event.Result.ALLOW, fire(f.friend(), f.chest(), Action.RIGHT_CLICK_BLOCK, (o, l) -> true));
    }

    @Test
    void eventWithOneNonShopBlock_isLeftToWorldGuard() {
        Fixture f = shopWithFriend(46, true);
        Block plain = f.chest().getWorld().getBlockAt(60, 65, 60);
        plain.setType(Material.CHEST);
        WorldGuardTrustListener listener = new WorldGuardTrustListener(getPlugin(), (o, l) -> true);
        getServer().getPluginManager().registerEvents(listener, getPlugin());
        try {
            PlayerInteractEvent click = new PlayerInteractEvent(f.friend(), Action.RIGHT_CLICK_BLOCK,
                    f.friend().getInventory().getItemInMainHand(), f.chest(), BlockFace.NORTH, EquipmentSlot.HAND);
            UseBlockEvent use = new UseBlockEvent(click, Cause.create(f.friend()), f.chest().getWorld(),
                    List.of(f.chest(), plain), Material.CHEST);
            getServer().getPluginManager().callEvent(use);
            assertNotEquals(Event.Result.ALLOW, use.getResult());
        } finally {
            HandlerList.unregisterAll(listener);
        }
    }

    @Test
    void nonPlayerCause_isLeftToWorldGuard() {
        Fixture f = shopWithFriend(50, true);
        WorldGuardTrustListener listener = new WorldGuardTrustListener(getPlugin(), (o, l) -> true);
        getServer().getPluginManager().registerEvents(listener, getPlugin());
        try {
            PlayerInteractEvent click = new PlayerInteractEvent(f.friend(), Action.RIGHT_CLICK_BLOCK,
                    f.friend().getInventory().getItemInMainHand(), f.chest(), BlockFace.NORTH, EquipmentSlot.HAND);
            UseBlockEvent use = new UseBlockEvent(click, Cause.create(f.chest()), f.chest());
            getServer().getPluginManager().callEvent(use);
            assertNotEquals(Event.Result.ALLOW, use.getResult());
        } finally {
            HandlerList.unregisterAll(listener);
        }
    }
}
