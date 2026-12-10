package com.smartqa.knowledge.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.common.utils.Response;
import com.smartqa.knowledge.model.vo.customer.*;
import com.smartqa.knowledge.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 知识库文件控制器 —— 问答文件的上传、分片、备注与删除。
 *
 * <p>路径规范见 {@code docs/api/API-UNIFICATION.md} §3.4。预览类的两个端点
 * ({@code GET /v1/files/{id}/pdf}、{@code GET /v1/files/{id}/preview})在 {@code PreviewController}。
 *
 * <p>⚠️ <b>本模块全部端点都要登录</b>:由 {@code AuthRequiredInterceptor} 统一拦
 * (没带 token → 401 / 20090 AUTH_REQUIRED)。文件归属口径是<b>知识库({@code kbId})</b>,
 * 不是 {@code user_id} 列 —— 那列历史数据全是 NULL,按它过滤等于把整个知识库藏起来。
 */
@RestController
@RequestMapping("/v1/files")
@Tag(name = "知识库文件", description = "/v1/files/** —— 问答文件的上传与管理")
public class KnowledgeFileController {

    /** 文件上传与管理服务 */
    @Resource
    private CustomerService customerService;

    /**
     * 上传知识库问答文件。
     *
     * <p><b>表单提交</b>({@code multipart/form-data}),文件字段名是 {@code file}。
     *
     * <p><b>支持的格式</b>:Markdown({@code .md} / {@code .markdown})、
     * PDF({@code .pdf})、Word({@code .doc} / {@code .docx})、TXT({@code .txt})。
     *
     * <p>⚠️ <b>上传接口只落库,不做向量化</b>:切分 + 调 embedding 接口耗时是秒级到分钟级,
     * 放在同步请求里 HTTP 早超时了。落库时状态记「待处理」,后台轮询线程之后来领。
     *
     * <p>路径里的 {@code md} 段是格式标记、不是资源名,所以保留(API-UNIFICATION §3.4)。
     *
     * @param kbId 所属知识库 ID;可以不传(默认知识库)
     * @return 刚落库那条记录的信息(前端拿 id 去查处理状态)
     */
    @PostMapping(value = "/md/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "上传问答文件", description = "表单提交,字段名 file;支持 Markdown/PDF/Word/TXT;只落库,向量化是异步的")
    @ApiOperationLog(description = "上传问答文件")
    public Response<MdUploadRspVO> uploadFile(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "kbId", required = false) Long kbId) {
        return customerService.uploadFile(file, kbId);
    }

    /**
     * 文件检查 —— 秒传 / 断点续传的前置查询。
     *
     * <p>前端把大文件切片之前,先拿文件 MD5 来问一句「这个内容是不是已经传过了」:
     * <ul>
     *   <li>{@code needUpload=false} → 秒传,一个字节都不用传;</li>
     *   <li>{@code needUpload=true} 且 {@code uploadedChunks} 非空 → 断点续传,只补传缺的那几片;</li>
     *   <li>{@code needUpload=true} 且 {@code uploadedChunks} 为空 → 从头传。</li>
     * </ul>
     *
     * <p>⚠️ <b>只读接口</b>:不建会话、不写库(建会话是「分片上传」接口的事)。
     */
    @PostMapping("/check")
    @Operation(summary = "文件检查（秒传/断点续传）", description = "按文件 MD5 判断:已入库=秒传,会话还在=断点续传(返回已上传分片序号)")
    @ApiOperationLog(description = "文件检查（秒传）")
    public Response<CheckFileRspVO> checkFile(@RequestBody @Valid CheckFileReqVO req) {
        return customerService.checkFile(req);
    }

