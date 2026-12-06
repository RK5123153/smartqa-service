package com.smartqa.chat.artifact.service;

import com.smartqa.chat.artifact.support.ArtifactCategories;
import com.smartqa.chat.artifact.support.ArtifactFileStore;
import com.smartqa.chat.domain.dos.AiArtifactDO;
import com.smartqa.chat.domain.mapper.AiArtifactMapper;
import com.smartqa.chat.model.vo.artifact.*;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 产物库服务实现(契约 B-1 … B-5)。
 *
 * <p>⚠️ <b>列表的 count 和 list 走的是同一套过滤条件</b>(都在 Mapper 里) ——
 * 少一个条件就会「共 30 条但翻到底只有 8 条」。
 *
 * <p>⚠️ <b>删除是墓碑软删</b>:行留着(标记 {@code deleted=true} + 记 {@code deleted_time}),
 * 字节的回收留给 GC(和 WeKnora 一个做法)。
 */
@Service
@Slf4j
public class ArtifactServiceImpl implements ArtifactService {

    /**
     * GBK —— 中文 Windows 上「记事本另存为」的默认编码
     */
    private static final Charset GBK = Charset.forName("GBK");

    private final AiArtifactMapper mapper;

    private final ArtifactFileStore fileStore;

    public ArtifactServiceImpl(AiArtifactMapper mapper, ArtifactFileStore fileStore) {
        this.mapper = mapper;
        this.fileStore = fileStore;
    }

    /**
     * DO → VO
     */
    static ArtifactVO toVO(AiArtifactDO row) {
        return ArtifactVO.builder()
                .id(row.getId())
                .sessionId(row.getSessionId())
                .sessionTitle(row.getSessionTitle())
                .messageId(row.getMessageId())
                .index(row.getArtifactIdx())
                .handle(row.getHandle())
                .fileName(row.getFileName())
                .fileType(row.getFileType())
                .fileSize(row.getFileSize())
                .sourcePath(row.getSourcePath())
                .createTime(row.getCreateTime())
                .versionCount(row.getVersionCount())
                .build();
    }

    /**
     * 扩展名归一化(小写、不带点)—— 优先用 {@code file_type},没有就从文件名推
     */
    private static String resolveExtension(AiArtifactDO row) {
        return resolveExtension(row.getFileType(), row.getFileName());
    }

    private static String resolveExtension(String fileType, String fileName) {
        String normalized = ArtifactCategories.normalize(fileType);
        if (normalized != null && !normalized.isBlank()) {
            return normalized;
        }
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return ArtifactCategories.normalize(fileName.substring(dot + 1));
    }

    /**
     * 扩展名 → 预览类型(markdown / pdf / text)—— 和前端 {@code DocumentPreview} 的判断一致
     */
    private static String toPreviewType(String extension) {
        if ("md".equals(extension) || "markdown".equals(extension)) {
            return "markdown";
        }
        return "text";
    }

