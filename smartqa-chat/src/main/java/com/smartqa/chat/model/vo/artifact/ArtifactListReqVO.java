package com.smartqa.chat.model.vo.artifact;

import com.smartqa.common.model.common.BasePageQuery;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 产物列表入参 —— {@code POST /v1/artifacts/list}(契约 B-1)。
 *
 * <p>⚠️ <b>继承 {@link BasePageQuery} 拿 {@code current} / {@code size}</b>,
 * 并且<b>绝对不许加 {@code @Builder}</b>:Lombok 的 {@code @Builder} 只收集本类字段,
 * 父类的 current / size 会被静默丢掉(编译能过,调用方却发现设不进去)。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class ArtifactListReqVO extends BasePageQuery {

    /**
     * 关键字 —— 匹配文件名(子串,大小写不敏感);null / 空 = 不过滤。
     */
    @Size(max = 200, message = "关键字太长")
    private String keyword;

    /**
     * 扩展名白名单 —— 只列这些扩展名的产物;null / 空 = 全列。
     *
     * <p>⚠️ <b>传的是扩展名(不带点),不是类别名</b>:比如 {@code ["pdf","docx"]}。
     * 白名单是后端定死的(契约 §5.4),前端按分类 tab 传对应的那一组扩展名。
     */
    @Size(max = 100, message = "扩展名过滤项太多")
    private List<String> fileTypes;
}
