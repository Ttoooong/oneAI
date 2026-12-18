package com.oneai;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * 分层依赖约束：api -> studio/chat/kb -> dal/ai -> contract -> common，禁止反向依赖。
 */
@AnalyzeClasses(packages = "com.oneai", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule common_不得依赖其他模块 =
            noClasses().that().resideInAPackage("com.oneai.common..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.oneai.dal..", "com.oneai.contract..", "com.oneai.ai..",
                            "com.oneai.kb..", "com.oneai.graph..", "com.oneai.chat..", "com.oneai.studio..",
                            "com.oneai.account..", "com.oneai.api..");

    @ArchTest
    static final ArchRule contract_不得依赖实现模块 =
            noClasses().that().resideInAPackage("com.oneai.contract..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.oneai.dal..", "com.oneai.kb..", "com.oneai.graph..",
                            "com.oneai.chat..", "com.oneai.studio..", "com.oneai.account..", "com.oneai.api..");

    @ArchTest
    static final ArchRule dal_不得依赖业务模块 =
            noClasses().that().resideInAPackage("com.oneai.dal..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.oneai.kb..", "com.oneai.graph..", "com.oneai.chat..",
                            "com.oneai.studio..", "com.oneai.account..", "com.oneai.api..");

    @ArchTest
    static final ArchRule kb_不得依赖上层模块 =
            noClasses().that().resideInAPackage("com.oneai.kb..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.oneai.graph..", "com.oneai.chat..", "com.oneai.studio..",
                            "com.oneai.api..", "com.oneai.account..");

    @ArchTest
    static final ArchRule graph_不得依赖上层模块 =
            noClasses().that().resideInAPackage("com.oneai.graph..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.oneai.kb..", "com.oneai.chat..", "com.oneai.studio..",
                            "com.oneai.api..", "com.oneai.account..", "com.oneai.modelgateway..");

    @ArchTest
    static final ArchRule chat_不得依赖上层模块 =
            noClasses().that().resideInAPackage("com.oneai.chat..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.oneai.api..", "com.oneai.studio..");

    @ArchTest
    static final ArchRule studio_不得依赖api =
            noClasses().that().resideInAPackage("com.oneai.studio..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.oneai.api..", "com.oneai.account..");

    @ArchTest
    static final ArchRule gateway_不得依赖上层模块 =
            noClasses().that().resideInAPackage("com.oneai.modelgateway..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.oneai.api..", "com.oneai.studio..", "com.oneai.chat..",
                            "com.oneai.account..", "com.oneai.kb..", "com.oneai.graph..");
}
