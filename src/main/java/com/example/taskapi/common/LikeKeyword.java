package com.example.taskapi.common;

/**
 * LIKE 模糊查询关键字转义工具（第 4 周代码审查采纳项）。
 *
 * <p>问题背景：{@code #{}} 预编译防的是 SQL 注入，防不了<b>通配符语义</b>。
 * 用户在关键字里输入 {@code %} 时，{@code LIKE CONCAT('%', #{keyword}, '%')}
 * 会变成 {@code LIKE '%%%'}，命中全部记录；输入 {@code _} 会把任意一个字符当通配符。
 *
 * <p>处理办法：把 {@code \}、{@code %}、{@code _} 先用 MySQL LIKE 的默认转义符
 * {@code \} 转义，再交给 LIKE。转义之后 {@code %} 只代表百分号本身。
 *
 * <p>用法：<b>先 trim 判空，再 escape</b>，例如
 * {@code String kw = keyword == null || keyword.isBlank() ? null : LikeKeyword.escape(keyword.trim());}
 */
public final class LikeKeyword {

    private LikeKeyword() {
    }

    /**
     * 转义 LIKE 通配符。
     *
     * @param keyword 已 trim 的关键字，可为 null
     * @return 转义后的关键字；null 原样返回
     */
    public static String escape(String keyword) {
        if (keyword == null) {
            return null;
        }
        // 顺序很重要：先转义反斜杠自己，否则后面加进去的 \ 会被再转一次
        return keyword.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
