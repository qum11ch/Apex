package com.example.f1app;

import com.google.firebase.database.DataSnapshot;

/**
 * Reads Firebase values the way they happen to be stored: a season written as a number,
 * a round written as a string, a missing deadline. Nothing here throws.
 */
final class safeValue {

    private safeValue() {
    }

    static String string(Object v) {
        if (v instanceof String) {
            String s = ((String) v).trim();
            return s.isEmpty() ? null : s;
        }

        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();

            if (Double.isNaN(d) || Double.isInfinite(d)) {
                return null;
            }

            return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
        }

        return v instanceof Boolean ? String.valueOf(v) : null;
    }

    static Long longValue(Object v) {
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();

            return Double.isNaN(d) || Double.isInfinite(d) ? null : ((Number) v).longValue();
        }

        if (v instanceof String) {
            try {
                return Long.parseLong(((String) v).trim());
            } catch (NumberFormatException error) {
                return null;
            }
        }

        return null;
    }

    static Integer integer(Object v) {
        Long value = longValue(v);

        return value == null || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE
                ? null
                : (int) (long) value;
    }

    static Double doubleValue(Object v) {
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();

            return Double.isNaN(d) || Double.isInfinite(d) ? null : d;
        }

        if (v instanceof String) {
            try {
                double d = Double.parseDouble(((String) v).trim());

                return Double.isNaN(d) || Double.isInfinite(d) ? null : d;
            } catch (NumberFormatException error) {
                return null;
            }
        }

        return null;
    }

    static String stringAt(DataSnapshot node) {
        return node == null ? null : string(node.getValue());
    }

    static Long longAt(DataSnapshot node) {
        return node == null ? null : longValue(node.getValue());
    }

    static Integer integerAt(DataSnapshot node) {
        return node == null ? null : integer(node.getValue());
    }

    static Double doubleAt(DataSnapshot node) {
        return node == null ? null : doubleValue(node.getValue());
    }

    static LocalizedText localizedAt(DataSnapshot node) {
        if (node == null) {
            return null;
        }

        try {
            return node.getValue(LocalizedText.class);
        } catch (RuntimeException error) {
            return null;
        }
    }
}
