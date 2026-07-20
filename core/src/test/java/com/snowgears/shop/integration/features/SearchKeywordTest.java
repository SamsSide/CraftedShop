package com.snowgears.shop.integration.features;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.ShopGuiHandler;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.testsupport.BaseMockBukkitTest;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
public class SearchKeywordTest extends BaseMockBukkitTest {

    @Test
    void keywordSearch_matchesMaterialName_caseInsensitive() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        World world = server.addSimpleWorld("world");
        PlayerMock player = server.addPlayer();

        AbstractShop dirtShop = ShopCreationChestTest.createShop(
                server, plugin, player, world, new Location(world, 10, 65, 10),
                new ItemStack(Material.DIRT), "sell", 1, "1");
        assertNotNull(dirtShop);

        List<AbstractShop> results = plugin.getShopHandler().getShopsByKeyword("dirt");
        assertTrue(results.contains(dirtShop), "lowercase material keyword should match");

        results = plugin.getShopHandler().getShopsByKeyword("DiRt");
        assertTrue(results.contains(dirtShop), "keyword matching must be case-insensitive");

        results = plugin.getShopHandler().getShopsByKeyword("ir");
        assertTrue(results.contains(dirtShop), "substring keyword should match");

        results = plugin.getShopHandler().getShopsByKeyword("zzz_no_match");
        assertTrue(results.isEmpty(), "unmatched keyword should return no shops");
    }

    @Test
    void keywordSearch_matchesCustomDisplayName_afterColourStrip() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        World world = server.addSimpleWorld("world");
        PlayerMock player = server.addPlayer();

        AbstractShop namedShop = ShopCreationChestTest.createShop(
                server, plugin, player, world, new Location(world, 20, 65, 20),
                new ItemStack(Material.STONE), "sell", 1, "1");
        assertNotNull(namedShop);

        //give the sold item a colour-coded custom display name
        ItemStack named = new ItemStack(Material.STONE);
        ItemMeta meta = named.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&bShiny Block"));
        named.setItemMeta(meta);
        namedShop.setItemStack(named);

        List<AbstractShop> results = plugin.getShopHandler().getShopsByKeyword("shiny block");
        assertTrue(results.contains(namedShop), "colour-coded display names must match after stripping");
    }

    @Test
    void keywordSearch_matchesOwnerName() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        World world = server.addSimpleWorld("world");
        PlayerMock player = server.addPlayer();

        AbstractShop shop = ShopCreationChestTest.createShop(
                server, plugin, player, world, new Location(world, 30, 65, 30),
                new ItemStack(Material.DIRT), "sell", 1, "1");
        assertNotNull(shop);

        List<AbstractShop> results = plugin.getShopHandler().getShopsByKeyword(player.getName().toLowerCase());
        assertTrue(results.contains(shop), "shops should be findable by the owner's name");
    }

    @Test
    void keywordSearch_multiToken_matchesRegardlessOfOrder() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        World world = server.addSimpleWorld("world");
        PlayerMock player = server.addPlayer();

        AbstractShop carrotShop = ShopCreationChestTest.createShop(
                server, plugin, player, world, new Location(world, 40, 65, 40),
                new ItemStack(Material.GOLDEN_CARROT), "sell", 1, "1");
        assertNotNull(carrotShop);

        //single partial token returns the golden item
        assertTrue(plugin.getShopHandler().getShopsByKeyword("golden").contains(carrotShop),
                "a single token should match all items containing it");

        //every token must appear, but order should not matter
        assertTrue(plugin.getShopHandler().getShopsByKeyword("golden carrot").contains(carrotShop),
                "all tokens present should match");
        assertTrue(plugin.getShopHandler().getShopsByKeyword("carrot golden").contains(carrotShop),
                "token order should not matter");

        //a token that is absent must exclude the shop
        assertFalse(plugin.getShopHandler().getShopsByKeyword("golden diamond").contains(carrotShop),
                "a query with an unmatched token should not match");
    }

    @Test
    void cleanSearchKeyword_normalizesInput() {
        assertEquals("", ShopGuiHandler.cleanSearchKeyword(null));
        assertEquals("", ShopGuiHandler.cleanSearchKeyword("   "));
        assertEquals("", ShopGuiHandler.cleanSearchKeyword("&a&l  "), "colour-only input should clean to empty");
        assertEquals("diamond", ShopGuiHandler.cleanSearchKeyword("  diamond  "));
        assertEquals("diamond", ShopGuiHandler.cleanSearchKeyword("&bdiamond"));
        assertEquals("a", ShopGuiHandler.cleanSearchKeyword("a"), "1-char keywords are allowed");

        String longKeyword = "x".repeat(80);
        assertEquals(50, ShopGuiHandler.cleanSearchKeyword(longKeyword).length(), "keywords are capped at 50 chars");
    }
}
