package com.smartqa.memory.model.vo.org;

import com.smartqa.common.utils.PageResponse;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;
import java.util.Map;

/**
 * 组织列表的响应 —— {@link PageResponse} 加一个可选的 {@code resourceCounts}。
 *
 * <p>⚠️ <b>分页字段仍在信封顶层</b>(继承自 {@code PageResponse}),{@code data} 只是数组 ——
 * 前端拆信封的那段代码两边通用。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OrganizationPageResponse extends PageResponse<OrganizationVO> {

    /**
     * 各组织的资源计数(可选)。
     *
     * <p>键是组织 ID,值是 {@code {kb, agent, member, pending}} 这样的计数对象。
     * 本期知识库共享不做,所以 {@code kb} 恒为 0。
     */
    private Map<String, Object> resourceCounts;

    /**
     * 造一个成功响应 —— 直接复用 {@link PageResponse#of} 的分页计算,别自己再写一遍
     * {@code pages}(一条都没有时是 0 而不是 1)。
     *
     * <p>⚠️ 方法名不叫 {@code of}:父类已经有静态 {@code of(List, long, long, long)},
     * 同名会「名称冲突但互不隐藏」直接编译不过。
     */
    public static OrganizationPageResponse ofPage(List<OrganizationVO> data,
                                                  long total,
                                                  long current,
                                                  long size) {
        PageResponse<OrganizationVO> base = PageResponse.of(data, total, current, size);
        OrganizationPageResponse response = new OrganizationPageResponse();
        response.setSuccess(base.isSuccess());
        response.setMessage(base.getMessage());
        response.setErrorCode(base.getErrorCode());
        response.setData(base.getData());
        response.setTotal(base.getTotal());
        response.setCurrent(base.getCurrent());
        response.setSize(base.getSize());
        response.setPages(base.getPages());
        return response;
    }
}
