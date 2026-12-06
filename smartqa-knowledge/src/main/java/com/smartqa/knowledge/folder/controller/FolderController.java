package com.smartqa.knowledge.folder.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.common.utils.Response;
import com.smartqa.knowledge.folder.service.FolderService;
import com.smartqa.knowledge.model.vo.folder.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/**
 * 知识库文件夹树控制器 —— <b>路径串模型</b>(照抄 WeKnora 的知识库文件夹)。
 *
 * <p>⚠️ <b>路径前缀是 {@code /customer-service/folder/**}</b>:
 * 网关的 {@code customer-service-knowledge} 那条 route 已经把 {@code /customer-service/**}
 * 整体指向 knowledge 服务了,所以这里<b>不需要新增网关路由</b>。
 *
 * <p>⚠️ <b>和既有 {@code /customer-service/file/*} 接口的关系</b>:
 * 那套接口管的是「文件本身」(上传 / 删除 / 备注),这套管的是「文件挂在哪个文件夹下」。
 * 两套互不影响,既有接口的签名一个字没改。
 *
 * <p>⚠️ <b>路径里没有「文件夹 ID」,只有路径字符串</b>(和 WeKnora 一致):
 * 前端拿到的每个节点都带一个规范 {@code path}(根目录是空串),
 * 后续的移动 / 重命名 / 列文件都拿这个 path 去调。
 */
@RestController
@RequestMapping("/customer-service/folder")
@Tag(name = "知识库文件夹", description = "/customer-service/folder/** —— 知识库文件夹树(路径串模型)")
public class FolderController {

    /**
     * 文件夹服务
     */
    @Resource
    private FolderService folderService;

    /**
     * 取文件夹树 —— 一个知识库的完整层级。
     *
     * <p>⚠️ <b>树是现算的</b>(路径串模型):每次请求都从文件表聚合一次,
     * 所以刚移动完的文件立刻就出现在新位置,不会读到过期快照。
     *
     * <p>⚠️ <b>{@code rootDocumentCount} ≠ {@code totalDocumentCount}</b>:
     * 前者是「直接放在根目录」的文件数,后者是全库文件数。
     *
     * @param kbId 知识库 ID
     */
    @GetMapping("/tree")
    @Operation(summary = "知识库文件夹树",
            description = "按知识库返回完整文件夹树;rootDocumentCount 是根目录文件数,totalDocumentCount 是全库文件数")
    public Response<FolderTreeVO> tree(@RequestParam("kbId") Long kbId) {
        return Response.success(folderService.tree(kbId));
    }

    /**
     * 把一批文件移到某个文件夹。
     *
     * <p>⚠️ <b>单批 ≤ 200</b>(和 WeKnora 一致);<b>不许跨知识库搬</b> ——
     * 文件夹是知识库内部的,把 A 库的文件挂到 B 库的文件夹下等于给 B 库凭空加文件。
     *
     * @param req 知识库 ID + 文件 ID 列表 + 目标路径(空串 = 根目录)
     */
    @PostMapping("/move")
    @Operation(summary = "移动文件到文件夹",
            description = "单批最多 200 个文件;目标路径为空串表示根目录;不许跨知识库移动")
    @ApiOperationLog(description = "移动文件到文件夹")
    public Response<FolderMoveResultVO> move(@RequestBody @Valid FolderMoveReqVO req) {
        return Response.success(folderService.move(req));
    }

    /**
     * 重命名文件夹 —— <b>整棵子树一起改</b>(路径串模型下是一条 UPDATE 的前缀重写)。
     *
     * <p>⚠️ <b>不许把文件夹搬进它自己的子目录</b>(把 {@code /a} 移到 {@code /a/b} 底下),
     * 会挡(20085);同级重名也挡(20082)。
     *
     * @param req 知识库 ID + 原路径 + 新名字(可选:整条新路径,用来换父目录)
     */
    @PostMapping("/rename")
    @Operation(summary = "重命名文件夹",
            description = "整棵子树一起换前缀;同级重名报 20082;不能搬进自己的子目录")
    @ApiOperationLog(description = "重命名文件夹")
    public Response<FolderRenameResultVO> rename(@RequestBody @Valid FolderRenameReqVO req) {
        return Response.success(folderService.rename(req));
    }

    /**
     * 列某个文件夹里的文件(直属,不含子文件夹)。
     *
     * <p>⚠️ <b>翻页信息在信封层</b>({@code total/size/current/pages}),{@code data} 是本页数组 ——
     * 和既有 {@code /customer-service/file/list} 一个形状。
     *
     * @param req 知识库 ID + 文件夹路径 + 分页参数
     */
    @PostMapping("/file/list")
    @Operation(summary = "文件夹里的文件列表",
            description = "只列直属文件;路径为空串表示根目录;分页字段在信封层")
    public PageResponse<FileItemVO> listFiles(@RequestBody @Valid FolderFileListReqVO req) {
        return folderService.listFiles(req);
    }

    /**
     * 删掉一个文件夹 —— <b>语义是「里面的文件全部挪到根目录」</b>。
     *
     * <p>⚠️ 路径串模型没有「文件夹行」可删(WeKnora 也没有这个接口),
     * 所以删文件夹不会删文件,只会把它们移回根目录;根目录本身是系统文件夹,删不了(20084)。
     *
     * @param req 知识库 ID + 文件夹路径
     */
    @PostMapping("/delete")
    @Operation(summary = "删除文件夹",
            description = "文件夹里的文件全部挪到根目录(不删文件);根目录不允许删除")
    @ApiOperationLog(description = "删除文件夹")
    public Response<FolderDeleteResultVO> delete(@RequestBody @Valid FolderDeleteReqVO req) {
        return Response.success(folderService.delete(req));
    }
}
