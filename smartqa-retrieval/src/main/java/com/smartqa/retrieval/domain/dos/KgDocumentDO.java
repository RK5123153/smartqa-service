package com.smartqa.retrieval.domain.dos;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.Data;

/**
 * 检索侧的<b>读模型</b> —— 一个知识文件在「检索侧」的投影。
 *
 * <p>⚠️ <b>为什么要有这张表</b>:检索的时候要确认「这个块所属的文件还在不在、完成了没有、
 * 属于哪个知识库」。在单体里,这件事是回 knowledge 的文件表查一下(JOIN)。
 * 拆成服务之后就不行了 —— 那会形成<b>循环依赖</b>:
 * <pre>
 *   knowledge ──写投影──▶ retrieval
 *   retrieval ──查状态──▶ knowledge      ← 环!
 * </pre>
 * 微服务里最忌讳的就是这种环:两个服务互相依赖,谁都不能单独发版,
 * 而且「同步调用还是走 MQ」永远定不下来。
 *
 * <p>解法是 <b>CQRS 读模型</b>:retrieval 自己维护一份「文件在我这儿的投影」,
 * 和向量写在<b>同一个库、同一个事务</b>里落盘 —— 检索侧完全自治,不问任何人。
 *
 * <p>⚠️ 这带来的是<b>最终一致</b>而不是强一致:文件删了之后,
 * 投影被删除之前,那一瞬间检索还可能捞到它。这是可接受的 ——
 * 因为向量本身也在同一批里被删掉了,捞到的概率窗口极小;
 * 而且向量删除和投影删除在同一个事务里,不会出现「向量没了但投影还在」的不一致。
 */
@Data
@TableName("t_kg_document")
public class KgDocumentDO {

    /** 主键 */
    private Long id;

    /** 知识库文件 ID(knowledge 服务那边的 t_ai_customer_service_md_storage.id) */
    private Long mdStorageId;

    /** 所属知识库 ID */
    private Long kbId;

    /** 状态:0 待处理 / 1 处理中 / 2 已完成 / 3 失败 */
    private Integer status;

    /** 切出来的块数 */
    private Integer chunkCount;

    /** 写进向量表的条数 */
    private Integer vectorCount;

    /** 用的哪个 embedding 模型 */
    private String embeddingModel;

    /** 原始文件名(展示来源用) */
    private String fileName;

    /** 逻辑删除 */
    private Boolean deleted;

    /** 创建时间 */
    private Instant createTime;

    /** 更新时间 */
    private Instant updateTime;
}
