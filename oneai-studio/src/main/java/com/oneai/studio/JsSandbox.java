package com.oneai.studio;

import com.oneai.common.error.ApiException;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Value;

/**
 * 代码节点的 JS 沙箱。
 *
 * <p>安全边界（不要在别处放宽）：
 * <ul>
 *   <li>{@code allowAllAccess(false)} + {@code HostAccess.NONE}：脚本无法触碰任何 Java 类，
 *       {@code Java.type}、{@code java.*}、{@code Packages} 均不可用。</li>
 *   <li>{@code allowIO(false)}：禁止文件读写。</li>
 *   <li>{@code js.load=false}：移除 {@code load} / {@code loadWithNewGlobal}，
 *       否则脚本可读取并执行服务器上的任意文件。</li>
 *   <li>{@code js.allow-eval=false}：禁用 {@code eval} 与 {@code new Function}。</li>
 *   <li>超时用 {@link Context#close(boolean)} 硬中断：GraalJS 能真正终止正在执行的脚本，
 *       而 Nashorn 的线程中断不生效，超时脚本会一直占用 CPU。</li>
 * </ul>
 *
 * <p>脚本在独立线程上执行；输出按字符上限截断，避免返回超大字符串。
 */
public final class JsSandbox {

    private final long timeoutMillis;
    private final int maxOutputChars;

    public JsSandbox(long timeoutMillis, int maxOutputChars) {
        this.timeoutMillis = timeoutMillis;
        this.maxOutputChars = maxOutputChars;
    }

    /** 沙箱执行结果。{@code output} 为脚本返回值（已截断）。 */
    public record Result(String output, boolean timedOut) {
    }

    /**
     * 在沙箱里执行脚本并返回其返回值。
     *
     * @param source 脚本文本
     * @param globals 暴露给脚本的全局变量（全部为不可变字符串）
     */
    public Result evaluate(String source, java.util.Map<String, String> globals) {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "workflow-code-sandbox");
            thread.setDaemon(true);
            return thread;
        });
        Context context = null;
        Future<Value> future = null;
        boolean timedOut = false;
        try {
            context = Context.newBuilder("js")
                    .allowAllAccess(false)
                    .allowHostAccess(HostAccess.NONE)
                    .allowHostClassLookup(name -> false)
                    .allowIO(false)
                    .allowNativeAccess(false)
                    .allowCreateProcess(false)
                    .allowCreateThread(false)
                    .allowEnvironmentAccess(org.graalvm.polyglot.EnvironmentAccess.NONE)
                    .allowPolyglotAccess(org.graalvm.polyglot.PolyglotAccess.NONE)
                    .allowValueSharing(false)
                    .allowExperimentalOptions(true)
                    .option("js.load", "false")
                    .option("js.console", "false")
                    .option("js.global-arguments", "false")
                    .option("js.allow-eval", "false")
                    .option("js.nashorn-compat", "false")
                    .out(sink)
                    .err(sink)
                    .build();
            for (java.util.Map.Entry<String, String> entry : globals.entrySet()) {
                context.getBindings("js").putMember(entry.getKey(), entry.getValue());
            }
            // 代码节点约定「用 return 返回结果」，这里包一层函数保持与既有脚本的兼容性。
            String script = wrap(source == null ? "" : source);
            future = executor.submit(() -> context.eval("js", script));
            Value value = future.get(timeoutMillis, TimeUnit.MILLISECONDS);
            return new Result(truncate(value == null ? "" : value.toString()), false);
        } catch (TimeoutException ex) {
            timedOut = true;
            // 硬中断：正在执行的脚本会被取消，线程随之退出。
            close(true, context);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof PolyglotException polyglot && polyglot.isCancelled()) {
                timedOut = true;
            } else {
                throw new ApiException(com.oneai.common.error.ErrorType.VALIDATION,
                        "代码执行失败：" + describe(cause));
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("代码执行被中断");
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(com.oneai.common.error.ErrorType.VALIDATION,
                    "代码执行失败：" + describe(ex));
        } finally {
            close(true, context);
            if (future != null) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return new Result(truncate(sink.toString(StandardCharsets.UTF_8)), true);
    }

    /**
     * 把「顶层 return」的脚本包进函数体，让代码节点可以用 return 交回结果。
     * 脚本里若已自行定义函数并 return，包装层仍能正常工作。
     */
    private static String wrap(String source) {
        return "(function(){\n" + source + "\n})()";
    }

    private static String describe(Throwable cause) {
        if (cause == null) {
            return "未知错误";
        }
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            return cause.getClass().getSimpleName();
        }
        return message;
    }

    private static void close(boolean cancelIfExecuting, Context context) {
        if (context == null) {
            return;
        }
        try {
            context.close(cancelIfExecuting);
        } catch (IllegalStateException ignored) {
            // 上下文正在其他线程执行且未允许取消，忽略。
        }
    }

    private String truncate(String value) {
        if (value == null) {
            return "";
        }
        if (value.length() <= maxOutputChars) {
            return value;
        }
        return value.substring(0, maxOutputChars) + "...[已截断]";
    }

    /** 供测试确认沙箱配置确实生效。 */
    static OutputStream nullSink() {
        return OutputStream.nullOutputStream();
    }
}
