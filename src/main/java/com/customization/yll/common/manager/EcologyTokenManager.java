package com.customization.yll.common.manager;

import cn.hutool.core.util.StrUtil;
import com.customization.yll.common.web.exception.ApiCallException;
import com.customization.yll.common.web.exception.ApiResultFailedException;
import weaver.hrm.User;

import java.util.Map;

/**
 * OA Token认证，可用于获取 OA Token，支持缓存保存 Token，下次调用时通过缓存获取 Token。兼容新版免密码注册及低于KB1906的旧版密码认证。
 * <p>认证流程、HTTP协议与缓存分别委托独立组件。缓存不可用时重新认证，
 * 单次调用直接使用配套的Token与公钥；真正认证失败时抛出异常。</p>
 * <p>OA Token 认证方法可查看此文档：https://e-cloudstore.com/e9/file/TokenAuthenticationSteps.pdf?tdsourcetag=s_pcqq_aiomsg</p>
 */
public class EcologyTokenManager {
    /** OA注册信息缓存有效期，单位为秒。 */
    public static final int SEVEN_DAY_SECOND = 60 * 60 * 24 * 7;
    private final EcologyTokenAuthenticator authenticator;

    /**
     * 创建 Token 管理器；认证方式由调用的获取方法选择。
     * 
     * @param appId         OA 系统发放的许可证
     * @param serverAddress OA 系统地址
     */
    public EcologyTokenManager(String appId, String serverAddress) {
        this.authenticator = new EcologyTokenAuthenticator(appId,
                new EcologyTokenClient(appId, serverAddress), new EcologyTokenCache(appId, serverAddress));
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
        return authenticator.getHeader(userId, isNewToken, null);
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
        return getHeaderWithTokenByPassword(userId, password, false);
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
    public Map<String, String> getHeaderWithTokenByPassword(String userId, String password,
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
        return authenticator.getHeader(userId, isNewToken,
                EcologyTokenClient.Credentials.fromPassword(loginId, password));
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
        return authenticator.authenticate(isNewToken, null).getToken();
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
        return authenticator.authenticate(isNewToken, publicKey, null).getToken();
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
        return authenticator.authenticate(isNewToken,
                EcologyTokenClient.Credentials.fromPassword(loginId, password)).getToken();
    }

}
