package com.oneai.graph;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 业务规则条件表达式求值器。
 *
 * <p>支持的最小语法（足够表达常见业务约束，同时不给脚本执行留口子）：</p>
 *
 * <pre>
 *   price &gt; 0 AND stock &gt;= 10
 *   (status = 'ACTIVE' OR status = 'DRAFT') AND title CONTAINS '泵'
 *   level IN ('A','B') AND remark IS NOT EMPTY
 *   temperature &gt;= 80 OR pressure &gt;= 10
 * </pre>
 *
 * <p>运算符：{@code = == != <> > >= < <=}、{@code CONTAINS}、{@code STARTS WITH}、
 * {@code ENDS WITH}、{@code IN (...)}、{@code IS EMPTY}、{@code IS NOT EMPTY}。
 * 字段取实例属性，另内置 {@code title}、{@code businessKey}、{@code id}。</p>
 */
public final class RuleExpression {

    private RuleExpression() {
    }

    public static boolean evaluate(String expression, Map<String, Object> values) {
        if (expression == null || expression.isBlank()) {
            return false;
        }
        Parser parser = new Parser(tokenize(expression), values);
        boolean result = parser.parseOr();
        if (!parser.end()) {
            throw new IllegalArgumentException("表达式存在多余内容：" + expression);
        }
        return result;
    }

    // ---------- 词法 ----------

    private enum Kind { IDENT, STRING, NUMBER, OP, LPAREN, RPAREN, COMMA }

    private record Token(Kind kind, String text) {
    }

