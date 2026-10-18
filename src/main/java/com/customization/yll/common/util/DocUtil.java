package com.customization.yll.common.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import com.api.doc.detail.service.DocAccService;
import com.api.doc.detail.service.DocSaveService;
import com.api.doc.detail.util.DocDownloadCheckUtil;
import com.customization.yll.common.bean.DocInfo;
import com.customization.yll.common.doc.bean.DocFileInfo;
import com.customization.yll.common.doc.constants.DocFileType;
import com.customization.yll.common.doc.constants.DocStatus;
import com.customization.yll.common.exception.SqlExecuteException;
import com.weaver.formmodel.mobile.utils.AttachUtil;
import lombok.experimental.UtilityClass;
import org.apache.commons.lang.StringUtils;
import weaver.conn.RecordSet;
import weaver.file.ImageFileManager;
import weaver.hrm.User;
import weaver.integration.logging.Logger;
import weaver.integration.logging.LoggerFactory;
import weaver.wps.CommonUtil;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * @author yaolilin
 * @desc 处理文档和文件的工具类
 */
@UtilityClass
public class DocUtil {
    public static final int MAIN_BODY_FILE = 1;
    public static final int ATTACHMENT_FILE = 2;
    public static final int ALL_FILE = 2;
    /**
     * 文件读写的缓冲区大小，8KB
     */
    private static final int READ_BUFFER_SIZE = 8192;
    /**
     * 读取文件时预分配缓冲区的上限，1MB，超过此大小的文件由缓冲区自行扩容，避免一次性申请过大内存
     */
    private static final int MAX_READ_BUFFER_SIZE = 1024 * 1024;
    private static final Logger log = LoggerFactory.getLogger(DocUtil.class);

    /**
     * 根据文档 ID 获取文档基础信息。
     *
     * @param docId     文档 ID，对应 docdetail.id
     * @param recordSet 数据库查询对象
     * @return 文档信息；文档不存在时返回 {@link Optional#empty()}
     */
    public static Optional<DocInfo> getDocInfo(int docId, RecordSet recordSet) {
        String sql = "SELECT docstatus,id,seccategory,docsubject,doccreaterid,doccreatedate,doccreatetime,"
                + "doclastmoddate,doclastmodtime,sumreadcount FROM docdetail WHERE id=?";
        if (!recordSet.executeQuery(sql, docId)) {
            throw new SqlExecuteException("根据文档 ID 查询文档信息失败，docId:" + docId, sql);
        }
        if (!recordSet.next()) {
            return Optional.empty();
        }
        DocInfo docInfo = new DocInfo();
        String docStatus = recordSet.getString("docstatus");
        if (StrUtil.isNotBlank(docStatus)) {
            docInfo.setDocStatus(DocStatus.fromValue(Integer.parseInt(docStatus)));
        }
        docInfo.setId(Convert.toInt(recordSet.getString("id")));
        docInfo.setSecCategory(Convert.toInt(recordSet.getString("seccategory")));
        docInfo.setDocSubject(recordSet.getString("docsubject"));
        docInfo.setDocCreatorId(Convert.toInt(recordSet.getString("doccreaterid")));
        docInfo.setDocCreateDate(recordSet.getString("doccreatedate"));
        docInfo.setDocCreateTime(recordSet.getString("doccreatetime"));
        docInfo.setDocLastModDate(recordSet.getString("doclastmoddate"));
        docInfo.setDocLastModTime(recordSet.getString("doclastmodtime"));
        docInfo.setSumReadCount(Convert.toInt(recordSet.getString("sumreadcount"), 0));
        return Optional.of(docInfo);
    }

