package carpet.logging;

import carpet.CarpetServer;
import carpet.CarpetSettings;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Supplier;

public class Logger {
    // The set of subscribed and online players.
    private final Map<String, String> subscribedOnlinePlayers;

    // The set of subscribed and offline players.
    private final Map<String, String> subscribedOfflinePlayers;

    // The logName of this log. Gets prepended to logged messages.
    private final String logName;

    private final String default_option;

    private final String[] options;

    private final Field acceleratorField;

    private final boolean strictOptions;

    static Logger stardardLogger(String logName, String def, String[] options) {
        return stardardLogger(logName, def, options, false);
    }

    static Logger stardardLogger(String logName, String def, String[] options, boolean strictOptions) {
        try {
            return new Logger(LoggerRegistry.class.getField("__" + logName), logName, def, options, strictOptions);
        } catch (NoSuchFieldException e) {
            throw new RuntimeException("Failed to create logger " + logName);
        }
    }

    public Logger(Field acceleratorField, String logName, String def, String[] options, boolean strictOptions) {
        this.subscribedOnlinePlayers = new HashMap<>();
        this.subscribedOfflinePlayers = new HashMap<>();
        this.acceleratorField = acceleratorField;
        this.logName = logName;
        this.default_option = def;
        this.options = options == null ? new String[0] : options;
        this.strictOptions = strictOptions;
        if (acceleratorField == null)
            CarpetSettings.LOG.error("[CM] Logger " + this.getLogName() + " is missing a specified accelerator");
    }

    public String getDefault() {
        return this.default_option;
    }

    public String[] getOptions() {
        return this.options;
    }

    public String getLogName() {
        return this.logName;
    }

    /**
     * Subscribes the player with the given logName to the logger.
     */
    public void addPlayer(String playerName, String option) {
        if (this.playerFromName(playerName) != null) {
            this.subscribedOnlinePlayers.put(playerName, option);
        } else {
            this.subscribedOfflinePlayers.put(playerName, option);
        }
        LoggerRegistry.setAccess(this);
    }

    /**
     * Unsubscribes the player with the given logName from the logger.
     */
    public void removePlayer(String playerName) {
        this.subscribedOnlinePlayers.remove(playerName);
        this.subscribedOfflinePlayers.remove(playerName);
        LoggerRegistry.setAccess(this);
    }

    /**
     * Returns true if there are any online subscribers for this log.
     */
    public boolean hasOnlineSubscribers() {
        return this.subscribedOnlinePlayers.size() > 0;
    }

    public void serverStopped() {
        this.subscribedOnlinePlayers.clear();
        this.subscribedOfflinePlayers.clear();
    }

    public Field getField() {
        return this.acceleratorField;
    }

    /**
     * serves messages to players fetching them from the promise
     * will repeat invocation for players that share the same option
     */
    @FunctionalInterface
    public interface lMessage {
        Component[] get(String playerOption, Player player);
    }

    public void log(lMessage messagePromise) {
        for (Map.Entry<String, String> en : this.subscribedOnlinePlayers.entrySet()) {
            ServerPlayer player = this.playerFromName(en.getKey());
            if (player != null) {
                Component[] messages = messagePromise.get(en.getValue(), player);
                if (messages != null)
                    this.sendPlayerMessage(player, messages);
            }
        }
    }

    /**
     * guarantees that each message for each option will be evaluated once from the promise
     * and served the same way to all other players subscribed to the same option
     */
    @FunctionalInterface
    public interface lMessageIgnorePlayer {
        Component[] get(String playerOption);
    }

    public void log(lMessageIgnorePlayer messagePromise) {
        Map<String, Component[]> cannedMessages = new HashMap<>();
        for (Map.Entry<String, String> en : this.subscribedOnlinePlayers.entrySet()) {
            ServerPlayer player = this.playerFromName(en.getKey());
            if (player != null) {
                String option = en.getValue();
                if (!cannedMessages.containsKey(option)) {
                    cannedMessages.put(option, messagePromise.get(option));
                }
                Component[] messages = cannedMessages.get(option);
                if (messages != null)
                    this.sendPlayerMessage(player, messages);
            }
        }
    }

    /**
     * guarantees that message is evaluated once, so independent from the player and chosen option
     */
    public void log(Supplier<Component[]> messagePromise) {
        Component[] cannedMessages = null;
        for (Map.Entry<String, String> en : this.subscribedOnlinePlayers.entrySet()) {
            ServerPlayer player = this.playerFromName(en.getKey());
            if (player != null) {
                if (cannedMessages == null) cannedMessages = messagePromise.get();
                this.sendPlayerMessage(player, cannedMessages);
            }
        }
    }

    public void sendPlayerMessage(ServerPlayer player, Component... messages) {
        Arrays.stream(messages).forEach(player::sendSystemMessage);
    }

    /**
     * Gets the {@code PlayerEntity} instance for a player given their UUID. Returns null if they are offline.
     */
    protected ServerPlayer playerFromName(String name) {
        return CarpetServer.minecraft_server.getPlayerList().getPlayerByName(name);
    }

    // ----- Event Handlers ----- //

    public void onPlayerConnect(Player player, boolean firstTime) {
        // If the player was subscribed to the log and offline, move them to the set of online subscribers.
        String playerName = player.getName().getString();
        if (this.subscribedOfflinePlayers.containsKey(playerName)) {
            this.subscribedOnlinePlayers.put(playerName, this.subscribedOfflinePlayers.get(playerName));
            this.subscribedOfflinePlayers.remove(playerName);
        } else if (firstTime) {
            Set<String> loggingOptions = new HashSet<>(Arrays.asList(CarpetSettings.defaultLoggers.split(",")));
            String logName = this.getLogName();
            for (String str : loggingOptions) {
                String[] vars = str.split(" ", 2);
                if (vars[0].equals(logName)) {
                    LoggerRegistry.subscribePlayer(playerName, this.getLogName(), vars.length == 1 ? this.getDefault() : vars[1]);
                    break;
                }
            }
        }
        LoggerRegistry.setAccess(this);
    }

    public void onPlayerDisconnect(Player player) {
        // If the player was subscribed to the log, move them to the set of offline subscribers.
        String playerName = player.getName().getString();
        if (this.subscribedOnlinePlayers.containsKey(playerName)) {
            this.subscribedOfflinePlayers.put(playerName, this.subscribedOnlinePlayers.get(playerName));
            this.subscribedOnlinePlayers.remove(playerName);
        }
        LoggerRegistry.setAccess(this);
    }

    public String getAcceptedOption(String arg) {
        if (Arrays.asList(this.getOptions()).contains(arg)) return arg;
        return null;
    }

    public boolean isOptionValid(String option) {
        if (this.strictOptions) {
            return Arrays.asList(this.getOptions()).contains(option);
        }
        return option != null;
    }
}