    private static List<Token> tokenize(String source) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int length = source.length();
        while (i < length) {
            char c = source.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '(') {
                tokens.add(new Token(Kind.LPAREN, "("));
                i++;
                continue;
            }
            if (c == ')') {
                tokens.add(new Token(Kind.RPAREN, ")"));
                i++;
                continue;
            }
            if (c == ',') {
                tokens.add(new Token(Kind.COMMA, ","));
                i++;
                continue;
            }
            if (c == '\'' || c == '"') {
                StringBuilder builder = new StringBuilder();
                char quote = c;
                i++;
                while (i < length && source.charAt(i) != quote) {
                    builder.append(source.charAt(i));
                    i++;
                }
                i++;
                tokens.add(new Token(Kind.STRING, builder.toString()));
                continue;
            }
            if (c == '>' || c == '<' || c == '=' || c == '!') {
                StringBuilder builder = new StringBuilder();
                builder.append(c);
                i++;
                if (i < length && (source.charAt(i) == '=' || source.charAt(i) == '>')) {
                    builder.append(source.charAt(i));
                    i++;
                }
                tokens.add(new Token(Kind.OP, builder.toString()));
                continue;
            }
            if (Character.isDigit(c) || (c == '-' && i + 1 < length && Character.isDigit(source.charAt(i + 1)))) {
                StringBuilder builder = new StringBuilder();
                builder.append(c);
                i++;
                while (i < length && (Character.isDigit(source.charAt(i)) || source.charAt(i) == '.')) {
                    builder.append(source.charAt(i));
                    i++;
                }
                tokens.add(new Token(Kind.NUMBER, builder.toString()));
                continue;
            }
            StringBuilder ident = new StringBuilder();
            while (i < length && (Character.isLetterOrDigit(source.charAt(i))
                    || source.charAt(i) == '_' || source.charAt(i) == '.')) {
                ident.append(source.charAt(i));
                i++;
            }
            if (ident.length() == 0) {
                throw new IllegalArgumentException("无法识别字符：" + c);
            }
            tokens.add(new Token(Kind.IDENT, ident.toString()));
        }
        return tokens;
    }

    // ---------- 语法 ----------

    private static final class Parser {

        private final List<Token> tokens;
        private final Map<String, Object> values;
        private int position;

        private Parser(List<Token> tokens, Map<String, Object> values) {
            this.tokens = tokens;
            this.values = values;
        }

        private boolean end() {
            return position >= tokens.size();
        }

        private Token peek() {
            return position < tokens.size() ? tokens.get(position) : null;
        }

        private boolean matchKeyword(String keyword) {
            Token token = peek();
            if (token != null && token.kind() == Kind.IDENT && token.text().equalsIgnoreCase(keyword)) {
                position++;
                return true;
            }
            return false;
        }

        private boolean parseOr() {
            boolean result = parseAnd();
            while (matchKeyword("OR")) {
                boolean right = parseAnd();
                result = result || right;
            }
            return result;
        }

        private boolean parseAnd() {
            boolean result = parseUnary();
            while (matchKeyword("AND")) {
                boolean right = parseUnary();
                result = result && right;
            }
            return result;
        }

        private boolean parseUnary() {
            if (matchKeyword("NOT")) {
                return !parseUnary();
            }
            Token token = peek();
            if (token != null && token.kind() == Kind.LPAREN) {
                position++;
                boolean result = parseOr();
                expect(Kind.RPAREN);
                return result;
            }
            return parseComparison();
        }

        private boolean parseComparison() {
            Token fieldToken = peek();
            if (fieldToken == null || fieldToken.kind() != Kind.IDENT) {
                throw new IllegalArgumentException("条件缺少字段名");
            }
            position++;
            Object left = values.get(fieldToken.text());
            Token opToken = peek();
            if (opToken == null) {
                return truthy(left);
            }
            if (opToken.kind() == Kind.IDENT) {
                String keyword = opToken.text().toUpperCase(Locale.ROOT);
                switch (keyword) {
                    case "IS" -> {
                        position++;
                        boolean negate = matchKeyword("NOT");
                        if (!matchKeyword("EMPTY") && !matchKeyword("NULL")) {
                            throw new IllegalArgumentException("IS 之后只支持 EMPTY / NULL");
                        }
                        boolean empty = isEmpty(left);
                        return negate != empty;
                    }
                    case "NOT" -> {
                        position++;
                        if (!matchKeyword("CONTAINS")) {
                            throw new IllegalArgumentException("NOT 之后只支持 CONTAINS");
                        }
                        return !contains(left, parseValue());
                    }
                    case "CONTAINS" -> {
                        position++;
                        return contains(left, parseValue());
                    }
                    case "STARTS", "ENDS" -> {
                        position++;
                        if (!matchKeyword("WITH")) {
                            throw new IllegalArgumentException(keyword + " 之后必须是 WITH");
                        }
                        return keyword.equals("STARTS")
                                ? text(left).startsWith(text(parseValue()))
                                : text(left).endsWith(text(parseValue()));
                    }
                    case "IN" -> {
                        position++;
                        expect(Kind.LPAREN);
                        List<Object> options = new ArrayList<>();
                        while (!end() && peek().kind() != Kind.RPAREN) {
                            options.add(parseValue());
                            if (peek() != null && peek().kind() == Kind.COMMA) {
                                position++;
                            }
                        }
                        expect(Kind.RPAREN);
                        return options.stream().anyMatch(option -> equal(left, option));
                    }
                    default -> throw new IllegalArgumentException("不支持的运算符：" + opToken.text());
                }
            }
            if (opToken.kind() != Kind.OP) {
                throw new IllegalArgumentException("条件缺少运算符");
            }
            position++;
            Object right = parseValue();
            String op = opToken.text();
            return switch (op) {
                case "=", "==" -> equal(left, right);
                case "!=", "<>" -> !equal(left, right);
                case ">" -> compare(left, right) > 0;
                case "<" -> compare(left, right) < 0;
                case ">=" -> compare(left, right) >= 0;
                case "<=" -> compare(left, right) <= 0;
                default -> throw new IllegalArgumentException("不支持的运算符：" + op);
            };
        }

        private Object parseValue() {
            Token token = peek();
            if (token == null) {
                throw new IllegalArgumentException("缺少比较值");
            }
            position++;
            return switch (token.kind()) {
                case STRING -> token.text();
                case NUMBER -> Double.parseDouble(token.text());
                case IDENT -> {
                    String text = token.text();
                    if ("TRUE".equalsIgnoreCase(text)) {
                        yield Boolean.TRUE;
                    }
                    if ("FALSE".equalsIgnoreCase(text)) {
                        yield Boolean.FALSE;
                    }
                    if ("NULL".equalsIgnoreCase(text)) {
                        yield null;
                    }
                    yield values.get(text);
                }
                default -> throw new IllegalArgumentException("比较值不合法：" + token.text());
            };
        }

        private void expect(Kind kind) {
            Token token = peek();
            if (token == null || token.kind() != kind) {
                throw new IllegalArgumentException("表达式括号不匹配");
            }
            position++;
        }
    }

    // ---------- 值语义 ----------

    private static boolean truthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        return !String.valueOf(value).isBlank();
    }

    private static boolean isEmpty(Object value) {
        return value == null || String.valueOf(value).isBlank();
    }

    private static boolean contains(Object left, Object right) {
        return text(left).contains(text(right));
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static boolean equal(Object left, Object right) {
        if (left == null || right == null) {
            return left == right;
        }
        Double a = toDouble(left);
        Double b = toDouble(right);
        if (a != null && b != null) {
            return a.doubleValue() == b.doubleValue();
        }
        return text(left).equalsIgnoreCase(text(right)) || text(left).equals(text(right));
    }

    private static int compare(Object left, Object right) {
        Double a = toDouble(left);
        Double b = toDouble(right);
        if (a != null && b != null) {
            return Double.compare(a, b);
        }
        return text(left).compareTo(text(right));
    }

    private static Double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
