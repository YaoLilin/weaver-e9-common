package com.customization.yll.common.manager;

import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import cn.hutool.crypto.asymmetric.RSA;
import cn.hutool.http.HttpException;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.customization.yll.common.util.CacheUtil;
import com.customization.yll.common.util.EcologyPasswordUtil;
import com.customization.yll.common.IntegrationLog;
import com.customization.yll.common.web.exception.ApiCallException;
import com.customization.yll.common.web.exception.ApiResultFailedException;
import org.apache.commons.lang.StringUtils;
import weaver.general.Util;
import weaver.hrm.User;

import java.util.HashMap;
import java.util.Map;

/**
 * @author yaolilin
 * @desc 获取 ecology token，token 可用于访问需要进行认证的接口。<br>
 *       获取到的 token 会进行缓存，下次获取时会从缓存中获取token，token 缓存时间为
 *       {@link #TEN_MINUTES}。调用注册接口返回的公钥和密钥（secret）
 *       也会进行缓存，缓存时间为 {@link #SEVEN_DAY_SECOND}，当调用获取 token 接口时，会从缓存中获取公钥和密钥。
 * @date 2024/7/5
 */
public class EcologyTokenManager {
    private static final String TOKEN_CACHE_KEY_PREFIX = "DEV_SERVER_TOKEN";
    private static final String TOKEN_TIME_KEY_PREFIX = "DEV_TOKEN_TIME";
    private static final int TEN_MINUTES = 60 * 10;
    public static final int SEVEN_DAY_SECOND = 60 * 60 * 24 * 7;
    private static final String SECRET_CACHE_KEY_PREFIX = "DEV_SERVER_SECRET";
    private static final String PUBLIC_KEY_CACHE_KEY_PREFIX = "DEV_SERVER_PUBLIC_KEY";
    private static final String CACHE_KEY_SEPARATOR = ":";
    private final IntegrationLog log = new IntegrationLog(this.getClass());
    private final String appId;
    private final String serverAddress;
    private final String tokenCacheKey;
    private final String tokenTimeCacheKey;
    private final String secretCacheKey;
    private final String publicKeyCacheKey;

    /**
     * 创建 Token 管理器；认证方式由调用的获取方法选择。
     * 
     * @param appId         OA 系统发放的许可证
     * @param serverAddress OA 系统地址
     */
    public EcologyTokenManager(String appId, String serverAddress) {
        this.appId = appId;
        this.serverAddress = serverAddress;
        this.tokenCacheKey = buildCacheKey(TOKEN_CACHE_KEY_PREFIX);
        this.tokenTimeCacheKey = buildCacheKey(TOKEN_TIME_KEY_PREFIX);
        this.secretCacheKey = buildCacheKey(SECRET_CACHE_KEY_PREFIX);
        this.publicKeyCacheKey = buildCacheKey(PUBLIC_KEY_CACHE_KEY_PREFIX);
    }

