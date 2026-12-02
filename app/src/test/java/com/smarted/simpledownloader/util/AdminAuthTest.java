package com.smarted.simpledownloader.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Garante que os hashes em AdminAuth correspondem as credenciais admin1997 / admin577. */
public class AdminAuthTest {

    @Test
    public void acceptsTheConfiguredCredentials() {
        assertTrue(AdminAuth.check("admin1997", "admin577"));
    }

    @Test
    public void rejectsWrongCredentials() {
        assertFalse(AdminAuth.check("admin1997", "admin5770"));
        assertFalse(AdminAuth.check("admin1998", "admin577"));
        assertFalse(AdminAuth.check("", ""));
        assertFalse(AdminAuth.check(null, "admin577"));
        assertFalse(AdminAuth.check("admin1997", null));
    }

    @Test
    public void hashIsStableAndSalted() {
        String first = AdminAuth.hash("admin1997");
        assertEquals(first, AdminAuth.hash("admin1997"));
        assertEquals(64, first.length());
        assertFalse(first.equals(AdminAuth.hash("admin1998")));
        assertFalse(first.equals(AdminAuth.hash("smarted-simple-downloader-v1admin1997")));
    }
}
