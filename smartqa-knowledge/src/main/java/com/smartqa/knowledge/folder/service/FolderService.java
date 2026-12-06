package com.smartqa.knowledge.folder.service;

import com.smartqa.common.utils.PageResponse;
import com.smartqa.knowledge.model.vo.folder.*;

/**
 * 知识库文件夹树 —— <b>路径串模型</b>(照抄 WeKnora 的知识库文件夹)。
 *
 * <p>⚠️ <b>没有「文件夹表」</b>:文件夹是文档上的一个路径字符串
 * ({@code t_ai_customer_service_md_storage.folder_path}),树是查的时候聚合出来的。
 * 所以:
 * <ul>
 *   <li><b>新建空文件夹做不到</b>(路径必须挂在至少一个文件上)→ 本期不做;</li>
 *   <li><b>成环在结构上不可能</b>(没有父子指针就没有环)—— 但「把文件夹搬进自己」仍要挡
 *       (见 {@link FolderServiceImpl#rename});</li>
 *   <li>文件夹是<b>知识库内部</b>的,一个库一棵树,靠 {@code kb_id} 隔离。</li>
 * </ul>
 */
public interface FolderService {

    /**
     * 取一个知识库的完整文件夹树。
     *
     * @param kbId 知识库 ID
     * @return 树(根目录文件数 + 全库文件数 + 顶层节点)
     */
    FolderTreeVO tree(Long kbId);

    /**
     * 把一批文件移动到某个文件夹。
     *
     * @param req 知识库 ID + 文件 ID 列表(≤ 200)+ 目标路径(空串 = 根目录)
     * @return 实际移动的文件数
     */
    FolderMoveResultVO move(FolderMoveReqVO req);

    /**
     * 重命名文件夹 —— <b>整棵子树一起换前缀</b>(路径串模型下的一条 UPDATE)。
     *
     * @param req 知识库 ID + 原路径 + 新名字(或整条新路径)
     * @return 改完之后的路径
     */
    FolderRenameResultVO rename(FolderRenameReqVO req);

    /**
     * 列某个文件夹里的文件(直属)。
     *
     * @param req 知识库 ID + 文件夹路径 + 分页参数
     * @return 一页文件
     */
    PageResponse<FileItemVO> listFiles(FolderFileListReqVO req);

    /**
     * 删掉一个文件夹 —— <b>语义是「里面的文件全部挪到根目录」</b>(路径串模型没有文件夹行可删)。
     *
     * @param req 知识库 ID + 文件夹路径
     * @return 被挪到根目录的文件数
     */
    FolderDeleteResultVO delete(FolderDeleteReqVO req);
}
