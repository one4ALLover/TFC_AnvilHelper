package com.tfc.anvilhelper

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** ЛР №6: SQL вызывается только из ThreadTask, результаты приходят через Handler. */
class RecipesActivity : AppCompatActivity() {
    private lateinit var task: ThreadTask
    private lateinit var material: EditText
    private lateinit var instrument: EditText
    private lateinit var target: EditText
    private lateinit var list: ListView
    private lateinit var favoritesOnly: CheckBox
    private lateinit var isCustomCheck: CheckBox
    private lateinit var selectionLabel: TextView
    private lateinit var actionGrid: GridLayout
    private lateinit var lastActionsLabel: TextView
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var delayLabel: TextView
    private lateinit var delaySeekBar: SeekBar

    private val lastActions = mutableListOf<String>()
    private var recipes: List<StoredRecipe> = emptyList()
    private var selected: StoredRecipe? = null
    private var activeRequests = 0
    private var delaySeconds = 0

    private val settings by lazy { getSharedPreferences("lr6_settings", MODE_PRIVATE) }

    private val dbButtons by lazy { listOf(
        findViewById<Button>(R.id.btnSaveRecipe),
        findViewById<Button>(R.id.btnApplyRecipe),
        findViewById<Button>(R.id.btnFavoriteRecipe),
        findViewById<Button>(R.id.btnDeleteRecipe)
    ) }

