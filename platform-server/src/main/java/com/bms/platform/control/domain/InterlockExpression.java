package com.bms.platform.control.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * 互锁表达式求值（control-safety.md 3：与计算点使用相同的表达式风格）。
 *
 * <p>支持：{@code ${pointId}} 引用、四则运算、比较（{@code == != > >= < <=}）、
 * 逻辑（{@code && || !}）、括号，以及 {@code min/max/avg/abs/round/floor/ceil/sqrt/if} 函数。
 *
 * <p>引用的点位没有可用值（不存在或质量码不正常）时，整个表达式视为**不满足**；
 * 任何语法或运算错误同样视为不满足（宁可拒绝，不可误控）。
 */
public final class InterlockExpression {

    private static final Set<String> FUNCTIONS =
            Set.of("min", "max", "avg", "abs", "round", "floor", "ceil", "sqrt", "if");

    private InterlockExpression() {
    }

    /** 提取表达式引用的点位 ID（按出现顺序去重）。 */
    public static List<Long> references(String expression) {
        if (expression == null || expression.isBlank()) {
            return List.of();
        }
        Set<Long> result = new LinkedHashSet<>();
        int index = 0;
        while (index < expression.length()) {
            int start = expression.indexOf("${", index);
            if (start < 0) {
                break;
            }
            int end = expression.indexOf('}', start + 2);
            if (end < 0) {
                break;
            }
            String id = expression.substring(start + 2, end).trim();
            try {
                result.add(Long.parseLong(id));
            } catch (NumberFormatException ex) {
                // 非数字引用由求值阶段判定为不满足
            }
            index = end + 1;
        }
        return new ArrayList<>(result);
    }