    /**
     * 扩展名白名单 → JSON 数组文本(给 PG 的 {@code jsonb_array_elements} 用)。
     *
     * <p>⚠️ <b>空列表返回 null</b>:SQL 里 {@code CAST(#{fileTypes} AS text) IS NULL} 就是「不过滤」,
     * 空数组反而会拼出「一个都不匹配」的结果。
     */
    private static String toFileTypesJson(List<String> fileTypes) {
        if (fileTypes == null || fileTypes.isEmpty()) {
            return null;
        }
        StringBuilder json = new StringBuilder("[");
        boolean first = true;
        for (String type : fileTypes) {
            String normalized = ArtifactCategories.normalize(type);
            if (normalized == null || normalized.isBlank()) {
                continue;
            }
            if (!first) {
                json.append(',');
            }
            json.append('"').append(normalized.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
            first = false;
        }
        if (first) {
            return null;
        }
        return json.append(']').toString();
    }

    /**
     * 猜文件是什么编码 —— <b>先按 UTF-8 严格解,解不了再退到 GBK</b>。
     *
     * <p>⚠️ 和 knowledge 模块的同名逻辑一样:中文 Windows 的记事本另存默认 GBK,
     * 硬按 UTF-8 解出来是一堆「锟斤拷」。
     */
    private static Charset detectCharset(byte[] bytes) {
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes));
            return StandardCharsets.UTF_8;
        } catch (CharacterCodingException e) {
            return GBK;
        }
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @Override
    public PageResponse<ArtifactVO> list(ArtifactListReqVO req) {
        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        // ⚠️ offset 用 long:页码无上限,(current-1)*size 在 int 里会溢出成负数
        long offset = (long) (current - 1) * size;

        String keyword = blankToNull(req.getKeyword());
        String fileTypes = toFileTypesJson(req.getFileTypes());

        List<AiArtifactDO> rows = mapper.listArtifacts(keyword, fileTypes, size, offset);
        long total = mapper.countArtifacts(keyword, fileTypes);
        List<ArtifactVO> data = rows.stream().map(ArtifactServiceImpl::toVO).toList();
        return PageResponse.of(data, total, current, size);
    }

    @Override
    @Transactional
    public ArtifactDeleteResultVO delete(ArtifactDeleteReqVO req) {
        if (req == null) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID);
        }
        Long id = req.getId();
        if (id != null) {
            AiArtifactDO row = mapper.selectAliveById(id);
            if (row == null) {
                throw new BizException(ResponseCodeEnum.ARTIFACT_NOT_FOUND);
            }
            int deleted = mapper.softDeleteById(id);
            if (deleted <= 0) {
                // ⚠️ 查得到却删不掉(并发被别人先删了)—— 也当「不存在」,不暴露内部竞态
                throw new BizException(ResponseCodeEnum.ARTIFACT_NOT_FOUND);
            }
            log.info("[artifact] 墓碑删除产物 id={}, fileName={}", id, row.getFileName());
            return ArtifactDeleteResultVO.builder()
                    .fileName(row.getFileName())
                    .deleted(deleted)
                    .build();
        }

        // ⚠️ 兼容旧的三元组寻址:三个都要有,缺一个就是参数不对
        if (isBlank(req.getSessionId()) || isBlank(req.getMessageId()) || req.getIndex() == null) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID);
        }
        List<AiArtifactDO> rows = mapper.listBySource(req.getSessionId(), req.getMessageId(), req.getIndex());
        if (rows.isEmpty()) {
            throw new BizException(ResponseCodeEnum.ARTIFACT_NOT_FOUND);
        }
        int deleted = mapper.softDeleteBySource(req.getSessionId(), req.getMessageId(), req.getIndex());
        log.info("[artifact] 墓碑删除产物 source=({}/{}), rows={}", req.getSessionId(), req.getMessageId(),
                deleted);
        return ArtifactDeleteResultVO.builder()
                .fileName(rows.get(0).getFileName())
                .deleted(deleted)
                .build();
    }

    @Override
    public ArtifactDownload download(Long id, String sessionId, String messageId, Integer index) {
        AiArtifactDO row = requireArtifact(id, sessionId, messageId, index);
        String sourcePath = row.getSourcePath();
        if (isBlank(sourcePath) || !fileStore.exists(sourcePath)) {
            // ⚠️ 元数据在、字节没了(被人挪走 / 清理脚本删了)—— 这是「文件丢失」,不是「产物不存在」
            throw new BizException(ResponseCodeEnum.ARTIFACT_FILE_MISSING);
        }
        byte[] bytes;
        try {
            bytes = fileStore.read(sourcePath);
        } catch (IOException | RuntimeException e) {
            log.warn("[artifact] 读产物字节失败 id={}, path={}: {}", row.getId(), sourcePath, e.getMessage());
            throw new BizException(ResponseCodeEnum.ARTIFACT_DOWNLOAD_FAILED);
        }
        return new ArtifactDownload(row.getFileName(), bytes, bytes.length);
    }

    @Override
    public ArtifactContentVO content(Long id, String sessionId, String messageId, Integer index) {
        AiArtifactDO row = requireArtifact(id, sessionId, messageId, index);
        String extension = resolveExtension(row);

        // ⚠️ PDF 是二进制:不当文本读,content 置 null —— 前端改走下载端点自己渲染
        //    (和前端已有的 FileContentResponse 一个口径)
        if ("pdf".equals(extension)) {
            return ArtifactContentVO.builder()
                    .fileName(row.getFileName())
                    .fileType("pdf")
                    .content(null)
                    .build();
        }
        if (!ArtifactCategories.isTextPreviewable(extension)) {
            // docx / xlsx / pptx / 图片 …… 能下载,不能在线预览
            throw new BizException(ResponseCodeEnum.ARTIFACT_TYPE_NOT_SUPPORTED);
        }

        String sourcePath = row.getSourcePath();
        if (isBlank(sourcePath) || !fileStore.exists(sourcePath)) {
            throw new BizException(ResponseCodeEnum.ARTIFACT_FILE_MISSING);
        }
        byte[] bytes;
        try {
            bytes = fileStore.read(sourcePath);
        } catch (IOException | RuntimeException e) {
            log.warn("[artifact] 读产物内容失败 id={}, path={}: {}", row.getId(), sourcePath, e.getMessage());
            throw new BizException(ResponseCodeEnum.ARTIFACT_CONTENT_READ_FAILED);
        }
        return ArtifactContentVO.builder()
                .fileName(row.getFileName())
                .fileType(toPreviewType(extension))
                .content(new String(bytes, detectCharset(bytes)))
                .build();
    }

    @Override
    public List<String> categories() {
        return ArtifactCategories.allExtensions();
    }

    @Override
    @Transactional
    public AiArtifactDO register(ArtifactRegisterCommand command) {
        if (command == null || isBlank(command.fileName())) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID);
        }
        String extension = resolveExtension(command.fileType(), command.fileName());
        Integer versionCount = 1;

        // ⚠️ 「同源文件合并成 version_count」:先找有没有同源的旧行,有就只加版本数,不新开一行
        AiArtifactDO existing = findExisting(command);
        if (existing != null) {
            versionCount = existing.getVersionCount() == null ? 1 : existing.getVersionCount();
            mapper.bumpVersionCount(existing.getId());
            AiArtifactDO merged = mapper.selectAliveById(existing.getId());
            log.info("[artifact] 同源产物合并: id={}, versionCount={}", existing.getId(), versionCount + 1);
            return merged;
        }

        AiArtifactDO row = AiArtifactDO.builder()
                .sessionId(blankToNull(command.sessionId()))
                .sessionTitle(blankToNull(command.sessionTitle()))
                .messageId(blankToNull(command.messageId()))
                .artifactIdx(command.index())
                .handle(blankToNull(command.handle()))
                .fileName(command.fileName())
                .fileType(extension)
                .fileSize(command.fileSize() == null ? 0L : command.fileSize())
                .sourcePath(blankToNull(command.sourcePath()))
                .versionCount(versionCount)
                .deleted(false)
                .build();
        mapper.insert(row);
        return row;
    }

    /**
     * 找「同源」的那一行 —— 有来源三元组就按三元组找,没有就按存储路径找。
     */
    private AiArtifactDO findExisting(ArtifactRegisterCommand command) {
        if (!isBlank(command.sessionId()) && !isBlank(command.messageId()) && command.index() != null) {
            return mapper.selectAliveBySource(command.sessionId(), command.messageId(), command.index());
        }
        if (!isBlank(command.sourcePath())) {
            return mapper.selectAliveBySourcePath(command.sourcePath());
        }
        return null;
    }

    /**
     * 取产物那一行 —— 按独立 id 优先,没有 id 就按来源三元组。
     *
     * <p>⚠️ <b>查不到统一返 {@code ARTIFACT_NOT_FOUND}</b>:不区分「不存在」和「已被删掉」,
     * 也不区分「存在但你无权」—— 一个码打天下,不泄漏信息。
     */
    private AiArtifactDO requireArtifact(Long id, String sessionId, String messageId, Integer index) {
        if (id != null) {
            AiArtifactDO row = mapper.selectAliveById(id);
            if (row == null) {
                throw new BizException(ResponseCodeEnum.ARTIFACT_NOT_FOUND);
            }
            return row;
        }
        if (isBlank(sessionId) || isBlank(messageId) || index == null) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID);
        }
        AiArtifactDO row = mapper.selectAliveBySource(sessionId, messageId, index);
        if (row == null) {
            throw new BizException(ResponseCodeEnum.ARTIFACT_NOT_FOUND);
        }
        return row;
    }
}
