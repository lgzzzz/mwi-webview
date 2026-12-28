package com.lgz.mwishell.update;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small strict JSON reader for the fixed update manifest. It accepts RFC 8259 objects,
 * strings, integer numbers, booleans, null and arrays, rejects duplicate object keys,
 * fractions/exponents, unescaped control characters and trailing content, and bounds
 * nesting depth. Schema checks happen in {@link UpdateManifest}.
 */
final class StrictJson {

    private static final int MAX_DEPTH = 8;

    private final String text;
    private int pos;
    private int depth;

    private StrictJson(String text) {
        this.text = text;
    }

    static Object parse(String text) throws UpdateManifestException {
        if (text == null || text.isEmpty()) {
            throw new UpdateManifestException("更新清单为空");
        }
        StrictJson parser = new StrictJson(text);
        parser.skipWhitespace();
        if (parser.pos >= text.length()) {
            throw parser.error("内容为空");
        }
        Object value = parser.readValue();
        parser.skipWhitespace();
        if (parser.pos != text.length()) {
            throw parser.error("包含多余内容");
        }
        return value;
    }

    private Object readValue() throws UpdateManifestException {
        char c = peek();
        switch (c) {
            case '{':
                return readObject();
            case '[':
                return readArray();
            case '"':
                return readString();
            case 't':
                expectLiteral("true");
                return Boolean.TRUE;
            case 'f':
                expectLiteral("false");
                return Boolean.FALSE;
            case 'n':
                expectLiteral("null");
                return null;
            default:
                if (c == '-' || (c >= '0' && c <= '9')) {
                    return readInteger();
                }
                throw error("无法识别的值");
        }
    }

    private Map<String, Object> readObject() throws UpdateManifestException {
        enter();
        pos++; // {
        Map<String, Object> map = new LinkedHashMap<>();
        skipWhitespace();
        if (peek() == '}') {
            pos++;
            depth--;
            return map;
        }
        while (true) {
            skipWhitespace();
            if (peek() != '"') {
                throw error("对象的字段名必须是字符串");
            }
            String key = readString();
            if (map.containsKey(key)) {
                throw error("字段重复：" + key);
            }
            skipWhitespace();
            if (peek() != ':') {
                throw error("字段 " + key + " 后缺少冒号");
            }
            pos++;
            skipWhitespace();
            map.put(key, readValue());
            skipWhitespace();
            char c = peek();
            if (c == ',') {
                pos++;
                continue;
            }
            if (c == '}') {
                pos++;
                depth--;
                return map;
            }
            throw error("对象缺少逗号或右花括号");
        }
    }

    private List<Object> readArray() throws UpdateManifestException {
        enter();
        pos++; // [
        List<Object> list = new ArrayList<>();
        skipWhitespace();
        if (peek() == ']') {
            pos++;
            depth--;
            return list;
        }
        while (true) {
            skipWhitespace();
            list.add(readValue());
            skipWhitespace();
            char c = peek();
            if (c == ',') {
                pos++;
                continue;
            }
            if (c == ']') {
                pos++;
                depth--;
                return list;
            }
            throw error("数组缺少逗号或右方括号");
        }
    }

    private String readString() throws UpdateManifestException {
        if (peek() != '"') {
            throw error("缺少字符串引号");
        }
        pos++;
        StringBuilder out = new StringBuilder();
        while (pos < text.length()) {
            char c = text.charAt(pos++);
            if (c == '"') {
                return out.toString();
            }
            if (c == '\\') {
                if (pos >= text.length()) {
                    throw error("转义不完整");
                }
                char esc = text.charAt(pos++);
                switch (esc) {
                    case '"':
                    case '\\':
                    case '/':
                        out.append(esc);
                        break;
                    case 'b':
                        out.append('\b');
                        break;
                    case 'f':
                        out.append('\f');
                        break;
                    case 'n':
                        out.append('\n');
                        break;
                    case 'r':
                        out.append('\r');
                        break;
                    case 't':
                        out.append('\t');
                        break;
                    case 'u':
                        out.append(readUnicodeEscape());
                        break;
                    default:
                        throw error("不支持的转义字符");
                }
            } else if (c < 0x20) {
                throw error("字符串包含未转义的控制字符");
            } else {
                out.append(c);
            }
        }
        throw error("字符串未闭合");
    }

    private char readUnicodeEscape() throws UpdateManifestException {
        if (pos + 4 > text.length()) {
            throw error("\\u 转义不完整");
        }
        int value = 0;
        for (int i = 0; i < 4; i++) {
            int digit = Character.digit(text.charAt(pos++), 16);
            if (digit < 0) {
                throw error("\\u 转义无效");
            }
            value = (value << 4) | digit;
        }
        return (char) value;
    }

    private Long readInteger() throws UpdateManifestException {
        int start = pos;
        if (peek() == '-') {
            pos++;
        }
        if (pos >= text.length()) {
            throw error("数字不完整");
        }
        char first = text.charAt(pos);
        if (first == '0') {
            pos++;
        } else if (first >= '1' && first <= '9') {
            while (pos < text.length() && isDigit(text.charAt(pos))) {
                pos++;
            }
        } else {
            throw error("数字格式无效");
        }
        if (pos < text.length()) {
            char next = text.charAt(pos);
            if (next == '.' || next == 'e' || next == 'E') {
                throw error("只支持整数，不能包含小数或指数");
            }
            if (isDigit(next)) {
                throw error("数字不能有前导零");
            }
        }
        try {
            return Long.parseLong(text.substring(start, pos));
        } catch (NumberFormatException e) {
            throw error("整数超出范围");
        }
    }

    private void expectLiteral(String literal) throws UpdateManifestException {
        if (!text.startsWith(literal, pos)) {
            throw error("无法识别的字面量");
        }
        pos += literal.length();
    }

    private void enter() throws UpdateManifestException {
        depth++;
        if (depth > MAX_DEPTH) {
            throw error("嵌套层级过深");
        }
    }

    private void skipWhitespace() {
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                pos++;
            } else {
                break;
            }
        }
    }

    private char peek() {
        return pos < text.length() ? text.charAt(pos) : '\0';
    }

    private boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private UpdateManifestException error(String reason) {
        return new UpdateManifestException(
                "更新清单不是有效的 JSON：" + reason + "（位置 " + pos + "）");
    }
}