    /**
     * 获取新版 OA 认证请求头，适用于 KB1906 及以上版本。
     * <p>
     * 低于 KB1906 的旧系统不要使用此方法，请使用
     * {@link #getHeaderWithTokenByPassword(String, String, String)}。
     * </p>
     * 
     * @param userId 业务接口使用的 OA 数字用户 ID
     * @return 请求头
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public Map<String, String> getHeaderWithToken(String userId) {
        return getHeaderWithToken(userId, false);
    }

    /**
     * 获取新版 OA 认证请求头，适用于 KB1906 及以上版本。
     * <p>
     * 低于 KB1906 的旧系统不要使用此方法，请使用
     * {@link #getHeaderWithTokenByPassword(String, String, String, boolean)}。
     * </p>
     * 
     * @param userId     业务接口使用的 OA 数字用户 ID
     * @param isNewToken 是否强制重新申请 Token
     * @return 请求头
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public Map<String, String> getHeaderWithToken(String userId, boolean isNewToken) {
        return buildTokenHeader(userId, getToken(isNewToken));
    }

    /**
     * 获取低于 KB1906 的旧系统认证请求头，内部加密注册密码。
     * 
     * @param userId   业务接口使用的 OA 数字用户 ID，不是登录名
     * @param password loginId 对应的 OA 明文登录密码
     * @return 请求头
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public Map<String, String> getHeaderWithTokenByPassword(String userId, String password) {
       
        return getHeaderWithTokenByPassword(userId,password, false);
    }

    /**
     * 获取低于 KB1906 的旧系统认证请求头，可强制重新申请 Token。
     * 
     * @param userId     业务接口使用的 OA 数字用户 ID，不是登录名
     * @param password   loginId 对应的 OA 明文登录密码
     * @param isNewToken 是否强制重新申请 Token
     * @return 请求头
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public Map<String, String> getHeaderWithTokenByPassword(String userId,  String password,
            boolean isNewToken) {
        User user = new User(Integer.parseInt(userId));
        String loginId = user.getLoginid();
        if (StrUtil.isBlank(loginId)) {
            throw new IllegalArgumentException("用户ID对应的登录名为空");
        }
        return getHeaderWithTokenByPassword(userId, loginId, password, isNewToken);
    }

    /**
     * 使用显式配置的 OA 登录账号和密码获取低于 KB1906 的旧系统认证头。
     * @param userId 业务接口使用的 OA 数字用户 ID
     * @param loginId 注册许可证使用的 OA 登录名
     * @param password 该账号的明文密码，内部按官方 DES 算法加密
     * @return 认证头
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public Map<String, String> getHeaderWithTokenByPassword(String userId, String loginId, String password) {
        return getHeaderWithTokenByPassword(userId, loginId, password, false);
    }

    /**
     * 使用显式账号密码获取低于 KB1906 的旧系统认证头，可强制重新申请 Token。
     * @param userId 业务接口使用的 OA 数字用户 ID
     * @param loginId 注册许可证使用的 OA 登录名
     * @param password 该账号的明文密码，内部按官方 DES 算法加密
     * @param isNewToken 是否强制重新申请 Token
     * @return 认证头
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public Map<String, String> getHeaderWithTokenByPassword(String userId, String loginId, String password,
                                                          boolean isNewToken) {
        return buildTokenHeader(userId, getTokenByPassword(loginId, password, isNewToken));
    }

    /**
     * 获取新版 OA Token，适用于 KB1906 及以上版本。
     * <p>
     * 低于 KB1906 的旧系统不要使用此方法，请使用 {@link #getTokenByPassword(String, String)}。
     * </p>
     * 
     * @return Token
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public String getToken() {
        return getToken(false);
    }

    /**
     * 获取新版 OA Token，适用于 KB1906 及以上版本。
     * <p>
     * 低于 KB1906 的旧系统不要使用此方法，请使用
     * {@link #getTokenByPassword(String, String, boolean)}。
     * </p>
     * 
     * @param isNewToken 是否强制重新申请 Token
     * @return Token
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public String getToken(boolean isNewToken) {
        String publicKey = Util.null2String(CacheUtil.getCache(publicKeyCacheKey));
        return getToken(isNewToken, publicKey);
    }

    /**
     * 使用指定公钥获取新版 OA Token，适用于 KB1906 及以上版本。
     * <p>
     * 低于 KB1906 的旧系统不要使用此方法，请使用
     * {@link #getTokenByPassword(String, String, boolean)}。
     * </p>
     * 
     * @param isNewToken 是否强制重新申请 Token
     * @param publicKey  注册返回的 OA 公钥，为空时先注册
     * @return Token
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public String getToken(boolean isNewToken, String publicKey) {
        return getTokenWithCredentials(isNewToken, publicKey, null);
    }

    /**
     * 获取低于 KB1906 的旧系统 Token，注册时按文档 DES 算法加密密码。
     * 
     * @param loginId  旧版许可证注册使用的 OA 登录名
     * @param password loginId 对应的 OA 明文登录密码
     * @return Token
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public String getTokenByPassword(String loginId, String password) {
        return getTokenByPassword(loginId, password, false);
    }

    /**
     * 获取低于 KB1906 的旧系统 Token，可强制重新申请 Token。
     * <p>
     * 账号及密码必须非空；凭据仅用于本次调用，不写入管理器实例或认证缓存。
     * </p>
     * 
     * @param loginId    旧版许可证注册使用的 OA 登录名
     * @param password   loginId 对应的 OA 明文登录密码
     * @param isNewToken 是否强制重新申请 Token，已有注册公钥和密钥仍可复用
     * @return Token
     * @throws ApiCallException 认证调用失败或认证信息缺失
     * @throws ApiResultFailedException OA 返回认证失败或缺少必需认证数据
     */
    public String getTokenByPassword(String loginId, String password, boolean isNewToken) {
        if (StrUtil.isBlank(loginId) || StrUtil.isBlank(password)) {
            throw new IllegalArgumentException("旧版 OA 注册账号和密码不能为空");
        }
        RegistrationCredentials credentials = new RegistrationCredentials(loginId,
                EcologyPasswordUtil.encrypt(password));
        String publicKey = Util.null2String(CacheUtil.getCache(publicKeyCacheKey));
        return getTokenWithCredentials(isNewToken, publicKey, credentials);
    }

