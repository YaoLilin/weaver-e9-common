package com.customization.yll.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/**
 * @author 姚礼林
 * @desc 金额文本工具类：处理外部系统（如 PMS）返回或接收的金额值
 * <p>
 * 外部系统的金额字段常以带千分位的显示值返回，例如 {@code 8,800.00}，直接转换为数字会失败；
 * 同理，把带千分位的值写回外部系统也不符合接口要求。本类统一做两件事：
 * <ul>
 *     <li>{@link #parse(Object)}：去掉千分位、货币符号与空白后转为 {@link BigDecimal}；</li>
 *     <li>{@link #toPlainString(BigDecimal)}：把金额转为不带千分位、不带科学计数法的纯数字字符串。</li>
 * </ul>
 * 注意：仅去掉作为千分位的逗号，不支持以逗号作小数点的地区格式。
 * @date 2026/9/29
 */
public class AmountUtil {

    /**
     * 金额小数位，二次开发约定金额统一保留两位小数
     */
    public static final int SCALE = 2;

    /**
     * 金额中需要剔除的干扰字符：千分位逗号（半角/全角）、空白、货币符号等
     */
    private static final Pattern AMOUNT_NOISE = Pattern.compile("[,，\\s\u00A0'￥¥$]");

    private AmountUtil() {
    }

    /**
     * 去掉金额文本中的千分位逗号、货币符号与空白
     *
     * @param value 原始值，可为 null
     * @return 去除干扰字符后的文本；入参为 null 时返回 null
     */
    public static String removeSeparator(Object value) {
        if (value == null) {
            return null;
        }
        return AMOUNT_NOISE.matcher(String.valueOf(value)).replaceAll("");
    }

    /**
     * 把外部系统的金额值转为 {@link BigDecimal}，自动去掉千分位
     *
     * @param value 原始值，可为 null
     * @return 金额；入参为 null 或去除干扰字符后为空字符串时返回 null
     * @throws NumberFormatException 去除千分位后仍不是合法数字时抛出
     */
    public static BigDecimal parse(Object value) {
        String text = removeSeparator(value);
        if (text == null || text.isEmpty()) {
            return null;
        }
        return new BigDecimal(text);
    }

    /**
     * 把金额转为纯数字字符串，去掉千分位并统一保留两位小数
     *
     * @param value 金额，可为 null
     * @return 形如 8800.00 的纯数字字符串；入参为 null 时返回 null
     */
    public static String toPlainString(BigDecimal value) {
        return value == null ? null : value.setScale(SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * 判断金额值是否带千分位等干扰字符，仅用于日志提示
     *
     * @param value 原始值，可为 null
     * @return 含干扰字符返回 true
     */
    public static boolean containsSeparator(Object value) {
        return value != null && AMOUNT_NOISE.matcher(String.valueOf(value)).find();
    }
}
