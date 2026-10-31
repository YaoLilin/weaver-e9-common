package com.customization.yll.common.workflow.constants;

import com.customization.yll.common.exception.EnumNotPresentException;

/**
 * @author yaolilin
 * @desc 系统字段
 * @date 2024/9/2
 **/
public enum SystemParam {
    /** 流程标题。 */
    TITLE(0),
    /** 流程紧急程度。 */
    URGENT_LEVEL(1),
    /** 流程创建日期。 */
    CREAT_DATE(2),
    /** 流程最后操作日期，即流程归档日期。 */
    ARCHIVE_DATE(3),
    /** 流程创建日期和时间。 */
    CREATE_DATE_TIME(4),
    /** 流程最后操作日期和时间，即流程归档日期和时间。 */
    ARCHIVE_DATE_TIME(5),
    /** 流程创建人。 */
    CREATOR(6),
    /** 流程创建人所属部门。 */
    CREATE_DEPARTMENT(7),
    /** 流程创建年份。 */
    CREATE_YEAR(8),
    /** 流程归档年份。 */
    ARCHIVE_YEAR(9),
    /** 当前年份。 */
    CURRENT_YEAR(10),
    /** 流程请求 ID。 */
    REQUEST_ID(11);
    private final int value;

    SystemParam(Integer value) {
        this.value = value;
    }

    public static SystemParam of(Integer value) {
        for (SystemParam systemParam : values()) {
            if (systemParam.value == value) {
                return systemParam;
            }
        }
        throw new EnumNotPresentException("enum not found ,value:" + value);
    }
}
