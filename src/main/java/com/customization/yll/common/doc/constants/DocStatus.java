package com.customization.yll.common.doc.constants;

import lombok.Getter;

/**
 * 知识文档状态，对应 docdetail.docstatus。
 *
 * @author yaolilin
 */
@Getter
public enum DocStatus {
    /** 草稿。 */
    DRAFT(0, "草稿"),
    /** 生效或正常，未经过审批或归档后重新打开。 */
    NORMAL_WITHOUT_APPROVAL(1, "生效/正常（不需要审批，归档重新打开）"),
    /** 生效或正常，经过审批或发布。 */
    NORMAL_AFTER_APPROVAL(2, "生效/正常（审批后、发布后）"),
    /** 审批中。 */
    APPROVING(3, "审批中"),
    /** 审批退回后的草稿。 */
    RETURNED(4, "退回（草稿）"),
    /** 已归档。 */
    ARCHIVED(5, "归档"),
    /** 待发布。 */
    PENDING_PUBLISH(6, "待发布"),
    /** 已失效。 */
    INVALID(7, "失效"),
    /** 已作废。 */
    VOIDED(8, "作废"),
    /** 流程草稿。 */
    WORKFLOW_DRAFT(9, "流程草稿");

    private final int value;
    private final String description;

    DocStatus(int value, String description) {
        this.value = value;
        this.description = description;
    }

    /**
     * 根据数据库状态值获取枚举。
     *
     * @param value docdetail.docstatus 的值
     * @return 对应文档状态
     * @throws IllegalArgumentException 状态值未在泛微 E9 文档状态定义中时抛出
     */
    public static DocStatus fromValue(int value) {
        for (DocStatus docStatus : values()) {
            if (docStatus.value == value) {
                return docStatus;
            }
        }
        throw new IllegalArgumentException("未知的文档状态值：" + value);
    }
}
