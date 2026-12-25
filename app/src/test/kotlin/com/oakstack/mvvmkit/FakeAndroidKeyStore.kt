package com.oakstack.mvvmkit

import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

/** Robolectric has no Android Keystore. This one holds a single AES key in memory, enough for the real vault to work. */
object FakeAndroidKeyStore {
    var key: SecretKey? = null

    /** The key is there but cannot be used, until it is deleted. */
    var damaged = false

    fun install() {
        key = null
        damaged = false
        Security.removeProvider("AndroidKeyStore")
        Security.addProvider(FakeProvider())
    }

    private class FakeProvider : Provider("AndroidKeyStore", 1.0, "for tests") {
        init {
            put("KeyStore.AndroidKeyStore", Store::class.java.name)
            put("KeyGenerator.AES", Generator::class.java.name)
        }
    }

    class Generator : KeyGeneratorSpi() {
        private val aes = KeyGenerator.getInstance("AES", "SunJCE").apply { init(256) }
        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) = Unit
        override fun engineInit(keysize: Int, random: SecureRandom?) = Unit
        override fun engineGenerateKey(): SecretKey = aes.generateKey().also { key = it }
    }

    class Store : KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?): Key? =
            if (damaged) throw UnrecoverableKeyException() else key
        override fun engineDeleteEntry(alias: String) {
            key = null
            damaged = false
        }
        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
        override fun engineContainsAlias(alias: String) = key != null
        override fun engineIsKeyEntry(alias: String) = key != null
        override fun engineSize() = if (key == null) 0 else 1
        override fun engineAliases() = Collections.emptyEnumeration<String>()
        override fun engineGetCertificateChain(alias: String) = emptyArray<Certificate>()
        override fun engineGetCertificate(alias: String) = null
        override fun engineGetCreationDate(alias: String) = Date()
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineGetCertificateAlias(cert: Certificate) = null
        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = Unit
        override fun engineSetCertificateEntry(alias: String, cert: Certificate) = Unit
        override fun engineStore(stream: OutputStream, password: CharArray?) = Unit
    }
}
