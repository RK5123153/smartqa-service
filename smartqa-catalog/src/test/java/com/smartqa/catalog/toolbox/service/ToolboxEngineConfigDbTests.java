package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.domain.mapper.ToolboxCredentialMapper;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxEngineConfigMapper;
import com.smartqa.catalog.toolbox.model.vo.toolbox.EngineConfigVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.EngineSaveReqVO;
import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 引擎配置的「删掉 → 用同名重建」—— <b>连真库</b>（PostgreSQL），不起 Spring 上下文。
 *
 * <p>⚠️ 软删的行仍然占着 {@code code}（唯一索引不排除 deleted），所以重建会一直撞
 * 「已经有同名的配置了」—— 用户删掉一个存储后端，想用同名新建一个就建不出来。
 *
 * <p>⚠️ 跑测试必须显式指定库（{@code MybatisTestSupport} 不传 {@code postgres.url} 会直接抛异常）：
 * <pre>
 * mvn -o test -pl smartqa-catalog -Dtest=ToolboxEngineConfigDbTests \
 *   -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/pg_catalog
 * </pre>
 */
class ToolboxEngineConfigDbTests {

    private static SqlSessionFactory factory;

    private static SqlSession session;

    /**
     * 本轮造出来的行（每个用例结束清掉）
     */
    private final List<String> createdIds = new ArrayList<>();

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(
                ToolboxEngineConfigMapper.class, ToolboxCredentialMapper.class);
        session = factory.openSession();
    }

    @AfterAll
    static void tearDown() {
        if (session != null) {
            session.close();
        }
    }

    @AfterEach
    void cleanUp() {
        ToolboxEngineConfigMapper mapper = session.getMapper(ToolboxEngineConfigMapper.class);
        for (String id : createdIds) {
            mapper.softDelete(Long.parseLong(id));
        }
        session.commit();
        createdIds.clear();
    }

    /**
     * 真实 mapper + 真实 cipher 的引擎配置服务
     */
    private ToolboxEngineConfigService service() {
        return new ToolboxEngineConfigService(
                session.getMapper(ToolboxEngineConfigMapper.class),
                new ToolboxCredentialService(
                        session.getMapper(ToolboxCredentialMapper.class),
                        new ToolboxSecretCipher("it-test-key")));
    }

    private EngineSaveReqVO request(String code, String name) {
        EngineSaveReqVO req = new EngineSaveReqVO();
        req.setCode(code);
        req.setName(name);
        req.setConfig(Map.of("provider", "minio"));
        return req;
    }

    @Test
    @DisplayName("删掉 → 用同名重建：以前恒撞「已经有同名的配置了」")
    void deletedCodeCanBeReused() {
        ToolboxEngineConfigService service = service();
        String code = "it-engine-" + System.nanoTime();

        EngineConfigVO first = service.create(
                ToolboxEngineConfigService.CATEGORY_STORAGE, request(code, "IT 引擎配置"));
        createdIds.add(first.getId());

        assertTrue(service.delete(first.getId()), "删掉应该成功");

        // 同名重建 —— 修复前这里抛「已经有同名的配置了」
        EngineConfigVO second = service.create(
                ToolboxEngineConfigService.CATEGORY_STORAGE, request(code, "IT 引擎配置（重建）"));
        createdIds.add(second.getId());

        assertNotEquals(first.getId(), second.getId(), "重建应该是一条新行");
        assertEquals(code, second.getCode(), "新行拿回原来的 code");
    }

    @Test
    @DisplayName("活着的行仍然占着名字 —— 重名要撞「已经有同名的配置了」，不能被绕过")
    void liveCodeStillBlocksDuplicate() {
        ToolboxEngineConfigService service = service();
        String code = "it-engine-" + System.nanoTime();

        EngineConfigVO first = service.create(
                ToolboxEngineConfigService.CATEGORY_STORAGE, request(code, "IT 引擎配置"));
        createdIds.add(first.getId());

        BizException error = assertThrows(BizException.class, () -> service.create(
                        ToolboxEngineConfigService.CATEGORY_STORAGE, request(code, "IT 引擎配置（重名）")),
                "活着的行占着名字，重名必须被挡住");
        assertEquals(ResponseCodeEnum.TOOLBOX_NAME_DUPLICATED.getErrorCode(), error.getErrorCode(),
                "重名应该报 TOOLBOX_NAME_DUPLICATED");
    }
}
