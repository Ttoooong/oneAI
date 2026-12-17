package com.oneai.graph;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 业务规则条件表达式求值器。
 *
 * <p>支持的最小语法（足够表达常见业务约束与一跳推理，同时不给脚本执行留口子）：</p>
 *
 * <pre>
 *   price &gt; 0 AND stock &gt;= 10
 *   (status = 'ACTIVE' OR status = 'DRAFT') AND title CONTAINS '泵'
 *   level IN ('A','B') AND remark IS NOT EMPTY
 *   LINK(AdaptiveTo, Motor).power * 1.2 &gt;= torque
 *   LINK(SuppliedBy).region = '华东'
 * </pre>
 *
 * <p>运算符：算术 {@code + - * /}、比较 {@code = == != &lt;&gt; &gt; &gt;= &lt; &lt;=}、
 * {@code CONTAINS}、{@code STARTS WITH}、{@code ENDS WITH}、{@code IN (...)}、
 * {@code IS EMPTY}、{@code IS NOT EMPTY}，逻辑 {@code AND / OR / NOT}。</p>
 *
 * <p>{@code LINK(关系apiName[, 目标类型apiName])} 返回一跳关联实例的属性视图，
 * 可以继续用 {@code .属性名} 取值；结果参与比较时按「存在任一满足」处理。</p>
 */
public final class RuleExpression {

    /** 关系解析器：由上层用仓储实现，表达式引擎本身不碰数据库。 */
    @FunctionalInterface
    public interface LinkResolver {

        List<Object> resolve(String relationApiName, String targetTypeApiName);

        static LinkResolver empty() {
            return (relation, type) -> List.of();
        }
    }

    private RuleExpression() {
    }

    public static boolean evaluate(String expression, Map<String, Object> values) {
        return evaluate(expression, values, LinkResolver.empty());
    }

    public static boolean evaluate(String expression, Map<String, Object> values, LinkResolver resolver) {
        return truthy(evaluateValue(expression, values, resolver));
    }

    /** 求值并返回原始结果，供动作赋值、函数调用等场景使用。 */
    public static Object evaluateValue(String expression, Map<String, Object> values, LinkResolver resolver) {
        if (expression == null || expression.isBlank()) {
            return null;
        }
        Parser parser = new Parser(tokenize(expression), values, resolver == null ? LinkResolver.empty() : resolver);
        Object value = parser.parseOr();
        if (!parser.end()) {
            throw new IllegalArgumentException("表达式存在多余内容：" + expression);
        }
        return value;
    }

    // ---------- 词法 ----------

