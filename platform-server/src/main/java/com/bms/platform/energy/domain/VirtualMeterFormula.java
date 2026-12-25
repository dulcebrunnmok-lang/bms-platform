package com.bms.platform.energy.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 虚拟表公式（energy-calculation.md 第 6 节）：{@code ${M101} - ${M102} - ${M103}}。
 *
 * <p>公式只允许“计量表编码”和数字常量参与加减运算；引用关系形成环时保存即拒绝。
 */
public final class VirtualMeterFormula {

    /** 公式中的一项：符号 +（编码 或 常量）。 */
    public record Term(double sign, String code, Double constant) {
    }

    private VirtualMeterFormula() {
    }

    public static List<Term> parse(String formula) {
        if (formula == null || formula.isBlank()) {
            throw new IllegalArgumentException("虚拟表公式不能为空");
        }
        String text = formula.replace('\u2212', '-').replace(" ", "").replace("\t", "");
        List<Term> terms = new ArrayList<>();
        int index = 0;
        double sign = 1;
        while (index < text.length()) {
            char current = text.charAt(index);
            if (current == '+') {
                sign = 1;
                index++;
                continue;
            }
            if (current == '-') {
                sign = -1;
                index++;
                continue;
            }
            if (text.startsWith("${", index)) {
                int end = text.indexOf('}', index);
                if (end < 0) {
                    throw new IllegalArgumentException("公式缺少右花括号：" + formula);
                }
                String code = text.substring(index + 2, end).trim();
                if (code.isEmpty()) {
                    throw new IllegalArgumentException("公式中存在空的计量表引用");
                }
                terms.add(new Term(sign, code, null));
                index = end + 1;
                continue;
            }
            int start = index;
            while (index < text.length() && (Character.isDigit(text.charAt(index)) || text.charAt(index) == '.')) {
                index++;
            }
            if (start == index) {
                throw new IllegalArgumentException("公式格式不合法：" + formula);
            }
            terms.add(new Term(sign, null, Double.parseDouble(text.substring(start, index))));
        }
        if (terms.isEmpty()) {
            throw new IllegalArgumentException("公式不包含任何有效项");
        }
        return terms;
    }

    /** 引用的计量表编码。 */
    public static Set<String> referencedCodes(String formula) {
        Set<String> codes = new LinkedHashSet<>();
        for (Term term : parse(formula)) {
            if (term.code() != null) {
                codes.add(term.code());
            }
        }
        return codes;
    }

    /**
     * 求值。
     *
     * @param usageByCode 各被引用表在该小时的用量
     * @return 用量；任一被引用表缺失时返回 {@code null}
     */
    public static Double evaluate(String formula, Map<String, Double> usageByCode) {
        double sum = 0;
        for (Term term : parse(formula)) {
            if (term.code() == null) {
                sum += term.sign() * term.constant();
                continue;
            }
            Double usage = usageByCode.get(term.code());
            if (usage == null) {
                return null;
            }
            sum += term.sign() * usage;
        }
        return sum;
    }

    /**
     * 检查公式引用是否形成环。从自身出发沿引用关系遍历，回到自身即为环。
     *
     * @param selfCode      正在保存的计量表编码
     * @param formula       正在保存的公式
     * @param formulaByCode 项目内其他虚拟表的公式（编码 → 公式）
     */
    public static void requireNoCycle(String selfCode, String formula, Map<String, String> formulaByCode) {
        Set<String> visiting = new HashSet<>();
        walk(selfCode, selfCode, formula, formulaByCode, visiting);
    }

    private static void walk(String rootCode, String code, String formula, Map<String, String> formulaByCode,
            Set<String> visiting) {
        if (!visiting.add(code)) {
            throw new IllegalArgumentException("虚拟表公式存在循环引用");
        }
        for (String reference : referencedCodes(formula)) {
            if (reference.equals(code)) {
                throw new IllegalArgumentException("虚拟表公式不能引用自己");
            }
            if (reference.equals(rootCode)) {
                throw new IllegalArgumentException("虚拟表公式存在循环引用");
            }
            String referencedFormula = formulaByCode.get(reference);
            if (referencedFormula != null) {
                walk(rootCode, reference, referencedFormula, formulaByCode, visiting);
            }
        }
        visiting.remove(code);
    }
}