    /** 组装业务认证头；Token 或缓存公钥为空时抛出异常，不执行用户 ID 加密。 */
    private Map<String, String> buildTokenHeader(String userId, String token) {
        if (StrUtil.isBlank(token)) {
            String message = "组装 OA 认证请求头失败，未取得 Token";
            log.error(message);
            throw new ApiCallException(message);
        }
        String publicKey = Util.null2String(CacheUtil.getCache(publicKeyCacheKey));
        if (StrUtil.isBlank(publicKey)) {
            String message = "组装 OA 认证请求头失败，缓存中未取得公钥，停止加密用户 ID，公钥缓存键：" + publicKeyCacheKey;
            log.error(message);
            throw new IllegalStateException(message);
        }
        // key：业务接口请求头名称；value：对应的认证信息。
        Map<String, String> header = new HashMap<>(3);
        header.put("appid", appId);
        header.put("token", token);
        header.put("userid", encryptUserid(userId, publicKey));
        return header;
    }

    /** 共用 Token 缓存及申请流程，旧版凭据只沿本次调用链传递。 */
    private String getTokenWithCredentials(boolean isNewToken, String publicKey, RegistrationCredentials credentials) {
        String cachedToken = Util.null2String(CacheUtil.getCache(tokenCacheKey));
        log.info("缓存中的token是否存在：" + StrUtil.isNotBlank(cachedToken));
        if (StrUtil.isNotBlank(cachedToken) && StrUtil.isNotBlank(publicKey) && !isTokenOverDue() && !isNewToken) {
            log.info("获取缓存中的token");
            return cachedToken;
        }
        log.info("获取新的token");
        String secret = Util.null2String(CacheUtil.getCache(secretCacheKey));
        String encryptSecret = getEncryptSecret(publicKey, secret, credentials);
        try {
            String token = fetchToken(encryptSecret);
            CacheUtil.putCache(tokenCacheKey, token, TEN_MINUTES);
            CacheUtil.putCache(tokenTimeCacheKey, System.currentTimeMillis() + "", TEN_MINUTES);
            return token;
        } catch (ApiCallException | ApiResultFailedException e) {
            log.error("获取token失败", e);
            throw e;
        }
    }

    private String getEncryptSecret(String publicKey, String secret, RegistrationCredentials credentials) {
        // 如果为空,说明还未进行注册,调用注册接口进行注册认证与数据更新
        if (secret.isEmpty() || StrUtil.isEmpty(publicKey)) {
            log.info("密钥或公钥为空，进行注册");
            try {
                PublicKeyAndSecret registerResult = register(serverAddress, credentials);
                secret = registerResult.secret;
                publicKey = registerResult.publicKey;
                log.info("已获取 secret 和 spk");
            } catch (ApiCallException | ApiResultFailedException e) {
                log.error("注册许可证失败", e);
                throw e;
            }
        }
        // 公钥加密
        RSA rsa = new RSA(null, publicKey);
        // 对秘钥进行加密传输，防止篡改数据
        return rsa.encryptBase64(secret, CharsetUtil.CHARSET_UTF_8, KeyType.PublicKey);
    }

    /**
     * 判断token是否过期
     * 
     * @return 如果过期返回true
     */
    private boolean isTokenOverDue() {
        Object tokenCache = CacheUtil.getCache(tokenCacheKey);
        Object tokenTimeCache = CacheUtil.getCache(tokenTimeCacheKey);
        log.info("tokenTimeCache:" + Util.null2String(tokenTimeCache));
        boolean isRedis = CacheUtil.isRedis();
        log.info("是否为redis:" + isRedis);
        if (isRedis) {
            return tokenCache == null;
        }
        if (tokenCache == null || tokenTimeCache == null) {
            log.info("token缓存不存在或token时间缓存不存在");
            return true;
        }
        long tokenTime = Long.parseLong(Util.null2String(tokenTimeCache));
        long currentTime = System.currentTimeMillis();
        boolean isOverDue = currentTime - tokenTime > TEN_MINUTES * 1000;
        log.info("token是否超时：" + isOverDue);
        return isOverDue;
    }

