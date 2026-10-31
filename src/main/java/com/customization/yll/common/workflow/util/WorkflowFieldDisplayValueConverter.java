package com.customization.yll.common.workflow.util;

import cn.hutool.core.util.StrUtil;
import com.customization.yll.common.exception.SqlExecuteException;
import com.customization.yll.common.util.HrmInfoUtil;
import com.customization.yll.common.util.WorkflowUtil;
import com.customization.yll.common.workflow.constants.GetWorkflowFieldDataWay;
import weaver.conn.RecordSet;
import org.apache.commons.lang.StringUtils;

import java.util.ArrayList;
import java.util.List;

/** 将流程字段存储的选项、人力、部门及分部 ID 转换为对应显示值，保持多值顺序。 */
public final class WorkflowFieldDisplayValueConverter {
    private WorkflowFieldDisplayValueConverter() {
    }

    /**
     * 根据指定取值方式转换流程字段，不保存流程上下文。
     *
     * @param value                   数据库字段值，多值使用逗号分隔
     * @param fieldId                 流程字段 ID，供选择框显示值查询使用
     * @param getWorkflowFieldDataWay 显示值取值方式
     * @param recordSet               调用方提供的数据库查询对象
     * @return 字段显示值，空字段返回空字符串
     */
    public static String convert(String value, int fieldId, GetWorkflowFieldDataWay getWorkflowFieldDataWay,
            RecordSet recordSet) {
        switch (getWorkflowFieldDataWay) {
            case SELECTOR_TEXT:
                return getSelectorText(value, fieldId, recordSet);
            case HRM_TEXT:
                return getHrmText(value, recordSet);
            case DEPARTMENT_TEXT:
                return getDepartmentText(value, recordSet);
            case SUB_COMPANY_TEXT:
                return getSubCompanyName(value, recordSet);
            default:
                throw new IllegalArgumentException("未找到对应的字段取值方式，取值方式：" + getWorkflowFieldDataWay);
        }
    }

    private static String getSelectorText(String value, int fieldId, RecordSet recordSet) {
        if (StrUtil.isEmpty(value)) {
            return "";
        }
        if (!value.contains(",")) {
            return WorkflowUtil.getSelectItemShowName(fieldId, Integer.parseInt(value), recordSet);
        }
        List<String> names = new ArrayList<>();
        for (String v : value.split(",")) {
            names.add(WorkflowUtil.getSelectItemShowName(fieldId, Integer.parseInt(v), recordSet));
        }
        return StringUtils.join(names, ",");
    }

    private static String getHrmText(String value, RecordSet recordSet) {
        if (StrUtil.isEmpty(value)) {
            return "";
        }
        if (!value.contains(",")) {
            return HrmInfoUtil.getLastName(Integer.valueOf(value), recordSet);
        }
        List<String> names = new ArrayList<>();
        for (String v : value.split(",")) {
            names.add(HrmInfoUtil.getLastName(Integer.valueOf(v), recordSet));
        }
        return StringUtils.join(names, ",");
    }

    private static String getDepartmentText(String value, RecordSet recordSet) {
        if (StrUtil.isEmpty(value)) {
            return "";
        }
        if (!value.contains(",")) {
            return getDepartmentName(value, recordSet);
        }
        List<String> names = new ArrayList<>();
        for (String v : value.split(",")) {
            names.add(getDepartmentName(v, recordSet));
        }
        return StringUtils.join(names, ",");
    }

    private static String getSubCompanyName(String value, RecordSet recordSet) {
        if (StrUtil.isEmpty(value)) {
            return "";
        }
        if (value.contains(",")) {
            List<String> names = new ArrayList<>();
            for (String id : value.split(",")) {
                String subCompanyName = HrmInfoUtil.getSubCompanyName(Integer.parseInt(id), recordSet);
                names.add(subCompanyName);
            }
            return StringUtils.join(names, ",");
        }
        return HrmInfoUtil.getSubCompanyName(Integer.parseInt(value), recordSet);
    }

    private static String getDepartmentName(String value, RecordSet recordSet) {
        String sql = "select departmentname from hrmdepartment where id=?";
        if (!recordSet.executeQuery(sql, value)) {
            throw new SqlExecuteException("查询部门显示名称失败，departmentId:" + value, sql);
        }
        recordSet.next();
        return recordSet.getString("departmentname");
    }
}