    // Создаётся в Activity и привязан к Looper главного UI-потока.
    private val uiHandler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what != ThreadTask.MSG_DB_RESULT) return
            activeRequests = (activeRequests - 1).coerceAtLeast(0)
            if (isFinishing || isDestroyed) return
            handleDbResult(msg.obj as ThreadTask.Result)
            setLoading(activeRequests > 0)
        }
    }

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

        material = findViewById(R.id.recipeMaterial)
        instrument = findViewById(R.id.recipeInstrument)
        target = findViewById(R.id.recipeTarget)
        list = findViewById(R.id.recipeList)
        selectionLabel = findViewById(R.id.recipeSelected)
        favoritesOnly = findViewById(R.id.recipesFavoritesOnly)
        isCustomCheck = findViewById(R.id.recipeIsCustom)
        actionGrid = findViewById(R.id.recipeActionGrid)
        lastActionsLabel = findViewById(R.id.recipeLastActions)
        progress = findViewById(R.id.dbProgress)
        status = findViewById(R.id.dbStatus)
        delayLabel = findViewById(R.id.dbDelayLabel)
        delaySeekBar = findViewById(R.id.dbDelaySeekBar)

        task = ThreadTask(applicationContext, uiHandler)
        task.logEvent("RECIPES SCREEN OPENED")
        delaySeconds = settings.getInt("delay_seconds", 0).coerceIn(0, 5)
        delaySeekBar.max = 5
        delaySeekBar.progress = delaySeconds
        updateDelayText()
        delaySeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                delaySeconds = value
                updateDelayText()
                if (fromUser) {
                    settings.edit().putInt("delay_seconds", value).apply()
                    task.logEvent("DELAY CHANGED: ${value}s")
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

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

    private fun updateDelayText() {
        delayLabel.text = "Искусственная задержка запроса к БД: ${delaySeconds} с"
    }

    /** Обработчики кнопок выполняются в UI-потоке, SQL — в ThreadTask. */
    private fun submit(op: ThreadTask.Operation) {
        activeRequests++
        setLoading(true)
        task.execute(op, delaySeconds)
    }

    private fun setLoading(loading: Boolean) {
        progress.visibility = if (loading) View.VISIBLE else View.GONE
        status.text = if (loading) "Запрос выполняется в фоновом потоке. Экран не заблокирован." else "Готово. UI-поток свободен."
        dbButtons.forEach { it.isEnabled = !loading }
        favoritesOnly.isEnabled = !loading
        isCustomCheck.isEnabled = !loading
        list.isEnabled = !loading
    }

    /** Handler вызывается ОС в основном потоке. Здесь МОЖНО обновлять View. */
    private fun handleDbResult(result: ThreadTask.Result) {
        when (result) {
            is ThreadTask.Result.Loaded -> {
                recipes = result.recipes
                list.adapter = ArrayAdapter(this, R.layout.item_dark_recipe,
                    recipes.map { "${if (it.isFavorite) "★ " else ""}${it.material} — ${it.instrument} | цель: ${it.targetValue?.toString() ?: "не задана"} | ${if (it.isCustom) "свой" else "обычный"}" })
                val item = recipes.firstOrNull { it.id == result.selectId }
                if (item != null) selectRecipe(item) else {
                    selected = null
                    selectionLabel.text = "Выберите рецепт из списка"
                }
            }
            is ThreadTask.Result.Saved -> {
                toast("Рецепт сохранён")
                refresh(result.recipeId)
            }
            is ThreadTask.Result.RulesLoaded -> {
                if (selected?.id == result.recipeId) {
                    lastActions.clear()
                    lastActions.addAll(result.actions)
                    updateLastActionsText()
                }
            }
            is ThreadTask.Result.FavoriteChanged -> refresh(result.recipeId)
            is ThreadTask.Result.Deleted -> {
                selected = null
                toast("Рецепт удалён")
                refresh(null)
            }
            is ThreadTask.Result.Applied -> {
                val item = selected ?: return
                if (item.id != result.recipeId) return
                val data = Intent().apply {
                    item.targetValue?.let { putExtra("targetValue", it) }
                    putStringArrayListExtra("lastActionNames", ArrayList(result.actions))
                }
                setResult(Activity.RESULT_OK, data)
                finish()
            }
            is ThreadTask.Result.Failed -> toast(result.message)
        }
    }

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
                if (lastActions.size >= 3) toast("Можно выбрать не более трёх завершающих действий")
                else {
                    lastActions.add(action.name)
                    updateLastActionsText()
                }
            }
            actionGrid.addView(btn)
        }
        updateLastActionsText()
    }

    private fun updateLastActionsText() {
        lastActionsLabel.text = if (lastActions.isEmpty()) "Последние нажатия: не выбраны"
        else "Последние: " + lastActions.joinToString(" → ") { name ->
            actions.firstOrNull { it.name == name }?.let { action ->
                "${if (action.value > 0) "+" else ""}${action.value}"
            } ?: name
        }
    }

    private fun saveRecipe() {
        val name = material.text.toString().trim()
        val type = instrument.text.toString().trim()
        val input = target.text.toString().trim()
        if (name.isBlank() || type.isBlank()) { toast("Введите материал и тип инструмента"); return }
        val numericTarget = if (input.isBlank()) null else input.toIntOrNull()
        if (input.isNotBlank() && numericTarget == null) { toast("Некорректное целевое значение"); return }
        val source = if (isCustomCheck.isChecked) RecipeSource.CUSTOM else RecipeSource.BUILTIN
        submit(ThreadTask.Operation.Save(name, type, numericTarget, lastActions.toList(), source))
    }

    private fun refresh(selectId: Long? = selected?.id) {
        submit(ThreadTask.Operation.Load(favoritesOnly.isChecked, selectId))
    }

    private fun selectRecipe(recipe: StoredRecipe) {
        selected = recipe
        material.setText(recipe.material)
        instrument.setText(recipe.instrument)
        target.setText(recipe.targetValue?.toString() ?: "")
        isCustomCheck.isChecked = recipe.isCustom
        selectionLabel.text = "Выбран: ${recipe.material} — ${recipe.instrument}${if (recipe.isFavorite) " ★" else ""}"
        submit(ThreadTask.Operation.LoadRules(recipe.id))
    }

    private fun toggleFavorite() {
        val item = selected ?: run { toast("Выберите рецепт"); return }
        submit(ThreadTask.Operation.SetFavorite(item.id, !item.isFavorite))
    }

    private fun deleteRecipe() {
        val item = selected ?: run { toast("Выберите рецепт"); return }
        submit(ThreadTask.Operation.Delete(item.id))
    }

    private fun applyRecipe() {
        val item = selected ?: run { toast("Выберите рецепт"); return }
        submit(ThreadTask.Operation.Apply(item.id))
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        task.shutdown()
        super.onDestroy()
    }
}
