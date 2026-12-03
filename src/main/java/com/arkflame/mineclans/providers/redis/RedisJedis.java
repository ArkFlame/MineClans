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

    /** Runs on the subscriber thread until {@link #stop()}. Reconnects one second after a failure. */
    void runSubscriptionLoop() {
        while (!isStopping()) {
            try {
                initializeRedis();
                try (Jedis sub = jedisPool.getResource()) {
                    synchronized (this) {
                        if (stopping) {
                            return;
                        }
                        subscription = sub;
                    }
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
                    logger.log(Level.SEVERE, "Cannot connect to Redis. Please check your configuration files.", e);
                }
            }
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** Publishes one update. Dropped without error while the pool has not been created yet. */
    void publish(String message) {
        JedisPool pool = jedisPool;
        if (pool == null) {
            return;
        }
        try (Jedis pub = pool.getResource()) {
            pub.publish(channelName, message);
        } catch (Exception ex) {
            logger.log(Level.WARNING, "Could not publish a MineClans Redis update.", ex);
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
