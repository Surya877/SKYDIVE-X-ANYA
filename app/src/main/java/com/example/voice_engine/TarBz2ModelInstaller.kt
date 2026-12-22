package com.example.voice_engine

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "TarBz2ModelInstaller"

sealed interface ModelInstallProgress {
    data class Downloading(val modelId: String, val bytesRead: Long, val totalBytes: Long) : ModelInstallProgress
    data class Extracting(val modelId: String, val filesExtracted: Int) : ModelInstallProgress
    data class Ready(val modelId: String) : ModelInstallProgress
    data class Failed(val modelId: String, val message: String) : ModelInstallProgress
}

/**
 * Downloads official `.tar.bz2` sherpa-onnx TTS models over HTTPS via OkHttp and extracts
 * them safely on-device with Zip-Slip path validation and atomic directory placement.
 */
class TarBz2ModelInstaller(
    private val modelsRootDir: File,
) {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    init {
        modelsRootDir.mkdirs()
    }

    fun modelDirFor(spec: LocalNeuralModelSpec): File = File(modelsRootDir, spec.folderName)

    fun isModelInstalled(spec: LocalNeuralModelSpec): Boolean {
        val dir = modelDirFor(spec)
        if (!dir.exists() || !dir.isDirectory) return false
        val hasOnnx = findFirstFile(dir) { it.extension == "onnx" && it.length() > 1_000_000L } != null
        val hasTokens = File(dir, "tokens.txt").exists()
        val hasVoices = if (spec.architecture == SherpaModelArchitecture.KOKORO) {
            File(dir, "voices.bin").exists()
        } else {
            true
        }
        return hasOnnx && hasTokens && hasVoices
    }

    fun installedSizeBytes(spec: LocalNeuralModelSpec): Long {
        val dir = modelDirFor(spec)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun deleteModel(spec: LocalNeuralModelSpec) {
        modelDirFor(spec).deleteRecursively()
        File(modelsRootDir, "${spec.folderName}.tar.bz2.part").delete()
        File(modelsRootDir, "${spec.folderName}.staging").deleteRecursively()
    }

    suspend fun downloadAndInstall(
        spec: LocalNeuralModelSpec,
        onProgress: (ModelInstallProgress) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val partFile = File(modelsRootDir, "${spec.folderName}.tar.bz2.part")
        val stagingDir = File(modelsRootDir, "${spec.folderName}.staging")
        val targetDir = modelDirFor(spec)

        try {
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            val request = Request.Builder().url(spec.downloadUrl).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed (HTTP ${response.code}). Check internet and retry.")
                }
                val body = response.body ?: throw IllegalStateException("Empty download response.")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: spec.expectedArchiveBytes
                var bytesReadTotal = 0L
                var lastReported = 0L
                val buffer = ByteArray(32 * 1024)

                FileOutputStream(partFile).use { out ->
                    body.byteStream().use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count <= 0) break
                            out.write(buffer, 0, count)
                            bytesReadTotal += count
                            if (bytesReadTotal - lastReported >= 512L * 1024L || bytesReadTotal == totalBytes) {
                                lastReported = bytesReadTotal
                                onProgress(ModelInstallProgress.Downloading(spec.id, bytesReadTotal, totalBytes))
                            }
                        }
                    }
                }
            }

            onProgress(ModelInstallProgress.Extracting(spec.id, 0))
            extractTarBz2Safely(partFile, stagingDir) { extractedCount ->
                if (extractedCount % 15 == 0 || extractedCount == 1) {
                    onProgress(ModelInstallProgress.Extracting(spec.id, extractedCount))
                }
            }
            partFile.delete()

            // Archives typically contain a single top-level folder matching spec.folderName.
            val extractedRoot = stagingDir.listFiles()
                ?.firstOrNull { it.isDirectory && findFirstFile(it) { f -> f.extension == "onnx" } != null }
                ?: stagingDir

            targetDir.deleteRecursively()
            if (!extractedRoot.renameTo(targetDir)) {
                extractedRoot.copyRecursively(targetDir, overwrite = true)
            }
            stagingDir.deleteRecursively()

            if (!isModelInstalled(spec)) {
                targetDir.deleteRecursively()
                throw IllegalStateException("Extracted model is incomplete or corrupted.")
            }

            onProgress(ModelInstallProgress.Ready(spec.id))
            Result.success(targetDir)
        } catch (e: CancellationException) {
            partFile.delete()
            stagingDir.deleteRecursively()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to install ${spec.id}", e)
            partFile.delete()
            stagingDir.deleteRecursively()
            onProgress(ModelInstallProgress.Failed(spec.id, e.localizedMessage ?: "Model install failed."))
            Result.failure(e)
        }
    }

    private suspend fun extractTarBz2Safely(
        archiveFile: File,
        destDir: File,
        onEntryExtracted: (Int) -> Unit,
    ) {
        val canonicalDestPath = destDir.canonicalPath + File.separator
        var fileCount = 0
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                BZip2CompressorInputStream(bis, true).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val entry = tarIn.nextEntry ?: break
                            val outFile = File(destDir, entry.name)
                            // Guard against Zip-Slip / path traversal entries.
                            if (!outFile.canonicalPath.startsWith(canonicalDestPath)) {
                                throw SecurityException("Blocked unsafe archive entry: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { out ->
                                    while (true) {
                                        val read = tarIn.read(buffer)
                                        if (read <= 0) break
                                        out.write(buffer, 0, read)
                                    }
                                }
                                fileCount++
                                onEntryExtracted(fileCount)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun findFirstFile(dir: File, predicate: (File) -> Boolean): File? =
        dir.walkTopDown().firstOrNull { it.isFile && predicate(it) }
}
