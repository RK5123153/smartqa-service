package com.smartqa.chat.artifact.service;

import com.smartqa.chat.domain.dos.AiArtifactDO;
import com.smartqa.chat.model.vo.artifact.*;
import com.smartqa.common.utils.PageResponse;

import java.util.List;

/**
 * 产物库服务 —— 列表 / 下载 / 预览 / 删除 / 分类(契约 B-1 … B-5)。
 *
 * <p>⚠️ <b>字节不走列表接口</b>:列表只返元数据,字节走
 * {@link #download(Long, String, String, Integer)} 这个单独的端点,
 * 下载的时候服务端<b>重新校验归属</b>(WeKnora 的做法:无权访问和「不存在」统一返同一个码,
 * 不泄漏「这东西存在但你没权限」这种信息)。
 */
public interface ArtifactService {

    /**
     * 产物列表(分页)—— 契约 B-1。
     *
     * @param req 关键字 + 扩展名白名单 + 页码
     */
    PageResponse<ArtifactVO> list(ArtifactListReqVO req);

    /**
     * 删一个产物(墓碑软删)—— 契约 B-2。
     *
     * @param req 按 id 删,或按来源三元组删(兼容旧调用)
     * @return 被删掉的文件名 + 墓碑掉的行数
     */
    ArtifactDeleteResultVO delete(ArtifactDeleteReqVO req);

    /**
     * 取产物的字节(下载用)—— 契约 B-3。
     *
     * @param id        产物独立主键(和下面三个二选一)
     * @param sessionId 来源会话 ID(不透明字符串)
     * @param messageId 来源消息 ID(不透明字符串)
     * @param index     来源消息内的序号
     */
    ArtifactDownload download(Long id, String sessionId, String messageId, Integer index);

    /**
     * 取产物的文本内容(预览用)—— 契约 B-4。
     *
     * <p>⚠️ <b>PDF 的 {@code content} 是 null</b>,不是报错。
     */
    ArtifactContentVO content(Long id, String sessionId, String messageId, Integer index);

    /**
     * 分类扩展名白名单 —— 契约 B-5(返的是<b>扩展名</b>,不是类别名)。
     */
    List<String> categories();

    /**
     * 登记一个产物(入库)—— <b>本轮没有对外的「创建产物」接口</b>,
     * 但表和这段逻辑先备好:会话产出、自动化产出以后都走它。
     *
     * <p>⚠️ <b>同一份源文件再次产出 → 合并成一行,版本数 +1</b>(不新开一行)。
     *
     * @param command 产物元数据
     * @return 落库后的那一行
     */
    AiArtifactDO register(ArtifactRegisterCommand command);

    /**
     * 下载用的载荷 —— 文件名 + 字节。
     *
     * @param fileName 文件名(下载时写进 {@code Content-Disposition})
     * @param content  字节
     */
    record ArtifactDownload(String fileName, byte[] content, long size) {
    }

    /**
     * 登记产物的入参。
     *
     * @param sessionId    来源会话 ID(可空,不透明字符串)
     * @param sessionTitle 来源会话标题快照(可空)
     * @param messageId    来源消息 ID(可空)
     * @param index        来源消息内的序号(可空)
     * @param handle       句柄(可空)
     * @param fileName     文件名(必填)
     * @param fileType     扩展名(可空 —— 留空就从文件名推)
     * @param fileSize     字节数
     * @param sourcePath   存储相对路径
     */
    record ArtifactRegisterCommand(String sessionId, String sessionTitle, String messageId,
                                   Integer index, String handle, String fileName, String fileType,
                                   Long fileSize, String sourcePath) {
    }
}
