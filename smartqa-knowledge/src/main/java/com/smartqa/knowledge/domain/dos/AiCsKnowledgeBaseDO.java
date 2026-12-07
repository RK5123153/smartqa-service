package com.smartqa.knowledge.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 知识库 DO —— 对应表 {@code t_ai_cs_knowledge_base}。
 *
 * <p>⚠️ <b>这张表是「知识库」的登记表</b>:AI 客服的问答文件都挂在某一个知识库下
 * ({@code t_ai_customer_service_md_storage.kb_id}、
 * {@code t_ai_customer_service_file_storage.kb_id} 两列都有外键指过来),
 * 检索时按它隔离(问星球的只查星球的文件,不会把商城的退款政策串进来)。
 *
 * <p>⚠️ <b>{@code code = 'default'} 那行是「默认知识库」</b>:请求里没带知识库 ID 时,
 * 上传的文件落到它名下(见 {@code KnowledgeBaseService#resolveKbId})。
 * 前端下拉框里的选项也来自这张表 —— <b>不要在前端硬编码 1 / 2</b>:
 * 库里加一行知识库,前端不用改代码。
 *
 * <p>⚠️ <b>时间字段用 {@link Instant} 而不是 {@code LocalDateTime}</b>:列是
 * {@code timestamptz}(带时区),pgjdbc 拒绝把它转成 {@code LocalDateTime}。理由同
 * {@link AiCustomerServiceMdStorageDO}。
 *
 * <p>🔴 <b>这张表没有 owner / 租户 / 可见性字段</b> —— 知识库本身<b>不归属任何用户</b>。
 * 身份接线之后,凡是登录用户都能读写全部知识库。
 * ⚠️ <b>这是遗留缺口,不是设计</b>:要按人隔离知识库,得先给这张表加一列
 * (owner_user_id / tenant_id),再把查询按它过滤 —— 那是另立任务的事,
 * 现在<b>不要凭想象加过滤</b>(按不存在的列过滤 = 把整个知识库对所有人隐藏)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_cs_knowledge_base")
public class AiCsKnowledgeBaseDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 知识库编码 —— 机器可读的稳定标识。
     *
     * <p>⚠️ <b>{@code default} 是有含义的</b>:那一行是「默认知识库」,别拿它当普通编码用。
     */
    private String code;

    private String name;

    private String description;

    /**
     * 这个知识库用哪个向量模型。
     *
     * <p>⚠️ <b>目前没被代码用</b>:切分和向量化用的是全局配置
     * ({@code app.customer-service.embedding.model})。这一列是为将来
     * 「不同知识库用不同 embedding 模型」留的位置 —— 混用不同模型的向量,
     * 余弦距离没有可比性,检索结果会乱。
     */
    private String embeddingModel;

    private Boolean enabled;

    /** 创建时间(数据库默认值 CURRENT_TIMESTAMP) */
    private Instant createTime;

    /** 更新时间(数据库默认值 CURRENT_TIMESTAMP + 触发器自动维护) */
    private Instant updateTime;
}
