package com.example.f1app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.HashMap;

public class safeValueTest {

    @Test
    public void seasonWrittenAsNumberBecomesText() {
        assertEquals("2027", safeValue.string(2027L));
        assertEquals("2027", safeValue.string(2027.0));
        assertEquals("2027", safeValue.string(" 2027 "));
    }

    @Test
    public void unusableTextIsNull() {
        assertNull(safeValue.string((Object) null));
        assertNull(safeValue.string("   "));
        assertNull(safeValue.string(new HashMap<String, Object>()));
        assertNull(safeValue.string(Double.NaN));
    }

    @Test
    public void roundAcceptsNumbersAndNumericText() {
        assertEquals(Integer.valueOf(5), safeValue.integer(5L));
        assertEquals(Integer.valueOf(5), safeValue.integer("5"));
        assertNull(safeValue.integer("five"));
        assertNull(safeValue.integer(Long.MAX_VALUE));
    }

    @Test
    public void missingDeadlineIsNullNotACrash() {
        assertNull(safeValue.longValue((Object) null));
        assertNull(safeValue.longValue("soon"));
        assertNull(safeValue.longValue(new HashMap<String, Object>()));
        assertEquals(Long.valueOf(1798761600000L), safeValue.longValue(1798761600000L));
        assertEquals(Long.valueOf(1798761600000L), safeValue.longValue("1798761600000"));
    }

    @Test
    public void pointsAcceptNumbersAndNumericText() {
        assertEquals(80.0, safeValue.doubleValue(80L), 0.0);
        assertEquals(12.5, safeValue.doubleValue("12.5"), 0.0);
        assertNull(safeValue.doubleValue("many"));
        assertNull(safeValue.doubleValue(Double.POSITIVE_INFINITY));
    }
}