    /**
     * 获取流程存为文档的实体文件，只会获取到最后流程生成的文件
     *
     * @param requestId 流程请求id
     * @param savePath  文件保存目录的绝对路径
     * @param afterTime 获取指定时间之后的文档，比如获取流程归档时间之后的文档，格式为 yyyy-MM-dd HH:mm:ss
     * @param recordSet recordSet
     * @return 流程存为文档的文件路径集合，如果流程存为文档勾选多个生成文件类型，则返回多个文件路径
     * @throws IOException 获取文件时发生异常
     */
    public static List<DocFileInfo> getWorkflowCreateDoc(int requestId, String savePath, String afterTime,
                                                         RecordSet recordSet) throws IOException {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        List<DocFileInfo> result = new ArrayList<>();
        recordSet.executeQuery("SELECT i.FILEREALPATH,i.IMAGEFILENAME,i.IMAGEFILEID,i.iszip,f.docid,d.doccreatedate,d.doccreatetime  " +
                "from docdetail d,docimagefile f,imagefile i  where FROMWORKFLOW = ? and d.id = f.docid " +
                "and i.imagefileid = f.IMAGEFILEID order by i.IMAGEFILEID desc", requestId);
        int docId = 0;
        while (recordSet.next()) {
            if (!StringUtils.isEmpty(afterTime)) {
                String docCreateTime = recordSet.getString("doccreatedate") + " " + recordSet.getString("doccreatetime");
                LocalDateTime docCreateTimeObj = LocalDateTime.parse(docCreateTime, formatter);
                if (docCreateTimeObj.isBefore(LocalDateTime.parse(afterTime, formatter))) {
                    log.info("没有获取到指定时间之后的文档");
                    break;
                }
            }
            Integer currentRowDocId = Convert.toInt(recordSet.getString("docid"), 0);
            if (docId == 0) {
                docId = currentRowDocId;
            }
            if (docId != currentRowDocId) {
                break;
            }
            int imageFileId = Convert.toInt(recordSet.getString("IMAGEFILEID"), 0);
            String imageFileName = recordSet.getString("IMAGEFILENAME");
            String saveFile = savePath + getSeparator() + imageFileName;
            saveFile = saveImageFile(imageFileId, saveFile);
            DocFileInfo docFileInfo = new DocFileInfo();
            docFileInfo.setDocId(Convert.toInt(recordSet.getString("docid")));
            docFileInfo.setFileName(recordSet.getString("IMAGEFILENAME"));
            docFileInfo.setFileType(DocFileType.ATTACHMENT);
            docFileInfo.setImageFileId(imageFileId);
            docFileInfo.setFilePath(saveFile);
            docFileInfo.setFromZip(false);
            result.add(docFileInfo);
        }
        return result;
    }

    /**
     * 获取流程存为文档的实体文件，只会获取到最后流程生成的文件
     *
     * @param requestId 流程请求id
     * @param savePath  文件保存目录的绝对路径
     * @param recordSet recordSet
     * @return 流程存为文档的文件路径集合，如果流程存为文档勾选多个生成文件类型，则返回多个文件路径
     * @throws IOException 获取文件时发生异常
     */
    public static List<DocFileInfo> getWorkflowCreateDoc(int requestId, String savePath, RecordSet recordSet) throws IOException {
        return getWorkflowCreateDoc(requestId, savePath, "", recordSet);
    }

    /**
     * 获取流程存为文档的文件，只获取流程归档时生成的文件，流程务必设置在归档时生成文档，如果流程没有归档或者流程归档时没有生成文件会返回空集合
     *
     * @param requestId 流程请求id
     * @param savePath  文件保存目录的绝对路径
     * @param recordSet recordSet
     * @return 流程存为文档的文件路径集合，如果流程存为文档勾选多个生成文件类型，则返回多个文件路径
     * @throws IOException 获取文件时发生异常
     */
    public static List<DocFileInfo> getArchiveWorkflowCreateDoc(int requestId, String savePath, RecordSet recordSet) throws IOException {
        String workflowArchiveTime = WorkflowUtil.getWorkflowArchiveTime(requestId, recordSet);
        if (workflowArchiveTime.isEmpty()) {
            log.info("流程没有归档");
            return new ArrayList<>();
        }
        return getWorkflowCreateDoc(requestId, savePath, workflowArchiveTime, recordSet);
    }


