package com.smartqa.knowledge.service;

import com.smartqa.common.config.CustomerServiceProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.knowledge.domain.dos.AiCsKnowledgeBaseDO;
import com.smartqa.knowledge.domain.mapper.AiCsKnowledgeBaseMapper;
import com.smartqa.knowledge.model.vo.customer.KnowledgeBaseCreateReqVO;
import com.smartqa.knowledge.model.vo.customer.KnowledgeBaseDetailVO;
import com.smartqa.knowledge.model.vo.customer.KnowledgeBaseUpdateReqVO;
import com.smartqa.knowledge.model.vo.customer.KnowledgeBaseVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 知识库 —— 「有哪些知识库」「默认是哪个」「增删改查」的答案都在这儿。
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
 *
 * <p>⚠️ <b>删库的两条红线</b>(在 {@link #delete} 里挡):
 * <ul>
 *   <li>默认知识库({@code code='default'})不许删 —— 它是「没带知识库 ID」时的兜底归属;</li>
 *   <li>名下还有文件的库不许删 —— 先删文件再删库,不然文件表的 {@code kb_id} 全指向一个
 *       不存在的库,按库过滤的检索从此查不到它们(孤儿数据)。</li>
 * </ul>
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
     * 客服配置 —— 取「当前默认 embedding 模型」(建库时 embeddingModel 留空就用它)
     */
    private final CustomerServiceProperties properties;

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

    public KnowledgeBaseService(AiCsKnowledgeBaseMapper mapper, CustomerServiceProperties properties) {
        this.mapper = mapper;
        this.properties = properties;
    }

    /**
     * 新建知识库。
     *
     * <p>⚠️ <b>{@code code} 缺省时自动生成</b>({@code kb_时间戳_随机数}),保证不撞
     * 表上的唯一约束;用户自己传的编码要全局唯一,{@code default} 是系统保留的。
     *
     * <p>⚠️ <b>{@code embeddingModel} 留空时用当前默认模型</b>
     * ({@code app.customer-service.embedding.model})—— 这一列虽然目前向量化没真用它,
     * 但详情页要展示「这个库用什么模型」,不能留空给前端看。
     *
     * @param req 名字(必填)+ 可选字段
     * @return 建好的知识库详情(三个统计数都是 0)
     */
    public KnowledgeBaseDetailVO create(KnowledgeBaseCreateReqVO req) {
        // ⚠️ name 的 @NotBlank 在 controller 入口挡;这里再兜一道(防绕过 controller 的调用)
        String name = (req.getName() == null) ? "" : req.getName().trim();
        if (name.isEmpty()) {
            throw new BizException(ResponseCodeEnum.KB_NAME_EMPTY);
        }
        String code = (req.getCode() == null || req.getCode().isBlank())
                ? generateCode() : req.getCode().trim();
        if (AiCsKnowledgeBaseMapper.DEFAULT_KB_CODE.equals(code)) {
            // ⚠️ default 是「默认知识库」专用的编码:真建出来,「没带知识库 ID」的口径就乱了
            throw new BizException(ResponseCodeEnum.KB_CODE_RESERVED);
        }
        if (mapper.selectIdByCode(code) != null) {
            throw new BizException(ResponseCodeEnum.KB_CODE_DUPLICATED);
        }
        String embeddingModel = (req.getEmbeddingModel() == null || req.getEmbeddingModel().isBlank())
                ? properties.getEmbedding().getModel() : req.getEmbeddingModel().trim();

        AiCsKnowledgeBaseDO row = AiCsKnowledgeBaseDO.builder()
                .code(code)
                .name(name)
                .description(req.getDescription())
                .embeddingModel(embeddingModel)
                .enabled(true)
                .build();
        // ⚠️ 时间列是数据库默认值(CURRENT_TIMESTAMP + 触发器),插入时别自己填 ——
        //    MyBatis Plus 对 null 字段不生成 SQL 片段,正好落库默认值
        mapper.insert(row);
        log.info("[kb] 新建知识库:id={}, code={}, name={}", row.getId(), code, name);
        return detail(row.getId());
    }

    /**
     * 更新知识库 —— <b>只改传了的字段</b>(动态更新)。
     *
     * <p>⚠️ <b>实现方式</b>:把「要改的字段」填进实体,没传的字段保持 null ——
     * MyBatis Plus 的 updateById 默认按非 null 字段拼 SET(见 Mapper 类注释),
     * 不会把没传的字段覆盖成 null。
     *
     * <p>⚠️ <b>{@code code} 不允许改</b>:见 {@link KnowledgeBaseUpdateReqVO} 的说明。
     *
     * @param req 知识库 ID(必填)+ 要改的字段
     * @return true = 改到了
     */
    public boolean update(KnowledgeBaseUpdateReqVO req) {
        if (mapper.selectById(req.getId()) == null) {
            throw new BizException(ResponseCodeEnum.KB_NOT_FOUND);
        }
        AiCsKnowledgeBaseDO patch = new AiCsKnowledgeBaseDO();
        patch.setId(req.getId());
        if (req.getName() != null) {
            if (req.getName().isBlank()) {
                throw new BizException(ResponseCodeEnum.KB_NAME_EMPTY);
            }
            patch.setName(req.getName().trim());
        }
        if (req.getDescription() != null) {
            patch.setDescription(req.getDescription());
        }
        if (req.getEmbeddingModel() != null) {
            patch.setEmbeddingModel(req.getEmbeddingModel());
        }
        if (req.getEnabled() != null) {
            patch.setEnabled(req.getEnabled());
        }
        boolean updated = mapper.updateById(patch) > 0;
        log.info("[kb] 更新知识库:id={}, updated={}", req.getId(), updated);
        return updated;
    }

    /**
     * 删除知识库 —— <b>两条红线</b>:默认库不许删、名下有文件的不许删。
     *
     * <p>⚠️ <b>为什么有文件就不许删</b>:文件表的 {@code kb_id} 有外键指过来,
     * 删库之后那些文件就「属于一个不存在的库」—— 检索按库过滤时永远查不到它们,
     * 上传页的下拉框里也再没这个库,想删文件都找不到入口。先删文件再删库,不留孤儿。
     *
     * <p>⚠️ <b>「名下有文件」包括还在传的</b>(大文件传一半的上传会话):那种会话
     * 合并时会把文件落进这个库,只数已入库的会漏掉它(见 Mapper 的 {@code countFilesUnderKb})。
     *
     * @param id 知识库 ID
     * @return true = 删掉了
     */
    public boolean delete(Long id) {
        AiCsKnowledgeBaseDO row = mapper.selectById(id);
        if (row == null) {
            throw new BizException(ResponseCodeEnum.KB_NOT_FOUND);
        }
        if (AiCsKnowledgeBaseMapper.DEFAULT_KB_CODE.equals(row.getCode())) {
            throw new BizException(ResponseCodeEnum.KB_DEFAULT_CANT_DELETE);
        }
        long fileCount = mapper.countFilesUnderKb(id);
        if (fileCount > 0) {
            // ⚠️ 数量拼进文案:用户得知道还剩几个文件没删,才能照着删
            throw new BizException(ResponseCodeEnum.KB_HAS_FILES.getErrorCode(),
                    "该知识库下还有 " + fileCount + " 个文件，请先删除文件");
        }
        boolean deleted = mapper.deleteById(id) > 0;
        log.info("[kb] 删除知识库:id={}, code={}, deleted={}", id, row.getCode(), deleted);
        return deleted;
    }

    /**
     * 知识库详情 —— 基本信息 + 名下文件的统计(文件数 / 切片数 / 向量数)。
     *
     * <p>⚠️ <b>统计是实时查的</b>,不缓存:文件在持续上传、向量化,统计数过几分钟就变了。
     *
     * @param id 知识库 ID
     * @return 详情(带统计)
     */
    public KnowledgeBaseDetailVO detail(Long id) {
        KnowledgeBaseDetailVO detail = mapper.selectDetailWithStats(id);
        if (detail == null) {
            throw new BizException(ResponseCodeEnum.KB_NOT_FOUND);
        }
        Long defaultKbId = defaultKbId();
        detail.setDefaultKb(defaultKbId != null && defaultKbId.equals(detail.getId()));
        return detail;
    }

    /**
     * 列出<b>全部</b>知识库(含停用的)+ 每个库名下的文件统计 —— 知识库管理页的列表。
     *
     * <p>⚠️ <b>和 {@link #listEnabled} 的分工</b>:那个是「上传页下拉框的选项」
     * (只要启用中的、字段少);这个是「管理页的行」(停用的也要看得见,不然没法重新启用)。
     * <b>现有 {@code GET /v1/knowledge-bases/list} 的行为不变</b>,这是新增的接口。
     */
    public List<KnowledgeBaseDetailVO> listAll() {
        // ⚠️ **顺序有讲究**:defaultKbId() 可能会「顺手补建」默认知识库,
        //    它必须跑在 selectAllWithStats() **之前** —— 反过来的话,
        //    补建出来的那一行这一轮查不到,管理页第一次打开会少一行。
        Long defaultKbId = defaultKbId();
        List<KnowledgeBaseDetailVO> rows = mapper.selectAllWithStats();
        rows.forEach(row -> row.setDefaultKb(defaultKbId != null && defaultKbId.equals(row.getId())));
        return rows;
    }

    /**
     * 生成一个不重复的知识库编码 —— {@code kb_时间戳_随机数}。
     *
     * <p>⚠️ <b>为什么带随机数</b>:两个用户同毫秒建库,纯时间戳会撞表上的唯一约束。
     * 随机后缀把碰撞概率压到几乎为零;万一真撞了,重试几次(最多 3 次)。
     */
    private String generateCode() {
        for (int i = 0; i < 3; i++) {
            String candidate = "kb_" + System.currentTimeMillis()
                    + "_" + ThreadLocalRandom.current().nextInt(1000, 10000);
            if (mapper.selectIdByCode(candidate) == null) {
                return candidate;
            }
        }
        // 3 次都撞上(概率可忽略不计):宁报错也别把重复编码插进库
        throw new BizException(ResponseCodeEnum.SYSTEM_ERROR);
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
