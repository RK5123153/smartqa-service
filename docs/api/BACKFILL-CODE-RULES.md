# BACKFILL-CODE-RULES —— 新增后端能力的代码约定（硬规则）

> **lead 实测产出**（2026-12-06）。依据：`.ai-memory/20261205/scout-backend.md` 第 1–4 节 + 实码复核。
> 配套读 `docs/api/BACKFILL-DB-CONVENTIONS.md`（数据库侧）。
> 违反下面任何一条 = 代码风格跑偏，评审会被打回。

---

## 0. 五条最容易写错的（先看这个）

| # | 规则 | 后果 |
|---|---|---|
| 1 | **全仓 0 处 `@Schema` 注解**（实测 `grep -rl "@Schema" --include=*.java` = 0） | VO 文档一律用 **Javadoc**。**不要引入 `@Schema`** |
| 2 | **项目没装 MyBatis-Plus 分页插件**（`MybatisPlusConfig.java:12-20` 明确写了不装） | **不要用 `PaginationInnerInterceptor`** —— 手写 `LIMIT #{limit} OFFSET #{offset}` |
| 3 | **全项目只有一个 `@RestControllerAdvice`**（`ApiExceptionHandler.java:38`） | **绝对不许再写一个全局异常处理器**（两个 advice 谁先谁后不定，错误体形状会飘） |
| 4 | **没有 XML mapper 文件**（全仓无 `resources/mapper/*.xml`） | SQL 写 **Java 文本块 `"""`** + `@Select`/`@Insert`/`@Update` |
| 5 | **PG 的可空参数必须 CAST** | 不 CAST → PG 报 `could not determine data type of parameter` |

---

## 1. 模块边界

- **默认不要新建 Maven 模块。** 新能力放进现有 6 个业务模块之一（catalog / chat / knowledge / memory / media / retrieval）。
  - ⚠️ **2026-12-06 例外：`smartqa-auth`（第 7 个业务模块，端口 8088）已按任务书新建。**
    三条理由都成立才批，**不是「这次特殊，下次也行」**：
    1. **鉴权必须独立服务**：登录 / 改密 / 签发 token 是「进门之前」的能力 —— 业务模块都要依赖它，
       它不能反过来依赖任何业务模块；塞进 catalog / memory 会立刻产生横向依赖，ArchUnit 会拦。
    2. **独立的库连接**：`t_user` 落在 `pg_chat`，但鉴权要能独立扩缩容、独立重启，
       不能因为某个业务模块重启就一起挂。
    3. **不能与业务模块耦合**：业务模块引用鉴权时只能引 `smartqa-common` 里的 `AuthContext`（纯上下文），
       不许引 `smartqa-auth` 的 service。
    ⚠️ **只有 auth 这一个例外。** 以后再有人要新建模块，先找 api-architect 裁决 —— 别拿这条当先例。
- `smartqa-common` 是**唯一被依赖方**，不依赖任何兄弟模块 → **新能力不许让 catalog 依赖 chat** 这类横向依赖（ArchUnit 会拦）。
  - `smartqa-auth` 同样遵守：`AuthContext` / `ResponseCodeEnum` 都在 common，auth 不被任何业务模块依赖。
- `smartqa-gateway` **不依赖 `smartqa-common`**（只有 nacos-discovery + gateway-server-webflux + loadbalancer）—— 别往网关里塞业务代码。
  - 网关对 auth 的支持是**纯路由级**的：`/v1/auth/**` → `lb://smartqa-auth` + 身份 header 剥离，不引入任何 auth 的代码。
- `smartqa-integration-tests` 是 test-only 模块，放 ArchUnit 边界规则 + MyBatis-Plus 真库集成测试。

---

## 2. 六层骨架（照抄，勿自创）

| 层 | 包路径 | 注解组合 |
|---|---|---|
| Controller | `<模块>.controller` | `@RestController` + `@RequestMapping` + `@Tag(name,description)`；方法 `@PostMapping`/`@GetMapping` + `@Operation(summary,description)` + **`@ApiOperationLog(description)`** + `@RequestBody @Valid` |
| Service | `<模块>.service` | `@Service` + `@Slf4j`；**构造器注入**(`private final XxxMapper mapper;`) |
| ServiceImpl | `<模块>.service` | 接口名 + `Impl`；**或直接一个 `@Service` 类**(逻辑简单、只有一个 Controller 用时) |
| VO 入参 | `<模块>.model.vo.customer` | **`@Data` 即可**(分页入参见 §3) |
| VO 出参 | `<模块>.model.vo.customer` | **`@Data` + `@AllArgsConstructor` + `@NoArgsConstructor` + `@Builder`** |
| DO | `<模块>.domain.dos` | **`@Data` + `@Builder` + `@NoArgsConstructor` + `@AllArgsConstructor` + `@TableName("t_xxx")`** |
| Mapper | `<模块>.domain.mapper` | `extends BaseMapper<DO>`；`@TableId(type = IdType.AUTO)` |