    /**
     * 获取文档内的文件
     *
     * @param docId     文档id
     * @param savePath  保存获取到的文件的目录路径
     * @param type      需要获取的文件类型，1为正文，2为附件，3为全部，如果传入其它值则会获取全部文件
     * @param recordSet recordSet
     * @return 获取到的文件路径集合，如果没有获取到文件则返回空集合
     * @throws IOException 获取文件时发生异常
     */
    public static List<String> getDocFiles(int docId, String savePath, int type, RecordSet recordSet) throws IOException {
        List<String> paths = new ArrayList<>();
        String condition = "";
        if (type == MAIN_BODY_FILE) {
            condition = " and f.isextfile!='1'";
        } else if (type == ATTACHMENT_FILE) {
            condition = " and f.isextfile ='1'";
        }
        recordSet.executeQuery("SELECT i.FILEREALPATH,i.IMAGEFILENAME,i.IMAGEFILEID,i.iszip,f.docid,f.isextfile  " +
                "from docimagefile f,imagefile i where f.docid =? and i.imagefileid = f.IMAGEFILEID " + condition, docId);
        while (recordSet.next()) {
            String fileName = recordSet.getString("IMAGEFILENAME");
            String saveFile = savePath + getSeparator() + fileName;
            int imageFileId = Convert.toInt(recordSet.getString("IMAGEFILEID"), 0);
            saveFile = saveImageFile(imageFileId, saveFile);
            paths.add(saveFile);
        }
        return paths;
    }

    /**
     * 获取文档内的文件，包括正文（doc文档）和附件
     *
     * @param docId     文档id
     * @param savePath  保存获取到的文件的目录路径
     * @param recordSet recordSet
     * @return 获取到的文件路径集合，如果没有获取到文件则返回空集合
     * @throws IOException 获取文件时发生异常
     */
    public static List<String> getDocFiles(int docId, String savePath, RecordSet recordSet) throws IOException {
        return getDocFiles(docId, savePath, ALL_FILE, recordSet);
    }

    /**
     * 获取文档的正文文件（必需为doc文档）
     *
     * @param docId     文档id
     * @param savePath  保存获取到的文件的目录路径
     * @param recordSet recordSet
     * @return 获取到的文件路径，如果没有获取到文件则返回空字符串
     * @throws IOException 获取文件时发生异常
     */
    public static String getDocMainBodyFile(int docId, String savePath, RecordSet recordSet) throws IOException {
        List<String> filePaths = getDocFiles(docId, savePath, MAIN_BODY_FILE, recordSet);
        if (filePaths.isEmpty()) {
            return "";
        }
        return filePaths.get(0);
    }

    /**
     * 获取文档的附件文件
     *
     * @param docId     文档id
     * @param savePath  保存获取到的文件的目录路径
     * @param recordSet recordSet
     * @return 获取到的文件路径集合，如果没有获取到文件则返回空集合
     * @throws IOException 获取文件时发生异常
     */
    public static List<String> getDocAttachmentFile(int docId, String savePath, RecordSet recordSet) throws IOException {
        return getDocFiles(docId, savePath, ATTACHMENT_FILE, recordSet);
    }

    /**
     * 获取文档附件的文件路径
     *
     * <p>写出文件使用 java.io（{@link FileOutputStream}）而不是 {@code Files.copy}：
     * {@code Files.*} 走 java.nio、{@link File} 系列走 java.io，两者把路径转成字节时使用的字符集来源不同
     * （java.io 用 JVM 内部平台编码，java.nio 用系统属性 {@code sun.jnu.encoding}）。
     * 附件名通常含中文，若两套编码不一致，会出现「写出的中文名文件，用 java.io 读不到」，
     * 因此本类内所有文件读写统一使用 java.io，保证「写的和读的」是同一套编码。
     * 目标文件已存在时抛出异常，避免覆盖。需要自动处理重名时使用
     * {@link #saveImageFile(int, String)}。</p>
     *
     * @param imageFileId 文件id
     * @param saveFile    文件保存路径
     * @throws IOException 获取文件时发生异常
     */
    public static void getImageFile(int imageFileId, String saveFile) throws IOException {
        try (InputStream inputStream = ImageFileManager.getInputStreamById(imageFileId)) {
            if (inputStream == null) {
                throw new IOException("无法获取附件输入流，imageFileId:" + imageFileId);
            }
            File target = new File(saveFile);
            if (!target.createNewFile()) {
                throw new IOException("目标文件已存在，无法保存附件，imageFileId:" + imageFileId + "，路径:" + saveFile);
            }
            try (FileOutputStream outputStream = new FileOutputStream(target)) {
                copy(inputStream, outputStream);
            }
        }
    }

