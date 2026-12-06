package com.smartqa.knowledge.domain.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.Instant;
import java.util.List;

/**
 * 任务队列的 Mapper —— <b>没有队列表</b>,队列状态是从真实业务表聚合出来的。
 *
 * <p>⚠️ <b>为什么没有队列表</b>:本项目的「队列」就是知识入库流水线本身 ——
 * 文件表({@code t_ai_customer_service_md_storage})的 {@code status} 列就是任务的排队状态,
 * 上传会话表({@code t_ai_customer_service_file_storage})的 {@code status} 列是上传队列的状态。
 * 再单独建一张队列表,等于把同一件事记两遍,还得保证两边一致。
 *
 * <p>⚠️ <b>所以这里的每个数字都来自真实表查询</b> —— 没有一个常量是编出来的。
 * 采不到的维度(归档数、重试数、内存占用)一律给 0,含义是「这个维度不存在」。
 */
public interface RuntimeQueueMapper {

    /**
     * 向量化队列的统计 —— 知识库文件表按状态分组。
     *
     * <p>⚠️ <b>平均时延是真实算出来的</b>:已完成任务(状态 2)的
     * {@code (update_time - create_time)} 均值,单位毫秒。
     * 没做完的任务不进平均值 —— 把「还在跑的」也算进去,平均值会被拖得没有意义。
     *
     * <p>⚠️ <b>它是端到端时延(含排队等待),不是纯处理耗时</b>:
     * 本项目没有单独记「开始处理 / 处理结束」两个时刻,只能这么近似。
     */
    @Select("""
            SELECT count(*)::bigint                                            AS size,
                   count(*) FILTER (WHERE status = 0)::bigint                   AS pending,
                   count(*) FILTER (WHERE status = 1)::bigint                   AS active,
                   count(*) FILTER (WHERE status = 2)::bigint                   AS completed,
                   count(*) FILTER (WHERE status = 3)::bigint                   AS failed,
                   COALESCE(ROUND(AVG(EXTRACT(EPOCH FROM (update_time - create_time)) * 1000)
                       FILTER (WHERE status = 2)), 0)::bigint                  AS latency_ms
              FROM t_ai_customer_service_md_storage
             WHERE deleted = false
            """)
    QueueStatRow vectorizeStats();

    /**
     * 上传队列的统计 —— 上传会话表按状态分组。
     *
     * <p>⚠️ <b>上传会话的状态码和知识库文件不是一套</b>
     * (0上传中 1待处理 2向量化中 3已完成 4失败),见 {@code AiCustomerServiceFileStatusEnum}。
     *
     * <p>⚠️ {@code chunk_count} 是 {@code t_file_chunk_info} 的总行数 —— 已落盘的分片总数,
     * 是这条队列「占了多少磁盘」的真实指标。
     */
    @Select("""
            SELECT s.size,
                   s.pending,
                   s.active,
                   s.completed,
                   s.failed,
                   s.latency_ms,
                   (SELECT count(*)::bigint FROM t_file_chunk_info) AS chunk_count
              FROM (
                    SELECT count(*)::bigint                                          AS size,
                           count(*) FILTER (WHERE status = 1)::bigint                 AS pending,
                           count(*) FILTER (WHERE status IN (0, 2))::bigint           AS active,
                           count(*) FILTER (WHERE status = 3)::bigint                 AS completed,
                           count(*) FILTER (WHERE status = 4)::bigint                 AS failed,
                           COALESCE(ROUND(AVG(EXTRACT(EPOCH FROM (update_time - create_time)) * 1000)
                               FILTER (WHERE status = 3)), 0)::bigint                AS latency_ms
                      FROM t_ai_customer_service_file_storage
                     WHERE deleted = false
              ) s
            """)
    QueueStatRow uploadStats();

    /**
     * 列向量化的任务(知识库文件)。
     *
     * <p>⚠️ <b>游标是 ID</b>:{@code id > cursor} —— 任务列表一直在动,
     * 用页码会漂,游标不会。
     *
     * @param statusJson 要过滤的状态码数组(JSON 文本);null = 不按状态过滤
     * @param cursor     游标(上一页最后一条的 ID);null = 从头开始
     * @param limit      一页多少条
     */
    @Select("""
            SELECT id::text              AS id,
                   original_file_name     AS name,
                   status,
                   error_msg,
                   chunk_count,
                   vector_count,
                   create_time,
                   update_time
              FROM t_ai_customer_service_md_storage
             WHERE deleted = false
               AND (CAST(#{statusJson} AS text) IS NULL
                    OR status IN (
                        SELECT (j::text)::int
                          FROM jsonb_array_elements(CAST(#{statusJson} AS jsonb)) AS j
                    ))
               AND (CAST(#{cursor} AS bigint) IS NULL OR id > CAST(#{cursor} AS bigint))
             ORDER BY id
             LIMIT #{limit}
            """)
    List<RuntimeTaskRow> listVectorizeTasks(@Param("statusJson") String statusJson,
                                            @Param("cursor") Long cursor,
                                            @Param("limit") int limit);

