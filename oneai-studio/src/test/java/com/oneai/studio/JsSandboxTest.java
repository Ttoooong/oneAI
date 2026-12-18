package com.oneai.studio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 代码节点沙箱的安全边界测试。
 *
 * <p>这些用例是回归护栏：任何一次放宽沙箱配置的改动都会让它们失败。
 */
class JsSandboxTest {

    private final JsSandbox sandbox = new JsSandbox(2000, 20000);

    @Test
    void returnsValueFromScript() {
        JsSandbox.Result result = sandbox.evaluate("return input.length;", Map.of("input", "hello"));
        assertThat(result.timedOut()).isFalse();
        assertThat(result.output()).isEqualTo("5");
    }

    @Test
    void exposesInputGlobal() {
        JsSandbox.Result result = sandbox.evaluate("return input.toUpperCase();", Map.of("input", "abc"));
        assertThat(result.output()).isEqualTo("ABC");
    }

    @Test
    void cannotReadFilesViaLoad() {
        assertThatThrownBy(() -> sandbox.evaluate("return load('/etc/passwd');", Map.of()))
                .isInstanceOf(com.oneai.common.error.ApiException.class);
    }

    @Test
    void cannotAccessJavaClasses() {
        assertThatThrownBy(() -> sandbox.evaluate("return Java.type('java.lang.Runtime');", Map.of()))
                .isInstanceOf(com.oneai.common.error.ApiException.class);
    }

    @Test
    void cannotReachPackagesGlobal() {
        assertThatThrownBy(() -> sandbox.evaluate("return Packages.java.lang.System;", Map.of()))
                .isInstanceOf(com.oneai.common.error.ApiException.class);
    }

    @Test
    void cannotEvaluateDynamicCode() {
        assertThatThrownBy(() -> sandbox.evaluate("return eval('1+1');", Map.of()))
                .isInstanceOf(com.oneai.common.error.ApiException.class);
    }

    @Test
    void timesOutOnInfiniteLoopAndStopsExecution() throws Exception {
        JsSandbox sandbox = new JsSandbox(500, 20000);
        JsSandbox.Result result = sandbox.evaluate("while (true) { }", Map.of());
        assertThat(result.timedOut()).isTrue();

        // 超时后线程必须真正结束，不能留下持续占用 CPU 的僵尸线程。
        Thread.sleep(300);
        long alive = Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().startsWith("workflow-code-sandbox") && t.isAlive())
                .count();
        assertThat(alive).isZero();
    }

    @Test
    void truncatesOversizedOutput() {
        JsSandbox sandbox = new JsSandbox(2000, 10);
        JsSandbox.Result result = sandbox.evaluate("return 'x'.repeat(5000);", Map.of());
        assertThat(result.output().length()).isLessThanOrEqualTo(10 + "...[已截断]".length());
    }
}