    /**
     * 调用ecology注册接口,根据appid进行注册,将返回服务端公钥和Secret信息
     */
    private PublicKeyAndSecret register(String address, RegistrationCredentials credentials) {
        synchronized (EcologyTokenManager.class) {
            // 获取当前系统RSA加密的公钥
            RSA rsa = new RSA();
            String publicKey = rsa.getPublicKeyBase64();

            String result;
            try (HttpResponse response = createRegisterRequest(address, publicKey, credentials).execute()) {
                result = response.body();
            } catch (Exception e) {
                throw new ApiCallException("许可证注册失败", e);
            }
            verifyRegisterResult(result);
            JSONObject resultJson = JSON.parseObject(result);
            // ECOLOGY返回的系统公钥
            String spk = resultJson.getString("spk");
            // ECOLOGY返回的系统密钥
            String secret = resultJson.getString("secrit");
            if (StrUtil.isBlank(spk) || StrUtil.isBlank(secret)) {
                throw new ApiResultFailedException("许可证注册失败，OA 返回的 spk 或 secrit 为空");
            }
            CacheUtil.putCache(publicKeyCacheKey, StrUtil.nullToEmpty(spk),
                    SEVEN_DAY_SECOND);
            CacheUtil.putCache(secretCacheKey, StrUtil.nullToEmpty(secret),
                    SEVEN_DAY_SECOND);
            PublicKeyAndSecret publicKeyAndSecret = new PublicKeyAndSecret();
            publicKeyAndSecret.publicKey = spk;
            publicKeyAndSecret.secret = secret;
            return publicKeyAndSecret;
        }
    }

    /** 构建注册请求；只有显式提供旧版账号密码时才附加 loginid 和 DES 密文 pwd。 */
    private HttpRequest createRegisterRequest(String address, String publicKey, RegistrationCredentials credentials) {
        HttpRequest request = HttpRequest.post(address + "/api/ec/dev/auth/regist")
                .header("appid", appId).header("cpk", publicKey).timeout(10000);
        if (credentials != null) {
            request.header("loginid", credentials.loginId).header("pwd", credentials.encryptedPassword);
        }
        return request;
    }

    private String encryptUserid(String userId, String publicKey) {
        // 封装请求头参数
        RSA rsa = new RSA(null, publicKey);
        // 对用户信息进行加密传输,暂仅支持传输OA用户ID
        return rsa.encryptBase64(userId, CharsetUtil.CHARSET_UTF_8, KeyType.PublicKey);
    }

    private String fetchToken(String encryptSecret) {
        String result;
        // 调用ECOLOGY系统接口进行注册
        try (HttpResponse response = HttpRequest.post(serverAddress + "/api/ec/dev/auth/applytoken")
                .header("appid", appId)
                .header("secret", encryptSecret)
                .header("time", 60 * 30 + "")
                .execute()) {
            result = response.body();
        } catch (HttpException e) {
            throw new ApiCallException("获取token失败", e);
        }
        verifyTokenResult(result);
        JSONObject resultJson = JSON.parseObject(result);
        String token = resultJson.getString("token");
        if (StrUtil.isBlank(token)) {
            throw new ApiResultFailedException("获取 Token 失败，OA 返回的 token 为空");
        }
        return token;
    }

    /**
     * 创建指定目标系统的缓存键。<br>
     * 不同的目标系统会持有各自的 Token、密钥及公钥，避免跨系统复用认证信息。
     *
     * @param cacheKeyPrefix 缓存键前缀
     * @return 由缓存键前缀、目标系统地址和应用标识组成的缓存键
     */
    private String buildCacheKey(String cacheKeyPrefix) {
        return cacheKeyPrefix + CACHE_KEY_SEPARATOR + serverAddress + CACHE_KEY_SEPARATOR + appId;
    }

    private void verifyTokenResult(String result) {
        if (StringUtils.isEmpty(result)) {
            throw new ApiCallException("获取token失败,返回结果为空");
        }
        JSONObject resultJson = JSON.parseObject(result);
        if (resultJson.getInteger("code") != 0) {
            throw new ApiResultFailedException("获取token失败，" + resultJson.getString("msg"));
        }
    }

    private void verifyRegisterResult(String result) {
        if (StringUtils.isEmpty(result)) {
            throw new ApiCallException("许可证注册失败,返回结果为空");
        }
        JSONObject resultJson = JSON.parseObject(result);
        if (resultJson.getInteger("code") != 0) {
            throw new ApiResultFailedException("许可证注册失败，" + resultJson.getString("errmsg"));
        }
    }

    /** 单次旧版注册所需的登录名及密文，不保存明文密码。 */
    private static final class RegistrationCredentials {
        private final String loginId;
        private final String encryptedPassword;

        private RegistrationCredentials(String loginId, String encryptedPassword) {
            this.loginId = loginId;
            this.encryptedPassword = encryptedPassword;
        }
    }

    private static class PublicKeyAndSecret {
        private String publicKey;
        private String secret;
    }
}
