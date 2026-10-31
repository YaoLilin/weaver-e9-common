package com.customization.yll.common.manager;

import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import cn.hutool.crypto.asymmetric.RSA;
import com.customization.yll.common.IntegrationLog;
import com.customization.yll.common.web.exception.ApiCallException;
import com.customization.yll.common.web.exception.ApiResultFailedException;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** 编排OA认证、缓存复用与请求头生成，当前认证结果不依赖共享缓存。 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class EcologyTokenAuthenticator {
    private final IntegrationLog log = new IntegrationLog(EcologyTokenAuthenticator.class);
    private final String appId;
    private final EcologyTokenClient client;
    private final EcologyTokenCache cache;

    /** 获取认证信息，并使用同次认证的公钥加密业务用户ID。 */
    Map<String, String> getHeader(String userId, boolean refresh, EcologyTokenClient.Credentials credentials) {
        Authentication authentication = authenticate(refresh, credentials);
        if (StrUtil.isBlank(authentication.token)) {
            String message = "组装 OA 认证请求头失败，未取得 Token";
            log.error(message);
            throw new ApiCallException(message);
        }
        if (StrUtil.isBlank(authentication.publicKey)) {
            String message = "组装 OA 认证请求头失败，本次认证未取得公钥，停止加密用户 ID";
            log.error(message);
            throw new IllegalStateException(message);
        }
        // key：业务接口请求头名称；value：对应的认证信息。
        Map<String, String> header = new HashMap<>(3);
        header.put("appid", appId);
        header.put("token", authentication.token);
        RSA rsa = new RSA(null, authentication.publicKey);
        header.put("userid", rsa.encryptBase64(userId, CharsetUtil.CHARSET_UTF_8, KeyType.PublicKey));
        return header;
    }

    /** 使用目标系统缓存的公钥进行认证，未命中时重新注册。 */
    Authentication authenticate(boolean refresh, EcologyTokenClient.Credentials credentials) {
        return authenticate(refresh, cache.getPublicKey().orElse(""), credentials);
    }

    /** 使用指定公钥进行认证，保持公开指定公钥方法的语义。 */
    Authentication authenticate(boolean refresh, String publicKey, EcologyTokenClient.Credentials credentials) {
        Optional<String> cachedToken = cache.getValidToken(refresh, publicKey);
        if (cachedToken.isPresent()) {
            return new Authentication(cachedToken.get(), publicKey);
        }
        EcologyTokenClient.Registration registration = cache.getRegistration(publicKey)
                .orElseGet(() -> register(publicKey, credentials));
        try {
            String token = client.applyToken(registration);
            cache.saveToken(token);
            return new Authentication(token, registration.getPublicKey());
        } catch (ApiCallException | ApiResultFailedException e) {
            log.error("获取token失败", e);
            throw e;
        }
    }

    /** 按 OA 地址和 appId 串行注册；进入锁后复查，复用其它调用刚写入的注册信息。 */
    private EcologyTokenClient.Registration register(String publicKey, EcologyTokenClient.Credentials credentials) {
        synchronized (cache.getRegistrationLock()) {
            String currentKey = StrUtil.isBlank(publicKey) ? cache.getPublicKey().orElse("") : publicKey;
            Optional<EcologyTokenClient.Registration> cached = cache.getRegistration(currentKey);
            if (cached.isPresent()) {
                return cached.get();
            }
            try {
                EcologyTokenClient.Registration registration = client.register(credentials);
                cache.saveRegistration(registration);
                return registration;
            } catch (ApiCallException | ApiResultFailedException e) {
                log.error("注册许可证失败", e);
                throw e;
            }
        }
    }

    /** 单次调用持有配套Token与公钥，不保存到管理器实例状态。 */
    @Getter(AccessLevel.PACKAGE)
    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    static final class Authentication {
        private final String token;
        private final String publicKey;
    }
}
