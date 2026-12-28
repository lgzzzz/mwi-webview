package com.lgz.mwishell.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdatePolicyTest {

    @Test
    public void higherRemoteVersionIsAvailable() {
        assertEquals(UpdatePolicy.Status.NEWER_AVAILABLE,
                UpdatePolicy.compare(15, 16));
        assertTrue(UpdatePolicy.isNewer(16, 15));
        assertTrue(UpdatePolicy.isNewer(Integer.MAX_VALUE, 15));
    }

    @Test
    public void sameVersionIsUpToDateAndNeverAnUpdate() {
        assertEquals(UpdatePolicy.Status.UP_TO_DATE, UpdatePolicy.compare(15, 15));
        assertFalse(UpdatePolicy.isNewer(15, 15));
    }

    @Test
    public void lowerRemoteVersionIsNeverOfferedAsAnUpdateOrDowngrade() {
        assertEquals(UpdatePolicy.Status.REMOTE_OLDER, UpdatePolicy.compare(15, 14));
        assertFalse(UpdatePolicy.isNewer(14, 15));
        assertFalse(UpdatePolicy.isNewer(0, 15));
        assertFalse(UpdatePolicy.isNewer(-1, 15));
    }
}
