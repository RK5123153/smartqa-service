package com.smartqa.knowledge.domain.mapper;

import com.smartqa.knowledge.model.vo.folder.FileItemVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 知识库文件夹的 Mapper —— <b>路径串模型</b>(照抄 WeKnora)。
 *
 * <p>⚠️ <b>没有「文件夹表」,所以这里全是围绕 {@code folder_path} 这一列的查询</b>:
 * 树 = 一条 {@code GROUP BY folder_path} 的聚合,移动 = 一条 {@code UPDATE ... SET folder_path = ?},
 * 改子树 = 一条前缀重写的 {@code UPDATE}。
 *
 * <p>⚠️ <b>数据源是 {@code t_ai_customer_service_md_storage}(知识库文件表)</b>,
 * 不是 {@code t_ai_customer_service_file_storage}(那是分片上传会话表)——
 * 「知识库文档」在前者,文件夹树挂的是文档。
 *
 * <p>⚠️ <b>前缀匹配一律用 {@code substring(...)} 而不是 {@code LIKE}</b>:
 * {@code LIKE} 里 {@code %} / {@code _} 是通配符,而文件夹名是用户起的,完全可能带这两个字符 ——
 * 用 {@code LIKE} 会把 {@code ab} 也算进 {@code a} 的子树里(「往自己子树里搬」的环就是这么来的)。
 * {@code substring(folder_path, 1, len + 1) = prefix || '/'} 是按段边界精确匹配的。
 */
public interface KnowledgeFolderMapper {

    /**
     * 按文件夹聚合文件数 —— <b>取树的唯一一条 SQL</b>(不 N+1)。
     *
     * <p>⚠️ <b>{@code COALESCE(folder_path, '')}</b>:老数据的这一列是 NULL,
     * 而根目录的规范形式是空串 —— 不归一的话,根目录的文件会变成一个「NULL 文件夹」。
     *
     * @param kbId 知识库 ID
     * @return 每个文件夹一行(路径 + 该文件夹直属的文件数)
     */
    @Select("""
            SELECT COALESCE(folder_path, '') AS folder_path,
                   count(*)::bigint          AS document_count
              FROM t_ai_customer_service_md_storage
             WHERE deleted = false
               AND kb_id = CAST(#{kbId} AS bigint)
             GROUP BY COALESCE(folder_path, '')
            """)
    List<FolderCountRow> countByFolder(@Param("kbId") Long kbId);

    /**
     * 这个文件夹(子树)里还有没有文件 —— 判「文件夹存不存在」「同级有没有同名」都用它。
     *
     * <p>⚠️ <b>「子树里有文件」就算这个文件夹存在</b>:
     * 只有 {@code a/b} 里有文件时,{@code a} 和 {@code a/b} 这两个文件夹都存在
     * (树是按路径段推出来的,不需要每个文件夹都有一行)。
     *
     * @param kbId 知识库 ID
     * @param path 文件夹路径(已规范化)
     * @return true = 存在
     */
    @Select("""
            SELECT EXISTS (
                SELECT 1 FROM t_ai_customer_service_md_storage
                 WHERE deleted = false
                   AND kb_id = CAST(#{kbId} AS bigint)
                   AND (
                        COALESCE(folder_path, '') = CAST(#{path} AS text)
                     OR substring(COALESCE(folder_path, ''), 1, CAST(#{pathLength} AS int) + 1)
                        = CAST(#{path} AS text) || '/'
                   )
            )
            """)
    boolean existsUnder(@Param("kbId") Long kbId,
                        @Param("path") String path,
                        @Param("pathLength") int pathLength);

    /**
     * 这批文件里,有几件是<b>属于这个知识库</b>的 —— 挡「跨库移动」用。
     *
     * <p>⚠️ <b>数量对不上就说明有文件不属于这个库</b>(或者已经被删了):
     * 文件夹是知识库内部的,文件从 A 库搬到 B 库在语义上是「凭空多一个文件」,
     * WeKnora 也是这么挡的({@code internal/handler/knowledge.go:1684-1687})。
     *
     * @param kbId    知识库 ID
     * @param idsJson 文件 ID 数组(JSON 文本)
     * @return 属于该知识库且未删除的文件数
     */
    @Select("""
            SELECT count(*)::bigint FROM t_ai_customer_service_md_storage
             WHERE deleted = false
               AND kb_id = CAST(#{kbId} AS bigint)
               AND id IN (
                     SELECT (j::text)::bigint
                       FROM jsonb_array_elements(CAST(#{idsJson} AS jsonb)) AS j
                   )
            """)
    long countOwnedFiles(@Param("kbId") Long kbId, @Param("idsJson") String idsJson);

