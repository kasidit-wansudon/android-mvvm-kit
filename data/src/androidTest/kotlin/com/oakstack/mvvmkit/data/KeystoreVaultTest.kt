package com.oakstack.mvvmkit.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.runner.RunWith

/** Needs a device, because only there is a Keystore. */
@RunWith(AndroidJUnit4::class)
class KeystoreVaultTest {
    private val vault = KeystoreVault()

    @Test
    fun sealsAndOpens() {
        val sealed = vault.seal("refresh-token")
        assertEquals("refresh-token", KeystoreVault().open(sealed))
        assertFalse(sealed.contentEquals(vault.seal("refresh-token")), "the same text looks different every time")
    }

    @Test
    fun refusesWhatWasChangedOrBelongsToAnotherKey() {
        val sealed = vault.seal("refresh-token")
        assertNull(vault.open(sealed.clone().also { it[it.size - 1]++ }))
        assertNull(vault.open(ByteArray(3)))
        assertNull(vault.open(ByteArray(0)))
        KeyStore.getInstance("AndroidKeyStore").run {
            load(null)
            deleteEntry("session")
        }
        assertNull(vault.open(sealed))
    }
}
