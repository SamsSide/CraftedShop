package com.snowgears.shop.handler;

import com.snowgears.shop.Shop;
import com.snowgears.shop.shop.AbstractShop;
import com.snowgears.shop.shop.ShopType;
import com.snowgears.shop.util.*;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.ChatColor;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Date;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.stream.Collectors;

public class LogHandler {

    private static final long PURGE_PERIOD_TICKS = 20L * 60L * 60L * 24L; // 24 hours

    private Shop plugin;

    private HikariDataSource dataSource;

    private boolean enabled;

    private int retentionDays;

    public LogHandler(Shop plugin, YamlConfiguration shopConfig){
        this.plugin = plugin;
        this.retentionDays = Math.max(0, shopConfig.getInt("logging.retentionDays", 90));
        // Setup database connection and check if we should enable database logging
        try {
            startup(shopConfig);
        } catch (Error | Exception e) {
            plugin.getLogger().log(Level.WARNING, "Error initializing database connection. Database logging will not be used. Exception: " + e.getMessage());
            this.enabled = false;
            return;
        }

        if(!enabled)
            return;

        // Force inclusion of the H2 driver class so that it will be compiled into our jar.
        // Without this it just ignores the H2 driver and it gets removed when we minimize our jar!
        try {
            Class.forName("org.h2.Driver");
        } catch (ClassNotFoundException e) {
            e.printStackTrace();
        }

        try {
            testDataSource();
        } catch (SQLException e){
            e.printStackTrace();
            enabled = false;
            plugin.getLogger().log(Level.WARNING, "Error establishing connection to defined database. Logging will not be used.");
            return;
        }

        try {
            initDb();
        } catch (SQLException e){
            e.printStackTrace();
            enabled = false;
            plugin.getLogger().log(Level.WARNING, "Error initializing tables in database. Logging will not be used.");
            return;
        }

        plugin.getLogger().notice("Shop Database Logging initialized successfully!");
        plugin.getLogger().helpful("Offline Purchase Notifications are Enabled!");

        startRetentionPurgeTask();
    }

    /**
     * Schedules the retention purge to run shortly after enable and then once every 24 hours.
     * The purge itself always runs async and only deletes rows older than the configured cutoff.
     */
    private void startRetentionPurgeTask() {
        if (retentionDays <= 0) {
            plugin.getLogger().debug("Transaction log retention purge disabled (logging.retentionDays = 0, keeping history forever)");
            return;
        }
        plugin.getLogger().debug("Transaction log retention set to " + retentionDays + " days, purge runs every 24 hours");
        // Run once on enable, then repeat every 24 hours. MockBukkit does not implement
        // async repeating timers, so the repeating task is skipped in the test environment.
        plugin.getFoliaLib().getScheduler().runAsync(task -> purgeOldRows());
        if (!plugin.isMockBukkit()) {
            plugin.getFoliaLib().getScheduler().runTimerAsync(task -> purgeOldRows(), PURGE_PERIOD_TICKS, PURGE_PERIOD_TICKS);
        }
    }

