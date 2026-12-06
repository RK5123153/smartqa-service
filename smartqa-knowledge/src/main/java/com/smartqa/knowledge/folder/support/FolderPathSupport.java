package com.smartqa.knowledge.folder.support;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;

import java.util.ArrayList;
import java.util.List;

/**
 * 文件夹路径的规范化 —— <b>路径串模型的唯一「语法」定义</b>。
 *
 * <p>⚠️ <b>为什么是路径串而不是文件夹表</b>(照抄 WeKnora {@code internal/types/knowledge_folder.go}):
 * WeKnora 的知识库文件夹根本不是一张表,而是每个文档上的一个路径字符串
 * {@code folder_path}(varchar 1024,默认 {@code ""}),层级由路径隐式表达,树靠聚合查询现算。
 * <ul>
 *   <li><b>好处</b>:成环在<b>结构上不可能</b>(没有父子指针就没有环),也没有跨表一致性问题;</li>
 *   <li><b>代价</b>:「新建空文件夹」表达不了(路径必须挂在至少一个文件上)→ 本期不做。</li>
 * </ul>
 *
 * <p>⚠️ <b>根目录用空串 {@code ""} 表示</b>(不是 {@code "/"})——和 WeKnora 一致:
 * {@code folder_path = ''} 就是「直接放在知识库根下」的老数据。
 * 库里 {@code folder_path IS NULL} 的老行<b>等价于根目录</b>,业务层一律用
 * {@code COALESCE(folder_path, '')} 归一,老数据不用回填也不会炸。
 *
 * <p>⚠️ <b>本类只做「语法」,不做「存在性」</b>:路径合不合法在这里判,
 * 「这个文件夹里有没有文件」「同级有没有同名」在 Service 层查库判。
 *
 * <p>⚠️ <b>为什么用「拒绝」而不是「截断」</b>:WeKnora 的
 * {@code NormalizeKnowledgeFolderPath} 是超长就截断,但那样用户会拿到一个
 * 「他没打出来的路径」,还分不清是截断还是本来就那样。
 * 这里超限直接抛业务异常(20085),让调用方知道自己传了什么、哪里不对。
 */
public final class FolderPathSupport {

    /**
     * 最大层级 —— 照抄 WeKnora {@code MaxKnowledgeFolderDepth = 16}
     */
    public static final int MAX_DEPTH = 16;

    /**
     * 单段最大长度 —— 照抄 WeKnora {@code MaxKnowledgeFolderSegmentLength = 128}
     */
    public static final int MAX_SEGMENT_LENGTH = 128;

    /**
     * 整条路径最大长度 —— 照抄 WeKnora {@code MaxKnowledgeFolderPathLength = 1024}
     */
    public static final int MAX_PATH_LENGTH = 1024;

    /**
     * 根目录 —— 空串(和 WeKnora 的 {@code ""} 一个口径)
     */
    public static final String ROOT = "";

    /**
     * 路径段之间的分隔符
     */
    public static final String SEPARATOR = "/";

    private FolderPathSupport() {
    }

