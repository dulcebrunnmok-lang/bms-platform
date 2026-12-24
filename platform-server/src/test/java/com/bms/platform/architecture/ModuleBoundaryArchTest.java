package com.bms.platform.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 模块边界规则，对应 dev-conventions.md 2.1 的六条依赖规则。
 *
 * <p>模块包结构约定（dev-conventions.md 2）：
 * {@code com.bms.platform.<module>.{api, web, app, domain, infra}}。
 * 现阶段还没有业务代码，因此所有规则都开启 allowEmptyShould：规则本身必须就位，
 * 一旦出现违规代码立即失败。
 */
@AnalyzeClasses(packages = "com.bms.platform", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundaryArchTest {

    /** 平台核心服务的业务模块，与 dev-conventions.md 2 的模块清单一致。 */
    private static final List<String> MODULES = List.of(
            "iam", "asset", "realtime", "control", "alarm",
            "energy", "schedule", "graphic", "report", "ops", "timeseries");

    /** 模块内部不允许被其他模块引用的实现层（只有 api 可以跨模块使用）。 */
    private static final List<String> INTERNAL_LAYERS = List.of("web", "app", "domain", "infra");

    /** 规则 1：模块 A 只能引用模块 B 的 api 包。 */
    @ArchTest
    static final ArchRule modulesShallOnlyAccessApiPackagesOfOthers = modulesMayOnlyAccessApiOfOtherModules();

    /** 规则 2：domain 包不得依赖 infra、web、Spring Web 和 MyBatis。 */
    @ArchTest
    static final ArchRule domainMustNotDependOnInfraWebSpringOrMyBatis = noClasses()
            .that().resideInAPackage("com.bms.platform..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.bms.platform..infra..",
                    "com.bms.platform..web..",
                    "org.springframework.web..",
                    "org.apache.ibatis..",
                    "com.baomidou.mybatisplus..")
            .allowEmptyShould(true)
            .because("dev-conventions 2.1-2：domain 只放实体与领域规则，保持可单测");

    /** 规则 3：web 包不得直接调用 infra 包（必须经过 app 层）。 */
    @ArchTest
    static final ArchRule webMustNotDependOnInfra = noClasses()
            .that().resideInAPackage("com.bms.platform..web..")
            .should().dependOnClassesThat().resideInAPackage("com.bms.platform..infra..")
            .allowEmptyShould(true)
            .because("dev-conventions 2.1-3：Controller 只做参数转换，事务与外部访问在 app/infra");

    /** 规则 4：只有 timeseries.infra 可以引用 TDengine 驱动。 */
    @ArchTest
    static final ArchRule onlyTimeseriesInfraMayUseTdengineDriver = noClasses()
            .that().resideOutsideOfPackage("com.bms.platform.timeseries.infra..")
            .should().dependOnClassesThat().resideInAnyPackage("com.taosdata..")
            .allowEmptyShould(true)
            .because("dev-conventions 2.1-4：时序访问统一封装在 TimeSeriesRepository 之后");

    /** 规则 5：只有 control 模块可以发布 MQTT 指令主题。 */
    @ArchTest
    static final ArchRule onlyControlMayPublishMqttCommands = noClasses()
            .that().resideOutsideOfPackage("com.bms.platform.control..")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("MqttPublisher")
            .allowEmptyShould(true)
            .because("dev-conventions 2.1-5：所有写点必须经过 M06，其他模块不得直接下发指令");

    /** 规则 6a：模块之间禁止循环依赖。 */
    @ArchTest
    static final ArchRule moduleDependenciesMustBeFreeOfCycles = slices()
            .matching("com.bms.platform.(*)..")
            .should().beFreeOfCycles()
            .allowEmptyShould(true)
            .because("dev-conventions 2.1-6：模块依赖方向必须与 architecture.md 3.2 一致");

    /** 规则 6b：M02（asset）只依赖 M01（iam），不依赖任何其他业务模块（architecture.md 3.3 铁律 1）。 */
    @ArchTest
    static final ArchRule assetMayOnlyDependOnIam = noClasses()
            .that().resideInAPackage("com.bms.platform.asset..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.bms.platform.realtime..",
                    "com.bms.platform.control..",
                    "com.bms.platform.alarm..",
                    "com.bms.platform.energy..",
                    "com.bms.platform.schedule..",
                    "com.bms.platform.graphic..",
                    "com.bms.platform.report..",
                    "com.bms.platform.ops..",
                    "com.bms.platform.timeseries..")
            .allowEmptyShould(true)
            .because("architecture 3.3-1：M02 是基础模块，只依赖 M01");

    private static ArchRule modulesMayOnlyAccessApiOfOtherModules() {
        List<ArchRule> rules = new ArrayList<>();
        for (String module : MODULES) {
            List<String> foreignInternalPackages = new ArrayList<>();
            for (String other : MODULES) {
                if (other.equals(module)) {
                    continue;
                }
                for (String layer : INTERNAL_LAYERS) {
                    foreignInternalPackages.add("com.bms.platform." + other + "." + layer + "..");
                }
            }
            rules.add(noClasses()
                    .that().resideInAPackage("com.bms.platform." + module + "..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage(foreignInternalPackages.toArray(String[]::new))
                    .allowEmptyShould(true)
                    .because("dev-conventions 2.1-1：" + module + " 只能引用其他模块的 api 包"));
        }
        ArchRule combined = null;
        for (ArchRule rule : rules) {
            combined = combined == null ? rule : CompositeArchRule.of(combined).and(rule);
        }
        return Objects.requireNonNull(combined, "模块列表不能为空");
    }
}
