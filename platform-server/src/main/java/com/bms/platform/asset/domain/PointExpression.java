package com.bms.platform.asset.domain;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.shared.error.BizException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 计算点表达式（domain-model 7.1）：用 {@code ${pointId}} 引用其他点位，
 * 一期支持四则运算、min/max/avg、条件表达式。
 *
 * <p>只做语法与引用校验，不做求值（求值属于 M04 实时计算）。
 */
public final class PointExpression {

    /** 点位引用：${100050}。 */
    private static final Pattern REFERENCE = Pattern.compile("\\$\\{(\\d{1,19})\\}");

    /** 允许的函数名（大小写不敏感）。 */
    private static final Set<String> FUNCTIONS = Set.of(
            "min", "max", "avg", "abs", "round", "floor", "ceil", "sqrt", "if");

    /** 去除引用与函数名后，只允许数字、运算符、括号、逗号与空白。 */
    private static final Pattern ALLOWED_CHARS = Pattern.compile("^[0-9+\\-*/%().,\\s]*$");

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private static final Pattern TRAILING_OPERATOR = Pattern.compile(".*[+\\-*/%,]$");

    private static final int MAX_LENGTH = 512;

    private PointExpression() {
    }

    /** 提取表达式引用的点位 ID（按出现顺序去重）。 */
    public static List<Long> references(String expression) {
        if (expression == null || expression.isBlank()) {
            return List.of();
        }
        Set<Long> result = new LinkedHashSet<>();
        Matcher matcher = REFERENCE.matcher(expression);
        while (matcher.find()) {
            result.add(Long.parseLong(matcher.group(1)));
        }
        return new ArrayList<>(result);
    }

    /** 语法校验：长度、允许字符、函数名白名单、括号匹配。 */
    public static void validateSyntax(String expression) {
        if (expression == null || expression.isBlank()) {
            throw new BizException(AssetErrorCode.POINT_EXPRESSION_REQUIRED, "计算点必须配置 expression");
        }
        if (expression.length() > MAX_LENGTH) {
            throw new BizException(AssetErrorCode.EXPRESSION_INVALID, "expression 超过 " + MAX_LENGTH + " 字符");
        }
        String replaced = REFERENCE.matcher(expression).replaceAll("1");
        Matcher identifiers = IDENTIFIER.matcher(replaced);
        StringBuilder withoutFunctions = new StringBuilder();
        int last = 0;
        while (identifiers.find()) {
            if (!FUNCTIONS.contains(identifiers.group().toLowerCase())) {
                throw new BizException(AssetErrorCode.EXPRESSION_INVALID,
                        "expression 不支持函数或变量：" + identifiers.group());
            }
            withoutFunctions.append(replaced, last, identifiers.start());
            last = identifiers.end();
        }
        withoutFunctions.append(replaced.substring(last));

        String remaining = withoutFunctions.toString();
        if (!ALLOWED_CHARS.matcher(remaining).matches()) {
            throw new BizException(AssetErrorCode.EXPRESSION_INVALID, "expression 含有不支持的字符");
        }
        long balance = 0;
        for (char c : remaining.toCharArray()) {
            if (c == '(') {
                balance++;
            } else if (c == ')') {
                if (--balance < 0) {
                    throw new BizException(AssetErrorCode.EXPRESSION_INVALID, "expression 括号不匹配");
                }
            }
        }
        if (balance != 0) {
            throw new BizException(AssetErrorCode.EXPRESSION_INVALID, "expression 括号不匹配");
        }
        String trimmed = remaining.trim();
        if (trimmed.isEmpty() || TRAILING_OPERATOR.matcher(trimmed).matches()) {
            throw new BizException(AssetErrorCode.EXPRESSION_INVALID, "expression 不完整");
        }
    }
}