    /**
     * 分片上传 —— 传一片文件。
     *
     * <p><b>表单提交</b>({@code multipart/form-data}):文件字段名是 {@code file},
     * 其余元信息也是表单字段({@code fileMd5} / {@code chunkNumber} / {@code totalChunks} /
     * {@code fileSize} / {@code chunkSize} / {@code fileName} / {@code kbId})。
     *
     * <p>⚠️ <b>分片可以并行传</b>:后端不指望它们按顺序到达,合并时会按分片序号排好序再拼。
     * 同一批分片共用一个 {@code fileMd5} + {@code kbId} —— 后端靠这两个定位到同一次上传。
     *
     * <p>⚠️ <b>分片序号从 0 开始</b>:和前端切片的下标一致,差一位就会拼出坏文件。
     *
     * <p>动作段是「动词 + 宾语」(如 {@code upload-chunk} / {@code merge-chunk}):写成
     * {@code chunk} 会读成「取一个分片」而不是「传一个分片」。
     *
     * @param fileMd5     文件 MD5(32 位十六进制)
     * @param chunkNumber 分片序号(从 0 开始)
     * @param fileSize    整个文件的大小(字节)
     * @param chunkSize   每个分片的大小(字节)
     * @param kbId        所属知识库 ID;可以不传(默认知识库)
     * @return 会话 ID + 当前进度(已传几片 / 共几片)
     */
    @PostMapping(value = "/upload-chunk", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "分片上传", description = "multipart 表单:file=分片内容,其余是元信息;分片序号从 0 开始")
    @ApiOperationLog(description = "分片上传")
    public Response<ChunkUploadRspVO> uploadChunk(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "fileMd5", required = false) String fileMd5,
            @RequestParam(value = "chunkNumber", required = false) Integer chunkNumber,
            @RequestParam(value = "totalChunks", required = false) Integer totalChunks,
            @RequestParam(value = "fileSize", required = false) Long fileSize,
            @RequestParam(value = "chunkSize", required = false) Long chunkSize,
            @RequestParam(value = "fileName", required = false) String fileName,
            @RequestParam(value = "kbId", required = false) Long kbId) {
        ChunkUploadReqVO req = ChunkUploadReqVO.builder()
                .fileMd5(fileMd5)
                .chunkNumber(chunkNumber)
                .totalChunks(totalChunks)
                .fileSize(fileSize)
                .chunkSize(chunkSize)
                .fileName(fileName)
                .kbId(kbId)
                .build();
        return customerService.uploadChunk(req, file);
    }

    /**
     * 分片合并 —— 把传齐的分片拼成一个完整的文件,登记进知识库。
     *
     * <p>⚠️ <b>幂等</b>:同一个文件合并两次,第二次直接返回第一次的结果 ——
     * 前端重试、用户手滑点两下,都不该拼出两个文件、向量化两遍。
     *
     * <p>⚠️ <b>合并后会校验 MD5 和文件大小</b>:和前端一开始给的值对不上,
     * 说明分片传漏了或传错了 —— 直接报错,别把一份残缺的文件塞进知识库。
     */
    @PostMapping("/merge-chunk")
    @Operation(summary = "分片合并", description = "把传齐的分片拼成完整文件并登记进知识库;幂等;会校验 MD5")
    @ApiOperationLog(description = "分片合并")
    public Response<MergeFileRspVO> mergeFile(@RequestBody @Valid MergeFileReqVO req) {
        return customerService.mergeFile(req);
    }

    /**
     * 文件管理列表 —— 分页查。
     *
     * <p>返回的每条都带处理状态(上传中/待处理/向量化中/已完成/失败),
     * 前端不用再单独查一次状态接口。
     *
     * <p>⚠️ <b>列表里有两种行</b>:已经进了知识库的文件,和<b>还没合并完的上传会话</b>
     * (大文件传到一半断了 —— 分片还躺在磁盘上,用户得看得见它、才可能删掉它)。
     * 靠 {@code recordType} 区分({@code file} / {@code upload})。
     *
     * <p><b>响应形状</b>(和聊天那套游标分页一致 —— {@code data} 是本页的数组,
     * 翻页信息在信封层):
     * <pre>
     * { "success": true, "data": [ ...本页文件... ],
     *   "total": 42, "size": 10, "current": 1, "pages": 5 }
     * </pre>
     * 前端拿 {@code pages} 直接渲染翻页条,不用自己拿 total 除。
     *
     * @param req 查询条件(知识库 / 状态 / 页码);可以不传
     */
    @PostMapping("/list")
    @Operation(summary = "查询问答文件列表", description = "页码分页;data 是本页数组,total/size/current/pages 在信封层")
    @ApiOperationLog(description = "查询问答文件列表")
    public PageResponse<MdFileVO> listFiles(
            @RequestBody(required = false) @Valid MdFileListReqVO req) {
        return customerService.listFiles(req);
    }

    /**
     * 改备注 —— 运营给文件加个说明。
     *
     * <p>⚠️ <b>只改 remark 那一列</b>:文件内容是不可改的(要换内容只能删了重传,
     * 还得重新切分 + 向量化)。路径叫 {@code remark} 而不是 {@code update},
     * 就是不承诺「能改文件本身」这件事。
     */
    @PostMapping("/remark")
    @Operation(summary = "修改问答文件备注", description = "只改 remark 一列")
    @ApiOperationLog(description = "修改问答文件备注")
    public Response<Boolean> updateRemark(@RequestBody @Valid MdRemarkReqVO req) {
        return customerService.updateRemark(req);
    }

    /**
     * 重新切分 + 重新向量化 —— 按<b>当前的</b>切分参数把这个文件重来一遍。
     *
     * <p>⚠️ <b>什么时候需要它</b>:改了 {@code app.customer-service.vectorize.*}
     * (块大小、重叠、切分开关)之后,配置只影响<b>之后</b>上传的文件 ——
     * 已经入库的那些,向量还是按老参数切出来的。想让新参数落到它们身上,
     * 要么走这个接口,要么把文件删了重传(后者要把整条上传流程重走一遍)。
     *
     * <p>⚠️ <b>「待处理」「向量化中」的文件会拒绝</b>(业务异常码 20018):
     * 异步线程正拿着它干活,再排一次队就是让它被处理两遍。
     *
     * <p>⚠️ <b>接口立刻返回,切分和向量化是异步的</b>:状态会从「已完成」
     * 变成「待处理」→「向量化中」→「已完成」,前端照常轮询文件列表就行。
     */
    @PostMapping("/re-vectorize")
    @Operation(summary = "重新切分并向量化", description = "按当前切分参数重新切分 + 向量化;改了切分配置后用它把新参数落到已有文件上;异步执行")
    @ApiOperationLog(description = "重新切分并向量化")
    public Response<Boolean> reVectorize(@RequestBody @Valid MdReVectorizeReqVO req) {
        return customerService.reVectorize(req);
    }

    /**
     * 删除问答文件 —— 文件行、磁盘上的文件、这个文件下的向量一起清掉。
     *
     * <p>⚠️ <b>「待处理」「向量化中」的文件删不掉</b>(返回业务异常码 20010):
     * 异步线程可能正拿着它干活,删了只会让那次向量化白跑。
     * 等它变成「已完成」或「失败」再来删。
     *
     * <p>⚠️ <b>连同这次上传留下的分片一起清</b>:分片目录和分片记录都不该在文件删了之后还留着。
     */
    @PostMapping("/delete")
    @Operation(summary = "删除问答文件", description = "物理删除:文件 + 磁盘文件 + 向量;处理中的文件不允许删除")
    @ApiOperationLog(description = "删除问答文件")
    public Response<Boolean> deleteFile(@RequestBody @Valid MdDeleteReqVO req) {
        return customerService.deleteFile(req);
    }

    /**
     * 删除上传会话 —— <b>还没合并进知识库的那次上传</b>(大文件传到一半被中断了)。
     *
     * <p>⚠️ <b>为什么要单独给一个接口</b>:这种会话在知识库文件表里<b>根本没有记录</b>
     * (文件还没合并进去),但它实打实占着两样东西:
     * <ul>
     *   <li>唯一索引 {@code uk_file_storage_active_md5} 的坑位 —— 它不倒,
     *       同一份文件在它过期前就<b>传不上去</b>;</li>
     *   <li>磁盘上的分片文件和 {@code t_file_chunk_info} 里的分片记录。</li>
     * </ul>
     * 删掉它,坑位让出来,碎片一并清干净 —— 用户下一次传同一份文件就能从头传。
     *
     * <p>⚠️ <b>已经合并进知识库的会话不走这条路</b>(返回业务异常码 20017):
     * 那种会话的内容已经是知识库文件了,要删得走 {@code POST /v1/files/delete}。
     */
    @PostMapping("/delete-upload")
    @Operation(summary = "删除上传会话", description = "删掉没合并完的上传:会话行 + 分片记录 + 磁盘上的分片目录")
    @ApiOperationLog(description = "删除上传会话")
    public Response<Boolean> deleteUpload(@RequestBody @Valid UploadDeleteReqVO req) {
        return customerService.deleteUpload(req);
    }

    /**
     * 文件内容预览 —— 读磁盘上的文件内容给前端展示。
     *
     * <p>⚠️ <b>路径穿越防护</b>:文件路径只从数据库里的 {@code file_path} 拼,
     * 不接受用户传入的路径;拼完走 {@code normalize + startsWith(存储根目录)} 校验
     * (在 {@code MarkdownFileStore#resolve} 里)。
     *
     * <p>⚠️ <b>PDF 是二进制,不当文本读</b>:返回 {@code fileType=pdf}、{@code content=null},
     * 前端自己决定怎么处理(下载 / 浏览器插件 / 显示「暂不支持在线预览」)。
     * {@code fileType}:{@code md/markdown → markdown}、{@code pdf → pdf}、其余 → {@code text}。
     *
     * @param id 知识库文件 ID(文件管理列表里 {@code recordType=file} 那行的 id)
     */
    @GetMapping("/{id}/content")
    @Operation(summary = "文件内容预览", description = "读文件内容;md→markdown、pdf→pdf(二进制,content 为 null)、其余→text")
    @ApiOperationLog(description = "文件内容预览")
    public Response<FileContentVO> fileContent(@PathVariable("id") Long id) {
        return customerService.fileContent(id);
    }

    /**
     * 单个文件的处理状态 —— 前端轮询「向量化好了没」用。
     *
     * <p>⚠️ <b>状态码和文件管理列表是同一套</b>(1待处理 2向量化中 3已完成 4失败),
     * 前端不用为「单查状态」和「列表里的状态」写两套判断。
     *
     * @param id 知识库文件 ID(文件管理列表里 {@code recordType=file} 那行的 id)
     */
    @GetMapping("/{id}/status")
    @Operation(summary = "文件处理状态", description = "状态码与文件列表同一套(1待处理 2向量化中 3已完成 4失败),带 chunk/vector 数和失败原因")
    @ApiOperationLog(description = "文件处理状态")
    public Response<FileStatusVO> fileStatus(@PathVariable("id") Long id) {
        return customerService.fileStatus(id);
    }
}