    private enum Kind { IDENT, STRING, NUMBER, OP, LPAREN, RPAREN, COMMA, DOT }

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
            switch (c) {
                case '(' -> {
                    tokens.add(new Token(Kind.LPAREN, "("));
                    i++;
                    continue;
                }
                case ')' -> {
                    tokens.add(new Token(Kind.RPAREN, ")"));
                    i++;
                    continue;
                }
                case ',' -> {
                    tokens.add(new Token(Kind.COMMA, ","));
                    i++;
                    continue;
                }
                case '.' -> {
                    // 小数点跟随数字时不单独成词，其余情况是属性访问
                    if (i + 1 < length && Character.isDigit(source.charAt(i + 1))) {
                        i = readNumber(source, i, tokens);
                    } else {
                        tokens.add(new Token(Kind.DOT, "."));
                        i++;
                    }
                    continue;
                }
                default -> {
                    // 继续按字符类型分流
                }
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
            if (c == '>' || c == '<' || c == '=' || c == '!' || c == '+' || c == '-'
                    || c == '*' || c == '/') {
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
            if (Character.isDigit(c)) {
                i = readNumber(source, i, tokens);
                continue;
            }
            StringBuilder ident = new StringBuilder();
            while (i < length && (Character.isLetterOrDigit(source.charAt(i)) || source.charAt(i) == '_')) {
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

    private static int readNumber(String source, int start, List<Token> tokens) {
        StringBuilder builder = new StringBuilder();
        int i = start;
        while (i < source.length() && (Character.isDigit(source.charAt(i)) || source.charAt(i) == '.')) {
            builder.append(source.charAt(i));
            i++;
        }
        tokens.add(new Token(Kind.NUMBER, builder.toString()));
        return i;
    }

    // ---------- 语法 ----------

    private static final class Parser {

        private final List<Token> tokens;
        private final Map<String, Object> values;
        private final LinkResolver resolver;
        private int position;

        private Parser(List<Token> tokens, Map<String, Object> values, LinkResolver resolver) {
            this.tokens = tokens;
            this.values = values;
            this.resolver = resolver;
        }

        private boolean end() {
            return position >= tokens.size();
        }

        private Token peek() {
            return position < tokens.size() ? tokens.get(position) : null;
        }

        private Token next() {
            return position < tokens.size() ? tokens.get(position++) : null;
        }

        private boolean matchKeyword(String keyword) {
            Token token = peek();
            if (token != null && token.kind() == Kind.IDENT && token.text().equalsIgnoreCase(keyword)) {
                position++;
                return true;
            }
            return false;
        }

        private boolean matchOp(String... ops) {
            Token token = peek();
            if (token == null || token.kind() != Kind.OP) {
                return false;
            }
            for (String op : ops) {
                if (token.text().equals(op)) {
                    position++;
                    return true;
                }
            }
            return false;
        }

        private Object parseOr() {
            Object value = parseAnd();
            while (matchKeyword("OR")) {
                Object right = parseAnd();
                value = truthy(value) || truthy(right);
            }
            return value;
        }

        private Object parseAnd() {
            Object value = parseUnary();
            while (matchKeyword("AND")) {
                Object right = parseUnary();
                value = truthy(value) && truthy(right);
            }
            return value;
        }

        private Object parseUnary() {
            if (matchKeyword("NOT")) {
                return !truthy(parseUnary());
            }
            return parseComparison();
        }

        private Object parseComparison() {
            Object left = parseAdditive();
            Token token = peek();
            if (token == null) {
                return left;
            }
            if (token.kind() == Kind.OP) {
                String op = token.text();
                if (op.equals("+") || op.equals("-") || op.equals("*") || op.equals("/")) {
                    return left;
                }
                position++;
                Object right = parseAdditive();
                return switch (op) {
                    case "=", "==" -> equal(left, right);
                    case "!=", "<>" -> !equal(left, right);
                    case ">" -> compareAny(left, right, c -> c > 0);
                    case "<" -> compareAny(left, right, c -> c < 0);
                    case ">=" -> compareAny(left, right, c -> c >= 0);
                    case "<=" -> compareAny(left, right, c -> c <= 0);
                    default -> throw new IllegalArgumentException("不支持的运算符：" + op);
                };
            }
            if (token.kind() != Kind.IDENT) {
                return left;
            }
            String keyword = token.text().toUpperCase(Locale.ROOT);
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
                    Object right = parseAdditive();
                    return !containsAny(left, right);
                }
                case "CONTAINS" -> {
                    position++;
                    return containsAny(left, parseAdditive());
                }
                case "STARTS", "ENDS" -> {
                    position++;
                    if (!matchKeyword("WITH")) {
                        throw new IllegalArgumentException(keyword + " 之后必须是 WITH");
                    }
                    Object right = parseAdditive();
                    boolean starts = keyword.equals("STARTS");
                    return anyPair(left, right, (a, b) -> starts
                            ? text(a).startsWith(text(b))
                            : text(a).endsWith(text(b)));
                }
                case "IN" -> {
                    position++;
                    expect(Kind.LPAREN);
                    List<Object> options = new ArrayList<>();
                    while (!end() && peek().kind() != Kind.RPAREN) {
                        options.add(parseAdditive());
                        if (peek() != null && peek().kind() == Kind.COMMA) {
                            position++;
                        }
                    }
                    expect(Kind.RPAREN);
                    return anyPair(left, options, RuleExpression::equal);
                }
                default -> {
                    return left;
                }
            }
        }

        private Object parseAdditive() {
            Object value = parseMultiplicative();
            while (true) {
                Token token = peek();
                if (token == null || token.kind() != Kind.OP
                        || !(token.text().equals("+") || token.text().equals("-"))) {
                    return value;
                }
                position++;
                Object right = parseMultiplicative();
                value = token.text().equals("+") ? plus(value, right) : minus(value, right);
            }
        }

        private Object parseMultiplicative() {
            Object value = parsePrimary();
            while (true) {
                Token token = peek();
                if (token == null || token.kind() != Kind.OP
                        || !(token.text().equals("*") || token.text().equals("/"))) {
                    return value;
                }
                position++;
                Object right = parsePrimary();
                value = token.text().equals("*") ? multiply(value, right) : divide(value, right);
            }
        }

        private Object parsePrimary() {
            Token token = next();
            if (token == null) {
                throw new IllegalArgumentException("表达式不完整");
            }
            Object value;
            if (token.kind() == Kind.OP && "-".equals(token.text())) {
                // 负数与一元负号
                Double number = toDouble(parsePrimary());
                return number == null ? null : -number;
            }
            switch (token.kind()) {
                case NUMBER -> value = Double.parseDouble(token.text());
                case STRING -> value = token.text();
                case LPAREN -> {
                    value = parseOr();
                    expect(Kind.RPAREN);
                }
                case IDENT -> value = parseIdentifier(token.text());
                default -> throw new IllegalArgumentException("表达式不合法：" + token.text());
            }
            // 支持 LINK(...).prop 这种后缀属性访问
            while (peek() != null && peek().kind() == Kind.DOT) {
                position++;
                Token property = next();
                if (property == null || property.kind() != Kind.IDENT) {
                    throw new IllegalArgumentException("属性访问缺少字段名");
                }
                value = propertyOf(value, property.text());
            }
            return value;
        }

        private Object parseIdentifier(String name) {
            if (name.equalsIgnoreCase("TRUE")) {
                return Boolean.TRUE;
            }
            if (name.equalsIgnoreCase("FALSE")) {
                return Boolean.FALSE;
            }
            if (name.equalsIgnoreCase("NULL")) {
                return null;
            }
            if (name.equalsIgnoreCase("LINK")) {
                return parseLink();
            }
            // 允许 a.b 形式的属性路径
            StringBuilder path = new StringBuilder(name);
            while (peek() != null && peek().kind() == Kind.DOT) {
                position++;
                Token property = next();
                if (property == null || property.kind() != Kind.IDENT) {
                    throw new IllegalArgumentException("属性访问缺少字段名");
                }
                path.append('.').append(property.text());
            }
            String key = path.toString();
            if (values.containsKey(key)) {
                return values.get(key);
            }
            int dot = key.indexOf('.');
            if (dot < 0) {
                return values.get(key);
            }
            Object base = values.get(key.substring(0, dot));
            for (String segment : key.substring(dot + 1).split("\\.")) {
                base = propertyOf(base, segment);
            }
            return base;
        }

        private Object parseLink() {
            expect(Kind.LPAREN);
            Token relationToken = next();
            if (relationToken == null || relationToken.kind() != Kind.IDENT) {
                throw new IllegalArgumentException("LINK 第一个参数必须是关系 apiName");
            }
            String targetType = null;
            if (peek() != null && peek().kind() == Kind.COMMA) {
                position++;
                Token typeToken = next();
                if (typeToken == null || typeToken.kind() != Kind.IDENT) {
                    throw new IllegalArgumentException("LINK 第二个参数必须是目标类型 apiName");
                }
                targetType = typeToken.text();
            }
            expect(Kind.RPAREN);
            return resolver.resolve(relationToken.text(), targetType);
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

    private static Object propertyOf(Object value, String property) {
        if (value instanceof List<?> list) {
            List<Object> mapped = new ArrayList<>(list.size());
            for (Object item : list) {
                mapped.add(propertyOf(item, property));
            }
            return mapped;
        }
        if (value instanceof Map<?, ?> map) {
            return map.get(property);
        }
        return null;
    }

    private static Object plus(Object left, Object right) {
        if (left instanceof List<?> || right instanceof List<?>) {
            return mapPair(left, right, RuleExpression::plus);
        }
        if (left instanceof String || right instanceof String) {
            return text(left) + text(right);
        }
        Double a = toDouble(left);
        Double b = toDouble(right);
        return a == null || b == null ? null : a + b;
    }

    private static Object minus(Object left, Object right) {
        return numeric(left, right, (a, b) -> a - b);
    }

    private static Object multiply(Object left, Object right) {
        return numeric(left, right, (a, b) -> a * b);
    }

    private static Object divide(Object left, Object right) {
        return numeric(left, right, (a, b) -> b == 0 ? null : a / b);
    }

    private interface NumericOp {
        Double apply(double a, double b);
    }

    private static Object numeric(Object left, Object right, NumericOp op) {
        if (left instanceof List<?> || right instanceof List<?>) {
            return mapPair(left, right, (a, b) -> numeric(a, b, op));
        }
        Double a = toDouble(left);
        Double b = toDouble(right);
        if (a == null || b == null) {
            return null;
        }
        return op.apply(a, b);
    }

    private static Object mapPair(Object left, Object right, java.util.function.BiFunction<Object, Object, Object> fn) {
        if (left instanceof List<?> leftList && right instanceof List<?> rightList) {
            List<Object> result = new ArrayList<>();
            for (Object a : leftList) {
                for (Object b : rightList) {
                    result.add(fn.apply(a, b));
                }
            }
            return result;
        }
        if (left instanceof List<?> leftList) {
            List<Object> result = new ArrayList<>(leftList.size());
            for (Object a : leftList) {
                result.add(fn.apply(a, right));
            }
            return result;
        }
        List<?> rightList = (List<?>) right;
        List<Object> result = new ArrayList<>(rightList.size());
        for (Object b : rightList) {
            result.add(fn.apply(left, b));
        }
        return result;
    }

    private interface PairPredicate {
        boolean test(Object left, Object right);
    }

    private interface ComparePredicate {
        boolean test(int comparison);
    }

    /** 任一元素满足即可，用于 LINK 返回的多值场景。 */
    private static boolean anyPair(Object left, Object right, PairPredicate predicate) {
        List<Object> lefts = left instanceof List<?> list ? new ArrayList<>(list)
                : java.util.Collections.singletonList(left);
        List<Object> rights = right instanceof List<?> list ? new ArrayList<>(list)
                : java.util.Collections.singletonList(right);
        if (lefts.isEmpty() || rights.isEmpty()) {
            return false;
        }
        for (Object a : lefts) {
            for (Object b : rights) {
                if (predicate.test(a, b)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean compareAny(Object left, Object right, ComparePredicate predicate) {
        return anyPair(left, right, (a, b) -> {
            if (a == null || b == null) {
                return false;
            }
            return predicate.test(compareValues(a, b));
        });
    }

    private static boolean containsAny(Object left, Object right) {
        return anyPair(left, right, (a, b) -> text(a).contains(text(b)));
    }

    private static boolean truthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.doubleValue() != 0;
        }
        if (value instanceof List<?> list) {
            return !list.isEmpty();
        }
        String text = String.valueOf(value).trim();
        return !text.isEmpty() && !"false".equalsIgnoreCase(text);
    }

    private static boolean isEmpty(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof List<?> list) {
            return list.isEmpty();
        }
        return String.valueOf(value).isBlank();
    }

    private static String text(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Double number && number == Math.rint(number)) {
            return String.valueOf(number.longValue());
        }
        return String.valueOf(value);
    }

    private static boolean equal(Object left, Object right) {
        return anyPair(left, right, RuleExpression::equalsAny);
    }

    private static boolean equalsAny(Object left, Object right) {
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

    private static int compareValues(Object left, Object right) {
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

    /** 供动作/函数运行时构造表达式作用域。 */
    public static Map<String, Object> scope(Map<String, Object> base) {
        return new LinkedHashMap<>(base == null ? Map.of() : base);
    }
}
