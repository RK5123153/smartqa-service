package com.smartqa.common.enums;

import com.smartqa.common.exception.BaseExceptionInterface;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 响应异常码 —— 业务错误的「总目录」。
 *
 * <p>码段约定(自己往后排,别乱改已经发出去的码):
 * <ul>
 *   <li>1xxxx —— 通用异常(系统级:参数不合法、服务内部错误……)</li>
 *   <li>2xxxx —— 业务异常(具体业务:额度、状态、权限……)</li>
 * </ul>
 *
 * <p>⚠️ 加新码时<b>只加枚举项</b>,别改老码的文案 —— 前端可能已经按老文案做提示了。
 *
 * <p>⚠️ <b>状态码是给客户端的说明书</b>:默认 400(「你的请求不对,重试没用」),
 *    只有服务端自己出问题的码({@code httpStatus} 显式给 500)才让前端重试 ——
 *    详见 {@link BaseExceptionInterface#getHttpStatus()}。
 */
@Getter
public enum ResponseCodeEnum implements BaseExceptionInterface {

    // ──────────── 通用异常状态码 ────────────
    /** 系统内部错误(兜底;细节只进日志,不回给用户) */
    SYSTEM_ERROR("10000", "出错啦，后台小哥正在努力修复中..."),
    PARAM_NOT_VALID("10001", "参数错误"),

    // ──────────── 业务异常状态码 ────────────
    /** 会话不存在(或已被软删) */
    CHAT_NOT_FOUND("20001", "会话不存在"),
    /** 翻页游标非法(被改坏 / 来自别的会话)—— 前端要从第一页重新开始 */
    CURSOR_INVALID("20002", "游标无效，请从第一页重新开始"),

    // ──────────── AI 智能客服(Markdown 问答文件)────────────
    /** 上传文件为空(没传文件,或者传了个 0 字节的) */
    UPLOAD_FILE_EMPTY("20003", "上传文件不能为空"),
    /** 文件类型不对(不是 .md 后缀)—— ⚠️ 已废弃:现在支持多格式,见 {@link #UNSUPPORTED_FILE_TYPE} */
    ONLY_SUPPORT_MARKDOWN("20004", "仅支持 Markdown 文件（.md 后缀）"),
    /** 落盘或入库失败(IO 异常 / 数据库异常) */
    UPLOAD_FILE_FAILED("20005", "文件上传失败", HttpStatus.INTERNAL_SERVER_ERROR),
    UPLOAD_FILE_TOO_LARGE("20006", "文件超过大小上限"),
    /** 同样的文件已经传过了(按内容 SHA-256 判重) */
    MD_FILE_DUPLICATED("20007", "该 Markdown 文件已上传过，无需重复上传"),
    /** 文件内容不是文本(把二进制改了个 .md 后缀传上来的)—— ⚠️ 已废弃:见 {@link #FILE_NOT_TEXT} */
    MD_FILE_NOT_TEXT("20008", "文件内容不是文本，只接受 Markdown 文件"),
    /** 问答文件不存在(改备注 / 删除时找不到) */
    MD_FILE_NOT_FOUND("20009", "问答文件不存在"),
    /** 问答文件正在处理中(待处理 / 向量化中)—— 这种状态不允许删除 */
    MD_FILE_CANT_DELETE("20010", "文件正在处理中，请等处理结束后再删除"),

    // ──────────── AI 智能客服(大文件分片上传)────────────
    /** 找不到这次上传(没有会话,或者会话已经过期被清理了) */
    CHUNK_SESSION_NOT_FOUND("20011", "上传会话不存在或已过期，请重新上传"),
    CHUNK_INCOMPLETE("20012", "分片还没传完，无法合并"),
    /** 合并分片失败(读分片 / 写文件出错) */
    CHUNK_MERGE_FAILED("20013", "分片合并失败，请重试", HttpStatus.INTERNAL_SERVER_ERROR),
    /** 合并后校验不通过(MD5 / 文件大小和前端给的对不上)—— 说明分片传错了或传漏了 */
    CHUNK_CHECKSUM_MISMATCH("20014", "分片校验不通过（内容对不上），请重新上传"),
    /** 分片参数不合法(分片序号越界、片大小非法等) */
    CHUNK_PARAM_INVALID("20015", "分片参数不合法"),
    /** 这一片和同一次上传里已有的分片信息对不上(总片数 / 文件大小变了) */
    CHUNK_CONFLICT("20016", "分片信息与已有上传会话不一致，请重新开始上传"),
    /** 想删一个「已经合并进知识库」的上传会话 —— 该删的是知识库文件,不是会话 */
    UPLOAD_ALREADY_MERGED("20017", "该上传已合并进知识库，请删除知识库文件"),
    /** 问答文件正在处理中 —— 这种状态不允许重建向量(会被处理两遍) */
    MD_FILE_CANT_RE_VECTOR("20018", "文件正在处理中，请等处理结束后再重新切分"),
    /** 文件格式不支持(知识库现在收 Markdown / PDF / Word / TXT) */
    UNSUPPORTED_FILE_TYPE("20019", "不支持的文件格式，仅支持 Markdown（.md）、PDF（.pdf）、Word（.doc/.docx）、TXT（.txt）"),
    /** 文件内容和扩展名对不上(比如把 .docx 改名成 .pdf 传上来) */
    FILE_CONTENT_MISMATCH("20020", "文件内容和扩展名对不上，请确认文件格式"),
    /** 文本格式(.md/.txt)的内容不是文本 —— 把二进制改个后缀传上来了 */
    FILE_NOT_TEXT("20021", "文件内容不是文本，请确认文件格式"),

    // ──────────── AI 智能客服(知识库管理)────────────
    /**
     * 知识库不存在(查详情 / 更新 / 删除时找不到)
     */
    KB_NOT_FOUND("20022", "知识库不存在"),
    /**
     * 知识库名称不能为空 —— 入口处还有 @NotBlank 挡一道,这是服务层的兜底
     */
    KB_NAME_EMPTY("20023", "知识库名称不能为空"),
    /**
     * 知识库下还有文件(已入库的 + 还在传的)—— 删库前要先把文件删干净,不然它们会变成孤儿
     */
    KB_HAS_FILES("20024", "该知识库下还有文件，请先删除文件"),
    /**
     * 默认知识库不允许删除(code = 'default' 那一行是系统基础数据)
     */
    KB_DEFAULT_CANT_DELETE("20025", "默认知识库不允许删除"),
    /**
     * 知识库编码已存在(code 列有唯一约束)
     */
    KB_CODE_DUPLICATED("20026", "知识库编码已存在"),
    /**
     * 知识库编码 default 是系统保留的(默认知识库专用的编码,建一个 code=default 的新库会把口径搅乱)
     */
    KB_CODE_RESERVED("20027", "知识库编码 default 为系统保留，请换一个"),
    /**
     * 文件内容读取失败(磁盘上的文件读不出来 / 找不到了)
     */
    FILE_CONTENT_READ_FAILED("20028", "文件内容读取失败", HttpStatus.INTERNAL_SERVER_ERROR),

    // ═══════════════════════════════════════════════════════════════
    // ⚠️ 以下 6 个码段是「回填能力」的专属码段,**每段只归一个实现者**。
    //    段归属(见 docs/api/BACKFILL-CONTRACT.md):
    //      20029-20039 智能体            → impl-agents
    //      20040-20049 产物与文档预览     → impl-artifacts
    //      20050-20059 自动化            → impl-automation
    //      20060-20069 组织与成员        → impl-org
    //      20070-20079 工具箱与引擎配置  → impl-toolbox
    //      20080-20089 知识库文件夹/队列  → impl-kbfolder
    //      20090-20099 鉴权与身份          → impl-auth
    //    别的人要用别人段里的码 → 先找 api-architect 挪段,不许硬塞。
    // ═══════════════════════════════════════════════════════════════

    // ──────────── 智能体(20029-20039)── impl-agents ────────────
    /**
     * 智能体不存在(查详情 / 更新 / 删除时找不到)
     */
    AGENT_NOT_FOUND("20029", "智能体不存在"),
    /**
     * 智能体名称不能为空 —— 入口处有 @NotBlank 挡一道,这是服务层的兜底
     */
    AGENT_NAME_EMPTY("20030", "智能体名称不能为空"),
    /**
     * 智能体名称重复了(同一个用户下不允许重名)
     */
    AGENT_NAME_DUPLICATED("20031", "已经有同名的智能体了，换一个名字吧"),
    /**
     * 内置智能体不允许删除
     */
    AGENT_BUILTIN_CANT_DELETE("20032", "内置智能体不允许删除"),
    /**
     * 内置智能体不允许改配置
     */
    AGENT_BUILTIN_CANT_UPDATE("20033", "内置智能体不允许修改"),
    /**
     * 智能体已停用,不能拿它去跑
     */
    AGENT_DISABLED("20034", "这个智能体已停用，先启用才能用"),
    /**
     * 智能体配置不合法(枚举值写错 / 数值越界)
     */
    AGENT_CONFIG_INVALID("20035", "智能体配置不合法，请检查后重试"),
    /**
     * 智能体绑的模型不存在(模型被删了)
     */
    AGENT_MODEL_NOT_FOUND("20036", "智能体绑定的模型不存在"),
    /**
     * 共享记录不存在
     */
    AGENT_SHARE_NOT_FOUND("20037", "共享记录不存在"),
    /**
     * 这个智能体已经共享过了,不用重复共享
     */
    AGENT_SHARE_DUPLICATED("20038", "已经共享过了，不用再共享一次"),
    /**
     * 收藏写库失败
     */
    AGENT_FAVORITE_FAILED("20039", "收藏失败，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR),

    // ──────────── 产物与文档预览(20040-20049)── impl-artifacts ────────────
    /**
     * 产物不存在(已被删除 / 索引对不上)
     */
    ARTIFACT_NOT_FOUND("20040", "产物不存在"),
    /**
     * 产物记录在,但文件本体没了(磁盘被清过)
     */
    ARTIFACT_FILE_MISSING("20041", "产物文件已丢失，无法下载"),
    /**
     * 下载产物失败(读文件出错)
     */
    ARTIFACT_DOWNLOAD_FAILED("20042", "产物下载失败，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR),
    /**
     * 删除产物失败(写库出错)
     */
    ARTIFACT_DELETE_FAILED("20043", "产物删除失败，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR),
    /**
     * 产物还在被引用,删不掉
     */
    ARTIFACT_CANT_DELETE("20044", "这个产物正在被引用，删不掉"),
    /**
     * 同名产物已存在(同一会话内不允许重名)
     */
    ARTIFACT_NAME_DUPLICATED("20045", "已经有同名的产物了，换一个名字吧"),
    /**
     * 这个文件类型不支持预览(只支持文本类 / PDF)
     */
    ARTIFACT_TYPE_NOT_SUPPORTED("20046", "暂不支持预览这种文件格式"),
    /**
     * 读产物内容失败
     */
    ARTIFACT_CONTENT_READ_FAILED("20047", "产物内容读取失败", HttpStatus.INTERNAL_SERVER_ERROR),
    /**
     * 要预览的文件不存在
     */
    PREVIEW_NOT_FOUND("20048", "文件不存在，无法预览"),
    /**
     * 预览失败(PDF 解析 / 渲染出错)
     */
    PREVIEW_FAILED("20049", "文件预览失败，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR),

    // ──────────── 自动化(20050-20059)── impl-automation ────────────
    /**
     * 自动化任务不存在
     */
    AUTOMATION_NOT_FOUND("20050", "自动化任务不存在"),
    /**
     * 自动化任务名称不能为空
     */
    AUTOMATION_NAME_EMPTY("20051", "自动化任务名称不能为空"),
    /**
     * 自动化任务名称重复了
     */
    AUTOMATION_NAME_DUPLICATED("20052", "已经有同名的自动化任务了"),
    /**
     * 自动化任务的指令不能为空
     */
    AUTOMATION_INSTRUCTION_EMPTY("20053", "自动化任务的指令不能为空"),
    /**
     * 触发条件不合法(cron 表达式写错 / once 缺 at)
     */
    AUTOMATION_TRIGGER_INVALID("20054", "触发条件不合法，请检查 cron 表达式"),
    /**
     * 运行记录不存在
     */
    AUTOMATION_RUN_NOT_FOUND("20055", "运行记录不存在"),
    /**
     * 上一次还没跑完,不允许并发跑(按 overlapPolicy 判)
     */
    AUTOMATION_ALREADY_RUNNING("20056", "上一个任务还没跑完，请等它结束"),
    /**
     * 正在运行中的自动化不能删
     */
    AUTOMATION_CANT_DELETE("20057", "运行中的自动化不能删除，请先暂停"),
    /**
     * 自动化执行失败
     */
    AUTOMATION_RUN_FAILED("20058", "自动化执行失败，请查看运行记录"),
    /**
     * 授权记录不存在
     */
    AUTOMATION_GRANT_NOT_FOUND("20059", "授权记录不存在"),

    // ──────────── 组织与成员(20060-20069)── impl-org ────────────
    /**
     * 组织不存在
     */
    ORG_NOT_FOUND("20060", "组织不存在"),
    /**
     * 组织名称不能为空
     */
    ORG_NAME_EMPTY("20061", "组织名称不能为空"),
    /**
     * 组织名称重复了
     */
    ORG_NAME_DUPLICATED("20062", "已经有同名的组织了"),
    /**
     * 组织下还有成员,不能直接删
     */
    ORG_CANT_DELETE("20063", "组织下还有成员，请先清空成员"),
    /**
     * 邀请码无效或已过期
     */
    ORG_INVITE_CODE_INVALID("20064", "邀请码无效或已过期"),
    /**
     * 成员不存在(不在这个组织里)
     */
    ORG_MEMBER_NOT_FOUND("20065", "成员不存在"),
    /**
     * 已经是成员了,不用重复加入
     */
    ORG_MEMBER_ALREADY_JOINED("20066", "你已经是组织成员了"),
    /**
     * 最后一个管理员不能降级 / 移除
     */
    ORG_MEMBER_LAST_OWNER("20067", "至少要保留一个管理员，不能移除最后一个"),
    /**
     * 角色不合法(只认 admin / editor / viewer)
     */
    ORG_ROLE_INVALID("20068", "角色不合法，只能是 admin / editor / viewer"),
    /**
     * 权限不够(不是该组织的成员 / 不是管理员)
     */
    ORG_PERMISSION_DENIED("20069", "没有权限做这个操作"),

    // ──────────── 工具箱与引擎配置(20070-20079)── impl-toolbox ────────────
    /**
     * 服务不存在(MCP 服务 / 技能 / 引擎配置)
     */
    TOOLBOX_SERVICE_NOT_FOUND("20070", "服务不存在"),
    /**
     * 名称不能为空
     */
    TOOLBOX_NAME_EMPTY("20071", "名称不能为空"),
    /**
     * 同名的服务已经有了
     */
    TOOLBOX_NAME_DUPLICATED("20072", "已经有同名的服务了"),
    /**
     * 连不上对方服务(地址不通 / 协议不对)
     */
    TOOLBOX_CONNECT_FAILED("20073", "连不上对方服务，请检查地址和凭据", HttpStatus.INTERNAL_SERVER_ERROR),
    /**
     * 凭据还没配置(调不通的根因九成是这个)
     */
    TOOLBOX_CREDENTIAL_NOT_CONFIGURED("20074", "凭据还没配，请先填上密钥"),
    /**
     * 工具不存在
     */
    TOOLBOX_TOOL_NOT_FOUND("20075", "找不到这个工具"),
    /**
     * 连通性测试没通过
     */
    TOOLBOX_TEST_FAILED("20076", "连通性测试没通过"),
    /**
     * 这个服务正被智能体引用,删不掉
     */
    TOOLBOX_CANT_DELETE("20077", "这个服务正在被智能体使用，删不掉"),
    /**
     * 引擎配置不存在
     */
    ENGINE_CONFIG_NOT_FOUND("20078", "引擎配置不存在"),
    /**
     * 引擎配置不合法(必填项缺了 / 类型不对)
     */
    ENGINE_CONFIG_INVALID("20079", "引擎配置不合法"),

    // ──────────── 知识库文件夹 / 任务队列(20080-20089)── impl-kbfolder ────────────
    /**
     * 文件夹不存在
     */
    FOLDER_NOT_FOUND("20080", "文件夹不存在"),
    /**
     * 文件夹名称不能为空
     */
    FOLDER_NAME_EMPTY("20081", "文件夹名称不能为空"),
    /**
     * 同一层下已经有同名文件夹了
     */
    FOLDER_NAME_DUPLICATED("20082", "同一层下已经有同名文件夹了"),
    /**
     * 文件夹里还有文件,不能删
     */
    FOLDER_NOT_EMPTY("20083", "文件夹里还有文件，请先移走"),
    /**
     * 系统文件夹不允许删除
     */
    FOLDER_CANT_DELETE("20084", "系统文件夹不允许删除"),
    /**
     * 文件夹路径不合法(路径越界 / 名字里带非法字符)
     */
    FOLDER_PATH_INVALID("20085", "文件夹路径不合法"),
    /**
     * 移动文件到文件夹失败
     */
    FILE_MOVE_FAILED("20086", "文件移动失败，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR),
    /**
     * 队列不存在
     */
    QUEUE_NOT_FOUND("20087", "队列不存在"),
    /**
     * 任务不存在
     */
    TASK_NOT_FOUND("20088", "任务不存在"),
    /**
     * 任务操作失败(取消 / 立即执行 / 删除)
     */
    TASK_ACTION_FAILED("20089", "任务操作失败，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR),

    // ──────────── 鉴权与身份(20090-20099)── impl-auth ────────────
    /**
     * 没带 token / token 缺失 —— enforced 模式下由 JwtAuthFilter 直接回 401。
     */
    AUTH_REQUIRED("20090", "请先登录", HttpStatus.UNAUTHORIZED),
    /**
     * token 解析失败 / 签名不对 / 已过期 / 已被登出吊销
     */
    AUTH_TOKEN_INVALID("20091", "登录状态已失效，请重新登录", HttpStatus.UNAUTHORIZED),
    /**
     * 用户名或密码错 —— 两种情况给同一句话,别泄露「这个用户名存在」
     */
    AUTH_LOGIN_FAILED("20092", "用户名或密码不正确", HttpStatus.UNAUTHORIZED),
    /**
     * 账号被停用 / 锁定(status != active)
     */
    AUTH_ACCOUNT_DISABLED("20093", "账号已被停用，请联系管理员", HttpStatus.FORBIDDEN),
    /**
     * 初始密码还没改 —— 除改密 / 看自己 / 登出之外一律拒绝
     */
    AUTH_PASSWORD_MUST_CHANGE("20094", "请先修改初始密码", HttpStatus.FORBIDDEN),
    /**
     * 改密时旧密码不对
     */
    AUTH_OLD_PASSWORD_WRONG("20095", "原密码不正确"),
    /**
     * 新密码不满足规则(太短 / 和旧密码一样)
     */
    AUTH_PASSWORD_INVALID("20096", "新密码不符合要求，至少 8 位且不能与原密码相同"),
    /**
     * 身份层越权:token 有效,但要动的资源不属于当前用户(资源 owner ≠ 当前用户)
     */
    AUTH_PERMISSION_DENIED("20097", "没有权限操作这个资源", HttpStatus.FORBIDDEN),
    /**
     * 登录失败次数过多,账号被临时锁定(防爆破;锁定窗口见 smartqa.auth.login.lock-duration)
     */
    AUTH_TOO_MANY_ATTEMPTS("20098", "登录失败次数过多，请稍后再试", HttpStatus.TOO_MANY_REQUESTS),
    /**
     * 鉴权依赖(Redis)不可用,enforced 模式下拒绝 —— 查不到吊销记录 / 记不了失败次数时不能「当作没事」
     */
    AUTH_SERVICE_UNAVAILABLE("20099", "鉴权服务暂时不可用，请稍后重试", HttpStatus.SERVICE_UNAVAILABLE),

    ;

    private final String errorCode;

    private final String errorMessage;

    /**
     * 这个异常该回什么 HTTP 状态码。
     *
     * <p>⚠️ <b>只有「服务端自己出的问题」才给 500</b>(磁盘 IO 失败、数据库抖了一下):
     *    前端靠这个状态码决定「要不要重试」——
     *    4xx = 你的请求不对,再发一次还是这个结果(前端不重试,直接告诉你哪儿不对);
     *    5xx = 服务端抖了一下,重试多半就好了(前端退避后重试)。
     */
    private final HttpStatus httpStatus;

    /** 默认 400(「请求本身不对」) */
    ResponseCodeEnum(String errorCode, String errorMessage) {
        this(errorCode, errorMessage, HttpStatus.BAD_REQUEST);
    }

    ResponseCodeEnum(String errorCode, String errorMessage, HttpStatus httpStatus) {
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.httpStatus = httpStatus;
    }
}
