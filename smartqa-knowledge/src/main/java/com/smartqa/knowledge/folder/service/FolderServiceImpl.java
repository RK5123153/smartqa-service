package com.smartqa.knowledge.folder.service;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.knowledge.domain.mapper.AiCsKnowledgeBaseMapper;
import com.smartqa.knowledge.domain.mapper.KnowledgeFolderMapper;
import com.smartqa.knowledge.enums.FileListStatusEnum;
import com.smartqa.knowledge.folder.support.FolderPathSupport;
import com.smartqa.knowledge.model.vo.folder.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 知识库文件夹树的实现 —— <b>路径串模型</b>(照抄 WeKnora)。
 *
 * <p>⚠️ <b>树怎么查出来的:一条 SQL + 内存组树,不 N+1</b>。
 * 先用一条 {@code GROUP BY folder_path} 把「每个文件夹有多少直属文件」捞出来
 * (见 {@code KnowledgeFolderMapper#countByFolder}),再在内存里按 {@code "/"} 拆段、把
 * 沿途的文件夹都建出来:
 * <pre>
 *   文件在 a/b/c  →  建出 a、a/b、a/b/c 三个节点
 * </pre>
 * —— 文件夹<b>不需要自己有一行</b>,它是路径段推出来的(和 WeKnora 一样)。
 * 最后自底向上算 {@code totalCount}(含子目录的文件数),再按名字排序。
 *
 * <p>⚠️ <b>为什么不用递归 CTE</b>:PG 8 的 {@code WITH RECURSIVE} 能做,但它只能按<b>行</b>递归 ——
 * 而文件夹根本不是行(路径串模型)。要递归的是「路径的前缀」,那是字符串运算,
 * 在 Java 里一次 map 拼完更直白,也更好测。数据量是「一个知识库的文件数」这个量级,
 * 一次全量拉回内存完全扛得住。
 *
 * <p>⚠️ <b>根目录用空串</b>:{@code folder_path = ''} 就是「直接放在知识库根下」。
 * 老数据这一列是 NULL,SQL 里一律 {@code COALESCE(folder_path, '')} 归一。
 */
@Service
@Slf4j
public class FolderServiceImpl implements FolderService {

    /**
     * 单批移动的文件数上限 —— 和 WeKnora 一致(200)
     */
    private static final int MAX_MOVE_BATCH = 200;

    /**
     * 文件夹 Mapper
     */
    private final KnowledgeFolderMapper folderMapper;

    /**
     * 知识库 Mapper(校验知识库存不存在)
     */
    private final AiCsKnowledgeBaseMapper kbMapper;

    public FolderServiceImpl(KnowledgeFolderMapper folderMapper, AiCsKnowledgeBaseMapper kbMapper) {
        this.folderMapper = folderMapper;
        this.kbMapper = kbMapper;
    }

    /**
     * ID 去重 + 去掉 null —— 前端可能把同一个文件点两次
     */
    private static List<Long> distinctIds(List<Long> raw) {
        List<Long> ids = new ArrayList<>();
        if (raw == null) {
            return ids;
        }
        for (Long id : raw) {
            if (id != null && !ids.contains(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    /**
     * ID 列表 → JSON 数组文本 —— 用来喂 {@code jsonb_array_elements}
     */
    private static String toJsonArray(List<Long> ids) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(ids.get(i));
        }
        return sb.append(']').toString();
    }

    /**
     * 路径的层级数(根目录算 0 层)
     */
    private static int depthOf(String path) {
        if (path == null || path.isEmpty()) {
            return 0;
        }
        int depth = 1;
        for (int i = 0; i < path.length(); i++) {
            if (path.charAt(i) == '/') {
                depth++;
            }
        }
        return depth;
    }

    /**
     * 同一层按名字排(和 WeKnora 一致)
     */
    private static void sortByName(List<FolderNodeVO> nodes) {
        nodes.sort(Comparator.comparing(FolderNodeVO::getName));
    }

    /**
     * 补上状态的中文说明 —— 状态码和既有文件列表同一套
     */
    private static FileItemVO fillStatusDesc(FileItemVO vo) {
        int status = FileListStatusEnum.ofMdStatus(vo.getStatus());
        FileListStatusEnum statusEnum = FileListStatusEnum.of(status);
        vo.setStatus(status);
        vo.setStatusDesc((statusEnum != null) ? statusEnum.getDescription() : null);
        return vo;
    }

    // ────────────────────────── 内部方法 ──────────────────────────

    @Override
    public FolderTreeVO tree(Long kbId) {
        requireKb(kbId);
        List<KnowledgeFolderMapper.FolderCountRow> rows = folderMapper.countByFolder(kbId);

        // ── 1. 按路径拆段,建出所有文件夹节点 ────────────────────────────
        //  path → 节点。用 LinkedHashMap 是为了让同一层的插入顺序稳定(最后还会按名字排序)。
        Map<String, FolderNodeVO> nodes = new LinkedHashMap<>();
        long rootDocumentCount = 0L;
        long totalDocumentCount = 0L;
        for (KnowledgeFolderMapper.FolderCountRow row : rows) {
            String path = (row.getFolderPath() == null) ? FolderPathSupport.ROOT : row.getFolderPath();
            long count = (row.getDocumentCount() == null) ? 0L : row.getDocumentCount();
            totalDocumentCount += count;
            if (path.isEmpty()) {
                // ⚠️ 根目录不是一个节点 —— 它是「没有文件夹」的那一批文件
                rootDocumentCount += count;
                continue;
            }
            StringBuilder current = new StringBuilder();
            for (String segment : path.split(FolderPathSupport.SEPARATOR)) {
                if (current.length() > 0) {
                    current.append(FolderPathSupport.SEPARATOR);
                }
                current.append(segment);
                String nodePath = current.toString();
                FolderNodeVO node = nodes.get(nodePath);
                if (node == null) {
                    node = FolderNodeVO.builder()
                            .path(nodePath)
                            .name(segment)
                            .documentCount(0L)
                            .totalCount(0L)
                            .children(new ArrayList<>())
                            .build();
                    nodes.put(nodePath, node);
                }
                if (nodePath.equals(path)) {
                    // 只有「路径完全等于这一行」的那个节点才是直属文件数;
                    // 中途建出来的父节点直属数是 0(它们只是路径段)
                    node.setDocumentCount(count);
                }
            }
        }

        // ── 2. 挂到父节点上 ─────────────────────────────────────────────
        List<FolderNodeVO> roots = new ArrayList<>();
        for (FolderNodeVO node : nodes.values()) {
            String parentPath = FolderPathSupport.parentOf(node.getPath());
            FolderNodeVO parent = nodes.get(parentPath);
            if (parent == null) {
                roots.add(node);
            } else {
                parent.getChildren().add(node);
            }
        }

        // ── 3. 自底向上算 totalCount(含子目录)─────────────────────────
        //  按深度从深到浅处理:子节点一定比父节点深,所以轮到某个节点时,
        //  它的子节点的 totalCount 都已经算好了。
        List<FolderNodeVO> byDepthDesc = new ArrayList<>(nodes.values());
        byDepthDesc.sort(Comparator.comparingInt((FolderNodeVO n) -> depthOf(n.getPath())).reversed());
        for (FolderNodeVO node : byDepthDesc) {
            long total = node.getDocumentCount();
            for (FolderNodeVO child : node.getChildren()) {
                total += child.getTotalCount();
            }
            node.setTotalCount(total);
        }

        // ── 4. 排序:同一层按名字排(和 WeKnora 一致)────────────────────
        sortByName(roots);
        byDepthDesc.forEach(node -> sortByName(node.getChildren()));

        log.info("[folder] 文件夹树 kbId={} 根目录文件={} 全库文件={} 文件夹数={}",
                kbId, rootDocumentCount, totalDocumentCount, nodes.size());
        return FolderTreeVO.builder()
                .rootDocumentCount(rootDocumentCount)
                .totalDocumentCount(totalDocumentCount)
                .folders(roots)
                .build();
    }

    @Override
    public FolderMoveResultVO move(FolderMoveReqVO req) {
        Long kbId = requireKb(req.getKbId());

        // ── 1. 入参体检 ──────────────────────────────────────────────────
        List<Long> ids = distinctIds(req.getIds());
        if (ids.isEmpty()) {
            throw FolderPathSupport.invalid("文件列表不能为空");
        }
        if (ids.size() > MAX_MOVE_BATCH) {
            throw FolderPathSupport.invalid("单批最多移动 " + MAX_MOVE_BATCH + " 个文件");
        }
        String targetPath = FolderPathSupport.normalize(req.getTargetPath());

        // ── 2. 跨库移动校验 ──────────────────────────────────────────────
        //  文件夹是知识库内部的:把 A 库的文件挂到 B 库的文件夹下,在语义上等于
        //  「凭空给 B 库多了一个文件」。WeKnora 也是这么挡的
        //  (internal/handler/knowledge.go:1684-1687 校验所有 id 都属于目标 KB)。
        String idsJson = toJsonArray(ids);
        long owned = folderMapper.countOwnedFiles(kbId, idsJson);
        if (owned != ids.size()) {
            throw FolderPathSupport.invalid("有 " + (ids.size() - owned)
                    + " 个文件不属于该知识库,不能跨知识库移动");
        }

        // ── 3. 搬 ───────────────────────────────────────────────────────
        int moved = folderMapper.moveFiles(kbId, idsJson, targetPath);
        log.info("[folder] 移动文件 kbId={} 个数={} → 目标路径=[{}] 实际移动={}",
                kbId, ids.size(), targetPath, moved);
        return FolderMoveResultVO.builder().moved(moved).build();
    }

    @Override
    public FolderRenameResultVO rename(FolderRenameReqVO req) {
        Long kbId = requireKb(req.getKbId());

        // ── 1. 原路径 ────────────────────────────────────────────────────
        String oldPath = FolderPathSupport.normalize(req.getPath());
        if (oldPath.isEmpty()) {
            // 根目录没有「上一级」,改名无从谈起
            throw FolderPathSupport.invalid("根目录不能重命名");
        }
        if (!folderMapper.existsUnder(kbId, oldPath, oldPath.length())) {
            throw new BizException(ResponseCodeEnum.FOLDER_NOT_FOUND);
        }

        // ── 2. 新路径 ────────────────────────────────────────────────────
        //  传了 newPath 就以它为准(可以把文件夹搬到别的父目录下),
        //  没传就按「原路径的父目录 + 新名字」算(原地改名)。
        String newPath;
        if (req.getNewPath() != null && !req.getNewPath().trim().isEmpty()) {
            newPath = FolderPathSupport.normalize(req.getNewPath());
        } else {
            String newName = FolderPathSupport.normalizeName(req.getNewName());
            newPath = FolderPathSupport.join(FolderPathSupport.parentOf(oldPath), newName);
        }

        // ── 3. 改名到它自己 ──────────────────────────────────────────────
        //  「把 a 改名成 a」是空操作,直接回原路径(幂等),不算错。
        if (newPath.equals(oldPath)) {
            return FolderRenameResultVO.builder().path(oldPath).build();
        }
        // ⚠️ 「把 a 搬到 a/b 底下」= 往自己的子树里搬 —— 改前缀时新旧路径会互相吞掉,
        //    必须挡住。路径串模型不会有「父子指针成环」,但这种「自己搬进自己」照样是环。
        if (FolderPathSupport.isUnder(newPath, oldPath)) {
            throw FolderPathSupport.invalid("不能把文件夹移动到它自己的子目录下");
        }

        // ── 4. 同级重名 ──────────────────────────────────────────────────
        if (folderMapper.existsUnder(kbId, newPath, newPath.length())) {
            throw new BizException(ResponseCodeEnum.FOLDER_NAME_DUPLICATED);
        }

        // ── 5. 一条 UPDATE 换掉整棵子树的前缀 ───────────────────────────
        int affected = folderMapper.renameSubtree(kbId, oldPath, oldPath.length(), newPath);
        log.info("[folder] 重命名文件夹 kbId={} [{}] → [{}] 影响文件={}",
                kbId, oldPath, newPath, affected);
        return FolderRenameResultVO.builder().path(newPath).build();
    }

    @Override
    public PageResponse<FileItemVO> listFiles(FolderFileListReqVO req) {
        Long kbId = requireKb(req.getKbId());
        String path = FolderPathSupport.normalize(req.getPath());

        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        // ⚠️ offset 用 long 算:页码没有上限,(current - 1) * size 在 int 里会溢出成负数,
        //    PostgreSQL 直接报 "OFFSET must not be negative" —— 一个坏请求变成 500。
        long offset = (long) (current - 1) * size;

        List<FileItemVO> rows = folderMapper.listFilesByFolder(kbId, path, size, offset);
        // ⚠️ 总数的过滤条件必须和上面一字不差,否则分页条上的总数对不上
        long total = folderMapper.countFilesByFolder(kbId, path);

        List<FileItemVO> files = rows.stream().map(FolderServiceImpl::fillStatusDesc).toList();
        log.info("[folder] 文件夹文件列表 kbId={} 路径=[{}] current={} size={} 返回 {} 条(共 {} 条)",
                kbId, path, current, size, files.size(), total);
        return PageResponse.of(files, total, current, size);
    }

    @Override
    public FolderDeleteResultVO delete(FolderDeleteReqVO req) {
        Long kbId = requireKb(req.getKbId());
        String path = FolderPathSupport.normalize(req.getPath());

        // ⚠️ 根目录是「系统文件夹」—— 删了它等于把整个知识库的文件全倒出来
        if (path.isEmpty()) {
            throw new BizException(ResponseCodeEnum.FOLDER_CANT_DELETE);
        }
        if (!folderMapper.existsUnder(kbId, path, path.length())) {
            throw new BizException(ResponseCodeEnum.FOLDER_NOT_FOUND);
        }

        // ⚠️ 路径串模型没有「文件夹行」可删 —— 删文件夹 = 里面的文件全部挪到根目录。
        //    一条前缀重写的 UPDATE 就能把整棵子树拍平,不会留下孤儿行(压根就没有文件夹行)。
        int moved = folderMapper.renameSubtree(kbId, path, path.length(), FolderPathSupport.ROOT);
        log.info("[folder] 删除文件夹 kbId={} 路径=[{}] → 文件挪到根目录,共 {} 个", kbId, path, moved);
        return FolderDeleteResultVO.builder().movedToRoot(moved).build();
    }

    /**
     * 知识库必须存在 —— 不存在就是 20022。
     *
     * <p>⚠️ <b>先查存在性再干活</b>:不然会拿着一个不存在的库 ID 去 UPDATE,
     * 结果是「移动了 0 个文件」—— 用户以为成功了,其实什么都没发生。
     */
    private Long requireKb(Long kbId) {
        if (kbId == null) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID);
        }
        if (kbMapper.selectById(kbId) == null) {
            throw new BizException(ResponseCodeEnum.KB_NOT_FOUND);
        }
        return kbId;
    }
}
