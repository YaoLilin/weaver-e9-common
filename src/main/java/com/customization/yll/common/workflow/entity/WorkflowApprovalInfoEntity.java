package com.customization.yll.common.workflow.entity;

import com.customization.yll.common.workflow.constants.WorkflowLogType;
import lombok.Data;
import lombok.ToString;

/**
 * 流程审批信息
 * @author yaolilin
 */
@ToString
@Data
public class WorkflowApprovalInfoEntity {
    private Integer logId;
    private Integer operator;
    private Integer nodeId;
    private String operateDate;
    private String operateTime;
    private String remark;
    private Integer destNodeId;
    /**
     * 流程日志操作类型，对应 workflow_requestlog.logtype。
     */
    private WorkflowLogType logType;
}
