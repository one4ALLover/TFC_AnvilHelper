package com.tfc.anvilhelper

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.ArrayDeque

private data class Action(val name: String, val value: Int, val color: Color)

private val allActions = listOf(
    Action("Light Hit", -3, Color(0xFFEF5350)),
    Action("Medium Hit", -6, Color(0xFFEF5350)),
    Action("Heavy Hit", -9, Color(0xFFEF5350)),
    Action("Draw", -15, Color(0xFFEF5350)),
    Action("Punch", 2, Color(0xFF66BB6A)),
    Action("Bend", 7, Color(0xFF66BB6A)),
    Action("Upset", 13, Color(0xFF66BB6A)),
    Action("Shrink", 16, Color(0xFF66BB6A))
)

private val screenColor = Color(0xFF121212)
private val rowColor = Color(0xFF1E1E1E)
private val mutedColor = Color(0xFFAAAAAA)
private val violetColor = Color(0xFF6750A4)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AnvilScreen()
        }
    }
}

@Composable
private fun AnvilScreen() {
    val context = LocalContext.current
    var targetText by rememberSaveable { mutableStateOf("") }
    var currentText by rememberSaveable { mutableStateOf("0") }
    // Индексы действий хранятся в состоянии Compose, поэтому интерфейс обновляется сам.
    var lastActionIndexes by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var resultIndexes by rememberSaveable { mutableStateOf<List<Int>?>(null) }
    var resultLastCount by rememberSaveable { mutableStateOf(0) }

    val lastActions = lastActionIndexes.map { allActions[it] }
    val result = resultIndexes?.map { allActions[it] }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(screenColor),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "TFC Anvil Helper",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
        }
        item { SectionTitle("1. Целевое значение") }
        item {
            OutlinedTextField(
                value = targetText,
                onValueChange = { targetText = it },
                label = { Text("Итоговое значение (красная стрелка)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                colors = darkFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = currentText,
                onValueChange = { currentText = it },
                label = { Text("Текущая позиция (по умолчанию 0)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                singleLine = true,
                colors = darkFieldColors(),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
        }
        item { SectionTitle("2. Последние обязательные нажатия") }
        item {
            Text(
                "Нажимайте кнопки в том порядке, в котором они должны идти в конце",
                color = mutedColor, fontSize = 13.sp
            )
        }
        // Аналог GridLayout 4x2: две строки Row по четыре кнопки.
        items(2) { rowIndex ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (columnIndex in 0..3) {
                    val actionIndex = rowIndex * 4 + columnIndex
                    val action = allActions[actionIndex]
                    Column(
                        modifier = Modifier.weight(1f).background(rowColor, RoundedCornerShape(3.dp))
                            .clickable {
                                lastActionIndexes = lastActionIndexes + actionIndex
                                resultIndexes = null
                            }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(formatValue(action.value), color = action.color, fontSize = 13.sp)
                        Text(action.name.substringBefore(" "), color = action.color, fontSize = 12.sp)
                    }
                }
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (lastActionIndexes.isNotEmpty()) {
                            lastActionIndexes = lastActionIndexes.dropLast(1)
                            resultIndexes = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = violetColor),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) { Text("Удалить последнее", fontSize = 12.sp) }
                Button(
                    onClick = {
                        lastActionIndexes = emptyList()
                        resultIndexes = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = violetColor),
                    modifier = Modifier.weight(1f)
                ) { Text("Очистить", fontSize = 12.sp) }
            }
        }
        item {
            Text(
                text = if (lastActions.isEmpty()) "Последние нажатия: не выбраны"
                else "Последние: " + lastActions.joinToString(" → ") { formatValue(it.value) },
                color = Color(0xFFCCCCCC),
                modifier = Modifier.fillMaxWidth().background(rowColor).padding(12.dp)
            )
        }
        item {
            Button(
                onClick = {
                    val target = targetText.trim().toIntOrNull()
                    val current = if (currentText.isBlank()) 0 else currentText.trim().toIntOrNull()
                    if (targetText.isBlank()) {
                        Toast.makeText(context, "Введите целевое значение", Toast.LENGTH_SHORT).show()
                    } else if (target == null || current == null) {
                        Toast.makeText(context, "Некорректное число", Toast.LENGTH_SHORT).show()
                    } else {
                        val needed = target - lastActions.sumOf { it.value }
                        val prefix = findShortestPath(current, needed)
                        if (prefix == null) {
                            resultIndexes = null
                            Toast.makeText(context, "Невозможно найти последовательность", Toast.LENGTH_LONG).show()
                        } else {
                            resultIndexes = prefix + lastActionIndexes
                            resultLastCount = lastActionIndexes.size
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFC107), contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text("Вычислить", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        }
        item { SectionTitle("Результат") }
        if (result == null) {
            item {
                Text(
                    "Здесь появится последовательность кнопок",
                    color = Color(0xFF777777), textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().background(rowColor).padding(24.dp)
                )
            }
        } else {
            item {
                Text(
                    "Всего ударов: ${result.size} (минимально)",
                    color = Color(0xFF81C784), fontWeight = FontWeight.Bold
                )
            }
            itemsIndexed(result) { index, action ->
                val isLast = index >= result.size - resultLastCount
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .background(if (isLast) Color(0xFF332E1A) else rowColor)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${index + 1}", color = action.color, fontWeight = FontWeight.Bold,
                        fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.width(45.dp))
                    Text(action.name, color = Color.White, fontSize = 16.sp,
                        modifier = Modifier.weight(1f))
                    Text(formatValue(action.value), color = action.color, fontWeight = FontWeight.Bold,
                        fontSize = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun darkFieldColors() = TextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedContainerColor = screenColor,
    unfocusedContainerColor = screenColor,
    focusedLabelColor = Color(0xFF4CAF50),
    unfocusedLabelColor = mutedColor,
    focusedIndicatorColor = Color(0xFF4CAF50),
    unfocusedIndicatorColor = mutedColor
)

private fun formatValue(value: Int) = if (value > 0) "+$value" else "$value"

// BFS. В отличие от старого варианта, путь хранит индексы действий,
// чтобы результат можно было удобно сохранить в состоянии Compose.
private fun findShortestPath(start: Int, target: Int): List<Int>? {
    if (start == target) return emptyList()

    val queue = ArrayDeque<Pair<Int, List<Int>>>()
    val visited = mutableSetOf<Int>()
    queue.add(start to emptyList())
    visited.add(start)

    while (queue.isNotEmpty()) {
        val (pos, path) = queue.removeFirst()
        for ((index, action) in allActions.withIndex()) {
            val newPos = pos + action.value
            if (newPos < -80 || newPos > 250) continue
            if (newPos in visited) continue

            val newPath = path + index
            if (newPos == target) return newPath

            visited.add(newPos)
            queue.add(newPos to newPath)
        }
    }
    return null
}

@Preview(showBackground = true)
@Composable
private fun AnvilScreenPreview() {
    AnvilScreen()
}
