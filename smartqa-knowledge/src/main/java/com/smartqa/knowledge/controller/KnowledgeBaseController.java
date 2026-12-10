package com.smartqa.knowledge.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import com.smartqa.knowledge.model.vo.customer.*;
import com.smartqa.knowledge.service.KnowledgeBaseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 知识库控制器 —— 知识库本身的增删改查(文件相关的在 {@code KnowledgeFileController})。
 *
 * <p>路径规范见 {@code docs/api/API-UNIFICATION.md} §3.4。
 *
 * <p>⚠️ <b>本模块全部端点都要登录</b>:由 {@code AuthRequiredInterceptor} 统一拦
 * (没带 token → 401 / 20090 AUTH_REQUIRED)。
 */
@RestController
@RequestMapping("/v1/knowledge-bases")
@Tag(name = "知识库", description = "/v1/knowledge-bases/** —— 知识库的增删改查")
public class KnowledgeBaseController {

    /** 知识库服务 */
    @Resource
    private KnowledgeBaseService knowledgeBaseService;

    /**
     * 知识库清单 —— 前端下拉框的选项从这儿来。
     *
     * <p>⚠️ <b>前端不要硬编码知识库 ID</b>:选项是后端给的,库里加一行前端不用改代码。
     * <p>⚠️ <b>只返回启用中的</b>:停用的库不出现在下拉框,但名下的文件还在,按 ID 直接查查得到。
     */
    @GetMapping("/list")
    @Operation(summary = "知识库清单", description = "启用中的知识库;前端下拉框的选项从这儿来")
    @ApiOperationLog(description = "知识库清单")
    public Response<List<KnowledgeBaseVO>> listKnowledgeBases() {
        return Response.success(knowledgeBaseService.listEnabled());
    }

    /**
     * 知识库管理列表 —— <b>全部</b>知识库(含停用的)+ 每个库名下的文件统计。
     *
     * <p>⚠️ <b>和 {@code GET /v1/knowledge-bases/list} 的分工</b>:那个是「上传页下拉框的选项」
     * (只含启用中的),这个是「知识库管理页的行」—— 停用的库也要看得见,不然没法重新启用。
     */
    @PostMapping("/list-all")
    @Operation(summary = "知识库管理列表", description = "全部知识库(含停用),带文件数/切片数/向量数统计;管理页的列表")
    @ApiOperationLog(description = "知识库管理列表")
    public Response<List<KnowledgeBaseDetailVO>> listAllKnowledgeBases() {
        return Response.success(knowledgeBaseService.listAll());
    }

    /**
     * 新建知识库。
     *
     * <p>⚠️ <b>只传名字就能建</b>:{@code code} 缺省时自动生成({@code kb_时间戳_随机数}),
     * {@code embeddingModel} 缺省时用当前默认模型,{@code enabled} 默认 true。
     */
    @PostMapping("/create")
    @Operation(summary = "新建知识库", description = "name 必填;code/embeddingModel 可选,缺省自动补;默认启用")
    @ApiOperationLog(description = "新建知识库")
    public Response<KnowledgeBaseDetailVO> createKnowledgeBase(
            @RequestBody @Valid KnowledgeBaseCreateReqVO req) {
        return Response.success(knowledgeBaseService.create(req));
    }

    /**
     * 更新知识库 —— 只改传了的字段,没传的字段一律不碰。
     */
    @PostMapping("/update")
    @Operation(summary = "更新知识库", description = "动态更新:只更新传了的字段;code 不允许改")
    @ApiOperationLog(description = "更新知识库")
    public Response<Boolean> updateKnowledgeBase(@RequestBody @Valid KnowledgeBaseUpdateReqVO req) {
        return Response.success(knowledgeBaseService.update(req));
    }

    /**
     * 删除知识库。
     *
     * <p>⚠️ <b>两条红线</b>(服务端挡):默认知识库({@code code='default'})不许删;
     * 名下还有文件(已入库的 + 还在传的)不许删 —— 先删文件再删库。
     */
    @PostMapping("/delete")
    @Operation(summary = "删除知识库", description = "默认知识库禁删;名下还有文件的禁删(先删文件)")
    @ApiOperationLog(description = "删除知识库")
    public Response<Boolean> deleteKnowledgeBase(@RequestBody @Valid KnowledgeBaseDeleteReqVO req) {
        return Response.success(knowledgeBaseService.delete(req.getId()));
    }

    /**
     * 知识库详情 —— 基本信息 + 名下文件的统计(文件数 / 切片数 / 向量数)。
     *
     * <p>路径用 POST {@code /detail}:这组接口统一「动词路径 + POST」,本轮不改 HTTP 动词语义。
     */
    @PostMapping("/detail")
    @Operation(summary = "知识库详情", description = "基本信息 + fileCount/chunkCount/vectorCount 统计 + 是否默认库")
    @ApiOperationLog(description = "知识库详情")
    public Response<KnowledgeBaseDetailVO> detailKnowledgeBase(
            @RequestBody @Valid KnowledgeBaseDetailReqVO req) {
        return Response.success(knowledgeBaseService.detail(req.getId()));
    }
}
