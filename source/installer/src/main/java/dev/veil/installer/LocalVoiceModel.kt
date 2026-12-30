package dev.veil.installer

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.vosk.Model

internal object LocalVoiceModel {
    private const val NAME = "vosk-model-small-pt-0.3"
    private val lock = Mutex()
    private var model: Model? = null

    suspend fun prepare(context: Context): Model = withContext(Dispatchers.IO) {
        lock.withLock {
            model ?: Model(modelDirectory(context).absolutePath).also { model = it }
        }
    }

    private fun modelDirectory(context: Context): File {
        val root = File(context.filesDir, NAME)
        val ready = File(root, "conf/model.conf")
        if (ready.isFile && File(root, "am/final.mdl").isFile) return root

        val staging = File(context.filesDir, "$NAME.tmp")
        staging.deleteRecursively()
        if (!staging.mkdirs()) throw IOException("Não foi possível preparar os arquivos de voz.")
        try {
            val prefix = "$NAME/"
            val parent = staging.canonicalPath + File.separator
            ZipInputStream(context.assets.open("voice/$NAME.zip").buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory || !entry.name.startsWith(prefix)) continue
                    val relative = entry.name.removePrefix(prefix)
                    val target = File(staging, relative).canonicalFile
                    if (!target.path.startsWith(parent)) throw IOException("Arquivo de voz inválido.")
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                }
            }
            if (!File(staging, "conf/model.conf").isFile || !File(staging, "am/final.mdl").isFile) {
                throw IOException("O modelo de voz está incompleto.")
            }
            root.deleteRecursively()
            if (!staging.renameTo(root)) throw IOException("Não foi possível salvar o modelo de voz.")
            return root
        } finally {
            staging.deleteRecursively()
        }
    }
}