    /**
     * 保存附件并返回实际路径，重名时依次追加附件 ID 和从 2 开始的序号。
     *
     * @param imageFileId 附件 ID
     * @param saveFile 原始保存路径
     * @return 实际文件保存路径
     * @throws IOException 获取附件或保存文件失败时抛出
     */
    public static String saveImageFile(int imageFileId, String saveFile) throws IOException {
        String actualPath = FileUtil.getAvailableFilePath(saveFile, String.valueOf(imageFileId));
        getImageFile(imageFileId, actualPath);
        return actualPath;
    }

    /**
     * 获取文档中的所有文件信息，包括文档中的附件,如果附件有多个版本，则只会获取最新一个版本
     *
     * @param docId 文档id
     * @return 文档中的所有文件
     */
    public static List<DocFileInfo> getDocFileInfos(int docId, RecordSet recordSet) {
        log.info("文档id：" + docId);
        List<DocFileInfo> fileInfoList = new ArrayList<>();
        String sql = "SELECT t1.imagefilename,t1.imagefileid,t1.iszip,t2.docfiletype,t2.isextfile,t2.versionid " +
                "FROM imagefile t1 JOIN docimagefile t2 ON t1.imagefileid=t2.imagefileid " +
                "WHERE t2.docid=? AND t2.versionid=(SELECT MAX(versionid) FROM docimagefile WHERE id=t2.id)";
        recordSet.executeQuery(sql, docId);
        while (recordSet.next()) {
            String fileName = recordSet.getString("imagefilename");
            log.info("文件名称：" + fileName);
            int imageFileId = Convert.toInt(recordSet.getString("imagefileid"), 0);
            boolean isAttachment = "1".equals(recordSet.getString("isextfile"));
            DocFileType fileType = isAttachment ? DocFileType.ATTACHMENT : DocFileType.MAIN_BODY;
            DocFileInfo docFileInfo = new DocFileInfo();
            docFileInfo.setFileName(fileName);
            docFileInfo.setFileType(fileType);
            docFileInfo.setDocId(docId);
            docFileInfo.setImageFileId(imageFileId);
            docFileInfo.setFilePath("");
            docFileInfo.setFromZip(false);
            docFileInfo.setType(recordSet.getString("docfiletype"));
            docFileInfo.setVersionId(Convert.toInt(recordSet.getString("versionid")));
            fileInfoList.add(docFileInfo);
        }
        return fileInfoList;
    }

    /**
     * 获取文档正文文件信息
     * @param docId 文档id
     * @param recordSet recordSet
     * @return 文档正文文件信息
     */
    public static Optional<DocFileInfo> getMainBodyDocFileInfo(int docId, RecordSet recordSet) {
        List<DocFileInfo> docFileInfos = getDocFileInfos(docId, recordSet);
        return docFileInfos.stream().filter(i -> i.getFileType() == DocFileType.MAIN_BODY).findAny();
    }

    /**
     * 根据附件 ID 查询其所属的文档 ID。
     *
     * <p>同一附件可能在 {@code docimagefile} 中保留多个版本记录，此处按版本号倒序取最新记录。</p>
     *
     * @param imageFileId 附件 ID，即 imagefile.imagefileid
     * @param recordSet   数据库查询对象
     * @return 所属文档 ID；附件未关联文档时返回空
     */
    public static Optional<Integer> getDocIdByImageFileId(int imageFileId, RecordSet recordSet) {
        String sql = "SELECT docid FROM docimagefile WHERE imagefileid=? ORDER BY versionid DESC";
        if (!recordSet.executeQuery(sql, imageFileId)) {
            throw new SqlExecuteException("根据附件 ID 查询所属文档失败，imageFileId:" + imageFileId, sql);
        }
        if (!recordSet.next()) {
            return Optional.empty();
        }
        return Optional.ofNullable(Convert.toInt(recordSet.getString("docid")));
    }

