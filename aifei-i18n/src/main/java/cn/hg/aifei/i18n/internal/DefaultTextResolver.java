/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

/**
 * key 内联默认文本切分唯一定义点：{@code 真key|默认文本}。
 *
 * <p>只按第一个 {@code |} 切分（{@code realKey|A|B} → 真 key {@code realKey} + 默认文本 {@code A|B}）；
 * 真 key 约定不含 {@code |}，故不做转义。只做切分，不做 key 非空校验——校验仍留在
 * {@link I18nEngine#message}，保证「key 不能为空」只有一个抛出点。</p>
 */
public final class DefaultTextResolver {

    private static final char SEPARATOR = '|';

    private DefaultTextResolver() {
    }

    /**
     * 按第一个 {@code |} 切分 {@code key}。
     *
     * @param key 调用点传入的 key（可含内联默认文本），可为 {@code null}
     * @return 切分结果，永不为 {@code null}
     */
    public static Split split(String key) {
        if (key == null) {
            return new Split(null, null);
        }
        int index = key.indexOf(SEPARATOR);
        if (index < 0) {
            return new Split(key, null);
        }
        return new Split(key.substring(0, index), key.substring(index + 1));
    }

    /**
     * 切分结果：真 key + 内联默认文本。
     *
     * <p>静态嵌套类而非根包公共类型：不进入承诺公共面。</p>
     */
    public static final class Split {

        private final String key;
        private final String defaultText;

        private Split(String key, String defaultText) {
            this.key = key;
            this.defaultText = defaultText;
        }

        /**
         * @return 真 key（供来源查询与缓存键使用）；入参为 {@code null} 时为 {@code null}
         */
        public String key() {
            return key;
        }

        /**
         * @return 内联默认文本：无 {@code |} 时为 {@code null}，{@code key|} 时为空串
         */
        public String defaultText() {
            return defaultText;
        }
    }
}
