package com.smartqa.it;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * <b>服务边界约束</b> —— 把「微服务该有的纪律」用测试钉死。
 *
 * <p>⚠️ <b>为什么必须有这个</b>:微服务最常见的退化方式是
 * 「<b>分布式单体</b>」—— 拆成了几个进程,却互相直接调用对方的实现类。
 * 那样的话:
 * <ul>
 *   <li>改一个服务要同时改另一个,「独立发版」变成空话;</li>
 *   <li>对方重构一下,你就编不过;</li>
 *   <li>而且拆分带来的「独立部署」收益全被抵消了 —— 改一个东西还是要一起发版。</li>
 * </ul>
 * 靠 code review 守这条线是守不住的:<b>它得是一条会红的测试</b>。
 *
 * <p>⚠️ <b>这个测试放在独立的模块里</b>:它要同时看到各个服务的字节码,
 * 而服务之间不能互相依赖(Maven 循环依赖)—— 所以只能由一个「谁都能看见」的模块来扫。
 */
@AnalyzeClasses(packages = "com.smartqa", importOptions = ImportOption.DoNotIncludeTests.class)
class ServiceBoundaryTests {

    /**
     * <b>服务之间不许直接依赖对方的实现类</b> —— 只能依赖 {@code com.smartqa.common}。
     *
     * <p>⚠️ <b>怎么读这条规则</b>:它列出的是「每个服务不许碰哪些包」。
     * 比如 chat 服务不许 import {@code com.smartqa.retrieval..} ——
     * chat 要检索,只能拿 common 里的 {@code RetrievalClient} 契约去调。
     */
    @ArchTest
    static final ArchRule 服务之间只通过common契约交互 =
            noClasses()
                    .that().resideInAPackage("com.smartqa.chat..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.smartqa.retrieval..",
                            "com.smartqa.knowledge..",
                            "com.smartqa.memory..",
                            "com.smartqa.catalog..",
                            "com.smartqa.media..")
                    .because("chat 只能通过 common 里的契约调别的服务 —— 直接依赖对方的实现类,"
                            + "就退化成「分布式单体」了:改一处要动两个,独立发版成了空话");

    /** 检索服务不许依赖知识库服务 —— 反向依赖同样是环 */
    @ArchTest
    static final ArchRule 检索服务不依赖知识库服务 =
            noClasses()
                    .that().resideInAPackage("com.smartqa.retrieval..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.smartqa.knowledge..",
                            "com.smartqa.memory..",
                            "com.smartqa.catalog..",
                            "com.smartqa.media..")
                    .because("knowledge ↔ retrieval 一旦互相依赖就成环:两边都没法单独发版。"
                            + "检索侧要看文件状态,靠的是自己的读模型 t_kg_document,不是回 knowledge 查");

    /** 知识库服务不许依赖记忆 / 目录 / 媒体 —— 它只管文件 */
    @ArchTest
    static final ArchRule 知识库服务只依赖检索契约 =
            noClasses()
                    .that().resideInAPackage("com.smartqa.knowledge..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.smartqa.memory..",
                            "com.smartqa.catalog..",
                            "com.smartqa.media..")
                    .because("knowledge 的职责只有「文件」:上传、切块、把投影交给检索服务。"
                            + "它不该知道记忆和模型目录的存在");

    /**
     * <b>跨服务调用的 HTTP 实现是 common 的内部细节</b> —— 别的服务不许直接用。
     *
     * <p>⚠️ <b>为什么不禁止「用 RestClient」本身</b>:调<b>外部厂商</b>(天气、TTS、
     * 百炼重排)当然要用 HTTP 客户端,那是合理的。真正要禁的是
     * 「绕过契约自己去调内部服务」—— 那会绕过统一的那一套
     * (地址解析、traceId 透传、失败降级策略),几个服务各写各的,行为会不一致。
     *
     * <p>所以这条规则盯的是 {@code com.smartqa.common.client.http} 这个包:
     * 里面的实现类只归 common 自己用,别的服务拿接口({@code RetrievalClient}
     * / {@code MemoryClient})注入就行。
     */
    @ArchTest
    static final ArchRule 跨服务调用的HTTP实现是common的内部细节 =
            noClasses()
                    .that().resideOutsideOfPackage("com.smartqa.common..")
                    .and().resideInAPackage("com.smartqa..")
                    .should().dependOnClassesThat().resideInAPackage("com.smartqa.common.client.http..")
                    .because("跨服务调用的地址解析、traceId 透传、失败降级都收在 common 的契约客户端里;"
                            + "别的服务直接用它的实现类,就绕过了那一套统一处理");

    /**
     * <b>数据所有权</b>:每个服务的 Mapper 只许碰自己的包。
     *
     * <p>⚠️ <b>为什么</b>:微服务里「直连别人的库」是最典型的反模式 ——
     * 表结构一变你就跟着改,而且对方根本不知道你查了它的表。
     */
    @ArchTest
    static final ArchRule Mapper不许跨服务 =
            noClasses()
                    .that().resideInAPackage("com.smartqa.retrieval..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.smartqa.knowledge.domain..",
                            "com.smartqa.memory.domain..",
                            "com.smartqa.catalog.domain..")
                    .because("检索服务的数据是 pg_retrieval,知识库的数据是 pg_knowledge —— "
                            + "各归各的。要看文件状态就用自己的读模型 t_kg_document");
}