    /**
     * 根据文档 ID 查询文档创建人 ID。
     *
     * @param docId     文档 ID，即 docdetail.id
     * @param recordSet 数据库查询对象
     * @return 文档创建人人力资源 ID；文档不存在或未设置创建人时返回空
     */
    public static Optional<Integer> getDocCreatorIdByDocId(int docId, RecordSet recordSet) {
        String sql = "SELECT doccreaterid FROM docdetail WHERE id=?";
        if (!recordSet.executeQuery(sql, docId)) {
            throw new SqlExecuteException("根据文档 ID 查询文档创建人失败，docId:" + docId, sql);
        }
        if (!recordSet.next()) {
            return Optional.empty();
        }
        Integer docCreatorId = Convert.toInt(recordSet.getString("doccreaterid"));
        if (docCreatorId == null || docCreatorId <= 0) {
            return Optional.empty();
        }
        return Optional.of(docCreatorId);
    }

    /**
     * 获取文件流
     *
     * @param imageFileId 文件id
     * @return 文件流
     */
    public static InputStream getFileInputStream(int imageFileId) {
        return ImageFileManager.getInputStreamById(imageFileId);
    }

    /**
     * 根据 imageFileId 获取文件名，imageFileId 为 imagefile 表字段
     *
     * @param imageFileId imageFileId
     * @param recordSet   recordSet
     * @return 文件名
     */
    public static String getFileNameByFileId(int imageFileId, RecordSet recordSet) {
        recordSet.executeQuery("SELECT IMAGEFILENAME from imagefile where imagefileid=?", imageFileId);
        recordSet.next();
        return recordSet.getString("IMAGEFILENAME");
    }

    /**
     * 使用 wps 转 pdf，只有集成了wps在线编辑才可以使用
     *
     * @param newFileName 转换后的文件名称，不带后缀
     * @param imageFileId 需要转换的文件id
     * @return 转换后生成的pdf文件id，如果转换失败则为 empty
     */
    public static Optional<Integer> convertPdfByOfficedService(String newFileName, int imageFileId) {
        Map<String, Object> paramsMap = new HashMap<>(5);
        paramsMap.put("fileId", imageFileId);
        paramsMap.put("fileName", newFileName);
        try {
            return Optional.of(CommonUtil.getOfficedService().convertToPDF(paramsMap));
        } catch (Exception e) {
            log.error("使用 wps 转pdf失败，检查是否安装 wps 服务", e);
            return Optional.empty();
        }
    }

    /**
     * 获取附件的下载地址
     *
     * @param imageFileId 附件id，可通过查询 docimagefile 表的 imagefileid 字段获得
     * @return 附件的下载地址
     */
    public static String getDownloadUrl(int imageFileId) {
        String encryptedImageId = DocDownloadCheckUtil.getDownloadfileidstr(String.valueOf(imageFileId));
        return "/weaver/weaver.file.FileDownload?fileid=" + encryptedImageId;
    }

    /**
     * 将附件绑定到指定文档
     *
     * @param attachmentDocId 附件文档id
     * @param mainDocId       要将附件绑定到的文档id
     * @param recordSet       recordSet
     */
    public static void bindImageFileToDoc(int attachmentDocId, int mainDocId, RecordSet recordSet) {
        DocAccService docAccService = new DocAccService();
        List<String> imageFileIds = AttachUtil.convertDocsToImageID(attachmentDocId + "");
        for (String imageFileId : imageFileIds) {
            if (!isImageFileInDoc(Integer.parseInt(imageFileId), mainDocId, recordSet)) {
                int result = docAccService.buildRelForDoc(attachmentDocId, mainDocId, true, -1);
                if (result == 0) {
                    log.error("附件绑定到文档失败，附件id：" + imageFileId + ",文档id：" + mainDocId);
                }
            }
        }
    }

    /**
     * 附件是否在指定文档中
     *
     * @param imageFileId 附件id
     * @param docId       文档id
     * @param recordSet   recordSet
     * @return 如果存在为true
     */
    public static boolean isImageFileInDoc(int imageFileId, int docId, RecordSet recordSet) {
        recordSet.executeQuery("select 1 from docimagefile where docid=? and imagefileid=?", docId, imageFileId);
        return recordSet.next();
    }

    /**
     * 移除指定文档中的附件
     *
     * @param docId     文档id
     * @param recordSet recordSet
     * @return 是否移除成功
     */
    public boolean removeImageFiles(int docId, RecordSet recordSet) {
        return recordSet.executeUpdate("delete from DocImageFile where docid=? and isextfile='1'", docId);
    }