    /**
     * Deletes shop_action rows older than the retention cutoff, then deletes shop_transaction
     * rows that are no longer referenced by any shop_action row. Runs on the calling (async) thread.
     */
    private void purgeOldRows() {
        if (!enabled || retentionDays <= 0) return;

        Timestamp cutoff = new Timestamp(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays));
        try (Connection conn = dataSource.getConnection()) {
            int actionsPurged;
            try (PreparedStatement stmt = conn.prepareStatement("DELETE FROM shop_action WHERE ts < ?;")) {
                stmt.setTimestamp(1, cutoff);
                actionsPurged = stmt.executeUpdate();
            }

            int transactionsPurged;
            try (PreparedStatement stmt = conn.prepareStatement(
                    "DELETE FROM shop_transaction WHERE NOT EXISTS (SELECT 1 FROM shop_action WHERE shop_action.transaction_id = shop_transaction.id);")) {
                transactionsPurged = stmt.executeUpdate();
            }

            if (actionsPurged > 0 || transactionsPurged > 0) {
                plugin.getLogger().notice("Transaction log retention purge removed " + actionsPurged + " action row(s) and "
                        + transactionsPurged + " transaction row(s) older than " + retentionDays + " days.");
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "SQL error occurred while purging old transaction log rows.");
            e.printStackTrace();
        }
    }

    public void startup(YamlConfiguration shopConfig){
        String type = shopConfig.getString("logging.type");
        String databaseName = shopConfig.getString("logging.databaseName");

        if(type == null || type.equalsIgnoreCase("OFF")) {
            this.enabled = false;
            return;
        }

        // Remote databases are no longer supported - fall back to the local FILE database
        // rather than silently disabling logging (which would also kill offline notifications).
        if (type.equalsIgnoreCase("MYSQL") || type.equalsIgnoreCase("MARIADB")) {
            plugin.getLogger().log(Level.WARNING, "Remote database logging (" + type.toUpperCase() + ") is no longer supported by this plugin.");
            plugin.getLogger().log(Level.WARNING, "Falling back to the local FILE (H2) database. Please set `logging.type` to FILE in config.yml to silence this warning.");
            type = "FILE";
        }

        if (!type.equalsIgnoreCase("FILE")) {
            plugin.getLogger().log(Level.WARNING, "Unsupported database type! Please check your `config.yml` file! type: " + type + " (supported: OFF, FILE)");
            this.enabled = false;
            return;
        }

        plugin.getLogger().debug("Starting Database (FILE) connection to track purchases and Shop actions!");

        HikariConfig config = new HikariConfig();
        config.setDriverClassName("org.h2.Driver");
        String jdbcURL = "jdbc:h2:" + plugin.getDataFolder().getAbsolutePath() + "/data/" + databaseName + ";MODE=MySQL";
        config.setJdbcUrl(jdbcURL);
        config.setUsername("sa");
        config.setPassword("");
        config.setLeakDetectionThreshold(10000);
        config.setMaximumPoolSize(10);
        config.setMaxLifetime(600000);
        config.setPoolName("FILE");

        dataSource = new HikariDataSource(config);

        this.enabled = true;
    }

    public void shutdown() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    public void logAction(Player player, AbstractShop shop, ShopActionType actionType) {
        if (actionType == ShopActionType.INIT) {
            plugin.getLogger().notice(
                    player.getName() + " created a " + shop.getType().name().toUpperCase() + " shop at ("
                            + "x: " + shop.getChestLocation().getBlockX() + " y: " + shop.getChestLocation().getBlockY() + " z: " + shop.getChestLocation().getBlockZ()
                            + ") item: " + ChatColor.stripColor(new ItemNameUtil().getName(shop.getItemStack()).toPlainText())
                            + (shop.getSecondaryItemStack() != null ? " barterItem: " + ChatColor.stripColor(new ItemNameUtil().getName(shop.getSecondaryItemStack()).toPlainText()) : "")
            );
        }
        if (actionType == ShopActionType.DESTROY) {
            plugin.getLogger().notice(
                    player.getName() + " destroyed a " + shop.getType().name().toUpperCase() + " shop at ("
                            + "x: " + shop.getChestLocation().getBlockX() + " y: " + shop.getChestLocation().getBlockY() + " z: " + shop.getChestLocation().getBlockZ()
                            + ") item: " + ChatColor.stripColor(new ItemNameUtil().getName(shop.getItemStack()).toPlainText())
                            + (shop.getSecondaryItemStack() != null ? " barterItem: " + ChatColor.stripColor(new ItemNameUtil().getName(shop.getSecondaryItemStack()).toPlainText()) : "")
            );
        }

        if (!this.enabled) return;
        plugin.getFoliaLib().getScheduler().runAsync(task -> {
            // Connect to datasource & create statement in "try" to handle automatically closing the connection!
            try (Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement("INSERT INTO shop_action(ts, player_uuid, owner_uuid, shop_uuid, player_action, shop_world, shop_x, shop_y, shop_z) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?);");
            ){
                stmt.setTimestamp(1, new Timestamp(new Date().getTime()));
                stmt.setString(2, player.getUniqueId().toString());
                if (shop.getOwnerUUID().equals(plugin.getShopHandler().getAdminUUID()))
                    stmt.setString(3, "admin");
                else
                    stmt.setString(3, shop.getOwnerUUID().toString());
                String shop_uuid = "";
                if (shop.getId() != null && shop.getId().toString() != null) shop_uuid = shop.getId().toString();
                stmt.setString(4, shop_uuid);
                stmt.setString(5, actionType.toString());
                stmt.setString(6, shop.getSignLocation().getWorld().getName());
                stmt.setInt(7, shop.getSignLocation().getBlockX());
                stmt.setInt(8, shop.getSignLocation().getBlockY());
                stmt.setInt(9, shop.getSignLocation().getBlockZ());
                stmt.execute();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING, "SQL error occurred while trying to log player action.");
                e.printStackTrace();
            }
        });
    }

    public void logTransaction(Player player, AbstractShop shop, ShopType transactionType, double price, int amount){
        plugin.getLogger().helpful(
            "Shop " + shop.getType().name().toUpperCase() + " from/to " + player.getName() + ": "
                + ChatColor.stripColor(new ItemNameUtil().getName(shop.getItemStack()).toPlainText()) + "(x" + amount + ")" + " for " + plugin.getPriceString(price, true)
                + " | Shop owned by " + shop.getOwnerName() + " at (x: " + shop.getChestLocation().getBlockX() + " y: " + shop.getChestLocation().getBlockY() + " z: " + shop.getChestLocation().getBlockZ() + ")"
        );

        try {
            boolean isBarterOrItemCurrency = transactionType == ShopType.BARTER || plugin.getCurrencyType() == CurrencyType.ITEM;
            txMetrics.addTransaction(amount, price, isBarterOrItemCurrency);
        } catch (Exception e) { /* Ignore errors, added for safety. */ }

        if(!enabled) return;
        plugin.getFoliaLib().getScheduler().runAsync(task -> {
            // Log the Transaction that occured
            int transactionID = 0;
            // Connect to datasource & create statement in "try" to handle automatically closing the connection!
            try (
                Connection conn = dataSource.getConnection();
                PreparedStatement logTxStmt = conn.prepareStatement("INSERT INTO shop_transaction (t_type, price, amount, item, barter_item) VALUES(?, ?, ?, ?, ?);", Statement.RETURN_GENERATED_KEYS);
            ) {
                logTxStmt.setString(1, transactionType.toString().toUpperCase());
                logTxStmt.setDouble(2, price);
                logTxStmt.setInt(3, amount);
                logTxStmt.setString(4, UtilMethods.itemStackToBase64(shop.getItemStack()));
                if (shop.getSecondaryItemStack() != null)
                    logTxStmt.setString(5, UtilMethods.itemStackToBase64(shop.getSecondaryItemStack()));
                else
                    logTxStmt.setNull(5, Types.VARCHAR);

                logTxStmt.execute();
                ResultSet txRS = logTxStmt.getGeneratedKeys();
                txRS.next();
                transactionID = txRS.getInt(1);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING,"SQL error occurred while trying to log transaction/shop action.");
                e.printStackTrace();
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING,"SQL error occurred while trying to log transaction/shop action. Issue with converting itemstack to base64!");
                e.printStackTrace();
            }

            // Log the action that occured
            if (transactionID == 0) return; // Last query failed, so skip this one!
            // Connect to datasource & create statement in "try" to handle automatically closing the connection!
            try (
                Connection conn = dataSource.getConnection();
                PreparedStatement actionStmt = conn.prepareStatement("INSERT INTO shop_action(ts, player_uuid, owner_uuid, shop_uuid, player_action, transaction_id, shop_world, shop_x, shop_y, shop_z) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?);");
            ) {
                actionStmt.setTimestamp(1, new Timestamp(new Date().getTime()));
                actionStmt.setString(2, player.getUniqueId().toString());
                if(shop.getOwnerUUID().equals(plugin.getShopHandler().getAdminUUID()))
                    actionStmt.setString(3, "admin");
                else
                    actionStmt.setString(3, shop.getOwnerUUID().toString());
                String shop_uuid = "";
                if (shop.getId() != null && shop.getId().toString() != null) shop_uuid = shop.getId().toString();
                actionStmt.setString(4, shop_uuid);
                actionStmt.setString(5, ShopActionType.TRANSACT.toString());
                actionStmt.setInt(6, transactionID);
                actionStmt.setString(7, shop.getSignLocation().getWorld().getName());
                actionStmt.setInt(8, shop.getSignLocation().getBlockX());
                actionStmt.setInt(9, shop.getSignLocation().getBlockY());
                actionStmt.setInt(10, shop.getSignLocation().getBlockZ());
                actionStmt.execute();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING,"SQL error occurred while trying to log transaction/shop action.");
                e.printStackTrace();
            }
        });
    }

    public void calculateOfflineTransactions(OfflineTransactions offlineTransactions){
        if(!enabled) {
            offlineTransactions.setIsCalculating(false);
            return;
        }
        offlineTransactions.setIsCalculating(true);

        plugin.getFoliaLib().getScheduler().runAsync(task -> {
            String query = "SELECT * from shop_action RIGHT JOIN shop_transaction on shop_action.transaction_id = shop_transaction.id where owner_uuid=? and ts > ?;";
            // Connect to datasource & create statement in "try" to handle automatically closing the connection!
            try (
                Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(query);
            ) {
                // Initialize variables to accumulate totals
                double totalProfit = 0.0;
                double totalSpent = 0.0;
                Map<ItemStack, Integer> itemsBought = new HashMap<>();
                Map<ItemStack, Integer> itemsSold = new HashMap<>();

                // Prepare and execute the statement

                stmt.setString(1, offlineTransactions.getPlayerUUID().toString());
                stmt.setTimestamp(2, new Timestamp(offlineTransactions.getLastPlayed()));
                ResultSet resultSet = stmt.executeQuery();

                int size = 0;
                if (resultSet != null) {
                    while (resultSet.next()) {
                        size++;

                        // Extract transaction data
                        String purchaserUUID = resultSet.getString("player_uuid");
                        String tType = resultSet.getString("t_type");
                        double price = resultSet.getDouble("price");
                        int amount = resultSet.getInt("amount");
                        String item = resultSet.getString("item");
                        String barterItem = resultSet.getString("barter_item"); // May be null

                        String shopWorld = resultSet.getString("shop_world");
                        int shopX = resultSet.getInt("shop_x");
                        int shopY = resultSet.getInt("shop_y");
                        int shopZ = resultSet.getInt("shop_z");

                        Location loc = new Location(Bukkit.getWorld(shopWorld), shopX, shopY, shopZ);

                        ItemStack itemstack = UtilMethods.itemStackFromBase64(item);
                        ItemStack barterItemstack = null;

                        // Create item stack to use for the Maps (show all identical items as the same sold row)
                        ItemStack itemCheckClone = itemstack.clone();
                        itemCheckClone.setAmount(1);

                        // Process transactions based on their type
                        if (tType.equalsIgnoreCase("BUY")) {
                            // User spent money to buy items
                            totalSpent += price;
                            int itemsBoughtAmt = itemsBought.getOrDefault(itemCheckClone, 0) + amount;
                            itemsBought.put(itemCheckClone,itemsBoughtAmt);
                        } else if (tType.equalsIgnoreCase("SELL")) {
                            // User earned money by selling items
                            totalProfit += price;
                            int itemsSoldAmt = itemsSold.getOrDefault(itemCheckClone, 0) + amount;
                            itemsSold.put(itemCheckClone, itemsSoldAmt);
                        } else if (tType.equalsIgnoreCase("BARTER")) {
                            int itemsAmt = itemsSold.getOrDefault(itemCheckClone, 0) + amount;
                            itemsSold.put(itemCheckClone, itemsAmt);
                            if (barterItem != null) {
                                // Barter Item is the "currency" item being spent in the transaction
                                barterItemstack = UtilMethods.itemStackFromBase64(barterItem);
                                ItemStack barterItemCheckClone = barterItemstack.clone();
                                barterItemCheckClone.setAmount(1);
                                itemsBought.put(barterItemCheckClone, itemsBought.getOrDefault(barterItemCheckClone, 0) + (int) price);
                            }
                        }

                        OfflinePlayer purchaser = null;
                        if (purchaserUUID != null && !purchaserUUID.isEmpty()) {
                            purchaser = Bukkit.getServer().getOfflinePlayer(UUID.fromString(purchaserUUID));
                        }

                        offlineTransactions.addTx(loc, ShopType.valueOf(tType), price, purchaser, amount, itemstack, barterItemstack);
                        offlineTransactions.addTradedShop(shopWorld, shopX, shopY, shopZ);
                    }
                }

                // Update offlineTransactions object with the calculated data
                offlineTransactions.setNumTransactions(size);
                offlineTransactions.setTotalProfit(totalProfit);
                offlineTransactions.setTotalSpent(totalSpent);
                offlineTransactions.setItemsBought(itemsBought);
                offlineTransactions.setItemsSold(itemsSold);
                offlineTransactions.setIsCalculating(false);
            } catch (SQLException e){
                plugin.getLogger().log(Level.WARNING,"SQL error occurred while trying to get offline transactions.");
                e.printStackTrace();
                offlineTransactions.setIsCalculating(false);
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING,"IOException occurred while trying to get offline transactions. Unable to parse itemstack from base64!");
                e.printStackTrace();
                offlineTransactions.setIsCalculating(false);
            } catch (ClassNotFoundException e) {
                plugin.getLogger().log(Level.WARNING,"ClassNotFoundException occurred while trying to get offline transactions. Unable to parse itemstack from base64!");
                e.printStackTrace();
                offlineTransactions.setIsCalculating(false);
            }
        });
    }

    private static final int HISTORY_PAGE_SIZE = 8;
    private static final String HISTORY_SELECT_COLUMNS =
            "SELECT shop_action.ts, shop_action.player_uuid, shop_action.owner_uuid, shop_action.shop_world, shop_action.shop_x, shop_action.shop_y, shop_action.shop_z, "
            + "shop_transaction.t_type, shop_transaction.price, shop_transaction.amount, shop_transaction.item "
            + "FROM shop_action JOIN shop_transaction ON shop_action.transaction_id = shop_transaction.id "
            + "WHERE shop_action.player_action = 'TRANSACT' AND ";
    private static final String HISTORY_COUNT_COLUMNS =
            "SELECT COUNT(*) FROM shop_action JOIN shop_transaction ON shop_action.transaction_id = shop_transaction.id "
            + "WHERE shop_action.player_action = 'TRANSACT' AND ";

    /**
     * Shows paged transaction history for a player (as buyer/customer OR as shop owner), newest first.
     */
    public void queryHistoryByPlayer(CommandSender sender, UUID targetUUID, String targetName, int page) {
        String where = "(shop_action.player_uuid = ? OR shop_action.owner_uuid = ?)";
        List<String> params = Arrays.asList(targetUUID.toString(), targetUUID.toString());
        queryHistory(sender, where, params, targetName, targetName, true, page);
    }

    /**
     * Shows paged transaction history for a single shop, newest first.
     */
    public void queryHistoryByShop(CommandSender sender, UUID shopUUID, String targetLabel, int page) {
        String where = "shop_action.shop_uuid = ?";
        List<String> params = Collections.singletonList(shopUUID.toString());
        queryHistory(sender, where, params, targetLabel, "shop " + shopUUID, false, page);
    }

    private void queryHistory(CommandSender sender, String whereClause, List<String> params,
                              String targetLabel, String footerTargetArgs, boolean includeLocation, int requestedPage) {
        if (!enabled) {
            sendHistoryLine(sender, ShopMessage.getUnformattedMessage("history", "loggingDisabled"));
            return;
        }

        final int safeRequestedPage = Math.max(1, requestedPage);

        plugin.getFoliaLib().getScheduler().runAsync(task -> {
            List<String> lines = new ArrayList<>();
            try (Connection conn = dataSource.getConnection()) {

                long totalRows = 0;
                try (PreparedStatement countStmt = conn.prepareStatement(HISTORY_COUNT_COLUMNS + whereClause + ";")) {
                    for (int i = 0; i < params.size(); i++) {
                        countStmt.setString(i + 1, params.get(i));
                    }
                    try (ResultSet rs = countStmt.executeQuery()) {
                        if (rs.next()) totalRows = rs.getLong(1);
                    }
                }

                if (totalRows == 0) {
                    sendHistoryLinesSync(sender, Collections.singletonList(ShopMessage.getUnformattedMessage("history", "noTransactions")));
                    return;
                }

                int totalPages = (int) ((totalRows + HISTORY_PAGE_SIZE - 1) / HISTORY_PAGE_SIZE);
                //clamp out-of-range pages to the nearest valid page
                int page = Math.min(safeRequestedPage, totalPages);

                String header = ShopMessage.getUnformattedMessage("history", "header");
                if (header != null) {
                    lines.add(header.replace("[target]", targetLabel)
                            .replace("[page]", String.valueOf(page))
                            .replace("[pages]", String.valueOf(totalPages)));
                }

                String entryFormat = ShopMessage.getUnformattedMessage("history", includeLocation ? "entryPlayer" : "entryShop");
                SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm");

                try (PreparedStatement stmt = conn.prepareStatement(
                        HISTORY_SELECT_COLUMNS + whereClause + " ORDER BY shop_action.ts DESC LIMIT ? OFFSET ?;")) {
                    int paramIndex = 1;
                    for (String param : params) {
                        stmt.setString(paramIndex++, param);
                    }
                    stmt.setInt(paramIndex++, HISTORY_PAGE_SIZE);
                    stmt.setInt(paramIndex, (page - 1) * HISTORY_PAGE_SIZE);

                    try (ResultSet rs = stmt.executeQuery()) {
                        while (rs.next() && entryFormat != null) {
                            lines.add(formatHistoryEntry(entryFormat, rs, dateFormat));
                        }
                    }
                }

                if (page < totalPages) {
                    String footer = ShopMessage.getUnformattedMessage("history", "footer");
                    if (footer != null) {
                        String nextCommand = "/" + plugin.getCommandAlias() + " history " + footerTargetArgs + " " + (page + 1);
                        lines.add(footer.replace("[next command]", nextCommand)
                                .replace("[next page]", String.valueOf(page + 1)));
                    }
                }

                sendHistoryLinesSync(sender, lines);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING, "SQL error occurred while looking up shop history.");
                e.printStackTrace();
                sendHistoryLinesSync(sender, Collections.singletonList(ShopMessage.getUnformattedMessage("history", "error")));
            }
        });
    }

    private String formatHistoryEntry(String entryFormat, ResultSet rs, SimpleDateFormat dateFormat) throws SQLException {
        Timestamp ts = rs.getTimestamp("ts");
        String playerUUID = rs.getString("player_uuid");
        String ownerUUID = rs.getString("owner_uuid");
        String tType = rs.getString("t_type");
        double price = rs.getDouble("price");
        int amount = rs.getInt("amount");
        String itemBase64 = rs.getString("item");

        String playerName = resolveHistoryName(playerUUID);
        String ownerName = resolveHistoryName(ownerUUID);

        String action;
        if (tType == null) tType = "";
        switch (tType.trim().toUpperCase()) {
            case "SELL":
                action = ShopMessage.getUnformattedMessage("history", "actionBought");
                break;
            case "BUY":
                action = ShopMessage.getUnformattedMessage("history", "actionSold");
                break;
            case "BARTER":
                action = ShopMessage.getUnformattedMessage("history", "actionBartered");
                break;
            case "GAMBLE":
                action = ShopMessage.getUnformattedMessage("history", "actionGambled");
                break;
            default:
                action = tType.trim();
                break;
        }

        String itemName = "?";
        try {
            ItemStack itemStack = UtilMethods.itemStackFromBase64(itemBase64);
            if (itemStack != null) {
                itemName = ChatColor.stripColor(new ItemNameUtil().getName(itemStack).toPlainText());
            }
        } catch (Error | Exception e) {
            plugin.getLogger().debug("Unable to parse item from history row: " + e.getMessage());
        }

        return entryFormat
                .replace("[date]", ts != null ? dateFormat.format(ts) : "?")
                .replace("[player]", playerName)
                .replace("[action]", action != null ? action : "")
                .replace("[amount]", String.valueOf(amount))
                .replace("[item]", itemName != null ? itemName : "?")
                .replace("[price]", plugin.getPriceString(price, true))
                .replace("[owner]", ownerName)
                .replace("[world]", rs.getString("shop_world") != null ? rs.getString("shop_world") : "?")
                .replace("[x]", String.valueOf(rs.getInt("shop_x")))
                .replace("[y]", String.valueOf(rs.getInt("shop_y")))
                .replace("[z]", String.valueOf(rs.getInt("shop_z")));
    }

    private String resolveHistoryName(String uuidString) {
        if (uuidString == null || uuidString.isEmpty()) return "?";
        if (uuidString.equalsIgnoreCase("admin")) return "admin";
        try {
            return PlayerNameCache.getName(UUID.fromString(uuidString));
        } catch (IllegalArgumentException e) {
            return uuidString;
        }
    }

    private void sendHistoryLinesSync(CommandSender sender, List<String> lines) {
        plugin.getFoliaLib().getScheduler().runNextTick(task -> {
            for (String line : lines) {
                sendHistoryLine(sender, line);
            }
        });
    }

    private void sendHistoryLine(CommandSender sender, String line) {
        if (line == null || line.isEmpty()) return;
        if (sender instanceof Player) {
            ShopMessage.sendMessage(line, (Player) sender);
        } else {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', line));
        }
    }

    private void testDataSource() throws SQLException {
        // Connect to datasource & create statement in "try" to handle automatically closing the connection!
        try (Connection conn = dataSource.getConnection()) {
            if (!conn.isValid(1000)) {
                enabled = false;
                plugin.getLogger().log(Level.WARNING, "Could not establish database connection!");
                plugin.getLogger().log(Level.WARNING, "Purchase Database Logging and Offline Purchase notifications are disabled!");
                throw new SQLException("Could not establish database connection.");
            }
            else{
                enabled = true;
                plugin.getLogger().debug("Established connection to database.");
            }
        }
    }

    private final TransactionMetrics txMetrics = new TransactionMetrics();

    // Inner class to store metrics for a time bucket
    private static class TransactionMetrics {
        private int transactionCount = 0;
        private int itemVolume = 0;
        
        public void addTransaction(int itemCount, double price, boolean isBarterOrItemCurrency) {
            transactionCount++;
            itemVolume += itemCount;
            // For barter transactions or when currency is items, count the "price" as item volume too
            if (isBarterOrItemCurrency) {
                itemVolume += (int)price;
            }
        }
        
        public void resetTransactionCount() {
            transactionCount = 0;
        }

        public void resetItemVolume() {
            itemVolume = 0;
        }
        
        public int getTransactionCount() {
            return transactionCount;
        }
        
        public int getItemVolume() {
            return itemVolume;
        }
    }

    // Get the number of transactions during the last 30 minutes
    public int getRecentTransactionCount() {
        int count = txMetrics.getTransactionCount();
        txMetrics.resetTransactionCount();
        return count;
    }

    // Get the number of items bought and sold during the last 30 minutes
    public int getRecentItemVolume() {
        try {
            int volume = txMetrics.getItemVolume();
            txMetrics.resetItemVolume();
            return volume;
        } catch (Exception e) {
            plugin.getLogger().debug("Error calculating recent item volume");
            return 0; // Return 0 if any error occurs
        }
    }

    private void initDb() throws SQLException {
        // first lets read our setup file.
        // This file contains statements to create our inital tables.
        // it is located in the resources.
        String setup;
        try (InputStream in = plugin.getResource("dbsetup.sql")) { //TODO this is throwing an error. cannot access class jdk.xml.internal.SecuritySupport (in module java.xml) because module java.xml does not export jdk.xml.internal to unnamed module
//            setup = new String(in.readAllBytes()); // Java 9+ way
            setup = new BufferedReader(new InputStreamReader(in)).lines().collect(Collectors.joining("\n")); // Legacy way
        } catch (IOException e) {
            e.printStackTrace();
            plugin.getLogger().log(Level.WARNING,"Could not read db setup file.");
            return;
        }
        // Mariadb can only handle a single query per statement. We need to split at ;.
        String[] queries = setup.split(";");

        // execute each query to the database.
        for (String query : queries) {
            // If you use the legacy way you have to check for empty queries here.
            //if (query.isBlank())) continue;
            if (query.isEmpty()) continue;
            // Connect to datasource & create statement in "try" to handle automatically closing the connection!
            try (
                Connection conn = dataSource.getConnection();
                PreparedStatement stmt = conn.prepareStatement(query);
            ) {
                stmt.execute();
            }
        }
        plugin.getLogger().debug("Successfully initialized database.");
    }

    public boolean isEnabled() {
        return enabled;
    }
}