    /**
     * 求值；表达式缺失或求值失败都返回 false（不满足）。
     *
     * @param expression 表达式
     * @param values     点位当前值：返回 null 表示没有可用值（质量码不正常、通讯失败或点位不存在）
     */
    public static boolean satisfied(String expression, Function<Long, Double> values) {
        if (expression == null || expression.isBlank()) {
            return true;
        }
        try {
            Parser parser = new Parser(expression, values);
            double result = parser.parse();
            return result != 0D;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** 递归下降解析器。 */
    private static final class Parser {

        private final String text;
        private final Function<Long, Double> values;
        private int position;

        private Parser(String text, Function<Long, Double> values) {
            this.text = text;
            this.values = values;
        }

        private double parse() {
            double value = or();
            skipWhitespace();
            if (position != text.length()) {
                throw new IllegalArgumentException("表达式存在多余字符：" + text.substring(position));
            }
            return value;
        }

        private double or() {
            double left = and();
            while (match("||")) {
                double right = and();
                left = left != 0D || right != 0D ? 1D : 0D;
            }
            return left;
        }

        private double and() {
            double left = comparison();
            while (match("&&")) {
                double right = comparison();
                left = left != 0D && right != 0D ? 1D : 0D;
            }
            return left;
        }

        private double comparison() {
            double left = additive();
            skipWhitespace();
            String operator = matchAny("==", "!=", ">=", "<=", ">", "<");
            if (operator == null) {
                return left;
            }
            double right = additive();
            return switch (operator) {
                case "==" -> left == right ? 1D : 0D;
                case "!=" -> left != right ? 1D : 0D;
                case ">=" -> left >= right ? 1D : 0D;
                case "<=" -> left <= right ? 1D : 0D;
                case ">" -> left > right ? 1D : 0D;
                default -> left < right ? 1D : 0D;
            };
        }

        private double additive() {
            double left = multiplicative();
            while (true) {
                skipWhitespace();
                if (match("+")) {
                    left += multiplicative();
                } else if (match("-")) {
                    left -= multiplicative();
                } else {
                    return left;
                }
            }
        }

        private double multiplicative() {
            double left = unary();
            while (true) {
                skipWhitespace();
                if (match("*")) {
                    left *= unary();
                } else if (match("/")) {
                    double divisor = unary();
                    if (divisor == 0D) {
                        throw new ArithmeticException("除以 0");
                    }
                    left /= divisor;
                } else if (match("%")) {
                    double divisor = unary();
                    if (divisor == 0D) {
                        throw new ArithmeticException("对 0 取余");
                    }
                    left %= divisor;
                } else {
                    return left;
                }
            }
        }

        private double unary() {
            skipWhitespace();
            if (match("!")) {
                return unary() == 0D ? 1D : 0D;
            }
            if (match("-")) {
                return -unary();
            }
            if (match("+")) {
                return unary();
            }
            return primary();
        }

        private double primary() {
            skipWhitespace();
            if (match("(")) {
                double value = or();
                if (!match(")")) {
                    throw new IllegalArgumentException("括号不匹配");
                }
                return value;
            }
            if (peek("${")) {
                return reference();
            }
            if (position < text.length() && (Character.isDigit(text.charAt(position)) || text.charAt(position) == '.')) {
                return number();
            }
            String identifier = identifier();
            if (identifier != null) {
                skipWhitespace();
                if (match("(")) {
                    return function(identifier.toLowerCase(java.util.Locale.ROOT));
                }
                return switch (identifier.toLowerCase(java.util.Locale.ROOT)) {
                    case "true" -> 1D;
                    case "false" -> 0D;
                    default -> throw new IllegalArgumentException("不支持的变量：" + identifier);
                };
            }
            throw new IllegalArgumentException("表达式不完整：" + text);
        }

        private double reference() {
            skipWhitespace();
            if (!match("${")) {
                throw new IllegalArgumentException("点位引用格式错误");
            }
            int end = text.indexOf('}', position);
            if (end < 0) {
                throw new IllegalArgumentException("点位引用缺少右花括号");
            }
            String id = text.substring(position, end).trim();
            position = end + 1;
            long pointId;
            try {
                pointId = Long.parseLong(id);
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("点位引用不是数字：" + id);
            }
            Double value = values.apply(pointId);
            if (value == null) {
                throw new MissingValueException(pointId);
            }
            return value;
        }

        private double number() {
            int start = position;
            while (position < text.length()
                    && (Character.isDigit(text.charAt(position)) || text.charAt(position) == '.'
                    || text.charAt(position) == 'e' || text.charAt(position) == 'E'
                    || ((text.charAt(position) == '+' || text.charAt(position) == '-')
                    && position > start && (text.charAt(position - 1) == 'e' || text.charAt(position - 1) == 'E')))) {
                position++;
            }
            return Double.parseDouble(text.substring(start, position));
        }

        private String identifier() {
            skipWhitespace();
            int start = position;
            while (position < text.length()
                    && (Character.isLetter(text.charAt(position)) || text.charAt(position) == '_')) {
                position++;
            }
            return position == start ? null : text.substring(start, position);
        }

        private double function(String name) {
            if (!FUNCTIONS.contains(name)) {
                throw new IllegalArgumentException("不支持的函数：" + name);
            }
            List<Double> args = new ArrayList<>();
            skipWhitespace();
            if (!match(")")) {
                do {
                    args.add(or());
                } while (match(","));
                if (!match(")")) {
                    throw new IllegalArgumentException("函数 " + name + " 的括号不匹配");
                }
            }
            return switch (name) {
                case "min" -> args.stream().mapToDouble(Double::doubleValue).min().orElseThrow();
                case "max" -> args.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
                case "avg" -> args.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
                case "abs" -> Math.abs(single(name, args));
                case "round" -> Math.rint(single(name, args));
                case "floor" -> Math.floor(single(name, args));
                case "ceil" -> Math.ceil(single(name, args));
                case "sqrt" -> Math.sqrt(single(name, args));
                case "if" -> {
                    if (args.size() != 3) {
                        throw new IllegalArgumentException("if 需要 3 个参数");
                    }
                    yield args.get(0) != 0D ? args.get(1) : args.get(2);
                }
                default -> throw new IllegalArgumentException("不支持的函数：" + name);
            };
        }

        private double single(String name, List<Double> args) {
            if (args.size() != 1) {
                throw new IllegalArgumentException(name + " 需要 1 个参数");
            }
            return args.get(0);
        }

        private boolean match(String token) {
            skipWhitespace();
            if (text.startsWith(token, position)) {
                position += token.length();
                return true;
            }
            return false;
        }

        private String matchAny(String... tokens) {
            skipWhitespace();
            for (String token : tokens) {
                if (text.startsWith(token, position)) {
                    position += token.length();
                    return token;
                }
            }
            return null;
        }

        private boolean peek(String token) {
            skipWhitespace();
            return text.startsWith(token, position);
        }

        private void skipWhitespace() {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
        }
    }

    /** 引用的点位没有可用值。 */
    private static final class MissingValueException extends RuntimeException {

        private MissingValueException(long pointId) {
            super("点位没有可用值：" + pointId);
        }
    }
}
