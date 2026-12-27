package com.example.myapplication.email

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class VaultTest {
    @Test fun roundTripsAndIsUnreadableOnceForgotten() {
        val a = Vault.encrypt("Zoë – offer"); val b = Vault.encrypt("Zoë – offer")
        assertFalse(a == b); assertEquals("Zoë – offer", Vault.decrypt(a))
        Vault.forget()
        assertNull(Vault.decrypt(a))
    }
}
