package com.tfc.anvilhelper

import android.content.Context
import android.os.Handler
import java.util.concurrent.Executors

/**
 * ЛР №6. Все обращения к SQLite выполняются последовательно в рабочем потоке.
 * В Activity передаётся только результат через Handler UI-потока.
 */
class ThreadTask(context: Context, private val uiHandler: Handler) {
    private val db = AnvilDatabaseHelper(context.applicationContext)
    private val executor = Executors.newSingleThreadExecutor()

    companion object {
        const val MSG_DB_RESULT = 1
    }

    sealed class Operation {
        data class Load(val favoritesOnly: Boolean, val selectId: Long?) : Operation()
        data class Save(
            val material: String, val instrument: String,
            val target: Int?, val actions: List<String>
        ) : Operation()
        data class LoadRules(val recipeId: Long) : Operation()
        data class SetFavorite(val recipeId: Long, val favorite: Boolean) : Operation()
        data class Delete(val recipeId: Long) : Operation()
        data class Apply(val recipeId: Long) : Operation()
    }

    sealed class Result {
        data class Loaded(val recipes: List<StoredRecipe>, val selectId: Long?) : Result()
        data class Saved(val recipeId: Long) : Result()
        data class RulesLoaded(val recipeId: Long, val actions: List<String>) : Result()
        data class FavoriteChanged(val recipeId: Long) : Result()
        data class Deleted(val recipeId: Long) : Result()
        data class Applied(val recipeId: Long, val actions: List<String>) : Result()
        data class Failed(val message: String) : Result()
    }

    /** Задержка выполняется ТОЛЬКО в рабочем потоке, UI не блокируется. */
    fun execute(operation: Operation, delaySeconds: Int) {
        executor.execute {
            val result: Result = try {
                if (delaySeconds > 0) Thread.sleep(delaySeconds * 1000L)
                when (operation) {
                    is Operation.Load -> Result.Loaded(db.listRecipes(operation.favoritesOnly), operation.selectId)
                    is Operation.Save -> Result.Saved(
                        db.saveRecipe(operation.material, operation.instrument, operation.target, operation.actions)
                    )
                    is Operation.LoadRules -> Result.RulesLoaded(operation.recipeId, db.getRules(operation.recipeId))
                    is Operation.SetFavorite -> {
                        db.setFavorite(operation.recipeId, operation.favorite)
                        Result.FavoriteChanged(operation.recipeId)
                    }
                    is Operation.Delete -> {
                        db.deleteRecipe(operation.recipeId)
                        Result.Deleted(operation.recipeId)
                    }
                    is Operation.Apply -> Result.Applied(operation.recipeId, db.getRules(operation.recipeId))
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                Result.Failed("Фоновая операция прервана")
            } catch (e: Exception) {
                Result.Failed(e.message ?: "Ошибка при обращении к БД")
            }
            // Передаём результат в очередь сообщений главного потока.
            uiHandler.obtainMessage(MSG_DB_RESULT, result).sendToTarget()
        }
    }

    /** Закрыть БД ПОСЛЕ выполнения уже поставленных в очередь запросов. */
    fun shutdown() {
        executor.execute { db.close() }
        executor.shutdown()
    }
}
