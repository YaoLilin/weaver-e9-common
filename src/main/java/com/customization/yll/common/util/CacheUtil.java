package com.customization.yll.common.util;

import com.cloudstore.api.util.Util_Redis;
import com.cloudstore.dev.api.util.Util_DataCache;
import org.jetbrains.annotations.Nullable;
import weaver.integration.logging.Logger;
import weaver.integration.logging.LoggerFactory;

import java.io.IOException;

/**
 * @author yaolilin
 * @desc 缓存工具, 与标准的工具类相比，此缓存工具会优先使用redis进行缓存，如果没有则使用本地缓存
 *       本地缓存增加过期时间
 * @date 2024/11/26
 **/
public class CacheUtil {
    private static final Logger log = LoggerFactory.getLogger(CacheUtil.class);
    /** {@code com.cloudstore.api.util.Util_Redis} 是否存在于 classpath，类加载时探测一次。 */
    private static final boolean REDIS_CLASS_PRESENT = detectRedisClass();

    private CacheUtil() {

    }

    /**
     * 删除缓存，优先使用redis，如果没有redis则使用本地缓存
     *
     * @param key 缓存key
     */
    public static void deleteCache(String key) {
        if (isRedis()) {
            Util_DataCache.clearValWithRedis(key);
        } else {
            Util_DataCache.clearVal(key);
            Util_DataCache.clearVal(getCacheTimeKey(key));
        }
    }

    /**
     * 存入缓存，优先使用redis，如果没有redis则使用本地缓存。如果是 redis ,缓存对象类必须实现 Serializable 接口，集合类型可以直接存入
     * @param key   缓存key
     * @param value 缓存值
     */
    public static void putCache(String key, Object value) {
        putCache(key, value, null);
    }

    /**
     * 存入缓存，优先使用redis，如果没有redis则使用本地缓存。如果是 redis ,缓存对象类必须实现 Serializable 接口，集合类型可以直接存入
     *
     * @param key     缓存key
     * @param value   缓存值
     * @param seconds 缓存时间，单位为秒
     */
    public static void putCache(String key, Object value, int seconds) {
        putCache(key, value, Integer.valueOf(seconds));
    }

    /**
     * 存入缓存，优先使用redis，如果没有redis则使用本地缓存。如果是 redis ,缓存对象类必须实现 Serializable 接口，集合类型可以直接存入
     *
     * @param key     缓存key
     * @param value   缓存值
     * @param seconds 缓存时间，单位为秒
     */
    private static void putCache(String key, Object value, @Nullable Integer seconds) {
        if (isRedis()) {
            try {
                if (seconds == null) {
                    Util_DataCache.setObjValWithRedis(key, value);
                }else {
                    Util_DataCache.setObjValWithRedis(key, value, seconds);
                }
            } catch (IOException e) {
                log.error("存入缓存失败", e);
                putLocalCache(key, value, seconds);
            }
        } else {
            putLocalCache(key, value, seconds);
        }
    }

    /**
     * 获取缓存，优先使用redis，如果没有redis则使用本地缓存
     *
     * @param key 缓存key
     * @return 缓存值
     */
    @Nullable
    public static Object getCache(String key) {
        if (isRedis()) {
            return Util_DataCache.getObjValWithRedis(key);
        }
        Object cacheValue = Util_DataCache.getObjVal(key);
        Object cacheTime = Util_DataCache.getObjVal(getCacheTimeKey(key));
        if (cacheTime == null) {
            return cacheValue;
        }
        // 获取之前存储的缓存到期时间
        long cacheExpireTime = Long.parseLong(cacheTime.toString());
        if (System.currentTimeMillis() > cacheExpireTime) {
            return null;
        }
        return cacheValue;
    }

    /**
     * 获取缓存，如果缓存不存在则返回默认值，如果没有redis则使用本地缓存
     *
     * @param key           缓存key
     * @param notExistValue 缓存不存在时的默认值
     * @return 缓存值
     */
    public static Object getCache(String key, Object notExistValue) {
        Object value = getCache(key);
        return value == null ? notExistValue : value;
    }

