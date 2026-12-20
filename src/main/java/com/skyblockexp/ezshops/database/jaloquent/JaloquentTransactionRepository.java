package com.skyblockexp.ezshops.database.jaloquent;

import com.github.ezframework.jaloquent.model.ModelFactory;
import com.github.ezframework.jaloquent.model.ModelRepository;
import com.github.ezframework.jaloquent.model.TableRegistry;
import com.github.ezframework.jaloquent.store.sql.DataSourceJdbcStore;
import com.github.ezframework.jaloquent.store.sql.DriverManagerDataSource;
import com.skyblockexp.ezshops.model.ShopTransaction;
import com.skyblockexp.ezshops.repository.transaction.TransactionRecord;
import com.skyblockexp.ezshops.repository.transaction.TransactionRepository;
import com.skyblockexp.ezshops.database.jaloquent.model.TransactionModel;
import com.skyblockexp.ezshops.database.jaloquent.model.PlayerModel;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Jaloquent-backed transaction repository using ModelRepository.
 */
public final class JaloquentTransactionRepository implements TransactionRepository {

    private final ModelRepository<TransactionModel> txRepo;
    private final ModelRepository<PlayerModel> playerRepo;
    private final String table;
    private final Map<String, String> config;
    private boolean migrated;

    public JaloquentTransactionRepository(Map<String, String> config) throws Exception {
        String url = config.get("url");
        if (url == null || url.isBlank()) {
            String host = config.getOrDefault("host", "localhost");
            String port = config.getOrDefault("port", "3306");
            String database = config.getOrDefault("database", "minecraft");
            url = "jdbc:mysql://" + host + ':' + port + '/' + database + "?useSSL=false&serverTimezone=UTC";
        }
        String user = config.getOrDefault("username", config.getOrDefault("user", "root"));
        String pass = config.getOrDefault("password", "");
        String tablePrefix = config.getOrDefault("table-prefix", "ez_");
        this.table = tablePrefix + "shop_transactions";

        // Register the tables (and create them on first use) so ModelRepository uses the SQL path
        // (otherwise DataSourceJdbcStore rejects every call as an unsupported flat-map operation).
        this.config = Map.copyOf(config);
        registerTables(tablePrefix);

        DriverManagerDataSource ds = new DriverManagerDataSource(url, user, pass);
        DataSourceJdbcStore store = new DataSourceJdbcStore(ds);

        ModelFactory<TransactionModel> txFactory = (id, map) -> {
            TransactionModel m = new TransactionModel();
            m.fromMap(map);
            return m;
        };

        ModelFactory<PlayerModel> playerFactory = (id, map) -> {
            PlayerModel p = new PlayerModel();
            p.fromMap(map);
            return p;
        };

        this.txRepo = new ModelRepository<>(store, this.table, txFactory);
        this.playerRepo = new ModelRepository<>(store, tablePrefix + "players", playerFactory);
    }

    private static void registerTables(String tablePrefix) {
        Map<String, String> txCols = new HashMap<>();
        txCols.put("id", "INT AUTO_INCREMENT PRIMARY KEY");
        txCols.put("occurred_at", "BIGINT");
        txCols.put("type", "VARCHAR(10)");
        txCols.put("player_uuid", "VARCHAR(36)");
        txCols.put("item_yaml", "MEDIUMTEXT");
        txCols.put("quantity", "INT");
        txCols.put("total", "DOUBLE");
        TableRegistry.register(tablePrefix + "shop_transactions", tablePrefix + "shop_transactions", txCols);

        Map<String, String> playerCols = new HashMap<>();
        playerCols.put("id", "VARCHAR(36) PRIMARY KEY");
        playerCols.put("first_seen", "BIGINT");
        playerCols.put("last_seen", "BIGINT");
        TableRegistry.register(tablePrefix + "players", tablePrefix + "players", playerCols);
    }

    /** Verifies the configured connection and prepares the schema before accepting transactions. */
    public synchronized void initialize() throws Exception {
        if (migrated) {
            return;
        }
        SqlMigrationRunner.applyMigrations(config);
        migrated = true;
    }

    @Override
    public synchronized void record(TransactionRecord record) throws Exception {
        initialize();
        txRepo.transaction(() -> {
            // ensure player exists
            if (record.getPlayer() != null) {
                String pu = record.getPlayer().toString();
                Optional<PlayerModel> existing = playerRepo.find(pu);
                if (existing.isEmpty()) {
                    PlayerModel p = new PlayerModel(pu);
                    p.set("first_seen", record.getOccurredAt());
                    p.set("last_seen", record.getOccurredAt());
                    playerRepo.save(p);
                } else {
                    PlayerModel p = existing.get();
                    p.set("last_seen", record.getOccurredAt());
                    playerRepo.save(p);
                }
            }

            TransactionModel tm = TransactionModelMapper.fromRecord(record);
            tm.save(txRepo);
        });
    }

    @Override
    public void close() throws Exception { /* DataSource/Repo cleanup not required here */ }
}
