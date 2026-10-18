package com.customization.yll.common.web.support;

import cn.hutool.core.convert.Convert;
import com.customization.yll.common.IntegrationLog;
import com.customization.yll.common.util.ModeUtil;
import weaver.conn.RecordSet;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 将接口调用结果写入建模表。
 * <p>表不存在、查询失败或插入失败时仅记录集成日志，不影响接口调用。</p>
 */
final class ApiCallLogWriter {
    private static final String TABLE_NAME = "uf_dev_api_logs";
    private static final int TEXT_LIMIT = 4000;
    private static final int FAILED = 0;
    private static final int SUCCEEDED = 1;

    private final IntegrationLog log = new IntegrationLog(ApiCallLogWriter.class);
    private final Supplier<RecordSet> recordSetSupplier;

    ApiCallLogWriter(Supplier<RecordSet> recordSetSupplier) {
        this.recordSetSupplier = recordSetSupplier;
    }

    void write(String requestId, String apiDesc, int method, String apiUrl,
               String requestParams, String responseText, Integer status, boolean success) {
        try {
            RecordSet recordSet = recordSetSupplier.get();
            if (!tableExists(recordSet, requestId)) {
                return;
            }
            int modeId = getModeId(recordSet);
            if (modeId < 0) {
                return;
            }
            Map<String, Object> fields = buildFields(requestId, apiDesc, method, apiUrl,
                    requestParams, responseText, status, success);
            if (!ModeUtil.insertToMode(fields, TABLE_NAME, modeId, null, recordSet).isPresent()) {
                log.error("接口调用日志写入建模表失败，requestId={}，apiUrl={}", requestId, apiUrl);
            }
        } catch (Throwable e) {
            log.error("接口调用日志写入建模表异常，requestId={}，apiUrl={}", requestId, apiUrl, e);
        }
    }

    private Map<String, Object> buildFields(String requestId, String apiDesc, int method, String apiUrl,
                                            String requestParams, String responseText, Integer status, boolean success) {
        Map<String, Object> fields = new HashMap<>(10);
        fields.put("request_id", requestId);
        fields.put("api_url", apiUrl);
        fields.put("api_desc", apiDesc);
        fields.put("method", method);
        fields.put("request_params", truncate(requestParams));
        fields.put("return_params", truncate(responseText));
        fields.put("status", status);
        fields.put("success", success ? SUCCEEDED : FAILED);
        return fields;
    }

    private boolean tableExists(RecordSet recordSet, String requestId) {
        if (!recordSet.executeQuery("select 1 from " + TABLE_NAME + " where 1=0")) {
            log.warn("接口日志表不存在或不可访问，跳过建模日志，tableName={}，requestId={}", TABLE_NAME, requestId);
            return false;
        }
        return true;
    }

    /**
     * 获取接口日志建模id。
     *
     * @param recordSet 数据库查询对象
     * @return 建模id，查询不到时返回 0，表不存在或未建建模时返回 -1
     */
    private int getModeId(RecordSet recordSet) {
        String sql = "select b.id from workflow_bill a, modeinfo b "
                + "where a.tablename = ? and b.formid = a.id";
        if (!recordSet.executeQuery(sql, TABLE_NAME)) {
            log.error("查询接口日志建模 ID 失败，tableName={}", TABLE_NAME);
            return -1;
        }
        if (!recordSet.next()) {
            log.error("未找到接口日志建模，tableName={}", TABLE_NAME);
            return -1;
        }
        Integer modeId = Convert.toInt(recordSet.getString("id"));
        if (modeId == null) {
            log.error("接口日志建模 ID 取到的值为空，tableName={}", TABLE_NAME);
            return 0;
        }
        return modeId;
    }

    private String truncate(String text) {
        if (text == null || text.length() <= TEXT_LIMIT) {
            return text;
        }
        int end = TEXT_LIMIT;
        if (Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }

}
