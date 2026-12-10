package com.tfc.anvilhelper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

/** XML screen demonstrating SQLite CRUD and application of a stored recipe. */
class RecipesActivity : AppCompatActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var db: AnvilDatabaseHelper
    private lateinit var material: EditText
    private lateinit var instrument: EditText
    private lateinit var target: EditText
    private lateinit var list: ListView
    private lateinit var favoritesOnly: CheckBox
    private lateinit var selectionLabel: TextView
    private lateinit var actionGrid: GridLayout
    private lateinit var lastActionsLabel: TextView
    private val lastActions = mutableListOf<String>()
    private var recipes: List<StoredRecipe> = emptyList()
    private var selected: StoredRecipe? = null

    private data class RecipeAction(val name: String, val value: Int, val color: Int)

    private val actions by lazy { listOf(
        RecipeAction("Light Hit", -3, getColor(R.color.action_negative)),
        RecipeAction("Medium Hit", -6, getColor(R.color.action_negative)),
        RecipeAction("Heavy Hit", -9, getColor(R.color.action_negative)),
        RecipeAction("Draw", -15, getColor(R.color.action_negative)),
        RecipeAction("Punch", 2, getColor(R.color.action_positive)),
        RecipeAction("Bend", 7, getColor(R.color.action_positive)),
        RecipeAction("Upset", 13, getColor(R.color.action_positive)),
        RecipeAction("Shrink", 16, getColor(R.color.action_positive))
    ) }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemePreferences.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recipes)
        ThemePreferences.bindToggle(this, findViewById(R.id.btnToggleTheme))
        db = AnvilDatabaseHelper(this)
        material = findViewById(R.id.recipeMaterial)
        instrument = findViewById(R.id.recipeInstrument)
        target = findViewById(R.id.recipeTarget)
        list = findViewById(R.id.recipeList)
        selectionLabel = findViewById(R.id.recipeSelected)
        favoritesOnly = findViewById(R.id.recipesFavoritesOnly)
        actionGrid = findViewById(R.id.recipeActionGrid)
        lastActionsLabel = findViewById(R.id.recipeLastActions)
        savedInstanceState?.getStringArrayList("chosenLastActions")?.let { lastActions.addAll(it) }
        setupActionButtons()
        findViewById<Button>(R.id.btnRecipeRemoveLast).setOnClickListener {
            if (lastActions.isNotEmpty()) {
                lastActions.removeAt(lastActions.lastIndex)
                updateLastActionsText()
            }
        }
        findViewById<Button>(R.id.btnRecipeClearLast).setOnClickListener {
            lastActions.clear()
            updateLastActionsText()
        }
        findViewById<Button>(R.id.btnSaveRecipe).setOnClickListener { saveRecipe() }
        findViewById<Button>(R.id.btnApplyRecipe).setOnClickListener { applyRecipe() }
        findViewById<Button>(R.id.btnFavoriteRecipe).setOnClickListener { toggleFavorite() }
        findViewById<Button>(R.id.btnDeleteRecipe).setOnClickListener { deleteRecipe() }
        favoritesOnly.setOnCheckedChangeListener { _, _ -> refresh() }
        list.setOnItemClickListener { _, _, index, _ -> selectRecipe(recipes[index]) }
        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putStringArrayList("chosenLastActions", ArrayList(lastActions))
        super.onSaveInstanceState(outState)
    }

    /** Same action button grid and ordering as MainActivity, limited to 3 final actions. */
    private fun setupActionButtons() {
        actions.forEach { action ->
            val btn = Button(this)
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(6, 6, 6, 6)
            }
            btn.layoutParams = params
            btn.text = "${if (action.value > 0) "+" else ""}${action.value}\n${action.name.split(" ")[0]}"
            btn.textSize = 13f
            btn.isAllCaps = false
            btn.setTextColor(action.color)
            btn.setBackgroundColor(getColor(R.color.action_bg))
            btn.setOnClickListener {
                if (lastActions.size >= 3) {
                    toast("Можно выбрать не более трёх завершающих действий")
                } else {
                    lastActions.add(action.name)
                    updateLastActionsText()
                }
            }
            actionGrid.addView(btn)
        }
        updateLastActionsText()
    }

    private fun updateLastActionsText() {
        lastActionsLabel.text = if (lastActions.isEmpty()) {
            "Последние нажатия: не выбраны"
        } else {
            "Последние: " + lastActions.joinToString(" → ") { name ->
                actions.firstOrNull { it.name == name }?.let { action ->
                    "${if (action.value > 0) "+" else ""}${action.value}"
                } ?: name
            }
        }
    }

    private fun io(action: () -> Unit) {
        worker.execute {
            try { action() }
            catch (e: Exception) { runOnUiThread { toast(e.message ?: "Ошибка БД") } }
        }
    }

    private fun saveRecipe() {
        val name = material.text.toString().trim()
        val type = instrument.text.toString().trim()
        val input = target.text.toString().trim()
        if (name.isBlank() || type.isBlank()) { toast("Введите материал и тип инструмента"); return }
        val numericTarget = if (input.isBlank()) null else input.toIntOrNull()
        if (input.isNotBlank() && numericTarget == null) { toast("Некорректное целевое значение"); return }
        val chosenActions = lastActions.toList()
        io {
            val id = db.saveRecipe(name, type, numericTarget, chosenActions)
            runOnUiThread { toast("Рецепт сохранён"); refresh(id) }
        }
    }

    private fun refresh(selectId: Long? = selected?.id) {
        val onlyFavorites = favoritesOnly.isChecked
        io {
            val data = db.listRecipes(onlyFavorites)
            runOnUiThread {
                recipes = data
                list.adapter = ArrayAdapter(this, R.layout.item_dark_recipe,
                    data.map { "${if (it.isFavorite) "★ " else ""}${it.material} — ${it.instrument} | цель: ${it.targetValue?.toString() ?: "не задана"}" })
                val item = data.firstOrNull { it.id == selectId }
                if (item != null) selectRecipe(item) else {
                    selected = null
                    selectionLabel.text = "Выберите рецепт из списка"
                }
            }
        }
    }

    private fun selectRecipe(recipe: StoredRecipe) {
        selected = recipe
        material.setText(recipe.material)
        instrument.setText(recipe.instrument)
        target.setText(recipe.targetValue?.toString() ?: "")
        selectionLabel.text = "Выбран: ${recipe.material} — ${recipe.instrument}${if (recipe.isFavorite) " ★" else ""}"
        io {
            val actions = db.getRules(recipe.id)
            runOnUiThread {
                lastActions.clear()
                lastActions.addAll(actions)
                updateLastActionsText()
            }
        }
    }

    private fun toggleFavorite() {
        val item = selected ?: run { toast("Выберите рецепт"); return }
        io {
            db.setFavorite(item.id, !item.isFavorite)
            runOnUiThread { refresh(item.id) }
        }
    }

    private fun deleteRecipe() {
        val item = selected ?: run { toast("Выберите рецепт"); return }
        io {
            db.deleteRecipe(item.id)
            runOnUiThread { selected = null; refresh(null); toast("Рецепт удалён") }
        }
    }

    private fun applyRecipe() {
        val item = selected ?: run { toast("Выберите рецепт"); return }
        io {
            val actions = db.getRules(item.id)
            val data = Intent().apply {
                item.targetValue?.let { putExtra("targetValue", it) }
                putStringArrayListExtra("lastActionNames", ArrayList(actions))
            }
            runOnUiThread { setResult(Activity.RESULT_OK, data); finish() }
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
        db.close()
    }
}
