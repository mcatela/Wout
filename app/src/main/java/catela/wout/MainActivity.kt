package catela.wout

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.Comparator

// Esquema de cores personalizado
val WoutColorScheme = darkColorScheme(
    primary = Color(0xFFFFD700), // Amarelo
    onPrimary = Color.Black, // Texto nos elementos primários
    primaryContainer = Color(0xFF1A1A1A), // Fundo de botões secundários
    onPrimaryContainer = Color.White, // Texto nos botões secundários
    secondary = Color(0xFFFFA500), // Laranja (para o estado de "pressionado" de botões)
    onSecondary = Color.Black,
    surface = Color(0xFF121212), // Fundo principal
    onSurface = Color.White, // Texto sobre o fundo
    background = Color(0xFF121212), // Fundo da app
    onBackground = Color.White,
    error = Color(0xFFCF6679), // Cor de erro
    errorContainer = Color(0xFFB00020),
    onErrorContainer = Color.White
)

val Context.dataStore by preferencesDataStore(name = "exercise_inputs")

class MainActivity : ComponentActivity() {
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // Usar o nosso esquema de cores personalizado
            MaterialTheme(
                colorScheme = WoutColorScheme
            ) {
                val navController = rememberNavController()
                NavHost(navController, startDestination = "muscleGroups") {
                    composable("muscleGroups") {
                        MuscleGroupScreen(navController)
                    }
                    composable(
                        "exercises/{group}",
                        arguments = listOf(navArgument("group") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val group = backStackEntry.arguments?.getString("group") ?: ""
                        ExerciseListScreen(group, navController)
                    }
                    composable(
                        "exerciseDetail/{group}/{exercise}",
                        arguments = listOf(
                            navArgument("group") { type = NavType.StringType },
                            navArgument("exercise") { type = NavType.StringType }
                        )
                    ) { backStackEntry ->
                        val group = backStackEntry.arguments?.getString("group") ?: ""
                        val exercise = backStackEntry.arguments?.getString("exercise") ?: ""
                        ExerciseDetailScreen(group, exercise, applicationContext)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuscleGroupScreen(navController: NavHostController) {
    val groups = listOf("Back", "Chest", "Legs", "Arms", "Core")

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var activeSessionExists by remember { mutableStateOf(false) }
    var activeSessionStartedAt by remember { mutableStateOf<String?>(null) }

    val historyKey = stringPreferencesKey("session_history")
    val sessions = remember { mutableStateListOf<JSONObject>() }

    var showSessionDetail by remember { mutableStateOf(false) }
    var selectedSession by remember { mutableStateOf<JSONObject?>(null) }

    var showMore by remember { mutableStateOf(false) }

    val activeKey = stringPreferencesKey("active_session")

    @RequiresApi(Build.VERSION_CODES.O)
    fun prettyDay(iso: String?): String {
        if (iso.isNullOrEmpty()) return iso ?: ""
        return try {
            val inst = Instant.parse(iso)
            val fmt = DateTimeFormatter.ofPattern("dd MMM", Locale.US)
                .withZone(ZoneId.systemDefault())
            fmt.format(inst)
        } catch (e: Exception) {
            iso
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun durationString(startIso: String?, endIso: String?): String {
        if (startIso.isNullOrEmpty()) return "—"
        return try {
            val start = Instant.parse(startIso)
            val end = if (endIso.isNullOrEmpty() || endIso == "null") Instant.now() else Instant.parse(endIso)
            val d = Duration.between(start, end).abs()
            val minutes = d.toMinutes()
            when {
                minutes > 0 -> "${minutes}m"
                else -> "<1m"
            }
        } catch (e: Exception) {
            "—"
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun loadActiveAndHistory() {
        val prefs = context.dataStore.data.first()
        val jsonActive = prefs[activeKey]
        if (!jsonActive.isNullOrEmpty()) {
            try {
                val obj = JSONObject(jsonActive)
                activeSessionExists = true
                activeSessionStartedAt = obj.optString("started_at", null)
            } catch (e: Exception) {
                activeSessionExists = false
                activeSessionStartedAt = null
            }
        } else {
            activeSessionExists = false
            activeSessionStartedAt = null
        }
        val historyJson = prefs[historyKey]
        sessions.clear()
        if (!historyJson.isNullOrEmpty()) {
            try {
                val arr = JSONArray(historyJson)
                for (i in 0 until arr.length()) {
                    val s = arr.getJSONObject(i)
                    sessions.add(s)
                }
                sessions.sortWith(Comparator { a, b ->
                    val aTime = try { Instant.parse(a.optString("started_at", Instant.EPOCH.toString())) } catch(_:Exception){ Instant.EPOCH }
                    val bTime = try { Instant.parse(b.optString("started_at", Instant.EPOCH.toString())) } catch(_:Exception){ Instant.EPOCH }
                    bTime.compareTo(aTime)
                })
            } catch (e: Exception) {
                // ignore parse errors
            }
        }
    }

    LaunchedEffect(Unit) {
        loadActiveAndHistory()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun startSession() {
        coroutineScope.launch {
            val id = "s-${System.currentTimeMillis()}"
            val startedAt = Instant.now().toString()
            val session = JSONObject().apply {
                put("id", id)
                put("started_at", startedAt)
                put("ended_at", JSONObject.NULL)
                put("exercises", JSONArray())
            }
            context.dataStore.edit { prefs ->
                prefs[activeKey] = session.toString()
            }
            activeSessionExists = true
            activeSessionStartedAt = startedAt
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun endSession() {
        coroutineScope.launch {
            val prefs = context.dataStore.data.first()
            val activeJson = prefs[activeKey]
            if (!activeJson.isNullOrEmpty()) {
                try {
                    val session = JSONObject(activeJson)
                    val exercisesArr = session.optJSONArray("exercises") ?: JSONArray()
                    var totalIntensity = 0
                    for (i in 0 until exercisesArr.length()) {
                        val ex = exercisesArr.getJSONObject(i)
                        totalIntensity += ex.optInt("intensity", 0)
                    }
                    session.put("ended_at", Instant.now().toString())
                    session.put("total_intensity", totalIntensity)

                    val historyJson = prefs[historyKey]
                    val oldArr = if (!historyJson.isNullOrEmpty()) JSONArray(historyJson) else JSONArray()

                    val newArr = JSONArray()
                    newArr.put(session)
                    var idx = 0
                    while (idx < oldArr.length() && newArr.length() < 60) {
                        newArr.put(oldArr.get(idx))
                        idx++
                    }

                    context.dataStore.edit { editPrefs ->
                        editPrefs[historyKey] = newArr.toString()
                        editPrefs.remove(activeKey)
                    }

                    activeSessionExists = false
                    activeSessionStartedAt = null
                    loadActiveAndHistory()
                } catch (e: Exception) {
                    // falha silenciosa
                }
            } else {
                activeSessionExists = false
                activeSessionStartedAt = null
            }
        }
    }

    fun removeSessionById(sessionId: String) {
        coroutineScope.launch {
            val prefs = context.dataStore.data.first()
            val historyJson = prefs[historyKey]
            if (!historyJson.isNullOrEmpty()) {
                try {
                    val arr = JSONArray(historyJson)
                    val newArr = JSONArray()
                    for (i in 0 until arr.length()) {
                        val s = arr.getJSONObject(i)
                        if (!s.optString("id").equals(sessionId)) {
                            newArr.put(s)
                        }
                    }
                    context.dataStore.edit { editPrefs ->
                        editPrefs[historyKey] = newArr.toString()
                    }
                    loadActiveAndHistory()
                } catch (e: Exception) {
                    // ignore
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Muscle Groups") })
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(groups) { group ->
                Text(
                    text = group,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            navController.navigate("exercises/${group}")
                        }
                        .padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 34.sp)
                )
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Botão "Initiate Wout" com cor principal amarela
                    Button(
                        onClick = { startSession() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Initiate Wout", color = MaterialTheme.colorScheme.onPrimary)
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Indicador de sessão ativa (agora verde)
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(if (activeSessionExists) Color(0xFF4CAF50) else Color.Gray) // Verde para a sessão ativa
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    // Botão "End Wout" com cor de erro
                    Button(
                        onClick = { endSession() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text("End Wout", color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }

            val limit = if (showMore) 60 else 5
            items(sessions.take(limit)) { s ->
                val started = s.optString("started_at", "")
                val ended = s.optString("ended_at", null)
                val totalIntensity = s.optInt("total_intensity", 0)
                val day = prettyDay(started)
                val dur = durationString(started, if (ended == "null") null else ended)

                val exercisesArr = s.optJSONArray("exercises") ?: JSONArray()
                val groupsTrained = mutableSetOf<String>()
                for (i in 0 until exercisesArr.length()) {
                    val ex = exercisesArr.getJSONObject(i)
                    groupsTrained.add(ex.optString("group", "—"))
                }
                val groupsString = groupsTrained.filter { it != "—" }.joinToString(" ")

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedSession = s
                            showSessionDetail = true
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(day, modifier = Modifier.weight(1f))
                    Text("$groupsString $dur $totalIntensity", modifier = Modifier.padding(start = 8.dp))
                }
            }

            if (sessions.size > 5) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { showMore = !showMore },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (showMore) "Show less" else "Show more")
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    if (showSessionDetail && selectedSession != null) {
        val sess = selectedSession!!
        var showDeleteConfirm by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                showSessionDetail = false
                selectedSession = null
            },
            title = {
                val started = sess.optString("started_at", null)
                val ended = sess.optString("ended_at", null)
                val day = try { prettyDay(started) } catch(_:Exception){ started ?: "" }
                val dur = try { durationString(started, if (ended == "null") null else ended) } catch(_:Exception){ "—" }
                val titleText = if (!ended.isNullOrEmpty() && ended != "null") {
                    "Sessão — $day (finalizada) • Duração: $dur"
                } else {
                    "Sessão — $day (em curso) • Duração: $dur"
                }
                Text(titleText)
            },
            text = {
                Column {
                    val exercisesArr = sess.optJSONArray("exercises") ?: JSONArray()
                    if (exercisesArr.length() == 0) {
                        Text("Sem exercícios registados nesta sessão.")
                    } else {
                        for (i in 0 until exercisesArr.length()) {
                            val ex = exercisesArr.getJSONObject(i)
                            val name = ex.optString("name", "—")
                            val intensity = ex.optInt("intensity", 0)
                            val maxMass = if (ex.has("max_mass") && !ex.isNull("max_mass")) ex.optDouble("max_mass") else null
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(name)
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Intensity: $intensity")
                                    Text("Max mass: ${maxMass?.toString() ?: "—"}")
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Total Intensity: ${sess.optInt("total_intensity", 0)}", style = MaterialTheme.typography.titleSmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = true
                }) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSessionDetail = false
                    selectedSession = null
                }) {
                    Text("Fechar")
                }
            }
        )

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("Confirmar remoção") },
                text = { Text("Tens a certeza que queres remover esta sessão? Esta ação é irreversível.") },
                confirmButton = {
                    TextButton(onClick = {
                        val sid = sess.optString("id", "")
                        if (sid.isNotEmpty()) {
                            removeSessionById(sid)
                        }
                        showDeleteConfirm = false
                        showSessionDetail = false
                        selectedSession = null
                    }) { Text("Remover") }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar") }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseListScreen(group: String, navController: NavHostController) {
    val exercisesMap = mapOf(
        "Back" to listOf("Pullup", "Pulldown", "Row", "Cableback", "Shoulderback"),
        "Chest" to listOf("Pushup", "Chestpress", "Flyes", "Shoulderpress"),
        "Legs" to listOf("Legpress", "Legcurl", "Legextension", "Hiptrust", "Calfraise"),
        "Arms" to listOf("Pushdown", "Bicepcurl", "Incline Bicepcurl", "Lateral Shoulderraise"),
        "Core" to listOf("Cableabs")
    )

    val initial = exercisesMap[group] ?: listOf("No exercises found")

    val exercises = remember { mutableStateListOf<String>() }

    var showAddDialog by remember { mutableStateOf(false) }
    var newExerciseName by remember { mutableStateOf("") }
    var addDialogError by remember { mutableStateOf<String?>(null) }

    var removeMode by remember { mutableStateOf(false) }

    var showRemoveConfirmDialog by remember { mutableStateOf(false) }
    var exerciseToRemove by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val storageKey = "exercises_$group"
    val prefsKey = stringPreferencesKey(storageKey)

    LaunchedEffect(group) {
        val prefs = context.dataStore.data.first()
        val json = prefs[prefsKey]
        if (!json.isNullOrEmpty()) {
            try {
                val arr = JSONArray(json)
                exercises.clear()
                for (i in 0 until arr.length()) {
                    exercises.add(arr.getString(i))
                }
            } catch (e: Exception) {
                exercises.clear()
                exercises.addAll(initial)
            }
        } else {
            exercises.clear()
            exercises.addAll(initial)
        }
        removeMode = false
    }

    fun persistExercisesList() {
        coroutineScope.launch {
            val jsonArray = JSONArray()
            exercises.forEach { jsonArray.put(it) }
            context.dataStore.edit { prefs ->
                prefs[prefsKey] = jsonArray.toString()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(group) })
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(exercises) { exercise ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Start
                ) {
                    Text(
                        text = exercise,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                navController.navigate("exerciseDetail/${group}/${exercise}")
                            },
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 28.sp)
                    )

                    if (removeMode) {
                        IconButton(onClick = {
                            exerciseToRemove = exercise
                            showRemoveConfirmDialog = true
                        }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Remover exercício",
                                tint = MaterialTheme.colorScheme.error // Cor de erro para o ícone
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
            }

            item {
                Button(
                    onClick = {
                        newExerciseName = ""
                        addDialogError = null
                        showAddDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Adicionar exercício", color = MaterialTheme.colorScheme.onPrimary)
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }

            item {
                Button(
                    onClick = {
                        removeMode = !removeMode
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (removeMode) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (removeMode) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Text(if (removeMode) "Cancelar remover" else "Remover exercício")
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Novo exercício") },
            text = {
                Column {
                    OutlinedTextField(
                        value = newExerciseName,
                        onValueChange = { newExerciseName = it },
                        label = { Text("Nome do exercício") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (addDialogError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(addDialogError!!, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = newExerciseName.trim()
                    if (trimmed.isEmpty()) {
                        addDialogError = "Escreve um nome válido"
                        return@TextButton
                    }
                    if (exercises.any { it.equals(trimmed, ignoreCase = true) }) {
                        addDialogError = "Esse exercício já existe"
                        return@TextButton
                    }
                    exercises.add(trimmed)
                    persistExercisesList()
                    showAddDialog = false
                }) {
                    Text("Adicionar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showRemoveConfirmDialog && exerciseToRemove != null) {
        AlertDialog(
            onDismissRequest = {
                showRemoveConfirmDialog = false
                exerciseToRemove = null
            },
            title = { Text("Remover exercício") },
            text = { Text("Tens a certeza que queres remover \"${exerciseToRemove}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    val toRemove = exerciseToRemove
                    if (toRemove != null) {
                        exercises.removeAll { it.equals(toRemove, ignoreCase = true) }
                        persistExercisesList()
                    }
                    showRemoveConfirmDialog = false
                    exerciseToRemove = null
                }) {
                    Text("Remover")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRemoveConfirmDialog = false
                    exerciseToRemove = null
                }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

data class ExerciseInput(
    val sets: String = "",
    val reps: String = "",
    val mass: String = ""
)

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDetailScreen(group: String, exercise: String, context: Context) {
    val key = "$group-$exercise"
    val dataStore = context.dataStore
    val coroutineScope = rememberCoroutineScope()

    val inputList = remember {
        mutableStateListOf<ExerciseInput>()
    }

    LaunchedEffect(Unit) {
        val prefs = dataStore.data.first()
        val jsonString = prefs[stringPreferencesKey(key)]
        if (!jsonString.isNullOrEmpty()) {
            val jsonArray = JSONArray(jsonString)
            inputList.clear()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                inputList.add(
                    ExerciseInput(
                        sets = obj.optString("sets", ""),
                        reps = obj.optString("reps", ""),
                        mass = obj.optString("mass", "")
                    )
                )
            }
        } else {
            inputList.add(ExerciseInput())
        }
    }

    val contextForCount = context
    fun countWoutAndSave() {
        coroutineScope.launch {
            val activeKey = stringPreferencesKey("active_session")
            val prefs = contextForCount.dataStore.data.first()
            val activeJson = prefs[activeKey]
            if (activeJson.isNullOrEmpty()) {
                return@launch
            }
            try {
                val session = JSONObject(activeJson)
                val arr = session.optJSONArray("exercises") ?: JSONArray()

                var intensitySum = 0
                var maxMass: Double? = null
                inputList.forEach { input ->
                    val sets = input.sets.toIntOrNull() ?: 0
                    val reps = input.reps.toIntOrNull() ?: 0
                    intensitySum += sets * reps
                    val massStr = input.mass.trim().replace(',', '.')
                    val massVal = massStr.toDoubleOrNull()
                    if (massVal != null) {
                        if (maxMass == null || massVal > maxMass) maxMass = massVal
                    }
                }

                var replaced = false
                val newEx = JSONObject().apply {
                    put("name", exercise)
                    put("group", group)
                    put("intensity", intensitySum)
                    if (maxMass != null) put("max_mass", maxMass) else put("max_mass", JSONObject.NULL)
                    put("counted_at", Instant.now().toString())
                }

                val newArr = JSONArray()
                for (i in 0 until arr.length()) {
                    val ex = arr.getJSONObject(i)
                    if (ex.optString("name", "").equals(exercise, ignoreCase = true)) {
                        newArr.put(newEx)
                        replaced = true
                    } else {
                        newArr.put(ex)
                    }
                }
                if (!replaced) {
                    newArr.put(newEx)
                }

                session.put("exercises", newArr)
                contextForCount.dataStore.edit { editPrefs ->
                    editPrefs[activeKey] = session.toString()
                }
            } catch (e: Exception) {
                // falha silenciosa
            }
        }
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // O botão 'Count Wout' agora começa mais desvanecido e torna-se mais amarelo quando pressionado
    val countWoutButtonColor by animateColorAsState(
        targetValue = if (isPressed) MaterialTheme.colorScheme.primary else Color(0x80FFD700), // Faded yellow
        label = "countWoutButtonColorAnimation"
    )

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("$exercise - $group") })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            inputList.forEachIndexed { index, input ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = input.sets,
                        onValueChange = {
                            if (it.all { c -> c.isDigit() }) {
                                inputList[index] = input.copy(sets = it)
                            }
                        },
                        label = { Text("Sets") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = input.reps,
                        onValueChange = {
                            if (it.all { c -> c.isDigit() }) {
                                inputList[index] = input.copy(reps = it)
                            }
                        },
                        label = { Text("Reps") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = input.mass,
                        onValueChange = {
                            if (it.matches(Regex("^\\d*\\.?\\d*\$"))) {
                                inputList[index] = input.copy(mass = it)
                            }
                        },
                        label = { Text("Mass (kg)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Botão "Adicionar" agora é amarelo
                Button(
                    onClick = {
                        inputList.add(ExerciseInput())
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Adicionar", color = MaterialTheme.colorScheme.onPrimary)
                }

                // Botão "Remover" agora é vermelho
                Button(
                    onClick = {
                        if (inputList.size > 1) inputList.removeLast()
                    },
                    modifier = Modifier.weight(1f),
                    enabled = inputList.size > 1,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text("Remover")
                }
            }
            // Botão "Guardar" agora é amarelo
            Button(
                onClick = {
                    coroutineScope.launch {
                        val jsonArray = JSONArray()
                        inputList.forEach {
                            val obj = JSONObject()
                            obj.put("sets", it.sets)
                            obj.put("reps", it.reps)
                            obj.put("mass", it.mass)
                            jsonArray.put(obj)
                        }
                        dataStore.edit { prefs ->
                            prefs[stringPreferencesKey(key)] = jsonArray.toString()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Guardar", color = MaterialTheme.colorScheme.onPrimary)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    countWoutAndSave()
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = countWoutButtonColor),
                interactionSource = interactionSource
            ) {
                Text("Count Wout", color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}
