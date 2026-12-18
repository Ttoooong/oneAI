package com.oneai.kb;

import com.oneai.common.error.ApiException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 网页抓取：把链接转成标题 + 正文文本，用于链接入库。
 *
 * <p>只做去标签与空白清理，不执行页面脚本，避免引入安全风险。
 *
 * <p>链接是用户可控输入，抓取前会经 {@link UrlGuard} 校验，阻断指向内网、
 * 云元数据服务等地址的请求（SSRF）。重定向不自动跟随，避免公开地址
 * 302 到内网地址绕过校验。
 */
public final class PageFetcher {

    private static final int MAX_BYTES = 2_000_000;
    private static final int MAX_REDIRECTS = 5;
    private static final Pattern TITLE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final Pattern META_CHARSET =
            Pattern.compile("(?i)<meta[^>]+charset=[\"']?([\\w-]+)");

    private PageFetcher() {
    }

    public record Page(String title, String text) {
    }

    public static Page fetch(String url) {
        URI target = UrlGuard.validate(url);
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                // 不自动跟随重定向：每一跳都要重新做地址校验
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        try {
            HttpResponse<byte[]> response = send(client, target);
            int redirects = 0;
            while (isRedirect(response.statusCode())) {
                if (redirects++ >= MAX_REDIRECTS) {
                    throw ApiException.upstream("网页重定向次数过多");
                }
                String location = response.headers().firstValue("Location").orElse(null);
                if (location == null || location.isBlank()) {
                    throw ApiException.upstream("网页重定向缺少 Location");
                }
                URI next = UrlGuard.validate(target.resolve(location).toString());
                response = send(client, next);
                target = next;
            }
            if (response.statusCode() / 100 != 2) {
                throw ApiException.upstream("网页返回异常状态：" + response.statusCode());
            }
            byte[] bytes = response.body();
            if (bytes.length > MAX_BYTES) {
                bytes = java.util.Arrays.copyOf(bytes, MAX_BYTES);
            }
            String html = new String(bytes, StandardCharsets.UTF_8);

            String title = "";
            Matcher titleMatcher = TITLE.matcher(html);
            if (titleMatcher.find()) {
                title = titleMatcher.group(1).replaceAll("\\s+", " ").strip();
            }
            String withoutNoise = html
                    .replaceAll("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>", " ")
                    .replaceAll("(?is)<!--.*?-->", " ");
            String text = withoutNoise.replaceAll("(?s)<[^>]+>", "\n")
                    .replaceAll("&nbsp;", " ")
                    .replaceAll("&amp;", "&")
                    .replaceAll("&lt;", "<")
                    .replaceAll("&gt;", ">")
                    .replaceAll("&quot;", "\"")
                    .replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                    .replaceAll("\\n\\s*\\n\\s*\\n+", "\n\n")
                    .strip();
            if (text.isBlank()) {
                throw ApiException.validation("网页没有可提取的正文");
            }
            return new Page(title.isBlank() ? target.toString() : title, text);
        } catch (ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("抓取网页被中断");
        } catch (Exception ex) {
            throw ApiException.upstream("抓取网页失败：" + ex.getMessage());
        }
    }

    private static HttpResponse<byte[]> send(HttpClient client, URI uri)
            throws java.io.IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "oneAI-KnowledgeBot/0.1")
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    /** 从响应头或 meta 中推断字符集，供后续扩展使用。 */
    public static String detectCharset(String contentType, String html) {
        if (contentType != null) {
            Matcher matcher = Pattern.compile("(?i)charset=([\\w-]+)").matcher(contentType);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        if (html != null) {
            Matcher matcher = META_CHARSET.matcher(html);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return "UTF-8";
    }
}
