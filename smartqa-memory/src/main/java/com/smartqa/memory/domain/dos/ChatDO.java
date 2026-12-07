package com.smartqa.memory.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 会话 DO —— 对应表 {@code t_chat}。
 *
 * <p>它是「<b>完整留档</b>」的会话头:一条记录 = 一次 chatId 的完整生命周期(不像 Cassandra 那样
 * 只留最近一屏窗口快照、还被 TTL 回收)。
 *
 * <p>{@code uuid} 存的是前端传来的 chatId(和 Cassandra 的 conversationId 是同一个值),
 * 全局唯一 —— 靠它把 {@code t_chat_message} 挂到会话上(数据库里有 {@code fk_chat_message_chat} 外键)。
 *
 * <p>⚠️ {@code deleted} 是软删标记,但<b>没用</b> {@code @TableLogic} 注解:MyBatis Plus 的逻辑删除
 * 会把删除值当成 <b>String 参数</b> 拼进 SQL(PostgreSQL 里 {@code boolean = character varying} 会直接报类型错),
 * 所以这里改成手写 SQL(见 {@code ChatMapper#softDeleteByUuid}),查询条件也一律显式写 {@code deleted = false}。
 *
 * <p>⚠️ 时间字段用 {@link Instant} 而不是 {@code LocalDateTime}:表里的列是 {@code timestamptz}(带时区),
 * pgjdbc 明确拒绝把它转成 {@code LocalDateTime}(报 "Cannot convert the column of type TIMESTAMPTZ
 * to requested type java.time.LocalDateTime")—— 那个转换会悄悄丢掉时区,时间可能差 8 小时。
 * {@code Instant} 是 {@code timestamptz} 的正确类型,读写都能原样往返。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_chat")
public class ChatDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会话唯一标识(= 前端传的 chatId);数据库默认 gen_random_uuid(),但本项目总是显式给 */
    private String uuid;

    /**
     * 会话归属人 —— 会话列表 / 详情 / 删除 / 改名都按它过滤。
     *
     * <p>⚠️ <b>可能是 NULL</b>:接鉴权之前建的历史会话没有归属(见
     * {@code tools/backfill/t_chat_user_id_backfill.sql})。这些「无主」的会话
     * 普通用户看不见,只有运维账号能碰(见 {@code ChatAccessProperties})。
     */
    private Long userId;

    /**
     * 会话场景 —— {@code chat}=用户显式开的会话,{@code customer_service}=AI 客服,
     * {@code implicit_chat}=归档时补建的会话(默认问答 / 探针,<b>不进侧边栏</b>)。
     *
     * <p>⚠️ <b>列是 {@code NOT NULL DEFAULT 'chat'},但应用侧一律显式写</b>:
     * 靠数据库默认值兜底的话,哪天默认值改了或者插错了列,场景就悄悄变了,
     * 而场景变了会话列表就串了(AI 客服的会话混进普通聊天的侧边栏)。
     *
     * <p>取值见 {@code ChatSessionService#SCENE_CHAT} / {@code SCENE_CUSTOMER_SERVICE} /
     * {@code SCENE_IMPLICIT_CHAT}。
     */
    private String scene;

    /** 会话摘要(默认取首条提问的前若干字) */
    private String summary;

    /** 本会话用的模型(最后一次) */
    private String model;

    private Boolean webSearch;

    /** 消息条数(累计) */
    private Integer messageCount;

    /** token 消耗合计(累计) */
    private Integer totalTokens;

    private Boolean deleted;

    private Instant deletedTime;

    /** 创建时间(数据库默认值 CURRENT_TIMESTAMP) */
    private Instant createTime;

    /** 更新时间(数据库默认值 CURRENT_TIMESTAMP) */
    private Instant updateTime;
}
