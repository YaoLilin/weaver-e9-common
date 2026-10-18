package com.customization.yll.common.web.support;

import com.alibaba.fastjson.JSON;
import cn.hutool.core.util.StrUtil;
import com.customization.yll.common.IntegrationLog;
import com.customization.yll.common.web.util.ApiCallManager;
import okhttp3.Response;
import weaver.conn.RecordSet;

import java.io.IOException;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 包装 {@link ApiCallManager}，在接口调用后写入接口请求日志建模表。
 * <p>建模写入失败只记录集成日志，不改变接口调用结果。</p>
 */
public class LoggedApiCallManager {
    private static final int RESPONSE_PEEK_BYTES = 16000;
    private static final int GET_METHOD = 0;
    private static final int POST_METHOD = 1;

    private final IntegrationLog log = new IntegrationLog(LoggedApiCallManager.class);
    private final ApiCallManager apiCallManager;
    private final ApiCallLogWriter logWriter;
    /**
     * 创建接口调用日志包装类。
     */
    public LoggedApiCallManager() {
        this(new ApiCallManager(), RecordSet::new);
    }

    /**
     * 使用指定超时时间创建接口调用日志包装类。
     *
     * @param timeoutSeconds 超时时间，单位秒
     */
    public LoggedApiCallManager(int timeoutSeconds) {
        this(new ApiCallManager(timeoutSeconds), RecordSet::new);
    }

    LoggedApiCallManager(ApiCallManager apiCallManager, Supplier<RecordSet> recordSetSupplier) {
        this.apiCallManager = apiCallManager;
        this.logWriter = new ApiCallLogWriter(recordSetSupplier);
    }

    /**
     * 发送无附加参数的 GET 请求并记录调用结果。返回的响应由调用方关闭。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @return 原始响应
     * @throws IOException 接口调用失败
     */
    public Response get(String requestId, String apiUrl) throws IOException {
        return get(requestId, apiUrl, null, null, null);
    }

    /**
     * 发送 GET 请求并记录调用结果。返回的响应由调用方关闭。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @param params 查询参数
     * @param headers 请求头
     * @return 原始响应
     * @throws IOException 接口调用失败
     */
    public Response get(String requestId, String apiUrl, Map<String, String> params,
                        Map<String, String> headers) throws IOException {
        return get(requestId, apiUrl, params, headers, null);
    }

    /**
     * 发送 GET 请求并记录调用结果。返回的响应由调用方关闭。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @param params 查询参数
     * @param headers 请求头
     * @param apiDesc 可选的接口描述
     * @return 原始响应
     * @throws IOException 接口调用失败
     */
    public Response get(String requestId, String apiUrl, Map<String, String> params,
                        Map<String, String> headers, String apiDesc) throws IOException {
        requireRequestId(requestId);
        String requestParams = params == null ? "" : JSON.toJSONString(params);
        log.debug("接口 GET 请求，requestId={}，apiUrl={}，params={}", requestId, apiUrl, requestParams);
        try {
            Response response = apiCallManager.get(apiUrl, params, headers);
            recordResponse(requestId, apiDesc, GET_METHOD, apiUrl, requestParams, response);
            return response;
        } catch (IOException e) {
            recordFailure(requestId, apiDesc, GET_METHOD, apiUrl, requestParams, e);
            throw e;
        }
    }

    /**
     * 发送 POST 请求并记录调用结果。返回的响应由调用方关闭。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @param body 请求体
     * @return 原始响应
     * @throws IOException 接口调用失败
     */
    public Response post(String requestId, String apiUrl, String body) throws IOException {
        return post(requestId, apiUrl, body, null, null);
    }

    /**
     * 发送 POST 请求并记录调用结果。返回的响应由调用方关闭。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @param body 请求体
     * @param headers 请求头
     * @return 原始响应
     * @throws IOException 接口调用失败
     */
    public Response post(String requestId, String apiUrl, String body,
                         Map<String, String> headers) throws IOException {
        return post(requestId, apiUrl, body, headers, null);
    }