    /**
     * 把一批文件移到目标文件夹 —— 只改 {@code folder_path} 一列。
     *
     * <p>⚠️ <b>{@code kb_id} 必须出现在 WHERE 里</b>:万一上层校验漏了,
     * 这一条也能把「搬别的库的文件」挡在门外(双保险)。
     *
     * @param kbId       知识库 ID
     * @param idsJson    文件 ID 数组(JSON 文本)
     * @param targetPath 目标文件夹路径(空串 = 根目录)
     * @return 实际改动的行数
     */
    @Update("""
            UPDATE t_ai_customer_service_md_storage
               SET folder_path = CAST(#{targetPath} AS text),
                   update_time = now()
             WHERE deleted = false
               AND kb_id = CAST(#{kbId} AS bigint)
               AND id IN (
                     SELECT (j::text)::bigint
                       FROM jsonb_array_elements(CAST(#{idsJson} AS jsonb)) AS j
                   )
            """)
    int moveFiles(@Param("kbId") Long kbId,
                  @Param("idsJson") String idsJson,
                  @Param("targetPath") String targetPath);

    /**
     * 给一整棵子树换前缀 —— <b>重命名 / 移动文件夹就是这一条 UPDATE</b>。
     *
     * <p>⚠️ <b>前缀重写而不是「逐层递归改」</b>:
     * 子树有多深、有多少文件,SQL 复杂度都是常数 —— 一条语句搞定,不用在 Java 里递归拼路径。
     *
     * <p>⚠️ <b>新前缀为空串 = 整棵子树的文件全部落到根目录</b>({@code folder_path = ''}),
     * 不是「上移一级」—— 「删掉文件夹」这个动作的语义就是「里面的文件全挪到根目录」,
     * 挪到 {@code a/b} 那种地方等于把删除变成了改名。
     *
     * @param kbId      知识库 ID
     * @param oldPrefix 旧前缀(已规范化,非空)
     * @param oldLength 旧前缀长度
     * @param newPrefix 新前缀(空串 = 根目录)
     * @return 实际改动的行数
     */
    @Update("""
            UPDATE t_ai_customer_service_md_storage
               SET folder_path = CASE
                     WHEN CAST(#{newPrefix} AS text) = '' THEN ''
                     ELSE CAST(#{newPrefix} AS text)
                          || substring(COALESCE(folder_path, ''), CAST(#{oldLength} AS int) + 1)
                   END,
                   update_time = now()
             WHERE deleted = false
               AND kb_id = CAST(#{kbId} AS bigint)
               AND (
                    COALESCE(folder_path, '') = CAST(#{oldPrefix} AS text)
                 OR substring(COALESCE(folder_path, ''), 1, CAST(#{oldLength} AS int) + 1)
                    = CAST(#{oldPrefix} AS text) || '/'
               )
            """)
    int renameSubtree(@Param("kbId") Long kbId,
                      @Param("oldPrefix") String oldPrefix,
                      @Param("oldLength") int oldLength,
                      @Param("newPrefix") String newPrefix);

    /**
     * 列某个文件夹里的文件(直属,不含子文件夹)。
     *
     * @param kbId   知识库 ID
     * @param path   文件夹路径(空串 = 根目录)
     * @param limit  一页多少条
     * @param offset 跳过多少条
     */
    @Select("""
            SELECT id,
                   original_file_name,
                   file_size,
                   status,
                   chunk_count,
                   vector_count,
                   remark,
                   error_msg,
                   COALESCE(folder_path, '') AS folder_path,
                   create_time,
                   update_time
              FROM t_ai_customer_service_md_storage
             WHERE deleted = false
               AND kb_id = CAST(#{kbId} AS bigint)
               AND COALESCE(folder_path, '') = CAST(#{path} AS text)
             ORDER BY create_time DESC, id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<FileItemVO> listFilesByFolder(@Param("kbId") Long kbId,
                                       @Param("path") String path,
                                       @Param("limit") int limit,
                                       @Param("offset") long offset);

    /**
     * 数某个文件夹里的文件 —— <b>过滤条件必须和 {@link #listFilesByFolder} 一字不差</b>,
     * 否则分页条上的总数会和翻到底的条数对不上。
     */
    @Select("""
            SELECT count(*)::bigint
              FROM t_ai_customer_service_md_storage
             WHERE deleted = false
               AND kb_id = CAST(#{kbId} AS bigint)
               AND COALESCE(folder_path, '') = CAST(#{path} AS text)
            """)
    long countFilesByFolder(@Param("kbId") Long kbId, @Param("path") String path);

    /**
     * 聚合结果的一行 —— 文件夹路径 + 直属文件数。
     *
     * <p>⚠️ <b>这是 Mapper 内部的行类型,不是接口出参</b>:
     * 出参是 {@code FolderNodeVO} / {@code FolderTreeVO}(在 VO 包里)。
     */
    class FolderCountRow {

        /**
         * 文件夹路径(根目录是空串)
         */
        private String folderPath;

        /**
         * 直属文件数
         */
        private Long documentCount;

        public String getFolderPath() {
            return folderPath;
        }

        public void setFolderPath(String folderPath) {
            this.folderPath = folderPath;
        }

        public Long getDocumentCount() {
            return documentCount;
        }

        public void setDocumentCount(Long documentCount) {
            this.documentCount = documentCount;
        }
    }
}
