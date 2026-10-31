package com.customization.yll.common.manager;

import cn.hutool.core.util.StrUtil;
import com.customization.yll.common.IntegrationLog;
import com.customization.yll.common.util.CacheUtil;
import weaver.general.Util;
import lombok.AccessLevel;
import lombok.Getter;

import java.util.Optional;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** 管理按OA地址和应用隔离的认证缓存，缓存故障仅影响复用。 */
class EcologyTokenCache {
    /** key：OA 地址和 appId 组成的二元组；value：该目标的注册锁，随类加载器存活。 */
    private static final ConcurrentMap<List<String>, Object> REGISTRATION_LOCKS = new ConcurrentHashMap<>(16);
    private static final int TOKEN_SECONDS = 60 * 10;
    @Getter(AccessLevel.PACKAGE)
    private final Object registrationLock;
    private final IntegrationLog log = new IntegrationLog(EcologyTokenCache.class);
    private final String tokenCacheKey;
    private final String tokenTimeCacheKey;
    private final String secretCacheKey;
    private final String publicKeyCacheKey;

    EcologyTokenCache(String appId, String serverAddress) {
        registrationLock = REGISTRATION_LOCKS.computeIfAbsent(
                Arrays.asList(serverAddress, appId), ignored -> new Object());
        tokenCacheKey = key("DEV_SERVER_TOKEN", serverAddress, appId);
        tokenTimeCacheKey = key("DEV_TOKEN_TIME", serverAddress, appId);
        secretCacheKey = key("DEV_SERVER_SECRET", serverAddress, appId);
        publicKeyCacheKey = key("DEV_SERVER_PUBLIC_KEY", serverAddress, appId);
    }

    /** 返回缓存公钥；未命中或缓存异常时返回空，由认证流程重新注册。 */
    Optional<String> getPublicKey() {
        String publicKey = Util.null2String(read(publicKeyCacheKey));
        return StrUtil.isBlank(publicKey) ? Optional.empty() : Optional.of(publicKey);
    }

    /** 只有公钥、Token和有效期满足复用条件时才返回缓存Token。 */
    Optional<String> getValidToken(boolean refresh, String publicKey) {
        String token = Util.null2String(read(tokenCacheKey));
        if (refresh || StrUtil.isBlank(publicKey) || StrUtil.isBlank(token) || isExpired()) {
            return Optional.empty();
        }
        return Optional.of(token);
    }

    /** 缓存中公钥或密钥缺失时返回空，由调用方执行注册。 */
    Optional<EcologyTokenClient.Registration> getRegistration(String publicKey) {
        String secret = Util.null2String(read(secretCacheKey));
        if (StrUtil.isBlank(publicKey) || StrUtil.isBlank(secret)) {
            return Optional.empty();
        }
        return Optional.of(new EcologyTokenClient.Registration(publicKey, secret));
    }

    /** 缓存Token及申请时间，失败不影响当前认证结果。 */
    void saveToken(String token) {
        write(tokenCacheKey, token, TOKEN_SECONDS);
        write(tokenTimeCacheKey, String.valueOf(System.currentTimeMillis()), TOKEN_SECONDS);
    }

    /** 缓存注册信息，失败不影响当前响应的公钥和密钥。 */
    void saveRegistration(EcologyTokenClient.Registration registration) {
        write(publicKeyCacheKey, registration.getPublicKey(), EcologyTokenManager.SEVEN_DAY_SECOND);
        write(secretCacheKey, registration.getSecret(), EcologyTokenManager.SEVEN_DAY_SECOND);
    }

    /** 保留Redis按缓存存在性判定、本地缓存按申请时间判定的有效期规则。 */
    private boolean isExpired() {
        Object token = read(tokenCacheKey);
        Object tokenTime = read(tokenTimeCacheKey);
        try {
            if (CacheUtil.isRedis()) {
                return token == null;
            }
            if (token == null || tokenTime == null) {
                return true;
            }
            long acquiredTime = Long.parseLong(Util.null2String(tokenTime));
            return System.currentTimeMillis() - acquiredTime > TOKEN_SECONDS * 1000L;
        } catch (Exception e) {
            log.debug("Token 缓存有效期无法判定，重新申请 Token", e);
            return true;
        }
    }

    private Object read(String key) {
        try {
            return CacheUtil.getCache(key);
        } catch (Exception e) {
            log.debug("读取 OA 认证缓存失败，将重新获取认证信息，缓存键：" + key, e);
            return null;
        }
    }

    private void write(String key, Object value, int seconds) {
        try {
            CacheUtil.putCache(key, value, seconds);
        } catch (Exception e) {
            log.debug("写入 OA 认证缓存失败，继续使用本次认证信息，缓存键：" + key, e);
        }
    }

    private String key(String prefix, String address, String appId) {
        return prefix + ":" + address + ":" + appId;
    }
}
