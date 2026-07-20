package com.snowgears.shop.integration.features;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.CommandHandler;
import com.snowgears.shop.testsupport.BaseMockBukkitTest;
import com.snowgears.shop.util.PlayerSettings;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
public class TrustSystemTest extends BaseMockBukkitTest {

    private CommandHandler newCommandHandler() {
        return new CommandHandler(getPlugin(), null, "shoptrusttest", "test command", "/shoptrusttest",
                new ArrayList<>(Arrays.asList("shoptrusttest")));
    }

    @Test
    void trustList_persistsAcrossReload_andRejectsDuplicates() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        PlayerMock owner = server.addPlayer();
        PlayerMock friend = server.addPlayer();

        PlayerSettings settings = plugin.getGuiHandler().getPlayerSettings(owner.getUniqueId());

        assertTrue(settings.addTrusted(friend.getUniqueId()), "First trust should succeed");
        assertFalse(settings.addTrusted(friend.getUniqueId()), "Duplicate trust should be rejected");
        assertTrue(plugin.getGuiHandler().isTrustedBy(owner.getUniqueId(), friend.getUniqueId()));

        // Persistence: a fresh load from file must contain the trusted player
        PlayerSettings reloaded = PlayerSettings.loadFromFile(owner.getUniqueId());
        assertNotNull(reloaded, "Settings file should exist after trusting a player");
        assertTrue(reloaded.isTrusted(friend.getUniqueId()), "Trust must survive a settings reload");

        // Untrust removes and persists
        assertTrue(settings.removeTrusted(friend.getUniqueId()));
        assertFalse(settings.removeTrusted(friend.getUniqueId()), "Removing an untrusted player should return false");
        assertFalse(plugin.getGuiHandler().isTrustedBy(owner.getUniqueId(), friend.getUniqueId()),
                "Untrusting must take effect immediately (per-open check, not cached per session)");

        PlayerSettings reloadedAgain = PlayerSettings.loadFromFile(owner.getUniqueId());
        assertNotNull(reloadedAgain);
        assertFalse(reloadedAgain.isTrusted(friend.getUniqueId()), "Untrust must survive a settings reload");
    }

    @Test
    void corruptTrustedEntries_areIgnoredWithoutCrashing() throws Exception {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        PlayerMock owner = server.addPlayer();

        File settingsDir = new File(new File(plugin.getDataFolder(), "Data"), "PlayerSettings");
        assertTrue(settingsDir.mkdirs() || settingsDir.exists());
        File settingsFile = new File(settingsDir, owner.getUniqueId().toString() + ".yml");
        Files.writeString(settingsFile.toPath(),
                "player:\n"
                        + "  UUID: " + owner.getUniqueId() + "\n"
                        + "  trusted:\n"
                        + "  - not-a-real-uuid\n"
                        + "  - 00000000-0000-0000-0000-000000000001\n");

        PlayerSettings loaded = assertDoesNotThrow(() -> PlayerSettings.loadFromFile(owner.getUniqueId()));
        assertNotNull(loaded);
        assertEquals(1, loaded.getTrusted().size(), "Only the valid UUID entry should be loaded");
    }

    @Test
    void fullyCorruptSettingsFile_fallsBackToDefaults() throws Exception {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        PlayerMock owner = server.addPlayer();

        File settingsDir = new File(new File(plugin.getDataFolder(), "Data"), "PlayerSettings");
        assertTrue(settingsDir.mkdirs() || settingsDir.exists());
        File settingsFile = new File(settingsDir, owner.getUniqueId().toString() + ".yml");
        Files.writeString(settingsFile.toPath(), "player:\n  UUID: garbage-value\n");

        assertNull(assertDoesNotThrow(() -> PlayerSettings.loadFromFile(owner.getUniqueId())),
                "Corrupt file should yield null (defaults) instead of crashing");
        // The handler-level accessor must still produce working (empty) settings
        PlayerSettings viaHandler = plugin.getGuiHandler().getPlayerSettings(owner.getUniqueId());
        assertNotNull(viaHandler);
        assertTrue(viaHandler.getTrusted().isEmpty());
    }

    @Test
    void trustCommand_blocksSelfTrust_andEnforcesLimit() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        PlayerMock owner = server.addPlayer();
        PlayerMock friend1 = server.addPlayer();
        PlayerMock friend2 = server.addPlayer();

        CommandHandler handler = newCommandHandler();

        // Self-trust must be rejected
        handler.execute(owner, "shoptrusttest", new String[]{"trust", owner.getName()});
        assertTrue(plugin.getGuiHandler().getPlayerSettings(owner.getUniqueId()).getTrusted().isEmpty(),
                "Self-trust must be rejected");

        // Cap of 1: first trust succeeds, second is rejected
        setConfig("trustLimit", 1);
        handler.execute(owner, "shoptrusttest", new String[]{"trust", friend1.getName()});
        handler.execute(owner, "shoptrusttest", new String[]{"trust", friend2.getName()});

        PlayerSettings settings = plugin.getGuiHandler().getPlayerSettings(owner.getUniqueId());
        assertTrue(settings.isTrusted(friend1.getUniqueId()), "First trust (under the limit) should succeed");
        assertFalse(settings.isTrusted(friend2.getUniqueId()), "Trusting past the trustLimit cap must be rejected");
    }

    @Test
    void untrustCommand_removesAccess() {
        ServerMock server = getServer();
        Shop plugin = getPlugin();
        PlayerMock owner = server.addPlayer();
        PlayerMock friend = server.addPlayer();

        CommandHandler handler = newCommandHandler();

        handler.execute(owner, "shoptrusttest", new String[]{"trust", friend.getName()});
        assertTrue(plugin.getGuiHandler().isTrustedBy(owner.getUniqueId(), friend.getUniqueId()));

        handler.execute(owner, "shoptrusttest", new String[]{"untrust", friend.getName()});
        assertFalse(plugin.getGuiHandler().isTrustedBy(owner.getUniqueId(), friend.getUniqueId()));
    }
}
