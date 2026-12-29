package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VersionComparatorTest {

    @Test
    public void comparesNumericSegmentsNumerically() {
        assertTrue(VersionComparator.compare("0.516", "0.515") > 0);
        assertTrue(VersionComparator.compare("0.515", "0.516") < 0);
        assertTrue(VersionComparator.compare("26.4.28", "26.4.9") > 0);
        assertTrue(VersionComparator.compare("1.2.20", "1.2.2") > 0);
        assertTrue(VersionComparator.compare("8.23", "8.9") > 0);
        assertTrue(VersionComparator.compare("2.0.21", "2.0.20") > 0);
        assertTrue(VersionComparator.compare("1.6.10", "1.6.9") > 0);
        assertEquals(0, VersionComparator.compare("0.516", "0.516"));
    }

    @Test
    public void handlesTrailingZeroesAndLeadingV() {
        assertEquals(0, VersionComparator.compare("1.0.0", "1.0"));
        assertEquals(0, VersionComparator.compare("1.0.0.0", "1.0"));
        assertEquals(0, VersionComparator.compare("v1.2.3", "1.2.3"));
        assertEquals(0, VersionComparator.compare("", "0"));
        assertEquals(0, VersionComparator.compare(null, "0"));
        assertTrue(VersionComparator.compare("1.0.0.1", "1.0.0") > 0);
    }

    @Test
    public void treatsAlphaSuffixAsPreRelease() {
        assertTrue(VersionComparator.compare("1.0.0-beta", "1.0.0") < 0);
        assertTrue(VersionComparator.compare("1.0.0", "1.0.0-beta") > 0);
        assertTrue(VersionComparator.compare("1.0.0-rc1", "1.0.0-rc2") < 0);
        assertTrue(VersionComparator.compare("1.0.0a", "1.0.0b") < 0);
    }

    @Test
    public void ignoresBuildMetadata() {
        assertEquals(0, VersionComparator.compare("1.0.0+build9", "1.0.0"));
        assertEquals(0, VersionComparator.compare("1.0.0+abc", "1.0.0+xyz"));
    }

    @Test
    public void isNewerMatchesCompare() {
        assertTrue(VersionComparator.isNewer("0.516", "0.515"));
        assertFalse(VersionComparator.isNewer("0.516", "0.516"));
        assertFalse(VersionComparator.isNewer("26.4.9", "26.4.28"));
    }
}
