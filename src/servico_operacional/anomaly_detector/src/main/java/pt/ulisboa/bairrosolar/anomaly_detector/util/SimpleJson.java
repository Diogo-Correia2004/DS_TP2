package pt.ulisboa.bairrosolar.anomaly_detector.util;

import java.util.*;

/**
 * Utilitário JSON minimalista e sem dependências externas.
 * Permite serializar e desserializar com segurança os eventos do Bairro Solar:
 * producao.medida, periodo.encerrado e producao.anomala.
 */
public final class SimpleJson {

    private SimpleJson() {}

    /**
     * Serializa um Map simples de chave/valor para uma string JSON formatada.
     */
    public static String toJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        int count = 0;
        int size = map.size();
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            count++;
            sb.append("  \"").append(escape(entry.getKey())).append("\": ");
            sb.append(valueToJson(entry.getValue()));
            if (count < size) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("}");
        return sb.toString();
    }

    private static String valueToJson(Object val) {
        if (val == null) {
            return "null";
        }
        if (val instanceof Number || val instanceof Boolean) {
            return String.valueOf(val);
        }
        return "\"" + escape(String.valueOf(val)) + "\"";
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\b", "\\b")
                .replace("\f", "\\f")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    /**
     * Parser JSON básico para objetos chave-valor de primeiro nível (flat JSON).
     */
    public static Map<String, Object> parseJsonObject(String json) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (json == null) {
            return result;
        }

        String trimmed = json.trim();
        if (trimmed.startsWith("{")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.endsWith("}")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }

        // Divide pares por vírgula fora de strings
        List<String> pairs = splitTopLevelPairs(trimmed);
        for (String pair : pairs) {
            int colonIdx = pair.indexOf(':');
            if (colonIdx == -1) continue;

            String rawKey = pair.substring(0, colonIdx).trim();
            String rawVal = pair.substring(colonIdx + 1).trim();

            String key = unquote(rawKey);
            Object value = parseValue(rawVal);
            result.put(key, value);
        }

        return result;
    }

    private static List<String> splitTopLevelPairs(String s) {
        List<String> list = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;
        boolean escapeNext = false;

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (escapeNext) {
                sb.append(c);
                escapeNext = false;
                continue;
            }
            if (c == '\\') {
                escapeNext = true;
                sb.append(c);
                continue;
            }
            if (c == '"') {
                inQuotes = !inQuotes;
                sb.append(c);
                continue;
            }
            if (c == ',' && !inQuotes) {
                list.add(sb.toString().trim());
                sb.setLength(0);
                continue;
            }
            sb.append(c);
        }
        if (sb.length() > 0 && !sb.toString().trim().isEmpty()) {
            list.add(sb.toString().trim());
        }
        return list;
    }

    private static String unquote(String s) {
        String trimmed = s.trim();
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length() >= 2) {
            trimmed = trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static Object parseValue(String s) {
        String trimmed = s.trim();
        if (trimmed.equals("null")) {
            return null;
        }
        if (trimmed.equalsIgnoreCase("true")) {
            return Boolean.TRUE;
        }
        if (trimmed.equalsIgnoreCase("false")) {
            return Boolean.FALSE;
        }
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length() >= 2) {
            return unquote(trimmed);
        }
        try {
            if (trimmed.contains(".")) {
                return Double.parseDouble(trimmed);
            } else {
                return Long.parseLong(trimmed);
            }
        } catch (NumberFormatException e) {
            return trimmed;
        }
    }
}
