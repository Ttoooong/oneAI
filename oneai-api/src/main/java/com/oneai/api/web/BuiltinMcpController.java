package com.oneai.api.web;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内置 MCP 服务器：在 {@code POST /mcp} 上实现 JSON-RPC 2.0，供 MCP Hub 直接接入。
 *
 * <p>提供计算、时间、UUID、文本统计、JSON 格式化等无副作用工具。它不读写租户数据，
 * 因此不参与鉴权；同时也让 MCP 功能开箱即可验证，无需外部依赖。
 */
@RestController
public class BuiltinMcpController {

    private static final String PROTOCOL_VERSION = "2024-11-05";

    @PostMapping(value = "/mcp", produces = "application/json")
    public Map<String, Object> handle(@RequestBody Map<String, Object> request) {
        Object id = request.get("id");
        String method = String.valueOf(request.getOrDefault("method", ""));
        if (id == null) {
            // 通知消息（notifications/initialized 等）不需要响应体。
            return Map.of();
        }
        try {
            Object result = switch (method) {
                case "initialize" -> Map.of(
                        "protocolVersion", PROTOCOL_VERSION,
                        "capabilities", Map.of("tools", Map.of()),
                        "serverInfo", Map.of("name", "oneai-builtin", "version", "0.1.0"));
                case "tools/list" -> Map.of("tools", tools());
                case "tools/call" -> callTool(params(request));
                case "ping" -> Map.of("ok", true);
                default -> throw new IllegalArgumentException("不支持的方法：" + method);
            };
            return Map.of("jsonrpc", "2.0", "id", id, "result", result);
        } catch (Exception ex) {
            return Map.of("jsonrpc", "2.0", "id", id,
                    "error", Map.of("code", -32000, "message",
                            ex.getMessage() == null ? "工具执行失败" : ex.getMessage()));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> params(Map<String, Object> request) {
        Object params = request.get("params");
        return params instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> callTool(Map<String, Object> params) {
        String name = String.valueOf(params.getOrDefault("name", ""));
        Object args = params.get("arguments");
        Map<String, Object> arguments = args instanceof Map<?, ?> map
                ? (Map<String, Object>) map : Map.of();

        String text = switch (name) {
            case "calculator" -> {
                String expression = String.valueOf(arguments.getOrDefault("expression", ""));
                double value = new Evaluator(expression).evaluate();
                yield expression + " = " + format(value);
            }
            case "now" -> Instant.now().toString();
            case "uuid" -> UUID.randomUUID().toString();
            case "text_stats" -> stats(String.valueOf(arguments.getOrDefault("text", "")));
            case "json_format" -> prettyJson(String.valueOf(arguments.getOrDefault("json", "{}")));
            default -> throw new IllegalArgumentException("未知工具：" + name);
        };
        return Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", false);
    }

    private static List<Map<String, Object>> tools() {
        List<Map<String, Object>> tools = new ArrayList<>();
        tools.add(tool("calculator", "计算四则运算表达式，支持括号与小数",
                Map.of("expression", Map.of("type", "string", "description", "例如 (12+8)*3/5"))));
        tools.add(tool("now", "返回当前的 ISO-8601 时间", Map.of()));
        tools.add(tool("uuid", "生成一个随机 UUID", Map.of()));
        tools.add(tool("text_stats", "统计文本的字符数、词数与行数",
                Map.of("text", Map.of("type", "string", "description", "待统计的文本"))));
        tools.add(tool("json_format", "把紧凑 JSON 格式化为易读结构",
                Map.of("json", Map.of("type", "string", "description", "待格式化的 JSON 字符串"))));
        return tools;
    }

    private static Map<String, Object> tool(String name, String description,
                                            Map<String, Object> properties) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", new ArrayList<>(properties.keySet()));
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("name", name);
        tool.put("description", description);
        tool.put("inputSchema", schema);
        return tool;
    }

    private static String stats(String text) {
        int chars = text.length();
        int words = text.isBlank() ? 0 : text.strip().split("\\s+").length;
        int lines = text.isEmpty() ? 0 : text.split("\\R", -1).length;
        return "字符数=" + chars + "，词数=" + words + "，行数=" + lines;
    }

    private static String prettyJson(String json) {
        return json.replace("{", "{\n  ").replace(",", ",\n  ").replace("}", "\n}");
    }

    private static String format(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    /** 只做四则运算的递归下降求值器，避免引入脚本引擎带来的安全风险。 */
    private static final class Evaluator {

        private final String source;
        private int pos;

        private Evaluator(String source) {
            this.source = source == null ? "" : source.replaceAll("\\s+", "");
        }

        private double evaluate() {
            if (source.isEmpty()) {
                throw new IllegalArgumentException("表达式为空");
            }
            double value = parseExpression();
            if (pos < source.length()) {
                throw new IllegalArgumentException("无法解析：" + source.substring(pos));
            }
            return value;
        }

        private double parseExpression() {
            double value = parseTerm();
            while (pos < source.length()) {
                char ch = source.charAt(pos);
                if (ch == '+') {
                    pos++;
                    value += parseTerm();
                } else if (ch == '-') {
                    pos++;
                    value -= parseTerm();
                } else {
                    break;
                }
            }
            return value;
        }

        private double parseTerm() {
            double value = parseFactor();
            while (pos < source.length()) {
                char ch = source.charAt(pos);
                if (ch == '*') {
                    pos++;
                    value *= parseFactor();
                } else if (ch == '/') {
                    pos++;
                    value /= parseFactor();
                } else if (ch == '%') {
                    pos++;
                    value %= parseFactor();
                } else {
                    break;
                }
            }
            return value;
        }

        private double parseFactor() {
            if (pos < source.length() && source.charAt(pos) == '(') {
                pos++;
                double value = parseExpression();
                if (pos >= source.length() || source.charAt(pos) != ')') {
                    throw new IllegalArgumentException("括号不匹配");
                }
                pos++;
                return value;
            }
            if (pos < source.length() && source.charAt(pos) == '-') {
                pos++;
                return -parseFactor();
            }
            int begin = pos;
            while (pos < source.length()
                    && (Character.isDigit(source.charAt(pos)) || source.charAt(pos) == '.')) {
                pos++;
            }
            if (begin == pos) {
                throw new IllegalArgumentException("表达式格式不正确");
            }
            return Double.parseDouble(source.substring(begin, pos));
        }
    }
}