    /**
     * 替换文档中的文件，可替换正文和附件，替换后文件会产生新的版本
     * @param docId 文档id
     * @param oldImageFileId 旧附件id
     * @param newImageFileId 新附件id
     * @param isMainBody 是否正文
     * @param recordSet recordSet
     * @return 是否替换成功
     */
    public boolean replaceDocFile(int docId,int oldImageFileId, int newImageFileId,int operatorId,
                                  boolean isMainBody,String versionDesc, RecordSet recordSet) throws SqlExecuteException{
        DocAccService accService = new DocAccService();
        // 替换附件
        Map<String, Object> result = accService.replaceAcc(newImageFileId, oldImageFileId,
                docId, versionDesc, new User(operatorId));
        log.info("替换结果：" + result);
        if (CollUtil.isEmpty(result) || !result.containsKey("imagefileId")) {
            return false;
        }
        if (isMainBody) {
            // 如果替换的文件是正文，则需要更新标识为正文
            if (!recordSet.executeUpdate("UPDATE docimagefile SET isextfile=0 WHERE docid=? AND imagefileid=?",
                    docId, newImageFileId)) {
                throw new SqlExecuteException("更新标识为正文失败");
            }
        }
        Integer resultDocId = MapUtil.getInt(result, "docId");
        if (resultDocId == null || -1 == resultDocId) {
            log.info("文档文件替换不成功，正在处理，docId:"+ docId);
            recordSet.executeQuery("SELECT id FROM docimagefile WHERE docid=? AND imagefileid=?",
                    docId, oldImageFileId);
            recordSet.next();
            int id = Convert.toInt(recordSet.getString("id"), 0);
            log.info("查询到的docimagefile表id：" + id);

            String updateSql = "UPDATE docimagefile SET id=?,docid=?,isextfile=? WHERE imagefileid=?";
            if (!recordSet.executeUpdate(updateSql, id, docId, isMainBody ? 0 : 1, newImageFileId)) {
                throw new SqlExecuteException("处理正文替换失败，sql:" + updateSql);
            }
        }
        // 修改版本信息
        if (!recordSet.executeUpdate("UPDATE docimagefile SET versiondetail=? WHERE docid=? AND imagefileid=?",
                versionDesc, docId, newImageFileId)) {
            throw new SqlExecuteException("修改版本信息失败");
        }
        return true;
    }

    /**
     * 根据文件名，获取 docimagefile 表中的 docfiletype（文件类型）
     * @param fileName 文件名
     * @return 文件类型
     */
    public static Optional<Integer> getDocFileType(String fileName) {
        String suffix = FileUtil.getSuffix(fileName);
        if (suffix.isEmpty()) {
            return Optional.empty();
        }
        switch (suffix) {
            case "doc":
                return Optional.of(3);
            case "docx":
                return Optional.of(7);
            case "xls":
                return Optional.of(4);
            case "xlsx":
                return Optional.of(8);
            case "ppt":
                return Optional.of(5);
            case "pptx":
                return Optional.of(9);
            case "wps":
                return Optional.of(6);
            case "et":
                return Optional.of(10);
            default:
                return Optional.empty();
        }
    }

    /**
     * 将实体文件生成附件
     *
     * <p><b>读取文件使用 java.io（{@link FileInputStream}），不要改成 {@code Files.readAllBytes}。</b>
     * {@link File#exists()} 走 java.io，{@code Files.*} 走 java.nio，两者把路径转成字节时使用的字符集
     * 来源不同：java.io 用 JVM 内部平台编码（由进程的 LANG/LC_ALL 推导，命令行的 {@code -D} 改不动），
     * java.nio 用系统属性 {@code sun.jnu.encoding}。两者不一致时，含中文的文件名会出现
     * 「写入成功、{@code File.exists()} 为 true，但 {@code Files.readAllBytes} 抛 NoSuchFileException」，
     * 因此本类内读写必须使用同一套 API。
     *
     * @param fileName 附件名称
     * @param filePath 附件路径
     * @return 附件id
     * @throws IOException IO异常
     */
    public static int createNewImageFile(String fileName, String filePath) throws IOException {
        byte[] fileData = readFileBytes(new File(filePath));
        log.info("读取文件生成附件，附件名称：" + fileName + "，文件路径：" + filePath
                + "，文件大小：" + fileData.length + " 字节");
        return createNewImageFile(fileName, fileData);
    }