    public static boolean exist(String key) {
        return isRedis() ? Util_DataCache.containsKeyWithRedis(key) : Util_DataCache.containsKey(key);
    }

    /**
     * 判断是否使用redis
     *
     * <p>部分客户环境未部署 {@code com.cloudstore.api.util.Util_Redis}（该类随 classbean.jar
     * 分发，客户版本可能过低）。此时对该类的任何字节码级引用都会在解析时抛
     * {@link NoClassDefFoundError} —— 它属于 Error 而不是 Exception，普通的
     * {@code catch (Exception)} 捕获不到，会直接把调用方打挂。因此这里先探测类是否存在，
     * 不存在就直接返回 false、不再触碰该类。</p>
     *
     * @return 是否使用redis
     */
    public static boolean isRedis() {
        if (!REDIS_CLASS_PRESENT) {
            return false;
        }
        try {
            return Util_Redis.getInstance() != null;
        } catch (Throwable t) {
            // 类在但取不到实例（例如该类的静态初始化失败），同样退回本地缓存
            log.debug("获取 Redis 实例失败（" + t.getClass().getName() + "），改用本地缓存");
            return false;
        }
    }

    /**
     * 获取本地缓存的剩余有效时间
     *
     * <p>返回值语义：</p>
     * <ul>
     *     <li><b>&gt; 0</b>：剩余秒数（向下取整）</li>
     *     <li><b>0</b>：已过期，或剩余不足 1 秒</li>
     *     <li><b>-1</b>：未找到过期时间（缓存不存在，或存入时未指定过期时间）</li>
     * </ul>
     *
     * <p>注意：本地缓存把<b>到期时刻</b>以"毫秒时间戳"存入 {@code key + "_cache_time"}
     * （见 {@link #putLocalCache(String, Object, Integer)}），该数值远大于
     * {@link Integer#MAX_VALUE}，解析时<b>必须用 {@code long}</b> ——
     * 早期实现用 {@code Integer.parseInt} 会必然抛 {@link NumberFormatException}。</p>
     *
     * <p>仅当 {@link #isRedis()} 为 false（走本地缓存）时该值才有意义；
     * Redis 分支不写入该过期时间，会返回 -1。</p>
     *
     * @param key 缓存key
     * @return 剩余秒数，语义见上
     */
    public static int getLocalCacheExpire(String key) {
        Object value = Util_DataCache.getObjVal(getCacheTimeKey(key));
        if (value == null) {
            return -1;
        }
        long expireTime;
        try {
            expireTime = Long.parseLong(value.toString());
        } catch (NumberFormatException e) {
            log.warn("本地缓存的过期时间格式非法，key=" + key + "，值=" + value);
            return -1;
        }
        long remainMillis = expireTime - System.currentTimeMillis();
        if (remainMillis <= 0) {
            return 0;
        }
        return (int) (remainMillis / 1000L);
    }

    /**
     * 探测 {@code com.cloudstore.api.util.Util_Redis} 是否存在于 classpath。
     *
     * <p>用 {@code Class.forName(name, false, loader)} —— 第二个参数为 false 表示只加载不初始化，
     * 不会触发该类的静态初始化。任何 Throwable（含 {@link NoClassDefFoundError}、
     * {@link LinkageError}）都视为"不存在"。类加载器取本类自己的加载器，与
     * {@link #isRedis()} 里解析 {@code Util_Redis} 用的加载器一致。</p>
     *
     * @return 类存在返回 true，否则返回 false
     */
    private static boolean detectRedisClass() {
        try {
            Class.forName("com.cloudstore.api.util.Util_Redis", false, CacheUtil.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            log.warn("未检测到 com.cloudstore.api.util.Util_Redis（" + t.getClass().getName()
                    + "），缓存将使用本地实现");
            return false;
        }
    }

    private static void putLocalCache(String key, Object value, @Nullable Integer seconds) {
        Util_DataCache.setObjVal(key, value);
        if (seconds != null) {
            long expireTime = System.currentTimeMillis() + seconds * 1000L;
            Util_DataCache.setObjVal(getCacheTimeKey(key), expireTime + "");
        }
    }

    private static String getCacheTimeKey(String key) {
        return key + "_cache_time";
    }
}
