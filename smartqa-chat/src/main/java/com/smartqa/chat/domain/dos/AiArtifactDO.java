package com.smartqa.chat.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 产物 DO —— 对应表 {@code t_ai_artifact}(库 pg_chat)。
 *
 * <p>⚠️ <b>这张表是 chat 模块的第一张 domain 表</b>:chat 以前只有 controller / service / advisor,
 * 没有 DO 也没有 Mapper(产物库 + 自动化这两个新能力需要落库,才补上这一层)。
 * Mapper 放在 {@code com.smartqa.chat.domain.mapper},由 {@code ChatApplication} 上的
 * {@code @MapperScan("com.smartqa.chat.domain.mapper")} 扫到。
 *
 * <p>⚠️ <b>产物有独立主键,来源三元组只是「溯源信息」</b>:
 * {@code sessionId} / {@code messageId} / {@code artifactIdx} 三列<b>都可空</b> ——
 * 产物不一定来自会话(自动化任务也会产产物),没有独立 id 的话就没法做全局列表和独立删除。
 * 下载/删除都按 {@code id} 走,三元组只是兼容旧的寻址方式。
 *
 * <p>⚠️ <b>{@code sessionId} / {@code messageId} 是不透明字符串</b>:
 * 会话在 memory 服务那边(表是 {@code t_chat}),chat <b>不能</b> import memory
 * (ArchUnit 规则 1 + Maven 层面业务模块只依赖 common)。所以这里只存字符串,
 * 不建外键、不 JOIN、不做跨服务校验 —— 和 WeKnora 的 {@code knowledge_bases []string} 一个套路。
 * {@code sessionTitle} 是<b>快照</b>,同样存字符串。
 *
 * <p>⚠️ <b>时间字段用 {@link Instant} 而不是 {@code LocalDateTime}</b>:列是 {@code timestamptz}
 * (带时区),pgjdbc 明确拒绝把它转成 {@code LocalDateTime}(那个转换会悄悄丢掉时区,时间差 8 小时)。
 *
 * <p>⚠️ <b>{@code deleted} 是软删标记,但没有用 {@code @TableLogic} 注解</b>:
 * MyBatis Plus 的逻辑删除会把删除值当 String 参数拼进 SQL,PostgreSQL 的 {@code boolean}
 * 列会直接报「operator does not exist: boolean = character varying」。条件一律手写
 * {@code deleted = false}。
 *
 * <p>⚠️ <b>列名 {@code artifact_idx} ↔ 字段 {@code artifactIdx}</b>(下划线 ↔ 驼峰自动映射,
 * {@code map-underscore-to-camel-case: true} 已开,不用手写 {@code @TableField})。
 * 前端 VO 里的字段名仍然叫 {@code index} —— 那是协议,不是列名。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_artifact")
public class AiArtifactDO {

    /**
     * 产物独立主键(自增)
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 来源会话 ID(可空,不透明字符串)
     */
    private String sessionId;

    /**
     * 来源会话标题的快照(可空,不透明字符串)
     */
    private String sessionTitle;

    /**
     * 来源消息 ID(可空,不透明字符串)
     */
    private String messageId;

    /**
     * 来源消息内的序号(可空)
     */
    private Integer artifactIdx;

    /**
     * WeKnora 风格的句柄:{@code resource://<handle>}(可空)
     */
    private String handle;

    /**
     * 文件名(展示用)
     */
    private String fileName;

    /**
     * 扩展名(小写、不带点):pdf / docx / png …
     */
    private String fileType;

    /**
     * 文件字节数
     */
    private Long fileSize;

    /**
     * 字节的存储相对路径(相对存储根目录)
     */
    private String sourcePath;

    /**
     * 同一份源文件被产出了几次(>1 时前端显示版本徽章)
     */
    private Integer versionCount;

    /**
     * 归属用户 ID(本项目还没接鉴权,一律留 null)
     */
    private Long ownerUserId;

    /**
     * 过期时间 —— ⚠️ <b>预留未启用</b>:本期不做 TTL(WeKnora 也没有),列先占个位。
     */
    private Instant expiresAt;

    /**
     * 软删标记:true = 已删除(墓碑),查询时要带上 {@code deleted = false}
     */
    private Boolean deleted;

    /**
     * 软删时间(和 {@code deleted} 成对)
     */
    private Instant deletedTime;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP —— 插入时别自己填)
     */
    private Instant createTime;

    /**
     * 更新时间(数据库默认值 CURRENT_TIMESTAMP + 更新时手动维护)
     */
    private Instant updateTime;
}