    /**
     * 将文件内容生成附件，调用方无需先把文件落到磁盘，可彻底避开路径编码问题
     *
     * @param fileName 附件名称
     * @param fileData 文件内容
     * @return 附件id
     */
    public static int createNewImageFile(String fileName, byte[] fileData) {
        ImageFileManager imageFileManager = new ImageFileManager();
        imageFileManager.resetParameter();
        imageFileManager.setImagFileName(fileName);
        imageFileManager.setData(fileData);
        return imageFileManager.saveImageFile();
    }

    /**
     * 将传入的文件生成为文档，传入的文件会保存为文档附件
     *
     * @param filePath   文档附件文件路径
     * @param docDirId   文档目录id
     * @param docName    文档名称，需要带上文件名后缀
     * @param docCreator 文档创建者id
     * @return 文档id；文件不存在、不是普通文件或内容为空时返回 {@link Optional#empty()}
     */
    public static Optional<Integer> createDocByFile(String filePath, int docDirId, String docName, int docCreator) {
        File file = new File(filePath);
        if (!file.exists()) {
            log.error("创建文档失败，文件不存在，文件路径：" + filePath);
            return Optional.empty();
        }
        // 生成后立即校验，避免把空文件或目录当成附件写入，同时把校验明细打进日志便于定位
        if (!file.isFile() || file.length() == 0) {
            log.error("创建文档失败，文件不是有效文件，文件路径：" + filePath + "，isFile：" + file.isFile()
                    + "，文件大小：" + file.length() + " 字节");
            return Optional.empty();
        }
        int newImageFile;
        try {
            newImageFile = createNewImageFile(docName, filePath);
        } catch (IOException e) {
            log.error("创建文档失败，创建附件异常",e);
            return Optional.empty();
        }
        DocSaveService docSaveService = new DocSaveService();
        try {
            int docId = docSaveService.accForDoc(docDirId, newImageFile, new User(docCreator));
            return Optional.of(docId);
        } catch (Exception e) {
            log.error("创建文档失败，创建文档异常",e);
            return Optional.empty();
        }
    }

    /**
     * 使用 java.io 一次性读取文件全部内容
     *
     * <p>不要用 {@code Files.readAllBytes}，原因见 {@link #createNewImageFile(String, String)} 的说明。</p>
     *
     * @param file 待读取的文件
     * @return 文件内容
     * @throws IOException 文件不存在或读取失败时抛出
     */
    private static byte[] readFileBytes(File file) throws IOException {
        long fileLength = file.length();
        int initialCapacity = (int) Math.min(Math.max(fileLength, READ_BUFFER_SIZE), MAX_READ_BUFFER_SIZE);
        try (InputStream inputStream = new FileInputStream(file);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream(initialCapacity)) {
            copy(inputStream, outputStream);
            return outputStream.toByteArray();
        }
    }

    /**
     * 把输入流中的数据全部写入输出流，调用方负责关闭流
     *
     * @param inputStream  输入流
     * @param outputStream 输出流
     * @throws IOException 读写失败时抛出
     */
    private static void copy(InputStream inputStream, OutputStream outputStream) throws IOException {
        byte[] buffer = new byte[READ_BUFFER_SIZE];
        int readLength;
        while ((readLength = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, readLength);
        }
    }

    /**
     * 获取当前系统的路径分隔符
     *
     * <p>这里用 {@link File#separator} 而不是 {@code FileSystems.getDefault().getSeparator()}：后者属于
     * java.nio，而本类刻意保持「文件读写全部走 java.io」这条不变量，以便用
     * {@code grep "^import java.nio"} 一次性机械校验（原因见 {@link #createNewImageFile(String, String)}）。
     * 两者取值在所有平台一致，仅为分隔符字符串，不涉及路径到字节的转换。</p>
     *
     * @return 路径分隔符
     */
    private static String getSeparator() {
        return File.separator;
    }

}