- **出参 VO 必须有 `@NoArgsConstructor`** —— 否则 Jackson 反序列化（Mapper 直接映射成 VO）会炸。
- **入参 VO 一般不加 `@Builder`**。

---

## 3. 分页

入参 VO **继承 `com.smartqa.common.model.common.BasePageQuery`**：

```java
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class XxxListReqVO extends BasePageQuery {
    private Long kbId;
}
```

⚠️ **子类绝对不许加 `@Builder`** —— Lombok 的 `@Builder` 只收集**本类**字段，父类的 `current`/`size` 会被**静默丢掉**（编译能过，调用方设不进去）。

Service 层写法（照抄 `CustomerServiceImpl.java:766-794`）：

```java
int current = query.currentOrDefault();
int size = query.sizeOrDefault();
// ⚠️ offset 用 long:页码无上限,(current-1)*size 在 int 里会溢出成负数
long offset = (long) (current - 1) * size;
...
return PageResponse.of(files, total, current, size);
```

- 列表 SQL 手写 `LIMIT #{limit} OFFSET #{offset}`；**count 查询必须用完全相同的过滤条件**（少一个 → 「共 30 条」但翻到底只有 8 条）。
- `PageResponse.of(data, total, current, size)` 的分页字段在**信封顶层**，`data` 只是数组。

---

## 4. SQL 写法（PostgreSQL）

### 4.1 可空参数必须 CAST

```sql
AND (CAST(#{kbId} AS bigint) IS NULL OR kb_id = CAST(#{kbId} AS bigint))
AND (CAST(#{fileName} AS text) IS NULL
     OR strpos(lower(original_file_name), lower(#{fileName})) > 0)
```

MyBatis 给 null 参数发的是「类型未定」，PG 靠 CAST 推类型 —— **不 CAST 直接报错**。

### 4.2 两条硬坑

- **不要在 `@Insert` 里写 `RETURNING id`** —— MyBatis 的 `@Insert` 对 `RETURNING` 映射不可靠（实测拿回来是 -1，那是影响行数）。**ID 由调用方再查一次**。
- **不要「先查再插」** —— 用 `ON CONFLICT (code) DO UPDATE SET ...`。

### 4.3 其它

- 多行 SQL 用 Java 文本块 `"""`（项目统一风格）。
- 聚合用 PG 的 `count(...) FILTER (WHERE ...)` + `LEFT JOIN`。
- `map-underscore-to-camel-case: true` 已开 —— 列名 `file_count` 自动映射到字段 `fileCount`，**不要手写 `@TableField`**。
- `updateById` **只更新非 null 字段**（MyBatis-Plus 默认 NOT_NULL 策略）→ 「动态更新」= 把要改的字段填进实体，没传的保持 null。

---

## 5. 异常

```java
// 业务规则不满足
throw new BizException(ResponseCodeEnum.KB_NAME_EMPTY);

// 需要非 400 的 HTTP 码
throw new BizException(ResponseCodeEnum.X.getErrorCode(), "自定义文案");
throw new ResponseStatusException(HttpStatus.NOT_FOUND, "生成图不存在:" + name);
```

- `BizException(ResponseCodeEnum.X)` **必须**让父类 `super(errorMessage)` 生效（现有构造器已经这么做了）。
- 动态文案（带数量）用 `new BizException(code.getErrorCode(), "该知识库下还有 " + n + " 个文件，请先删除文件")`。
- 错误响应体**保持 Spring 默认形状**（`timestamp/status/error/message/path`），由全局 handler 统一产出 —— **新代码不要自己拼错误体**。

---

## 6. 时间字段

- 列是 `timestamptz` → Java 侧**一律 `java.time.Instant`**，**不用 `LocalDateTime`**（pgjdbc 拒绝转换）。
- `create_time` / `update_time` 用数据库默认值 `CURRENT_TIMESTAMP`。

---

## 7. 其它硬约束

- `@ApiOperationLog(description=...)` **只给入参/出参都很小的接口**加（该注解会记录完整入参）。
- **绝不新建 `@RestControllerAdvice` / `@ControllerAdvice`**。
- **绝不改已有接口的签名或响应形态**（`GET /v2/ai/tools` 返���数组，前端在用）。
- `ResponseCodeEnum` **只加不改** —— 老码文案前端可能已经按它做提示了。
- 编译隔离：`./mvnw -q -pl <你的模块> -am -DskipTests compile`（**只编自己的模块**，别全量编，别人的模块可能正在改）。