    /**
     * 规范化一条路径 —— <b>根目录返回空串</b>。
     *
     * <p>规则:
     * <ol>
     *   <li>null / 空白 → 根目录({@code ""});</li>
     *   <li>去掉首尾的 {@code "/"} 和空白(所以 {@code "/a/b/"} 和 {@code "a/b"} 是同一条路径);</li>
     *   <li>按 {@code "/"} 拆段 —— <b>不允许出现空段</b>({@code "a//b"} 判非法);</li>
     *   <li>每段:去掉首尾空白后不许为空、不许是 {@code "."} / {@code ".."}、
     *       不许含反斜杠、不许含控制字符,长度 ≤ {@value #MAX_SEGMENT_LENGTH};</li>
     *   <li>层级 ≤ {@value #MAX_DEPTH},整条路径长度 ≤ {@value #MAX_PATH_LENGTH}。</li>
     * </ol>
     *
     * @param raw 用户传进来的路径(可以带首尾 {@code "/"};null / 空白 = 根目录)
     * @return 规范化后的路径(根目录是空串)
     * @throws BizException 路径不合法时抛 20085 {@code FOLDER_PATH_INVALID}
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return ROOT;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return ROOT;
        }
        // ⚠️ 反斜杠不当作分隔符:Windows 上它是路径分隔符,放任它进来等于开了个穿越的口子
        if (trimmed.indexOf('\\') >= 0) {
            throw invalid("路径里不能有反斜杠:" + raw);
        }
        String body = trimmed;
        while (body.startsWith(SEPARATOR)) {
            body = body.substring(1);
        }
        while (body.endsWith(SEPARATOR)) {
            body = body.substring(0, body.length() - 1);
        }
        if (body.isEmpty()) {
            return ROOT;
        }
        String[] rawSegments = body.split(SEPARATOR, -1);
        List<String> segments = new ArrayList<>(rawSegments.length);
        for (String rawSegment : rawSegments) {
            segments.add(normalizeSegment(rawSegment));
        }
        if (segments.size() > MAX_DEPTH) {
            throw invalid("文件夹层级不能超过 " + MAX_DEPTH + " 层");
        }
        String path = String.join(SEPARATOR, segments);
        if (path.length() > MAX_PATH_LENGTH) {
            throw invalid("文件夹路径长度不能超过 " + MAX_PATH_LENGTH);
        }
        return path;
    }

    /**
     * 规范化单个路径段
     */
    private static String normalizeSegment(String rawSegment) {
        if (rawSegment.isEmpty()) {
            throw invalid("路径里不能有空段");
        }
        String segment = rawSegment.trim();
        if (segment.isEmpty()) {
            throw invalid("路径段不能是空白");
        }
        if (".".equals(segment) || "..".equals(segment)) {
            // ⚠️ "." / ".." 是相对路径语法:放进来就意味着「相对于某个目录」,
            //    而文件夹树是<b>绝对</b>的(永远从知识库根算起)—— 直接拒掉,不做解析
            throw invalid("路径段不能是 . 或 ..:" + segment);
        }
        if (segment.indexOf('\\') >= 0) {
            throw invalid("路径段里不能有反斜杠:" + segment);
        }
        for (int i = 0; i < segment.length(); i++) {
            if (segment.charAt(i) < 0x20 || segment.charAt(i) == 0x7F) {
                throw invalid("路径段里不能有控制字符");
            }
        }
        if (segment.length() > MAX_SEGMENT_LENGTH) {
            throw invalid("路径段长度不能超过 " + MAX_SEGMENT_LENGTH);
        }
        return segment;
    }

    /**
     * 规范化一个<b>单段</b>名字(重命名时用)。
     *
     * <p>⚠️ <b>和 {@link #normalize(String)} 的区别</b>:那个方法把整条路径按 {@code "/"} 拆段,
     * 这里的名字必须是<b>一段</b> —— 名字里带 {@code "/"} 判非法(20085),
     * 而不是悄悄当成「多级路径」。
     *
     * @param raw 用户传进来的名字
     * @return 规范化后的名字
     * @throws BizException 名字为空(20081)或不合法(20085)
     */
    public static String normalizeName(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new BizException(ResponseCodeEnum.FOLDER_NAME_EMPTY);
        }
        String name = raw.trim();
        if (name.indexOf(SEPARATOR) >= 0) {
            throw invalid("文件夹名称里不能有 /");
        }
        return normalizeSegment(name);
    }

    /**
     * 父路径 —— 根目录的父还是根目录。
     *
     * @param path 已规范化的路径
     */
    public static String parentOf(String path) {
        if (path == null || path.isEmpty()) {
            return ROOT;
        }
        int idx = path.lastIndexOf(SEPARATOR);
        return (idx < 0) ? ROOT : path.substring(0, idx);
    }

    /**
     * 末段名字 —— 根目录没有名字,返回空串。
     *
     * @param path 已规范化的路径
     */
    public static String nameOf(String path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        int idx = path.lastIndexOf(SEPARATOR);
        return (idx < 0) ? path : path.substring(idx + 1);
    }

    /**
     * 拼一条子路径 —— 父路径为空串时直接返回子路径本身(不拼前导 {@code "/"})。
     *
     * @param parent 父路径(已规范化)
     * @param name   子目录名
     */
    public static String join(String parent, String name) {
        if (parent == null || parent.isEmpty()) {
            return name;
        }
        return parent + SEPARATOR + name;
    }

    /**
     * 判断 {@code path} 是不是在 {@code prefix} 这棵子树里（含 {@code prefix} 自己）。
     *
     * <p>⚠️ <b>按「段边界」比,不是按字符串前缀比</b>:
     * {@code "ab"} <b>不在</b> {@code "a"} 底下 —— 字符串前缀会把这两个混为一谈,
     * 于是「把 a 移到 ab」会误判成「往自己子树里搬」(真实存在的环)。
     *
     * @param path   待判断的路径
     * @param prefix 子树根
     */
    public static boolean isUnder(String path, String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return true;
        }
        if (path == null || path.isEmpty()) {
            return false;
        }
        if (path.equals(prefix)) {
            return true;
        }
        return path.length() > prefix.length()
                && path.startsWith(prefix)
                && path.charAt(prefix.length()) == '/';
    }

    /**
     * 造一个 20085 的业务异常。
     *
     * @param message 具体原因(枚举里的文案是「文件夹路径不合法」,太笼统)
     */
    public static BizException invalid(String message) {
        return new BizException(ResponseCodeEnum.FOLDER_PATH_INVALID.getErrorCode(), message);
    }
}
