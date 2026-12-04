package com.smartqa.knowledge.service;

import com.smartqa.knowledge.domain.dos.AiCsKnowledgeBaseDO;
import com.smartqa.knowledge.domain.mapper.AiCsKnowledgeBaseMapper;
import com.smartqa.knowledge.model.vo.customer.KnowledgeBaseVO;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 知识库 —— 「有哪些知识库」「默认是哪个」的答案都在这儿。
 *
 * <p>⚠️ <b>为什么要有这张登记表</b>:多知识库隔离要能落地,前提是
 * 「文件属于哪个库」这件事有唯一口径。这个口径就是 {@code t_ai_cs_knowledge_base}:
 * 文件表和上传会话表的 {@code kb_id} 列都有外键指过来,检索时也按它过滤。
 *
 * <p>⚠️ <b>请求没带知识库 ID 时,文件落到「默认知识库」名下</b>
 * ({@code code = 'default'} 那行),而不是「不属于任何知识库」——
 * 不属于任何知识库的文件,检索时按库过滤会被一起挡掉,
 * 表现就是「刚传上去的知识,选了知识库就问不到了」。
 *
 * <p>⚠️ <b>默认知识库的 ID 是缓存的</b>:上传路径每次都在用它(分片上传一片查一次),
 * 没必要每片都查一次库;但缓存必须能过期,否则运行期间才补上的默认库要重启才生效
 * (见 {@link #CACHE_TTL_MS})。
 */
@Service
@Slf4j
public class KnowledgeBaseService {

    /**
     * 默认知识库 ID 的缓存有效期(毫秒)
     *
     * <p>⚠️ <b>别设成永久缓存</b>:库里那行 {@code code='default'} 是有可能在运行期间
     * 才补上的(比如换了个新环境)。缓存不过期的话,补上之后要重启才认。
     */
    private static final long CACHE_TTL_MS = 60_000L;

    private final AiCsKnowledgeBaseMapper mapper;

    /**
     * 默认知识库 ID 的缓存。
     *
     * <p>⚠️ <b>用 {@link AtomicLong} 而不是 volatile 字段</b>:要同时表示
     * 「还没查过」和「查过但结果是 null」两种状态,一个 long 装不下 ——
     * 用 0 表示「没查过」(主键不会从 0 开始),用 -1 表示「查过,库里没有」。
     */
    private final AtomicLong cachedDefaultKbId = new AtomicLong(0L);

    /** 缓存是啥时候取的(算 TTL 用) */
    private final AtomicLong cachedAt = new AtomicLong(0L);

    public KnowledgeBaseService(AiCsKnowledgeBaseMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 列出启用中的知识库 —— 前端下拉框的选项。
     */
    public List<KnowledgeBaseVO> listEnabled() {
        // ⚠️ **顺序有讲究**:defaultKbId() 可能会「顺手补建」默认知识库,
        //    它必须跑在 selectEnabled() **之前** —— 反过来的话,
        //    补建出来的那一行这一轮查不到,前端下拉框会是空的(下次刷新才有)。
        Long defaultKbId = defaultKbId();
        List<AiCsKnowledgeBaseDO> rows = mapper.selectEnabled();
        return rows.stream()
                .map(row -> KnowledgeBaseVO.builder()
                        .id(row.getId())
                        .code(row.getCode())
                        .name(row.getName())
                        .description(row.getDescription())
                        .defaultKb(defaultKbId != null && defaultKbId.equals(row.getId()))
                        .build())
                .toList();
    }

    /**
     * 默认知识库的 ID。
     *
     * <p>⚠️ <b>查不到就返回 null</b>,不抛异常:知识库表是配置性质的,
     * 缺一行不该让整个应用起不来。调用方(上传路径)拿不到就退回到
     * 「不按知识库过滤」的老口径 —— 宁可少隔离,也不能让上传直接失败。
     */
    public Long defaultKbId() {
        long cached = cachedDefaultKbId.get();
        boolean fresh = cached != 0L && (System.currentTimeMillis() - cachedAt.get()) < CACHE_TTL_MS;
        if (fresh) {
            return (cached == -1L) ? null : cached;
        }
        Long id;
        try {
            id = mapper.selectIdByCode(AiCsKnowledgeBaseMapper.DEFAULT_KB_CODE);
            if (id == null) {
                // ⚠️ **默认知识库不存在就自动补建一行**。
                //    以前这里是「返回 null」—— 于是上传的文件落成 kb_id = NULL,
                //    而按知识库过滤的口径是「文件必须恰好属于一个库」,
                //    那些文件从此再也查不到(静默丢数据,日志里也看不出来)。
                mapper.insertDefaultIfAbsent(AiCsKnowledgeBaseMapper.DEFAULT_KB_CODE, "默认知识库");
                // ⚠️ 建完**再查一次**拿 ID:MyBatis 的 @Insert 映射 RETURNING 不可靠
                //    (实测拿回来是 -1,那是影响行数不是 ID)
                id = mapper.selectIdByCode(AiCsKnowledgeBaseMapper.DEFAULT_KB_CODE);
                log.info("[kb] 默认知识库不存在,已自动创建:{}", id);
            }
        } catch (RuntimeException e) {
            // ⚠️ 查不到就当「没有默认知识库」—— 不因为配置表读不出来就让上传失败
            log.warn("[kb] 查默认知识库失败,按「没有默认知识库」处理: {}", e.getMessage());
            id = null;
        }
        cachedDefaultKbId.set((id == null) ? -1L : id);
        cachedAt.set(System.currentTimeMillis());
        return id;
    }

    /**
     * 把请求里的知识库 ID 归一化 —— 没带就落到默认知识库。
     *
     * <p>⚠️ <b>为什么上传路径要归一化</b>:文件必须<b>恰好属于一个</b>知识库,
     * 否则按库过滤时它会被一起挡掉(见类注释)。
     *
     * @param kbId 请求里的知识库 ID;null = 没带
     * @return 归一化后的知识库 ID;默认知识库也查不到时返回 null(退回到不过滤的老口径)
     */
    public Long resolveKbId(Long kbId) {
        return (kbId != null) ? kbId : defaultKbId();
    }
}
