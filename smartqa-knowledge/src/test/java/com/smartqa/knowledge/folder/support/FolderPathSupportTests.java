package com.smartqa.knowledge.folder.support;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link FolderPathSupport} 的单元测试 —— <b>路径串模型的「语法」规则</b>。
 *
 * <p>⚠️ 这里不连数据库:路径规范化是纯函数,规则全在这一层。
 * 「这个文件夹存不存在」「同级有没有同名」那些要查库的,放在
 * {@code FolderServiceTests} 里。
 */
class FolderPathSupportTests {

    private static void assertInvalid(String raw) {
        BizException e = assertThrows(BizException.class, () -> FolderPathSupport.normalize(raw));
        assertEquals(ResponseCodeEnum.FOLDER_PATH_INVALID.getErrorCode(), e.getErrorCode(),
                "路径 [" + raw + "] 应该被判非法");
    }

    private static void assertInvalid(Runnable action) {
        BizException e = assertThrows(BizException.class, action::run);
        assertEquals(ResponseCodeEnum.FOLDER_PATH_INVALID.getErrorCode(), e.getErrorCode());
    }

    @Test
    @DisplayName("根目录是空串 —— null / 空白 / 斜杠都归一成空串")
    void rootIsEmptyString() {
        assertEquals("", FolderPathSupport.normalize(null));
        assertEquals("", FolderPathSupport.normalize(""));
        assertEquals("", FolderPathSupport.normalize("   "));
        assertEquals("", FolderPathSupport.normalize("/"));
        assertEquals("", FolderPathSupport.normalize("///"));
    }

    @Test
    @DisplayName("首尾的斜杠会被去掉 —— /a/b/ 和 a/b 是同一条路径")
    void trimsSlashes() {
        assertEquals("a/b", FolderPathSupport.normalize("/a/b"));
        assertEquals("a/b", FolderPathSupport.normalize("a/b/"));
        assertEquals("a/b", FolderPathSupport.normalize("/a/b/"));
        assertEquals("a b", FolderPathSupport.normalize(" a b "));
    }

    @Test
    @DisplayName("空段 / . / .. 一律拒掉(防路径穿越式注入)")
    void rejectsTraversalSegments() {
        assertInvalid("a//b");
        assertInvalid("./a");
        assertInvalid("../a");
        assertInvalid("a/../b");
        assertInvalid("a/./b");
        assertInvalid("..");
        assertInvalid(".");
    }

    @Test
    @DisplayName("反斜杠拒掉 —— Windows 上它是路径分隔符")
    void rejectsBackslash() {
        assertInvalid("a\\b");
        assertInvalid("..\\..\\etc");
    }

    @Test
    @DisplayName("层级 ≤ 16、单段 ≤ 128、总长 ≤ 1024")
    void enforcesLimits() {
        // 16 层刚好合法
        String ok16 = String.join("/", java.util.Collections.nCopies(16, "d"));
        assertEquals(ok16, FolderPathSupport.normalize(ok16));
        // 17 层超了
        String tooDeep = String.join("/", java.util.Collections.nCopies(17, "d"));
        assertInvalid(tooDeep);

        // 单段 128 字符合法
        String ok128 = "x".repeat(128);
        assertEquals(ok128, FolderPathSupport.normalize(ok128));
        // 129 字符超了
        assertInvalid("x".repeat(129));
    }

    @Test
    @DisplayName("名字:空 → 20081;带 / → 20085")
    void nameRules() {
        BizException empty = assertThrows(BizException.class, () -> FolderPathSupport.normalizeName("  "));
        assertEquals(ResponseCodeEnum.FOLDER_NAME_EMPTY.getErrorCode(), empty.getErrorCode());
        assertEquals(ResponseCodeEnum.FOLDER_NAME_EMPTY.getErrorCode(),
                assertThrows(BizException.class, () -> FolderPathSupport.normalizeName(null)).getErrorCode());
        assertInvalid(() -> FolderPathSupport.normalizeName("a/b"));
    }

    @Test
    @DisplayName("父路径 / 末段 / 拼接")
    void pathParts() {
        assertEquals("a", FolderPathSupport.parentOf("a/b"));
        assertEquals("", FolderPathSupport.parentOf("a"));
        assertEquals("", FolderPathSupport.parentOf(""));
        assertEquals("b", FolderPathSupport.nameOf("a/b"));
        assertEquals("a", FolderPathSupport.nameOf("a"));
        assertEquals("", FolderPathSupport.nameOf(""));
        assertEquals("a/b", FolderPathSupport.join("a", "b"));
        assertEquals("b", FolderPathSupport.join("", "b"));
    }

    @Test
    @DisplayName("isUnder 按「段边界」判断 —— ab 不在 a 底下")
    void isUnderRespectsSegmentBoundary() {
        assertTrue(FolderPathSupport.isUnder("a", "a"));
        assertTrue(FolderPathSupport.isUnder("a/b", "a"));
        assertTrue(FolderPathSupport.isUnder("a/b/c", "a/b"));
        // ⚠️ 这一条是「往自己子树里搬」能挡住的关键:
        //    字符串前缀会把 "ab" 误判成 "a" 的子目录
        assertFalse(FolderPathSupport.isUnder("ab", "a"));
        assertFalse(FolderPathSupport.isUnder("b", "a"));
        assertTrue(FolderPathSupport.isUnder("anything", ""));
    }
}