    /**
     * 列上传队列的任务(分片上传会话)。
     */
    @Select("""
            SELECT id::text          AS id,
                   file_name          AS name,
                   status,
                   error_msg,
                   NULL::int          AS chunk_count,
                   NULL::int          AS vector_count,
                   create_time,
                   update_time
              FROM t_ai_customer_service_file_storage
             WHERE deleted = false
               AND (CAST(#{statusJson} AS text) IS NULL
                    OR status IN (
                        SELECT (j::text)::int
                          FROM jsonb_array_elements(CAST(#{statusJson} AS jsonb)) AS j
                    ))
               AND (CAST(#{cursor} AS bigint) IS NULL OR id > CAST(#{cursor} AS bigint))
             ORDER BY id
             LIMIT #{limit}
            """)
    List<RuntimeTaskRow> listUploadTasks(@Param("statusJson") String statusJson,
                                         @Param("cursor") Long cursor,
                                         @Param("limit") int limit);

    /**
     * 队列统计的一行。
     */
    class QueueStatRow {

        /**
         * 队列里的任务总数
         */
        private Long size;

        /**
         * 待处理
         */
        private Long pending;

        /**
         * 处理中
         */
        private Long active;

        /**
         * 已完成
         */
        private Long completed;

        /**
         * 失败
         */
        private Long failed;

        /**
         * 平均处理耗时(毫秒)
         */
        private Long latencyMs;

        /**
         * 已落盘的分片总数
         */
        private Long chunkCount;

        public Long getSize() {
            return size;
        }

        public void setSize(Long size) {
            this.size = size;
        }

        public Long getPending() {
            return pending;
        }

        public void setPending(Long pending) {
            this.pending = pending;
        }

        public Long getActive() {
            return active;
        }

        public void setActive(Long active) {
            this.active = active;
        }

        public Long getCompleted() {
            return completed;
        }

        public void setCompleted(Long completed) {
            this.completed = completed;
        }

        public Long getFailed() {
            return failed;
        }

        public void setFailed(Long failed) {
            this.failed = failed;
        }

        public Long getLatencyMs() {
            return latencyMs;
        }

        public void setLatencyMs(Long latencyMs) {
            this.latencyMs = latencyMs;
        }

        public Long getChunkCount() {
            return chunkCount;
        }

        public void setChunkCount(Long chunkCount) {
            this.chunkCount = chunkCount;
        }
    }

    /**
     * 任务的一行 —— 两条队列共用的行类型。
     */
    class RuntimeTaskRow {

        /**
         * 任务 ID
         */
        private String id;

        /**
         * 任务名(文件名)
         */
        private String name;

        /**
         * 库里的状态码
         */
        private Integer status;

        /**
         * 失败原因
         */
        private String errorMsg;

        /**
         * 切片数
         */
        private Integer chunkCount;

        /**
         * 向量数
         */
        private Integer vectorCount;

        /**
         * 入队时间
         */
        private Instant createTime;

        /**
         * 最后更新时间
         */
        private Instant updateTime;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getStatus() {
            return status;
        }

        public void setStatus(Integer status) {
            this.status = status;
        }

        public String getErrorMsg() {
            return errorMsg;
        }

        public void setErrorMsg(String errorMsg) {
            this.errorMsg = errorMsg;
        }

        public Integer getChunkCount() {
            return chunkCount;
        }

        public void setChunkCount(Integer chunkCount) {
            this.chunkCount = chunkCount;
        }

        public Integer getVectorCount() {
            return vectorCount;
        }

        public void setVectorCount(Integer vectorCount) {
            this.vectorCount = vectorCount;
        }

        public Instant getCreateTime() {
            return createTime;
        }

        public void setCreateTime(Instant createTime) {
            this.createTime = createTime;
        }

        public Instant getUpdateTime() {
            return updateTime;
        }

        public void setUpdateTime(Instant updateTime) {
            this.updateTime = updateTime;
        }
    }
}
