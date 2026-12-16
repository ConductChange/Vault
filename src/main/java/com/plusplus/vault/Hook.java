package com.plusplus.vault;

import com.plusplus.api.Config;
import com.plusplus.api.PlusPlusApi;
import com.plusplus.vault.api.VaultApi;
import com.plusplus.vault.ledger.Ledger;
import com.plusplus.vault.ledger.Storage;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

final class Hook implements Listener {

    private final VaultPlugin plugin;
    private final Logger logger;
    private final Config config;
    private final Ledger ledger = new Ledger();
    private final Storage storage;
    private final Bank bank;
    private final VaultBridge economy;
    private final BukkitTask flushTask;
    private volatile boolean closed;

    Hook(VaultPlugin plugin) throws IOException {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
        Server server = plugin.getServer();
        PlusPlusApi api = server.getServicesManager().load(PlusPlusApi.class);
        config = api.config(plugin);
        storage = new Storage(ledger, name -> api.file(plugin, name), logger);

        long time = System.nanoTime();
        storage.load();
        logger.info("Loaded balances in " + (System.nanoTime() - time) / 1_000_000 + " ms");

        bank = new Bank(ledger, new Baltop(ledger, task -> server.getScheduler().runTaskAsynchronously(plugin, task)));
        loadCurrencies();
        economy = new VaultBridge(bank, server);
        flushTask = server.getScheduler().runTaskTimer(plugin, storage::flush, 20, 20);
        try {
            start(api, server);
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    private void start(PlusPlusApi api, Server server) {
        server.getScheduler().runTask(plugin, () -> {
            if (!closed && !economyInstalled(server)) {
                commands(api);
            }
        });
        api.bus().on(plugin, "plusplus:reload", String.class, target -> {
            if (!closed && (target.isEmpty() || target.equalsIgnoreCase(plugin.getName()))) {
                loadCurrencies();
            }
        });
        server.getPluginManager().registerEvents(this, plugin);
        for (Player player : server.getOnlinePlayers()) {
            joined(player);
        }
        server.getServicesManager().register(Economy.class, economy, plugin, ServicePriority.Highest);
        server.getServicesManager().register(VaultApi.class, bank, plugin, ServicePriority.Normal);
    }

    private void commands(PlusPlusApi api) {
        Commands commands = new Commands(plugin, bank);
        api.command(plugin, "balance", commands, "bal", "money").setUsage("/balance [player] [currency]");
        api.command(plugin, "pay", commands).setUsage("/pay <player> <amount> [currency]");
        api.command(plugin, "baltop", commands, "balancetop").setUsage("/baltop [currency] [page]");
        Command eco = api.command(plugin, "eco", commands, "economy");
        eco.setUsage("/eco <give|take|set> <player> <amount> [currency]");
        eco.setPermission("vault.eco");
    }

    static boolean economyInstalled(Server server) {
        Plugin economy = server.getPluginManager().getPlugin("Economy");
        return economy != null && economy.getDescription().getAuthors().contains("PlusPlus")
                && !server.getServicesManager().getRegistrations(economy).isEmpty();
    }

    void close() {
        if (closed) {
            return;
        }
        closed = true;
        flushTask.cancel();
        bank.close();
        HandlerList.unregisterAll(this);
        plugin.getServer().getServicesManager().unregister(Economy.class, economy);
        plugin.getServer().getServicesManager().unregister(VaultApi.class, bank);
        storage.close();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        joined(event.getPlayer());
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin().getName().equals("PlusPlus")) {
            close();
            plugin.problem("PlusPlus was disabled, the economy is off");
        }
    }

    private void joined(Player player) {
        if (closed) {
            return;
        }
        UUID id = player.getUniqueId();
        bank.remember(player.getName(), id);
        for (Currency currency : bank.all()) {
            bank.open(id, currency);
        }
    }

    private void loadCurrencies() {
        if (config.keys("currencies").isEmpty()) {
            config.set("default-currency", "money");
            config.set("currencies.money.singular", "Dollar");
            config.set("currencies.money.plural", "Dollars");
            config.set("currencies.money.symbol", "$");
            config.set("currencies.money.decimals", 2);
            config.set("currencies.money.starting-balance", 0);
            config.save();
        }
        List<Currency> currencies = new ArrayList<>();
        Currency main = null;
        String mainName = config.getString("default-currency", "");
        Set<String> seen = new HashSet<>();
        for (String name : config.keys("currencies")) {
            if (!seen.add(name.toLowerCase(Locale.ROOT))) {
                logger.warning("There are two currencies called " + name + ", only the first one is used");
                continue;
            }
            Currency currency = currency(name, "currencies." + name + ".");
            currencies.add(currency);
            if (main == null || name.equalsIgnoreCase(mainName)) {
                main = currency;
            }
        }
        for (String name : ledger.currencies()) {
            if (!seen.contains(name.toLowerCase(Locale.ROOT))) {
                logger.warning(name + " was removed from the config, its balances are kept");
            }
        }
        bank.currencies(currencies, main);
    }

    private Currency currency(String name, String path) {
        int decimals = Math.max(0, Math.min(18, config.getInt(path + "decimals", 2)));
        int id = ledger.id(name);
        if (id < 0) {
            id = ledger.define(name, decimals);
        } else if (ledger.decimals(id) != decimals) {
            rescale(id, name, decimals);
            decimals = ledger.decimals(id);
        }
        BigDecimal start = number(config.getString(path + "starting-balance", "0"));
        if (start == null) {
            logger.warning(path + "starting-balance isn't a valid amount, using 0");
            start = BigDecimal.ZERO;
        }
        return new Currency(id, name, config.getString(path + "singular", name),
                config.getString(path + "plural", name), config.getString(path + "symbol", ""), decimals, start);
    }

    private void rescale(int id, String name, int decimals) {
        int old = ledger.decimals(id);
        BigInteger lost = storage.whenIdle(() -> ledger.rescale(id, decimals));
        if (lost == null) {
            logger.warning("Balances are still saving, run /pp reload Vault again to change the decimals of " + name);
            return;
        }
        logger.warning(name + " now has " + decimals + " decimals instead of " + old);
        if (lost.signum() > 0) {
            logger.warning("That rounded away " + new BigDecimal(lost, old).toPlainString() + " " + name + " in total");
        }
    }

    private static BigDecimal number(String text) {
        try {
            BigDecimal value = new BigDecimal(text);
            return value.signum() >= 0 && Bank.reasonable(value) ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
