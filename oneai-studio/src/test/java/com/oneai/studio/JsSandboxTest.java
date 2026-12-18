package com.oneai.studio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.oneai.common.error.ApiException;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 代码节点沙箱的安全回归测试。
 *
 * <p>这些用例锁死沙箱的安全边界：一旦被放宽，攻击者就能借代码节点读取服务器文件、
 * 访问 Java 类或占满 CPU。每条用例都对应一个真实可利用的逃逸路径。
 */
class JsSandboxTest {

    private final JsSandbox sandbox = new JsSandbox(3_000L, 200);

    @Test
    @DisplayName("脚本用 return 交回结果")
    void returnsValueFromScript() {
        JsSandbox.Result result = sandbox.evaluate("return 1 + 2;", Map.of());
        assertFalse(result.timedOut());
        assertEquals("3", result.output());
    }

    @Test
    @DisplayName("全局变量可见：input 与 varsJson")
    void exposesInputGlobal() {
        JsSandbox.Result result = sandbox.evaluate("return input + '|' + varsJson;",
                Map.of("input", "你好", "varsJson", "{\"input\":\"你好\"}"));
        assertFalse(result.timedOut());
        assertTrue(result.output().startsWith("你好|"), result.output());
        assertTrue(result.output().contains("\"input\""), result.output());
    }

    @Test
    @DisplayName("禁止通过 load 读取并执行服务器文件")
    void cannotReadFilesViaLoad() {
        ApiException error = assertThrows(ApiException.class,
                () -> sandbox.evaluate("load('/etc/passwd'); return 'ok';", Map.of()));
        assertTrue(error.getMessage().contains("代码执行失败"), error.getMessage());
    }

    @Test
    @DisplayName("禁止访问 Java 类（Java.type）")
    void cannotAccessJavaClasses() {
        ApiException error = assertThrows(ApiException.class,
                () -> sandbox.evaluate("var T = Java.type('java.lang.System'); return 'ok';", Map.of()));
        assertTrue(error.getMessage().contains("代码执行失败"), error.getMessage());
        assertTrue(error.getMessage().contains("not allowed"), error.getMessage());
    }

    @Test
    @DisplayName("Packages 命名空间不含任何宿主类")
    void cannotReachPackagesGlobal() {
        // GraalJS 始终提供空的 Packages / Java 对象（与 Nashorn 不同），
        // 但 HostAccess.NONE + ClassFilter 使其无法解析到任何宿主类：
        // 遍历命名空间得到空列表，真正 new 出宿主类时直接抛 TypeError。
        JsSandbox.Result result = sandbox.evaluate(
                "return Object.keys(Packages.java).join(',') + '|' + Object.keys(Packages.java.lang).join(',');",
                Map.of());
        assertFalse(result.timedOut());
        assertEquals("|", result.output(), "Packages 命名空间不应暴露任何宿主类");

        ApiException error = assertThrows(ApiException.class,
                () -> sandbox.evaluate("return new Packages.java.io.File('/etc/passwd').getPath();", Map.of()));
        assertTrue(error.getMessage().contains("not allowed"), error.getMessage());
    }

    @Test
    @DisplayName("禁止 eval 动态执行代码")
    void cannotEvaluateDynamicCode() {
        ApiException error = assertThrows(ApiException.class,
                () -> sandbox.evaluate("return eval('1+1');", Map.of()));
        assertTrue(error.getMessage().contains("代码执行失败"), error.getMessage());
    }

    @Test
    @DisplayName("禁止 quit 终止宿主 JVM")
    void cannotKillHostJvmViaQuit() {
        // Nashorn 的 quit() 会直接 System.exit 掉整个 JVM；GraalJS 不提供该函数。
        ApiException error = assertThrows(ApiException.class,
                () -> sandbox.evaluate("quit(); return 'ok';", Map.of()));
        assertTrue(error.getMessage().contains("代码执行失败"), error.getMessage());
    }

    @Test
    @DisplayName("死循环被硬超时打断，线程随之退出")
    void timesOutOnInfiniteLoopAndStopsExecution() {
        long begin = System.currentTimeMillis();
        JsSandbox.Result result = sandbox.evaluate("while (true) { }", Map.of());
        long cost = System.currentTimeMillis() - begin;
        assertTrue(result.timedOut(), "死循环应被判定为超时");
        assertTrue(cost < 10_000L, "超时应在限定时间内返回，实际耗时 " + cost + "ms");
    }

    @Test
    @DisplayName("超大输出被截断")
    void truncatesOversizedOutput() {
        JsSandbox sandbox = new JsSandbox(3_000L, 10);
        JsSandbox.Result result = sandbox.evaluate("return 'x'.repeat(100);", Map.of());
        assertFalse(result.timedOut());
        assertTrue(result.output().startsWith("xxxxxxxxxx"), result.output());
        assertTrue(result.output().endsWith("...[已截断]"), result.output());
        assertEquals(10 + "...[已截断]".length(), result.output().length());
    }
}
