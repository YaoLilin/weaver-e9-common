package com.customization.yll.common.bean;

import com.customization.yll.common.doc.constants.DocStatus;
import lombok.Data;

/**
 * @author 姚礼林
 * @desc 知识文档信息
 * @date 2026/9/4
 **/
@Data
public class DocInfo {
    /** 文档状态。 */
    private DocStatus docStatus;
    /** 文档 ID，对应 docdetail.id。 */
    private Integer id;
    /** 文档目录 ID，对应 docdetail.seccategory。 */
    private Integer secCategory;
    /** 文档主题。 */
    private String docSubject;
    /** 文档创建者的人力资源 ID。 */
    private Integer docCreatorId;
    /** 文档创建日期，格式为 yyyy-MM-dd。 */
    private String docCreateDate;
    /** 文档创建时间，格式为 HH:mm:ss。 */
    private String docCreateTime;
    /** 文档最后修改日期，格式为 yyyy-MM-dd。 */
    private String docLastModDate;
    /** 文档最后修改时间，格式为 HH:mm:ss。 */
    private String docLastModTime;
    /** 文档浏览量。 */
    private Integer sumReadCount;
}
