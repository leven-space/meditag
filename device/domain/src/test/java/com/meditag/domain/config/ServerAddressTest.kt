package com.meditag.domain.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {

    @Test
    fun accepts_host_with_optional_port_and_trims_slash() {
        assertEquals("http://192.168.1.10:8080", ServerAddress.normalize(" http://192.168.1.10:8080/ "))
        assertEquals("https://meditag.example.com", ServerAddress.normalize("https://meditag.example.com"))
    }

    @Test
    fun rejects_missing_host_wrong_scheme_or_path() {
        assertNull(ServerAddress.normalize("http://"))
        assertNull(ServerAddress.normalize("ftp://192.168.1.10:21"))
        assertNull(ServerAddress.normalize("http://192.168.1.10:8080/api"))
    }

    @Test
    fun rejects_out_of_range_port() {
        assertNull(ServerAddress.normalize("http://192.168.1.10:70000"))
    }
}
