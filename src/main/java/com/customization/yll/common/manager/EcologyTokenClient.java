package com.customization.yll.common.manager;

import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import cn.hutool.crypto.asymmetric.RSA;
import cn.hutool.http.HttpException;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.JSONObject;
import com.customization.yll.common.IntegrationLog;
import com.customization.yll.common.util.EcologyPasswordUtil;
import com.customization.yll.common.web.exception.ApiCallException;
import com.customization.yll.common.web.exception.ApiResultFailedException;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.LinkedHashMap;

/** 封装OA许可证注册、Token申请及其响应校验，不依赖缓存。 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class EcologyTokenClient {
    private final IntegrationLog log;
    private final String appId;
    private final String serverAddress;

    EcologyTokenClient(String appId, String serverAddress) {
        this(new IntegrationLog(EcologyTokenClient.class), appId, serverAddress);
    }

    /** 注册许可证；只有旧版密码认证才发送loginid和DES密文。 */
    Registration register(Credentials credentials) {
        log.info("开始注册 OA 许可证，OA：{}，appId：{}", serverAddress, appId);
        log.debug("注册请求参数：appid={}，cpk=[已脱敏]，loginid={}，pwd=[已脱敏]",
                appId, credentials == null ? "[未使用密码认证]" : credentials.loginId);
        String publicKey = new RSA().getPublicKeyBase64();
        String result;
        try (HttpResponse response = createRegisterRequest(publicKey, credentials).execute()) {
            result = response.body();
        } catch (Exception e) {
            throw new ApiCallException(context("许可证注册失败"), e);
        }
        JSONObject json = parseResponse(result, "许可证注册失败", "errmsg");
        String spk = json.getString("spk");
        String secret = json.getString("secrit");
        if (StrUtil.isBlank(spk) || StrUtil.isBlank(secret)) {
            throw new ApiResultFailedException(context("许可证注册失败，OA 返回的 spk 或 secrit 为空"));
        }
        log.info("OA 许可证注册成功，OA：{}，appId：{}", serverAddress, appId);
        return new Registration(spk, secret);
    }

    /** 用注册响应公钥加密密钥并申请Token，接口失败或返回Token为空时抛异常。 */
    String applyToken(Registration registration) {
        log.info("开始申请 OA Token，OA：{}，appId：{}", serverAddress, appId);
        log.debug("申请 Token 请求参数：appid={}，secret=[已脱敏]，time={}", appId, 60 * 30);
        RSA rsa = new RSA(null, registration.publicKey);
        String secret = rsa.encryptBase64(registration.secret, CharsetUtil.CHARSET_UTF_8, KeyType.PublicKey);
        String result;
        try (HttpResponse response = HttpRequest.post(serverAddress + "/api/ec/dev/auth/applytoken")
                .header("appid", appId).header("secret", secret).header("time", 60 * 30 + "").execute()) {
            result = response.body();
        } catch (HttpException e) {
            throw new ApiCallException(context("获取token失败"), e);
        }
        JSONObject json = parseResponse(result, "获取token失败", "msg");
        String token = json.getString("token");
        if (StrUtil.isBlank(token)) {
            throw new ApiResultFailedException(context("获取 Token 失败，OA 返回的 token 为空"));
        }
        log.info("OA Token 申请成功，OA：{}，appId：{}", serverAddress, appId);
        return token;
    }

    private HttpRequest createRegisterRequest(String publicKey, Credentials credentials) {
        HttpRequest request = HttpRequest.post(serverAddress + "/api/ec/dev/auth/regist")
                .header("appid", appId).header("cpk", publicKey).timeout(10000);
        if (credentials != null) {
            request.header("loginid", credentials.loginId).header("pwd", credentials.encryptedPassword);
        }
        return request;
    }

    private JSONObject parseResponse(String result, String failureMessage, String messageField) {
        if (StrUtil.isBlank(result)) {
            throw new ApiCallException(context(failureMessage + "，返回结果为空"));
        }
        JSONObject json;
        Integer code;
        try {
            json = JSON.parseObject(result);
            code = json == null ? null : json.getInteger("code");
        } catch (JSONException | IllegalArgumentException e) {
            throw new ApiCallException(context(failureMessage + "，响应解析失败或 code 格式错误"), e);
        }
        if (json == null || code == null) {
            throw new ApiCallException(context(failureMessage + "，响应对象为空或缺少 code"));
        }
        logResponse(json);
        if (code != 0) {
            throw new ApiResultFailedException(context(failureMessage + "，" + json.getString(messageField)));
        }
        return json;
    }

    /** 认证响应只记录脱敏副本，避免把 Token、注册密钥等认证数据写入日志。 */
    private void logResponse(JSONObject response) {
        JSONObject sanitized = new JSONObject(new LinkedHashMap<>(response));
        for (String field : new String[]{"token", "secret", "secrit", "pwd", "spk"}) {
            if (sanitized.containsKey(field)) {
                sanitized.put(field, "[已脱敏]");
            }
        }
        log.debug("OA 认证响应，OA：{}，appId：{}，结果：{}", serverAddress, appId, sanitized.toJSONString());
    }

    private String context(String message) {
        return message + "，OA：" + serverAddress + "，appId：" + appId;
    }

    /** 单次旧版注册凭据，只持有登录名和密文，不保存明文密码。 */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Credentials {
        private final String loginId;
        private final String encryptedPassword;

        static Credentials fromPassword(String loginId, String password) {
            if (StrUtil.isBlank(loginId) || StrUtil.isBlank(password)) {
                throw new IllegalArgumentException("旧版 OA 注册账号和密码不能为空");
            }
            return new Credentials(loginId, EcologyPasswordUtil.encrypt(password));
        }
    }

    /** 配套的OA公钥和注册密钥，不持有客户端状态。 */
    @Getter(AccessLevel.PACKAGE)
    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    static final class Registration {
        private final String publicKey;
        private final String secret;
    }
}
