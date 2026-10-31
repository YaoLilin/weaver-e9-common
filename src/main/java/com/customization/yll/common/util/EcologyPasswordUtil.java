package com.customization.yll.common.util;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.CryptoException;
import com.customization.yll.common.IntegrationLog;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.DESKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

/**
 * 按泛微 Token 认证文档加密旧版许可证注册接口的 OA 登录密码。
 * <p>使用文档的默认混淆参数、DES/ECB/PKCS5Padding 和小写十六进制输出。
 * 此算法仅用于旧版注册协议兼容。</p>
 */
public final class EcologyPasswordUtil {
    private static final IntegrationLog LOG = new IntegrationLog(EcologyPasswordUtil.class);
    /**
     * 官方旧版认证协议的默认混淆参数，适用于未修改该参数的 OA。
     * <p>若目标 OA 已自定义此参数，当前实现不适用，需调整为使用与目标 OA 一致的参数。</p>
     */
    private static final String DEFAULT_PASSWORD =
            "95880288201091325707433253118984263478572987735494687588750185795377577721630"
            + "84478873699447306034466200616411960574122434059469100235892702736860872901247123456";
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private EcologyPasswordUtil() {
    }

    /**
     * 将 OA 登录密码加密为旧版注册请求头 {@code pwd} 的值。
     * @param password OA 登录账号的明文密码，使用 UTF-8 编码，不去除首尾空格
     * @return 小写十六进制 DES 密文
     * @throws IllegalArgumentException 密码为空或仅含空白字符
     * @throws CryptoException 加密失败
     */
    public static String encrypt(String password) {
        if (StrUtil.isBlank(password)) {
            throw new IllegalArgumentException("旧版 OA 注册密码不能为空");
        }
        try {
            DESKeySpec key = new DESKeySpec(DEFAULT_PASSWORD.getBytes(StandardCharsets.UTF_8));
            Cipher cipher = Cipher.getInstance("DES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeyFactory.getInstance("DES").generateSecret(key));
            byte[] encrypted = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(encrypted.length * 2);
            for (byte value : encrypted) {
                result.append(HEX[(value & 0xff) >>> 4]).append(HEX[value & 0x0f]);
            }
            return result.toString();
        } catch (GeneralSecurityException e) {
            LOG.error("旧版 OA 注册密码 DES 加密失败", e);
            throw new CryptoException("旧版 OA 注册密码 DES 加密失败", e);
        }
    }
}
