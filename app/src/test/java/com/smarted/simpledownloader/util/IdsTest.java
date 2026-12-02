package com.smarted.simpledownloader.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Testes do gerador de IDs (chaves do Realtime Database). */
public class IdsTest {

    private static final Pattern FORMAT = Pattern.compile("[a-z0-9]+-[a-z0-9]{8}");

    @Test
    public void idHasTheExpectedFormat() {
        String id = Ids.newId();
        assertTrue(id, FORMAT.matcher(id).matches());
        assertFalse(id.contains("."));
        assertFalse(id.contains("/"));
        assertFalse(id.contains("#"));
    }

    @Test
    public void idsAreUnique() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            ids.add(Ids.newId());
        }
        assertTrue(ids.size() > 1990);
    }
}
