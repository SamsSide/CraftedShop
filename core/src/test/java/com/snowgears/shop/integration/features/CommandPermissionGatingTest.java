package com.snowgears.shop.integration.features;

import com.snowgears.shop.handler.CommandHandler;
import com.snowgears.shop.testsupport.BaseMockBukkitTest;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
public class CommandPermissionGatingTest extends BaseMockBukkitTest {

    private CommandHandler newCommandHandler() {
        return new CommandHandler(getPlugin(), null, "shopgatetest", "test command", "/shopgatetest",
                new ArrayList<>(Arrays.asList("shopgatetest")));
    }

    @Test
    void tabComplete_hidesHistoryFromNonOps_andShowsItToOps() {
        ServerMock server = getServer();
        PlayerMock player = server.addPlayer();
        player.setOp(false);

        CommandHandler handler = newCommandHandler();

        List<String> suggestions = handler.tabComplete(player, "shopgatetest", new String[]{""});
        assertFalse(suggestions.contains("history"), "Players without shop.history must not see the history tab-completion");

        player.setOp(true);
        suggestions = handler.tabComplete(player, "shopgatetest", new String[]{""});
        assertTrue(suggestions.contains("history"), "OPs (shop.history default) must see the history tab-completion");
    }

    @Test
    void tabComplete_showsSearchAndTrustToRegularPlayers() {
        ServerMock server = getServer();
        PlayerMock player = server.addPlayer();
        player.setOp(false);
        // shop.search and shop.trust both default to true in plugin.yml
        player.addAttachment(getPlugin(), "shop.search", true);
        player.addAttachment(getPlugin(), "shop.trust", true);

        CommandHandler handler = newCommandHandler();

        List<String> suggestions = handler.tabComplete(player, "shopgatetest", new String[]{""});
        assertTrue(suggestions.contains("search"), "Players with shop.search should see the search tab-completion");
        assertTrue(suggestions.contains("trust"), "Players with shop.trust should see the trust tab-completion");
        assertTrue(suggestions.contains("trusted"), "Players with shop.trust should see the trusted tab-completion");
    }

    @Test
    void tabComplete_hidesSearchAndTrustWithoutPermission() {
        ServerMock server = getServer();
        PlayerMock player = server.addPlayer();
        player.setOp(false);
        player.addAttachment(getPlugin(), "shop.search", false);
        player.addAttachment(getPlugin(), "shop.trust", false);

        CommandHandler handler = newCommandHandler();

        List<String> suggestions = handler.tabComplete(player, "shopgatetest", new String[]{""});
        assertFalse(suggestions.contains("search"), "Players denied shop.search must not see the search tab-completion");
        assertFalse(suggestions.contains("trust"), "Players denied shop.trust must not see the trust tab-completion");
        assertFalse(suggestions.contains("trusted"), "Players denied shop.trust must not see the trusted tab-completion");
    }

    @Test
    void searchGuiAccess_followsPermission() {
        ServerMock server = getServer();
        PlayerMock allowed = server.addPlayer();
        allowed.addAttachment(getPlugin(), "shop.search", true);
        PlayerMock denied = server.addPlayer();
        denied.addAttachment(getPlugin(), "shop.search", false);

        assertTrue(getPlugin().getGuiHandler().canUseSearch(allowed));
        assertFalse(getPlugin().getGuiHandler().canUseSearch(denied));
    }

    @Test
    void trustCommand_deniedWithoutPermission() {
        ServerMock server = getServer();
        PlayerMock player = server.addPlayer();
        PlayerMock friend = server.addPlayer();
        player.setOp(false);
        player.addAttachment(getPlugin(), "shop.trust", false);

        CommandHandler handler = newCommandHandler();
        handler.execute(player, "shopgatetest", new String[]{"trust", friend.getName()});

        assertTrue(getPlugin().getGuiHandler().getPlayerSettings(player.getUniqueId()).getTrusted().isEmpty(),
                "A player denied shop.trust must not be able to trust anyone");
    }
}
