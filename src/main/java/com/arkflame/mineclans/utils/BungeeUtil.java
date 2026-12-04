package com.arkflame.mineclans.utils;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.function.Consumer;

public final class BungeeUtil implements PluginMessageListener {

    /** A GetServer request with no reply after this long hands its caller a null server name. */
    static final long REPLY_TIMEOUT_MILLIS = 20_000L;

    private final JavaPlugin plugin;
    /** Keyed by player: a GetServer reply is delivered for the player it was sent to. */
    private final PendingServerReplies replies = new PendingServerReplies(REPLY_TIMEOUT_MILLIS);
    private ScheduledTaskHandle cleanupTask;

    public BungeeUtil(JavaPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, "BungeeCord");
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, "BungeeCord", this);

        // Start a cleanup task that runs every 20 seconds
        startCleanupTask();
    }

    /**
     * Sends the player to the specified server.
     *
     * @param player     The player to send.
     * @param serverName The name of the target server.
     */
    public void sendPlayerToServer(Player player, String serverName) {
        try (ByteArrayOutputStream byteStream = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteStream)) {

            out.writeUTF("Connect");
            out.writeUTF(serverName);

            player.sendPluginMessage(plugin, "BungeeCord", byteStream.toByteArray());
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * Requests the server the player is currently connected to.
     *
     * @param player   The player to get the server information for.
     * @param callback The callback function to handle the server name (or null if unavailable).
     */
    public void getCurrentServer(Player player, Consumer<String> callback) {
        final byte[] request;
        try (ByteArrayOutputStream byteStream = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteStream)) {

            out.writeUTF("GetServer");
            request = byteStream.toByteArray();
        } catch (IOException e) {
            e.printStackTrace();
            callback.accept(null);
            return;
        }
        // Register before sending: the reply may be dispatched on another thread (Folia) as soon as it is sent.
        replies.ask(player.getUniqueId(), callback, System.currentTimeMillis());
        player.sendPluginMessage(plugin, "BungeeCord", request);
    }

    /**
     * Thread: Bukkit calls this for the player the request was sent to (main thread on Paper; the player's thread on
     * Folia). It only takes the callback and hands it to the async pool, so no region or main-thread state is touched
     * here. The callback itself only starts a database-lane hop, so it is safe from the async pool.
     */
    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!channel.equals("BungeeCord")) return;

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String subChannel = in.readUTF();

            if (subChannel.equals("GetServer")) {
                String serverName = in.readUTF();

                Consumer<String> callback = replies.answer(player.getUniqueId());
                if (callback != null) {
                    MineClans.runAsync(() -> callback.accept(serverName));
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * Starts the cleanup task every 20 seconds. A request with no reply in {@link #REPLY_TIMEOUT_MILLIS} is answered
     * with a null server name on the async pool, so the caller (set-home) still runs instead of silently dropping.
     */
    private void startCleanupTask() {
        if (MineClans.scheduler() == null) {
            return;
        }
        cleanupTask = MineClans.scheduler().runTaskTimer(() -> {
            for (Consumer<String> expired : replies.expire(System.currentTimeMillis())) {
                MineClans.runAsync(() -> expired.accept(null));
            }
        }, 20L, 20 * 20L); // 20 seconds in ticks
    }

    /**
     * Shuts down the BungeeUtil, cancelling the cleanup task.
     */
    public void shutdown() {
        if (cleanupTask != null) {
            cleanupTask.cancel();
            cleanupTask = null;
        }
    }
}
