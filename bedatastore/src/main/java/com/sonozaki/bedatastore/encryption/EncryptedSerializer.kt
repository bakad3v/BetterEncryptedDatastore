package com.sonozaki.bedatastore.encryption

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import java.io.ByteArrayOutputStream
import javax.crypto.BadPaddingException

/**
 * Class for data serialization and encryption
 */
internal class EncryptedSerializer<T>(
    private val encryptionManager: EncryptionManager,
    private val serializer: Serializer<T>,
    private val alias: String
) {
    suspend fun decryptAndDeserialize(encryptedData: ByteArray): T {
        val decryptedData = try {
            encryptionManager.decrypt(alias, encryptedData)
        } catch (failure: BadPaddingException) {
            // Includes AEADBadTagException: never return bytes that failed validation.
            // AndroidX may replace them only if the caller explicitly supplied a handler.
            throw CorruptionException("Encrypted payload validation failed", failure)
        }
        // In particular, do not classify IllegalBlockSizeException as corruption:
        // Android Keystore also uses it to wrap temporary service and key failures.
        // File lengths are checked by EncryptionManagerImpl before decryption.
        // Other security and I/O failures must likewise leave existing data intact.
        val inputStream = decryptedData.inputStream()
        return serializer.readFrom(inputStream)
    }

    suspend fun serializeAndEncrypt(newData: T): ByteArray {
        val outputStream = ByteArrayOutputStream()
        serializer.writeTo(newData, outputStream)
        val result = outputStream.toByteArray()
        return encryptionManager.encrypt(alias, result)
    }
}