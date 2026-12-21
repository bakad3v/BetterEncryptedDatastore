package com.sonozaki.bedatastore.encryption

import androidx.datastore.core.CorruptionException
import com.sonozaki.bedatastore.testutil.TestIntSerializer
import com.sonozaki.bedatastore.testutil.expectFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.InvalidKeyException
import java.security.KeyStoreException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.IllegalBlockSizeException

class EncryptedSerializerFailureTest {
    // Payload validation failures must reach AndroidX's corruption handler, rather
    // than escaping as unrelated security exceptions before recovery can run.
    @Test
    fun invalidCiphertextIsReportedAsCorruption() = runTest {
        for (failure in listOf(AEADBadTagException(), BadPaddingException())) {
            val serializer = failingSerializer(failure)
            val thrown = expectFailure<CorruptionException> { serializer.decryptAndDeserialize(byteArrayOf()) }
            assertTrue(generateSequence<Throwable>(thrown) { it.cause }.any { it.javaClass == failure.javaClass })
        }
    }

    // Recovery must not discard a valid file because a key or device is temporarily
    // unavailable, or because the caller cancelled the operation.
    @Test
    fun operationalFailuresAreNotConvertedToCorruption() = runTest {
        for (failure in listOf(
            IOException("Read unavailable"), KeyStoreException("Keystore unavailable"),
            InvalidKeyException("Key unavailable"), CancellationException("Cancelled"),
            // Android Keystore also wraps operational failures in this exception.
            // Even an unadorned block-size failure is not sufficient proof of corruption.
            IllegalBlockSizeException("Operation failed"),
            IllegalBlockSizeException("Operation failed").apply { initCause(KeyStoreException("Keystore unavailable")) },
            IllegalBlockSizeException("Operation failed").apply { initCause(InvalidKeyException("Key unavailable")) },
        )) {
            val thrown = expectFailure<Exception> { failingSerializer(failure).decryptAndDeserialize(byteArrayOf()) }
            assertEquals(failure.javaClass, thrown.javaClass)
            assertEquals(failure.message, thrown.message)
        }
    }

    private fun failingSerializer(failure: Exception) = EncryptedSerializer(
        object : EncryptionManager {
            override fun encrypt(alias: String, bytes: ByteArray): ByteArray = error("Unexpected write")
            override fun decrypt(alias: String, data: ByteArray): ByteArray = throw failure
        }, TestIntSerializer(), "test-key",
    )
}
