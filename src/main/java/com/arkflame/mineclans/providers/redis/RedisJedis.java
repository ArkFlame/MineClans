package com.arkflame.mineclans.providers.redis;

import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import java.net.URI;
import java.util.logging.Level;
import java.util.logging.Logger;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

/**
 * The only MineClans class that uses the Jedis client. {@link RedisProvider} creates it only when redis.enabled is
 * true, so the Jedis types are never loaded on a server that runs without Redis.
 */
final class RedisJedis {
    private final FactionManager factionManager;
    private final FactionPlayerManager factionPlayerManager;
    private final ConfigWrapper config;
    private final Logger logger;
    private final String channelName;
    private final String instanceId;
    private volatile JedisPool jedisPool;
    /** True from a publish failure until the next publish succeeds; keeps one outage to one warning. */
    private volatile boolean publishFailing;
    private Jedis subscription;
    private boolean stopping;

    RedisJedis(FactionManager factionManager, FactionPlayerManager factionPlayerManager, ConfigWrapper config,
            Logger logger, String channelName, String instanceId) {
        this.factionManager = factionManager;
        this.factionPlayerManager = factionPlayerManager;
        this.config = config;
        this.logger = logger;
        this.channelName = channelName;
        this.instanceId = instanceId;
    }

    synchronized boolean isStopping() {
        return stopping;
    }

    /** First reconnect delay after a failure, and the delay a connection that was up resets to. */
    static final long MIN_RECONNECT_MILLIS = 1000L;
    /** Longest wait between reconnect attempts while Redis stays down. */
    static final long MAX_RECONNECT_MILLIS = 30000L;

    /**
     * Next reconnect delay: the first is {@link #MIN_RECONNECT_MILLIS}, then the delay doubles up to
     * {@link #MAX_RECONNECT_MILLIS}. A previous value of zero or less starts the schedule again.
     */
    static long nextReconnectDelay(long previousMillis) {
        if (previousMillis < MIN_RECONNECT_MILLIS) {
            return MIN_RECONNECT_MILLIS;
        }
        if (previousMillis >= MAX_RECONNECT_MILLIS / 2) {
            return MAX_RECONNECT_MILLIS;
        }
        return previousMillis * 2;
    }

    /**
     * Runs on the subscriber thread until {@link #stop()}. A failure waits with capped exponential backoff, and the
     * severe log is written once per outage; a connection that was up resets the backoff.
     */
    void runSubscriptionLoop() {
        long delay = 0L;
        boolean reported = false;
        while (!isStopping()) {
            boolean connected = false;
            try {
                initializeRedis();
                try (Jedis sub = jedisPool.getResource()) {
                    synchronized (this) {
                        if (stopping) {
                            return;
                        }
                        subscription = sub;
                    }
                    connected = true;
                    reported = false;
                    try {
                        sub.subscribe(new FactionMessageSub(factionManager, factionPlayerManager, channelName,
                                instanceId, logger), channelName);
                    } finally {
                        synchronized (this) {
                            subscription = null;
                        }
                    }
                }
            } catch (Exception e) {
                if (!isStopping()) {
                    if (!reported) {
                        reported = true;
                        logger.log(Level.SEVERE, "Cannot connect to Redis. Please check your configuration files.", e);
                    } else {
                        logger.log(Level.FINE, "Redis is still unreachable; retrying with a longer delay.", e);
                    }
                }
            }
            delay = connected ? nextReconnectDelay(0L) : nextReconnectDelay(delay);
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * Publishes one update. Dropped without error while the pool has not been created yet. A failure is logged as a
     * warning once per outage; later failures in the same outage are logged at fine.
     */
    void publish(String message) {
        JedisPool pool = jedisPool;
        if (pool == null) {
            return;
        }
        try (Jedis pub = pool.getResource()) {
            pub.publish(channelName, message);
            publishFailing = false;
        } catch (Exception ex) {
            if (!publishFailing) {
                publishFailing = true;
                logger.log(Level.WARNING, "Could not publish a MineClans Redis update.", ex);
            } else {
                logger.log(Level.FINE, "Could not publish a MineClans Redis update.", ex);
            }
        }
    }

    /** Marks the subscription as stopped and disconnects a live one. */
    synchronized void stop() {
        stopping = true;
        if (subscription != null) {
            try {
                subscription.getClient().disconnect();
            } catch (RuntimeException ex) {
                logger.log(Level.WARNING, "Could not close the MineClans Redis subscription.", ex);
            }
        }
    }

    /** Closes the connection pool. Safe to call when no pool was ever created. */
    void close() {
        JedisPool pool = jedisPool;
        if (pool != null) {
            pool.close();
        }
    }

    private void initializeRedis() {
        if (jedisPool == null) {
            JedisPoolConfig poolConfig = new JedisPoolConfig();
            poolConfig.setMaxTotal(2);
            poolConfig.setMaxIdle(2);

            String host = config.getString("redis.host");
            int port = config.getInt("redis.port");
            boolean ssl = config.getBoolean("redis.ssl", false);
            String scheme = ssl ? "rediss" : "redis";

            String user = "";
            String password = "";
            if (config.getBoolean("redis.auth.enabled")) {
                user = config.getString("redis.auth.username", "");
                password = config.getString("redis.auth.password", "");
            }

            String uriStr;
            if (user.isEmpty()) {
                uriStr = scheme + "://" + host + ":" + port;
            } else {
                uriStr = scheme + "://" + user + ":" + password + "@" + host + ":" + port;
            }
            URI uri = URI.create(uriStr);

            jedisPool = new JedisPool(poolConfig, uri, 2000, 2000);
        }
    }
}
