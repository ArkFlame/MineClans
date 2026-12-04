package com.arkflame.mineclans.services;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

import org.bukkit.configuration.file.YamlConfiguration;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.utils.ColorUtil;

/**
 * Optional Discord-compatible webhook notifier. Requests are queued and sent by
 * a dedicated single thread, so a slow or unavailable endpoint never blocks the
 * server and the configured rate limit is always respected.
 */
public final class WebhookService {
    public static final String FEATURE = "webhook";

    private static final class Payload {
        final String body;

        Payload(String body) {
            this.body = body;
        }
    }

    private final MineClans plugin;
    private final ConcurrentLinkedQueue<Payload> queue = new ConcurrentLinkedQueue<>();
    private final AtomicLong lastSent = new AtomicLong(0L);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean enabled;
    private volatile String url = "";
    private volatile String username = "MineClans";
    private volatile String avatarUrl = "";
    private volatile long rateLimitMillis = 2000L;
    private volatile int queueLimit = 64;
    private volatile int timeoutSeconds = 5;
    private volatile boolean create = true;
    private volatile boolean disband = true;
    private volatile boolean war = true;
    private volatile ScheduledExecutorService sender;

    public WebhookService(MineClans plugin) {
        this.plugin = plugin;
        reload();
    }

    public synchronized void reload() {
        YamlConfiguration config = new YamlConfiguration();
        java.io.File file = new java.io.File(plugin.getDataFolder(), "webhook.yml");
        if (file.exists()) {
            try {
                config.load(file);
            } catch (Exception exception) {
                plugin.getLogger().log(Level.WARNING, "Could not read webhook.yml", exception);
            }
        }
        enabled = config.getBoolean("enabled", false) && !config.getString("url", "").trim().isEmpty();
        url = config.getString("url", "").trim();
        username = config.getString("username", "MineClans");
        avatarUrl = config.getString("avatar-url", "");
        rateLimitMillis = Math.max(0, config.getLong("rate-limit-seconds", 2)) * 1000L;
        queueLimit = Math.max(1, config.getInt("queue-limit", 64));
        timeoutSeconds = Math.max(1, config.getInt("timeout-seconds", 5));
        create = config.getBoolean("events.create", true);
        disband = config.getBoolean("events.disband", true);
        war = config.getBoolean("events.war", true);
        if (enabled) {
            ensureStarted();
        } else {
            stopSender();
        }
    }

    private synchronized void ensureStarted() {
        if (sender == null || sender.isShutdown()) {
            sender = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "MineClans-Webhook");
                thread.setDaemon(true);
                return thread;
            });
            sender.scheduleWithFixedDelay(this::drain, 0L, 500L, TimeUnit.MILLISECONDS);
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void clanCreated(String faction, String actor) {
        if (enabled && create) {
            enqueue("Clan created", faction, actor, 0x00CC66);
        }
    }

    public void clanDisbanded(String faction, String actor) {
        if (enabled && disband) {
            enqueue("Clan disbanded", faction, actor, 0xCC3333);
        }
    }

    public void clanWar(String faction, String other, String actor) {
        if (enabled && war) {
            enqueue("Clan war declared", faction + " vs " + other, actor, 0xCC9900);
        }
    }

    private void enqueue(String title, String description, String actor, int color) {
        if (queue.size() >= queueLimit) {
            return;
        }
        String text = ColorUtil.strip(description) + (actor == null ? "" : " by " + ColorUtil.strip(actor));
        if (text.length() > 2000) {
            text = text.substring(0, 2000);
        }
        String body = "{\"allowed_mentions\":{\"parse\":[]},\"username\":" + quote(username)
                + (avatarUrl == null || avatarUrl.trim().isEmpty() ? "" : ",\"avatar_url\":" + quote(avatarUrl))
                + ",\"embeds\":[{\"title\":" + quote(title)
                + ",\"description\":" + quote(text)
                + ",\"color\":" + color + "}]}";
        queue.add(new Payload(body));
        ensureStarted();
    }

    /** JSON string literal for a clan or player name in a webhook body. Package-private for tests. */
    static String quote(String value) {
        if (value == null) {
            return "\"\"";
        }
        StringBuilder builder = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            switch (character) {
                case '"': builder.append("\\\""); break;
                case '\\': builder.append("\\\\"); break;
                case '\n': builder.append("\\n"); break;
                case '\r': builder.append("\\r"); break;
                case '\t': builder.append("\\t"); break;
                default:
                    if (character < 0x20) {
                        builder.append(String.format("\\u%04x", (int) character));
                    } else {
                        builder.append(character);
                    }
            }
        }
        return builder.append('"').toString();
    }

    private void drain() {
        if (!enabled || url.isEmpty() || !running.compareAndSet(false, true)) {
            return;
        }
        try {
            long now = System.currentTimeMillis();
            if (now - lastSent.get() < rateLimitMillis) {
                return;
            }
            Payload payload = queue.poll();
            if (payload == null) {
                return;
            }
            int status = post(payload.body);
            if (status == 429) {
                // Honour a coarse backoff without parsing vendor headers.
                lastSent.set(System.currentTimeMillis() + rateLimitMillis);
            } else {
                lastSent.set(now);
                if (status >= 400) {
                    plugin.getLogger().warning("MineClans webhook returned HTTP " + status);
                }
            }
        } catch (Exception exception) {
            plugin.getLogger().log(Level.FINE, "MineClans webhook delivery failed", exception);
        } finally {
            running.set(false);
        }
    }

    /** Blocking POST executed on the dedicated sender thread only. */
    private int post(String body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(timeoutSeconds * 1000);
            connection.setReadTimeout(timeoutSeconds * 1000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("User-Agent", "MineClans");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
            }
            return connection.getResponseCode();
        } finally {
            connection.disconnect();
        }
    }

    public void shutdown() {
        stopSender();
        queue.clear();
    }

    /** Stops the 500 ms drain timer so a disabled webhook costs nothing. */
    private synchronized void stopSender() {
        ScheduledExecutorService executor = sender;
        sender = null;
        if (executor != null) {
            executor.shutdownNow();
        }
    }
}