    /**
     * 发送 POST 请求并记录调用结果。返回的响应由调用方关闭。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @param body 请求体
     * @param headers 请求头
     * @param apiDesc 可选的接口描述
     * @return 原始响应
     * @throws IOException 接口调用失败
     */
    public Response post(String requestId, String apiUrl, String body,
                         Map<String, String> headers, String apiDesc) throws IOException {
        requireRequestId(requestId);
        log.debug("接口 POST 请求，requestId={}，apiUrl={}，params={}", requestId, apiUrl, body);
        try {
            Response response = apiCallManager.post(apiUrl, body, headers);
            recordResponse(requestId, apiDesc, POST_METHOD, apiUrl, body, response);
            return response;
        } catch (IOException e) {
            recordFailure(requestId, apiDesc, POST_METHOD, apiUrl, body, e);
            throw e;
        }
    }

    /**
     * 发送 GET 请求并返回响应内容。发生 IO 异常时返回空字符串。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @return 响应内容
     */
    public String getResult(String requestId, String apiUrl) {
        return getResult(requestId, apiUrl, null, null, null);
    }

    /**
     * 发送 GET 请求并返回响应内容。发生 IO 异常时返回空字符串。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @param params 查询参数
     * @param headers 请求头
     * @param apiDesc 可选的接口描述
     * @return 响应内容
     */
    public String getResult(String requestId, String apiUrl, Map<String, String> params,
                            Map<String, String> headers, String apiDesc) {
        try (Response response = get(requestId, apiUrl, params, headers, apiDesc)) {
            return ApiCallManager.getBodyContent(response);
        } catch (IOException e) {
            log.error("读取 GET 接口返回内容失败，requestId={}，apiUrl={}", requestId, apiUrl, e);
            return "";
        }
    }

    /**
     * 发送 POST 请求并返回响应内容。发生 IO 异常时返回空字符串。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @param body 请求体
     * @return 响应内容
     */
    public String postResult(String requestId, String apiUrl, String body) {
        return postResult(requestId, apiUrl, body, null, null);
    }

    /**
     * 发送 POST 请求并返回响应内容。发生 IO 异常时返回空字符串。
     *
     * @param requestId 必填的请求标识
     * @param apiUrl 接口地址
     * @param body 请求体
     * @param headers 请求头
     * @param apiDesc 可选的接口描述
     * @return 响应内容
     */
    public String postResult(String requestId, String apiUrl, String body,
                             Map<String, String> headers, String apiDesc) {
        try (Response response = post(requestId, apiUrl, body, headers, apiDesc)) {
            return ApiCallManager.getBodyContent(response);
        } catch (IOException e) {
            log.error("读取 POST 接口返回内容失败，requestId={}，apiUrl={}", requestId, apiUrl, e);
            return "";
        }
    }

    private void recordResponse(String requestId, String apiDesc, int method, String apiUrl,
                                String requestParams, Response response) {
        String responseText;
        try {
            responseText = response.peekBody(RESPONSE_PEEK_BYTES).string();
        } catch (IOException e) {
            log.error("读取接口响应日志失败，requestId={}，apiUrl={}", requestId, apiUrl, e);
            responseText = "读取响应内容失败：" + e.getMessage();
        }
        boolean success = response.isSuccessful();
        log.debug("接口响应，requestId={}，apiUrl={}，status={}，body={}",
                requestId, apiUrl, response.code(), responseText);
        log.info("接口调用完成，requestId={}，apiUrl={}，status={}，success={}",
                requestId, apiUrl, response.code(), success);
        logWriter.write(requestId, apiDesc, method, apiUrl, requestParams, responseText, response.code(), success);
    }

    private void recordFailure(String requestId, String apiDesc, int method, String apiUrl,
                               String requestParams, IOException cause) {
        log.error("接口调用失败，requestId={}，apiUrl={}", requestId, apiUrl, cause);
        logWriter.write(requestId, apiDesc, method, apiUrl, requestParams, cause.toString(), null, false);
    }

    private void requireRequestId(String requestId) {
        if (StrUtil.isBlank(requestId)) {
            throw new IllegalArgumentException("requestId 不能为空");
        }
    }
}
