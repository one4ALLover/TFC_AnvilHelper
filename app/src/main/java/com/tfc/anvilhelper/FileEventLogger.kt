package com.tfc.anvilhelper

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Независимый поток записи событий в файл приложения.
 * Файл: /data/data/com.tfc.anvilhelper/files/lr6_events.log
 */
class FileEventLogger(context: Context) {
    private val file = File(context.applicationContext.filesDir, "lr6_events.log")
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AnvilFileLogger")
    }

    fun log(event: String) {
        writer.execute {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            try {
                file.appendText("$timestamp | $event\n", Charsets.UTF_8)
                Log.i("AnvilFileLogger", "Записано: $event; файл=${file.absolutePath}; bytes=${file.length()}")
            } catch (e: Exception) {
                Log.e("AnvilFileLogger", "Ошибка записи в лог", e)
            }
        }
    }

    /** Завершить после выполнения всех ранее поставленных записей. */
    fun shutdown() {
        writer.shutdown()
    }
}
