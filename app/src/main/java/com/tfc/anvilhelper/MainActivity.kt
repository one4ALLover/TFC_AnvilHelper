package com.tfc.anvilhelper

import android.content.Intent
import android.app.Activity
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.ArrayDeque

class MainActivity : AppCompatActivity() {

    private data class Action(val name: String, val value: Int, val color: Int)

    private val allActions by lazy { arrayOf(
        Action("Light Hit", -3, getColor(R.color.action_negative)),
        Action("Medium Hit", -6, getColor(R.color.action_negative)),
        Action("Heavy Hit", -9, getColor(R.color.action_negative)),
        Action("Draw", -15, getColor(R.color.action_negative)),
        Action("Punch", 2, getColor(R.color.action_positive)),
        Action("Bend", 7, getColor(R.color.action_positive)),
        Action("Upset", 13, getColor(R.color.action_positive)),
        Action("Shrink", 16, getColor(R.color.action_positive))
    ) }

    private lateinit var etTarget: EditText
    private lateinit var etCurrent: EditText
    private lateinit var tvLastActions: TextView
    private lateinit var tvResultInfo: TextView
    private lateinit var tvPlaceholder: TextView
    private lateinit var llResult: LinearLayout
    private lateinit var gridActions: GridLayout

    private val lastActions = mutableListOf<Action>()

    private val recipePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data ?: return@registerForActivityResult
            if (data.hasExtra("targetValue")) {
                etTarget.setText(data.getIntExtra("targetValue", 0).toString())
            }
            val actions = data.getStringArrayListExtra("lastActionNames").orEmpty()
            lastActions.clear()
            actions.forEach { name -> allActions.firstOrNull { it.name == name }?.let(lastActions::add) }
            updateLastActionsText()
            clearResult()
        }
    }



    override fun onCreate(savedInstanceState: Bundle?) {
        ThemePreferences.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        ThemePreferences.bindToggle(this, findViewById(R.id.btnToggleTheme))


        findViewById<Button>(R.id.btnRecipes).setOnClickListener {
            recipePicker.launch(Intent(this, RecipesActivity::class.java))
        }

        etTarget = findViewById(R.id.etTarget)
        etCurrent = findViewById(R.id.etCurrent)
        tvLastActions = findViewById(R.id.tvLastActions)
        tvResultInfo = findViewById(R.id.tvResultInfo)
        tvPlaceholder = findViewById(R.id.tvPlaceholder)
        llResult = findViewById(R.id.llResult)
        gridActions = findViewById(R.id.gridActions)
        savedInstanceState?.getStringArrayList("chosenLastActions")?.forEach { name ->
            allActions.firstOrNull { it.name == name }?.let(lastActions::add)
        }
        updateLastActionsText()

        for (action in allActions) {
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
                lastActions.add(action)
                updateLastActionsText()
                clearResult()
            }
            gridActions.addView(btn)
        }

        findViewById<View>(R.id.btnRemoveLast).setOnClickListener {
            if (lastActions.isNotEmpty()) {
                lastActions.removeAt(lastActions.lastIndex)
                updateLastActionsText()
                clearResult()
            }
        }

        findViewById<View>(R.id.btnClearLast).setOnClickListener {
            lastActions.clear()
            updateLastActionsText()
            clearResult()
        }

        findViewById<View>(R.id.btnCalculate).setOnClickListener { calculate() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putStringArrayList("chosenLastActions", ArrayList(lastActions.map { it.name }))
        super.onSaveInstanceState(outState)
    }

    private fun updateLastActionsText() {
        tvLastActions.text = if (lastActions.isEmpty()) {
            "Последние нажатия: не выбраны"
        } else {
            "Последние: " + lastActions.joinToString(" → ") {
                "${if (it.value > 0) "+" else ""}${it.value}"
            }
        }
    }

    private fun clearResult() {
        llResult.removeAllViews()
        tvResultInfo.visibility = View.GONE
        tvPlaceholder.visibility = View.VISIBLE
    }

    private fun calculate() {
        val targetStr = etTarget.text.toString().trim()
        val currentStr = etCurrent.text.toString().trim()

        if (targetStr.isEmpty()) {
            Toast.makeText(this, "Введите целевое значение", Toast.LENGTH_SHORT).show()
            return
        }

        val target: Int
        val current: Int
        try {
            target = targetStr.toInt()
            current = if (currentStr.isNotEmpty()) currentStr.toInt() else 0
        } catch (e: NumberFormatException) {
            Toast.makeText(this, "Некорректное число", Toast.LENGTH_SHORT).show()
            return
        }

        val suffixSum = lastActions.sumOf { it.value }
        val needed = target - suffixSum
        val prefix = findShortestPath(current, needed)

        if (prefix == null) {
            Toast.makeText(this, "Невозможно найти последовательность", Toast.LENGTH_LONG).show()
            clearResult()
            return
        }

        val full = prefix + lastActions
        showResult(full, lastActions.size)
    }

    private fun findShortestPath(start: Int, target: Int): List<Action>? {
        if (start == target) return emptyList()

        val queue = ArrayDeque<Pair<Int, List<Action>>>()
        val visited = mutableSetOf<Int>()
        queue.add(start to emptyList())
        visited.add(start)

        while (queue.isNotEmpty()) {
            val (pos, path) = queue.removeFirst()
            for (action in allActions) {
                val newPos = pos + action.value
                if (newPos < -80 || newPos > 250) continue
                if (newPos in visited) continue

                val newPath = path + action
                if (newPos == target) return newPath

                visited.add(newPos)
                queue.add(newPos to newPath)
            }
        }
        return null
    }

    private fun showResult(sequence: List<Action>, lastCount: Int) {
        llResult.removeAllViews()
        tvPlaceholder.visibility = View.GONE
        tvResultInfo.visibility = View.VISIBLE
        tvResultInfo.text = "Всего ударов: ${sequence.size} (минимально)"

        for ((index, action) in sequence.withIndex()) {
            val isLast = index >= sequence.size - lastCount
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(12, 14, 12, 14)
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(if (isLast) getColor(R.color.selected_row_bg) else getColor(R.color.action_bg))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, 6) }
            }

            val tvNum = TextView(this).apply {
                text = (index + 1).toString()
                setTextColor(action.color)
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                width = 70
                gravity = Gravity.CENTER
            }

            val tvName = TextView(this).apply {
                text = action.name
                setTextColor(getColor(R.color.text_primary))
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            }

            val tvValue = TextView(this).apply {
                text = "${if (action.value > 0) "+" else ""}${action.value}"
                setTextColor(action.color)
                textSize = 18f
                setTypeface(null, Typeface.BOLD)
            }

            row.addView(tvNum)
            row.addView(tvName)
            row.addView(tvValue)
            llResult.addView(row)
        }
    }
}
