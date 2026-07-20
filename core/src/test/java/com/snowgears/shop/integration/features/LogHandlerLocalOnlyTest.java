package com.snowgears.shop.integration.features;

import com.snowgears.shop.Shop;
import com.snowgears.shop.handler.LogHandler;
import com.snowgears.shop.testsupport.BaseMockBukkitTest;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
public class LogHandlerLocalOnlyTest extends BaseMockBukkitTest {

    private YamlConfiguration loggingConfig(String type, String databaseName, int retentionDays) {
        YamlConfiguration config = new YamlConfiguration();
        config.set("logging.type", type);
        config.set("logging.databaseName", databaseName);
        config.set("logging.retentionDays", retentionDays);
        return config;
    }

    @Test
    void legacyMysqlConfig_fallsBackToLocalFileDatabase() {
        Shop plugin = getPlugin();
        LogHandler handler = new LogHandler(plugin, loggingConfig("MYSQL", "fallbacktest", 0));
        try {
            assertTrue(handler.isEnabled(), "An old MYSQL config must fall back to the FILE database, not disable logging");
        } finally {
            handler.shutdown();
        }
    }

    @Test
    void legacyMariadbConfig_fallsBackToLocalFileDatabase() {
        Shop plugin = getPlugin();
        LogHandler handler = new LogHandler(plugin, loggingConfig("MARIADB", "fallbacktest2", 0));
        try {
            assertTrue(handler.isEnabled(), "An old MARIADB config must fall back to the FILE database, not disable logging");
        } finally {
            handler.shutdown();
        }
    }

    @Test
    void offConfig_disablesLogging() {
        Shop plugin = getPlugin();
        LogHandler handler = new LogHandler(plugin, loggingConfig("OFF", "offtest", 0));
        assertFalse(handler.isEnabled());
    }

    @Test
    void retentionPurge_deletesOnlyRowsOlderThanCutoff() throws Exception {
        Shop plugin = getPlugin();
        LogHandler handler = new LogHandler(plugin, loggingConfig("FILE", "retentiontest", 30));
        try {
            assertTrue(handler.isEnabled());
            getServer().getScheduler().waitAsyncTasksFinished();

            Field dataSourceField = LogHandler.class.getDeclaredField("dataSource");
            dataSourceField.setAccessible(true);
            DataSource dataSource = (DataSource) dataSourceField.get(handler);

            Timestamp oldTs = new Timestamp(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(60));
            Timestamp newTs = new Timestamp(System.currentTimeMillis());

            int oldTxId;
            int newTxId;
            try (Connection conn = dataSource.getConnection()) {
                oldTxId = insertTransaction(conn);
                newTxId = insertTransaction(conn);
                insertAction(conn, oldTs, oldTxId);
                insertAction(conn, newTs, newTxId);
            }

            Method purge = LogHandler.class.getDeclaredMethod("purgeOldRows");
            purge.setAccessible(true);
            purge.invoke(handler);

            try (Connection conn = dataSource.getConnection();
                 Statement stmt = conn.createStatement()) {
                try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM shop_action")) {
                    rs.next();
                    assertEquals(1, rs.getInt(1), "Only the action row newer than the cutoff should remain");
                }
                try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM shop_transaction WHERE id = " + newTxId)) {
                    rs.next();
                    assertEquals(1, rs.getInt(1), "The transaction still referenced by an action must remain");
                }
                try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM shop_transaction WHERE id = " + oldTxId)) {
                    rs.next();
                    assertEquals(0, rs.getInt(1), "Orphaned transactions must be purged");
                }
            }
        } finally {
            handler.shutdown();
        }
    }

    private int insertTransaction(Connection conn) throws Exception {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO shop_transaction (t_type, price, amount, item) VALUES ('SELL', 1.0, 1, 'x');",
                Statement.RETURN_GENERATED_KEYS)) {
            stmt.execute();
            try (ResultSet keys = stmt.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    private void insertAction(Connection conn, Timestamp ts, int transactionId) throws Exception {
        try (PreparedStatement stmt = conn.prepareStatement(
                "INSERT INTO shop_action (ts, player_uuid, owner_uuid, shop_uuid, player_action, transaction_id, shop_world, shop_x, shop_y, shop_z) "
                        + "VALUES (?, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000003', 'TRANSACT', ?, 'world', 0, 0, 0);")) {
            stmt.setTimestamp(1, ts);
            stmt.setInt(2, transactionId);
            stmt.execute();
        }
    }
}
