package com.bms.platform.iam.domain.password;

import java.util.Optional;

/**
 * 密码策略（api-design.md 第 2 节）：至少 10 位，且包含大写、小写、数字、符号中的至少 3 类。
 *
 * <p>纯领域规则，不依赖 Spring；由应用层把违规描述转换成 422 错误码。
 */
public final class PasswordPolicy {

    /** 最小长度。 */
    public static final int MIN_LENGTH = 10;

    /** 至少包含的字符类别数。 */
    public static final int MIN_CHARACTER_CLASSES = 3;

    private PasswordPolicy() {
    }

    /**
     * 校验密码强度。
     *
     * @param raw 明文密码
     * @return 违规说明；符合策略时为空
     */
    public static Optional<String> violationOf(String raw) {
        if (raw == null || raw.length() < MIN_LENGTH) {
            return Optional.of("密码至少 " + MIN_LENGTH + " 位");
        }
        if (characterClasses(raw) < MIN_CHARACTER_CLASSES) {
            return Optional.of("密码需包含大写字母、小写字母、数字、符号中的至少 " + MIN_CHARACTER_CLASSES + " 类");
        }
        return Optional.empty();
    }

    private static int characterClasses(String raw) {
        boolean lower = false;
        boolean upper = false;
        boolean digit = false;
        boolean symbol = false;
        for (char ch : raw.toCharArray()) {
            if (Character.isLowerCase(ch)) {
                lower = true;
            } else if (Character.isUpperCase(ch)) {
                upper = true;
            } else if (Character.isDigit(ch)) {
                digit = true;
            } else {
                symbol = true;
            }
        }
        return (lower ? 1 : 0) + (upper ? 1 : 0) + (digit ? 1 : 0) + (symbol ? 1 : 0);
    }
}
