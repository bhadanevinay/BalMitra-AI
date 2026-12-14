package `in`.balmitra.ai.ui

import android.app.Activity
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import `in`.balmitra.ai.*
import `in`.balmitra.ai.R
import `in`.balmitra.ai.core.*
import `in`.balmitra.ai.data.*
import `in`.balmitra.ai.media.*
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date

@Composable
fun BalMitraRoot(vm: AppViewModel, state: AppState, activity: Activity) {
    if (!state.ready) {
        Box(Modifier.fillMaxSize().background(Background), contentAlignment = Alignment.Center) {
            Art("owl", Modifier.size(180.dp))
        }
        return
    }
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val topRoutes = listOf("home", "learning", "progress", "profile")
    val start = remember {
        when {
            state.signedIn && state.profile != null -> if (state.tutorial) "home" else "tutorial"
            state.signedIn -> "setup"
            else -> "language"
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val errorText = state.error?.let { resourceError(it) }
    LaunchedEffect(errorText) {
        if (errorText != null) {
            snackbar.showSnackbar(errorText)
            vm.clearError()
        }
    }
    fun goMain(dest: String) {
        nav.navigate(dest) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    Scaffold(
        containerColor = Background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (route in topRoutes) {
                Surface(
                    Modifier.padding(horizontal = 18.dp, vertical = 10.dp).navigationBarsPadding(),
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 10.dp,
                    color = Color.White,
                ) {
                    Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        val items = listOf(
                            Triple("home", R.string.home, Icons.Rounded.Home),
                            Triple("learning", R.string.learning, Icons.AutoMirrored.Rounded.MenuBook),
                            Triple("progress", R.string.progress, Icons.Rounded.BarChart),
                            Triple("profile", R.string.profile, Icons.Rounded.PersonOutline),
                        )
                        items.forEach { (dest, label, icon) ->
                            val selected = route == dest
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(if (selected) Lavender else Color.Transparent)
                                    .selectable(selected, role = Role.Tab, onClick = { goMain(dest) })
                                    .padding(vertical = 10.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(icon, null, tint = if (selected) DeepPurple else Muted)
                                Text(
                                    stringResource(label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) DeepPurple else Muted,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            NavHost(
                nav,
                start,
                Modifier.widthIn(max = 760.dp).fillMaxSize(),
                enterTransition = { fadeIn(tween(220)) },
                exitTransition = { fadeOut(tween(180)) },
            ) {
                composable("language") {
                    LanguageScreen(state.language, vm::language) { nav.navigate("login") }
                }
                composable("login") {
                    LoginScreen(activity, { nav.popBackStack() }, vm) { target ->
                        nav.navigate(target) { popUpTo("language") { inclusive = true } }
                    }
                }
                composable("setup") {
                    ProfileSetup(state, false, { nav.popBackStack() }) { nick, s, l, a ->
                        vm.addProfile(nick, s, l, a) {
                            nav.navigate(if (state.tutorial) "home" else "tutorial") {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    }
                }
                composable("add") {
                    ProfileSetup(state, false, { nav.popBackStack() }) { nick, s, l, a ->
                        vm.addProfile(nick, s, l, a) { nav.popBackStack() }
                    }
                }
                composable("edit") {
                    ProfileSetup(state, true, { nav.popBackStack() }) { nick, s, l, a ->
                        vm.updateProfile(nick, s, l, a) { nav.popBackStack() }
                    }
                }
                composable("tutorial") {
                    TutorialScreen {
                        vm.finishTutorial()
                        nav.navigate("home") {
                            popUpTo("tutorial") { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
                composable("home") {
                    HomeScreen(
                        state,
                        { nav.navigate(it) },
                        { topic ->
                            val encoded = URLEncoder.encode(topic, "UTF-8")
                            nav.navigate("text?prefill=$encoded")
                        },
                        { topic -> vm.generate(topic) { id -> nav.navigate("lesson/$id") } },
                    )
                }
                composable(
                    "text?prefill={prefill}",
                    arguments = listOf(navArgument("prefill") { type = NavType.StringType; defaultValue = "" }),
                ) { e ->
                    val prefill = e.arguments?.getString("prefill").orEmpty()
                    TextInputScreen(state, vm, prefill, { nav.popBackStack() }) { text ->
                        vm.generate(text) { id -> nav.navigate("lesson/$id") { popUpTo("text?prefill={prefill}") { inclusive = true } } }
                    }
                }
                composable("voice") {
                    VoiceScreen(state, { nav.popBackStack() }) { transcript ->
                        vm.generate(transcript, "voice") { id -> nav.navigate("lesson/$id") { popUpTo("voice") { inclusive = true } } }
                    }
                }
                composable("camera") {
                    CameraScreen(state, { nav.popBackStack() }) { ocrText ->
                        vm.generate(ocrText, "image") { id -> nav.navigate("lesson/$id") { popUpTo("camera") { inclusive = true } } }
                    }
                }
                composable("lesson/{id}") { e ->
                    LessonScreen(
                        e.arguments?.getString("id").orEmpty(),
                        state,
                        vm,
                        { nav.popBackStack() },
                        { id -> nav.navigate("quiz/$id") },
                        { text, action ->
                            vm.generate(text, action = action) { id ->
                                nav.navigate("lesson/$id") { popUpTo("lesson/{id}") { inclusive = true } }
                            }
                        },
                    )
                }
                composable("quiz/{id}") { e -> QuizScreen(e.arguments?.getString("id").orEmpty(), vm) { nav.popBackStack() } }
                composable("learning") { HistoryScreen(state, vm) { id -> nav.navigate("lesson/$id") } }
                composable("progress") { ProgressScreen(state, vm.repo) }
                composable("profile") { ProfileScreen(state, vm) { nav.navigate(it) } }
                composable("settings") {
                    AccountSettingsScreen(state, vm, { nav.navigate(it) }, { nav.popBackStack() }) {
                        val dest = if (vm.state.value.signedIn && vm.state.value.profiles.isNotEmpty()) "home" else "language"
                        nav.navigate(dest) { popUpTo(0) }
                    }
                }
            }
            if (state.busy) {
                Surface(Modifier.fillMaxSize(), color = Background.copy(alpha = .98f)) {
                    Column(
                        Modifier.fillMaxSize().padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Art("bulb", Modifier.size(180.dp))
                        Text(stringResource(R.string.processing), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(24.dp))
                        CircularProgressIndicator(color = Purple)
                        Spacer(Modifier.height(20.dp))
                        Text(
                            stringResource(
                                when (state.stage) {
                                    "loading_content" -> R.string.loading_content
                                    "saving" -> R.string.saving
                                    else -> R.string.validating
                                },
                            ),
                            color = Muted,
                        )
                        TextButton(vm::cancel) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }
    }
}

@Composable
fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
fun LanguageSelector(selected: String, onSelect: (String) -> Unit) {
    listOf("en", "hi", "mr").forEach { language ->
        Surface(
            Modifier
                .fillMaxWidth()
                .selectable(selected == language, role = Role.RadioButton, onClick = { onSelect(language) }),
            shape = RoundedCornerShape(20.dp),
            color = if (selected == language) Lavender else Color.White,
            border = BorderStroke(if (selected == language) 2.dp else 1.dp, if (selected == language) Purple else Color(0xFFE5DEEE)),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected == language, null)
                Spacer(Modifier.width(12.dp))
                Text(languageName(language), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
fun LanguageScreen(selected: String, onSelect: (String) -> Unit, onContinue: () -> Unit) {
    PageColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art("owl", Modifier.size(48.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
        }
        Art("owl", Modifier.size(225.dp).align(Alignment.CenterHorizontally))
        Text(stringResource(R.string.welcome), style = MaterialTheme.typography.headlineLarge)
        Text(stringResource(R.string.choose_language), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.language_help), color = Muted)
        LanguageSelector(selected, onSelect)
        PrimaryButton(stringResource(R.string.continue_action), onContinue)
    }
}

@Composable
fun LoginScreen(activity: Activity, back: () -> Unit, vm: AppViewModel, onSignedInRoute: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val auth = (activity.application as BalMitraApp).parentAuth
    var signingIn by remember { mutableStateOf(false) }
    PageColumn {
        PageTitle(stringResource(R.string.account_welcome), stringResource(R.string.account_intro), back)
        Art("elephant", Modifier.size(220.dp).align(Alignment.CenterHorizontally))
        PrimaryButton(
            stringResource(R.string.google_signin),
            {
                if (signingIn) return@PrimaryButton
                signingIn = true
                scope.launch {
                    try {
                        auth.signIn(activity)
                        vm.onSignedIn(onSignedInRoute)
                    } catch (e: Exception) {
                        vm.error(if (e is LocalFailure) e.key else "auth_missing")
                    } finally {
                        signingIn = false
                    }
                }
            },
            enabled = auth.configured && !signingIn,
            icon = Icons.Rounded.Lock,
        )
        if (!auth.configured) {
            Text(stringResource(R.string.auth_missing), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(R.string.privacy_note), color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ProfileSetup(state: AppState, edit: Boolean, back: () -> Unit, save: (String, Int, String, String) -> Unit) {
    var nickname by rememberSaveable { mutableStateOf(if (edit) state.profile?.nickname.orEmpty() else "") }
    var standard by rememberSaveable { mutableIntStateOf(if (edit) state.profile?.standard ?: 5 else 5) }
    var language by rememberSaveable { mutableStateOf(if (edit) state.profile?.language ?: state.language else state.language) }
    var avatar by rememberSaveable { mutableStateOf(if (edit) state.profile?.avatar ?: "owl" else "owl") }
    PageColumn {
        PageTitle(stringResource(R.string.setup_title), stringResource(R.string.setup_help), if (state.profiles.isNotEmpty() || edit) back else null)
        Art(avatar, Modifier.size(130.dp).align(Alignment.CenterHorizontally))
        OutlinedTextField(
            nickname,
            { if (it.length <= 24) nickname = it },
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.nickname_label)) },
            placeholder = { Text(stringResource(R.string.nickname_hint)) },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
        )
        Text(stringResource(R.string.avatar), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("owl", "fox", "elephant", "astronaut").forEach { a ->
                val label = stringResource(
                    when (a) {
                        "fox" -> R.string.fox
                        "elephant" -> R.string.elephant
                        "astronaut" -> R.string.astronaut
                        else -> R.string.owl
                    },
                )
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (a == avatar) Lavender else Color.White)
                        .selectable(a == avatar, role = Role.RadioButton, onClick = { avatar = a })
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Art(a, Modifier.fillMaxSize().padding(4.dp))
                }
            }
        }
        Text(stringResource(R.string.standard), style = MaterialTheme.typography.titleMedium)
        listOf(1..5, 6..10).forEach { range ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                range.forEach { n ->
                    val label = stringResource(R.string.standard_value, n)
                    FilledTonalButton(
                        onClick = { standard = n },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).semantics { contentDescription = label },
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (standard == n) Purple else Color.White,
                            contentColor = if (standard == n) Color.White else Ink,
                        ),
                    ) {
                        Text(n.toString())
                    }
                }
            }
        }
        Text(stringResource(R.string.medium), style = MaterialTheme.typography.titleMedium)
        LanguageSelector(language) { language = it }
        PrimaryButton(
            stringResource(if (edit) R.string.save else R.string.lets_begin),
            { save(nickname.trim(), standard, language, avatar) },
            enabled = nickname.trim().isNotEmpty(),
        )
    }
}

@Composable
fun TutorialScreen(done: () -> Unit) {
    PageColumn {
        PageTitle(stringResource(R.string.tutorial_title))
        listOf(
            Triple("bulb", R.string.tutorial_one, R.string.tutorial_one_body),
            Triple("camera", R.string.tutorial_two, R.string.tutorial_two_body),
            Triple("owl", R.string.tutorial_three, R.string.tutorial_three_body),
        ).forEachIndexed { i, (art, title, body) ->
            SoftCard(color = listOf(Butter, Sky, Lavender)[i]) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(art, Modifier.size(92.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.step, i + 1), style = MaterialTheme.typography.labelMedium, color = DeepPurple)
                        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        PrimaryButton(stringResource(R.string.start_learning), done)
        TextButton(done, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.skip)) }
    }
}

@Composable
fun HomeScreen(
    state: AppState,
    navigate: (String) -> Unit,
    openTopicPrompt: (String) -> Unit,
    quickGenerate: (String) -> Unit,
) {
    val p = state.profile ?: return
    val repo = (LocalContext.current.applicationContext as BalMitraApp).repository
    PageColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(58.dp).clip(CircleShape).background(Color.White)) { Art(p.avatar, Modifier.fillMaxSize()) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.greeting, p.nickname), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.standard_value, p.standard) + " · " + languageName(p.language), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            IconButton({ navigate("profile") }, Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)) {
                Icon(Icons.Rounded.PersonOutline, stringResource(R.string.profile))
            }
        }
        Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineLarge, lineHeight = 37.sp)
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF9A7BF0), Color(0xFF7450CE))))
                .heightIn(min = 178.dp),
        ) {
            Row(Modifier.padding(start = 20.dp, top = 22.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1.1f)) {
                    Text(stringResource(R.string.banner_eyebrow), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.banner_title), color = Color.White, style = MaterialTheme.typography.titleLarge, lineHeight = 28.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.banner_subtitle), color = Color.White, style = MaterialTheme.typography.bodySmall)
                }
                Art(p.avatar, Modifier.weight(1f).size(if (p.standard <= 4) 172.dp else 152.dp))
            }
        }
        SoftCard(onClick = { navigate("camera") }, color = Color.White) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art("camera", Modifier.size(92.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.capture), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.capture_help), color = Muted, style = MaterialTheme.typography.bodyMedium)
                }
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = DeepPurple)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SoftCard(Modifier.weight(1f), Sky, { navigate("voice") }) {
                Art("microphone", Modifier.size(76.dp))
                Text(stringResource(R.string.voice), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.voice_help), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            SoftCard(Modifier.weight(1f), Peach, { navigate("text?prefill=") }) {
                Art("bulb", Modifier.size(76.dp))
                Text(stringResource(R.string.type_topic), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.type_help), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
        SectionTitle(stringResource(R.string.explore_subjects))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple("science", "flask", Mint) to stringResource(R.string.water_cycle),
                Triple("math", "blocks", Butter) to stringResource(R.string.fractions),
                Triple("reading", "book", Lavender) to stringResource(R.string.sample_title),
            ).forEach { (meta, topic) ->
                val (s, a, c) = meta
                SoftCard(Modifier.weight(1f), c, { openTopicPrompt(topic) }) {
                    Art(a, Modifier.fillMaxWidth().aspectRatio(1f))
                    Text(subjectName(s), Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                }
            }
        }
        SectionTitle(stringResource(R.string.recent), stringResource(R.string.see_all)) { navigate("learning") }
        if (state.myLessons.isEmpty()) {
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Art("book", Modifier.size(76.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.empty_history), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.empty_history_body), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }
        } else {
            state.myLessons.take(2).forEach { l -> LessonRow(l, repo) { navigate("lesson/${l.id}") } }
        }
        SectionTitle(stringResource(R.string.topic_suggestions))
        listOf(
            "water" to stringResource(R.string.water_cycle),
            "blocks" to stringResource(R.string.fractions),
            "planet" to stringResource(R.string.solar_system),
            "leaf" to stringResource(R.string.plants),
        ).forEach { (art, topic) ->
            SoftCard(onClick = { quickGenerate(topic) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(art, Modifier.size(60.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(topic, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = DeepPurple)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
fun LessonRow(lesson: LessonEntity, repo: Repository, open: () -> Unit) {
    val c = remember(lesson.content) { repo.content(lesson) }
    SoftCard(onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art(topicArt(lesson.key), Modifier.size(68.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.topic, style = MaterialTheme.typography.titleMedium)
                Text(subjectName(c.subject) + " · " + stringResource(R.string.standard_value, c.standard), color = Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(if (lesson.score != null) R.string.completed else R.string.not_completed),
                    color = if (lesson.score != null) Green else DeepPurple,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Icon(
                if (lesson.score != null) Icons.Rounded.CheckCircle else Icons.Rounded.PlayCircle,
                null,
                tint = if (lesson.score != null) Green else Purple,
            )
        }
    }
}

@Composable
fun TextInputScreen(state: AppState, vm: AppViewModel, prefill: String, back: () -> Unit, submit: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(prefill) }
    PageColumn {
        PageTitle(stringResource(R.string.topic_title), stringResource(R.string.topic_instruction), back)
        Art("bulb", Modifier.size(130.dp).align(Alignment.CenterHorizontally))
        OutlinedTextField(
            text,
            { if (it.length <= 500) text = it },
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.type_topic)) },
            placeholder = { Text(stringResource(R.string.topic_hint)) },
            minLines = 4,
            maxLines = 10,
            shape = RoundedCornerShape(20.dp),
            supportingText = { Text(stringResource(R.string.characters, text.length)) },
        )
        Text(stringResource(R.string.input_kept), color = Muted, style = MaterialTheme.typography.bodySmall)
        PrimaryButton(stringResource(R.string.open_lesson), { submit(text) }, enabled = text.isNotBlank())
        Text(stringResource(R.string.topic_suggestions), color = Muted)
        val lang = state.profile?.language ?: state.language
        vm.repo.catalog.forEach { item ->
            val topic = item.translations.getValue(lang).topic
            SoftCard(onClick = { text = topic }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(topicArt(item.key), Modifier.size(56.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(topic, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = DeepPurple)
                }
            }
        }
    }
}

@Composable
fun LessonScreen(id: String, state: AppState, vm: AppViewModel, back: () -> Unit, quiz: (String) -> Unit, follow: (String, String) -> Unit) {
    var fallbackLesson by remember(id) { mutableStateOf<LessonEntity?>(null) }
    var checkedDb by remember(id) { mutableStateOf(false) }
    val lesson = state.myLessons.firstOrNull { it.id == id }
        ?: state.lessons.firstOrNull { it.id == id && it.expiresAt > System.currentTimeMillis() }
        ?: fallbackLesson
    if (lesson == null) {
        LaunchedEffect(id) {
            fallbackLesson = vm.repo.dao.lesson(id)?.takeIf { it.expiresAt > System.currentTimeMillis() }
            checkedDb = true
        }
        PageColumn {
            if (!checkedDb) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Purple)
                }
            } else {
                PageTitle(stringResource(R.string.lesson_expired), back = back)
            }
        }
        return
    }
    val c = remember(lesson.content) { vm.repo.content(lesson) }
    val context = LocalContext.current
    val narration = remember(id) { HybridNarration(context) }
    val voice by narration.state.collectAsState()
    var install by remember { mutableStateOf(false) }
    var loadingAudio by remember { mutableStateOf(false) }

    LaunchedEffect(id) { narration.configure(c.speechText, c.language) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(narration) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) narration.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            narration.close()
        }
    }
    PageColumn {
        IconButton(back, Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
        }
        SoftCard(color = when (c.subject) { "math" -> Butter; "reading" -> Lavender; else -> Mint }) {
            Art(
                topicArt(lesson.key),
                Modifier.size(if (c.standard <= 4) 210.dp else if (c.standard <= 7) 170.dp else 112.dp).align(Alignment.CenterHorizontally),
            )
            Pill(subjectName(c.subject), Color.White)
            Spacer(Modifier.height(10.dp))
            Text(c.topic, style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.standard_value, c.standard) + " · " + languageName(c.language), color = Muted)
        }
        Text(stringResource(R.string.minutes), style = MaterialTheme.typography.bodySmall, color = Muted)
        SoftCard {
            Text(stringResource(R.string.listen), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (voice.source == "remote") R.string.remote_voice else R.string.native_voice),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton({ narration.move(-1) }, enabled = voice.available || voice.source == "remote") {
                    Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous_sentence))
                }
                FilledIconButton(
                    {
                        if (voice.playing) {
                            narration.pause()
                        } else if (narration.hasRemoteReady()) {
                            narration.resumeRemote()
                        } else if (!loadingAudio) {
                            loadingAudio = true
                            vm.requestNarration(id) { url ->
                                loadingAudio = false
                                if (url != null) {
                                    narration.playRemote(url, c.speechText, c.language)
                                } else {
                                    narration.play(c.speechText, c.language)
                                }
                            }
                        }
                    },
                    Modifier.size(56.dp),
                    enabled = !loadingAudio,
                ) {
                    if (loadingAudio) {
                        CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            if (voice.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (voice.playing) R.string.pause else R.string.play),
                        )
                    }
                }
                IconButton({ narration.move(1) }, enabled = voice.available || voice.source == "remote") {
                    Icon(Icons.Rounded.SkipNext, stringResource(R.string.next_sentence))
                }
                TextButton({ narration.speed() }, enabled = voice.available || voice.source == "remote") {
                    Text(stringResource(R.string.speed, voice.speed.toString()))
                }
            }
            if (!voice.available && voice.source != "remote") {
                Text(stringResource(R.string.no_voice), color = Muted, style = MaterialTheme.typography.bodySmall)
                TextButton({ install = true }) { Text(stringResource(R.string.install_voice)) }
            } else {
                TextButton({ narration.replay() }) {
                    Icon(Icons.Rounded.Replay, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.replay))
                }
            }
        }
        c.sections.forEach { s ->
            SoftCard {
                Text(s.heading, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                Text(s.body, style = MaterialTheme.typography.bodyLarge)
            }
        }
        SoftCard(color = Butter.copy(alpha = .6f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art("bulb", Modifier.size(48.dp))
                Text(stringResource(R.string.example), style = MaterialTheme.typography.titleLarge)
            }
            Text(c.example, style = MaterialTheme.typography.bodyLarge)
        }
        SoftCard {
            Text(stringResource(R.string.recap), style = MaterialTheme.typography.titleLarge)
            c.recap.forEach { point ->
                Row(Modifier.padding(top = 12.dp)) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Green, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(point, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        PrimaryButton(stringResource(R.string.quiz_start), { narration.pause(); quiz(id) }, icon = Icons.AutoMirrored.Rounded.ArrowForward)
        Text(stringResource(R.string.followup_prompt), color = Muted, style = MaterialTheme.typography.bodySmall)
        listOf("simpler" to R.string.simpler, "example" to R.string.another_example, "story" to R.string.story_mode).forEach { (action, label) ->
            OutlinedButton(
                { narration.pause(); follow(c.topic, action) },
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(label))
            }
        }
        Text(
            stringResource(R.string.expires_on, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(lesson.expiresAt))),
            color = Muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (install) {
        AlertDialog(
            onDismissRequest = { install = false },
            title = { Text(stringResource(R.string.install_voice)) },
            text = { Text(stringResource(R.string.install_voice_info)) },
            confirmButton = {
                TextButton({
                    install = false
                    try {
                        context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {
                    }
                }) {
                    Text(stringResource(R.string.continue_action))
                }
            },
            dismissButton = { TextButton({ install = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun QuizScreen(id: String, vm: AppViewModel, back: () -> Unit) {
    val state by vm.state.collectAsState()
    val lesson = state.myLessons.firstOrNull { it.id == id }
    if (lesson == null) {
        PageColumn { PageTitle(stringResource(R.string.lesson_expired), back = back) }
        return
    }
    val c = remember(lesson.content) { vm.repo.content(lesson) }
    var index by rememberSaveable(id) { mutableIntStateOf(0) }
    var selected by rememberSaveable(id) { mutableStateOf("") }
    var checked by rememberSaveable(id) { mutableStateOf(false) }
    var finished by rememberSaveable(id) { mutableStateOf(false) }
    var result by rememberSaveable(id) { mutableIntStateOf(0) }
    var a1 by rememberSaveable(id) { mutableStateOf("") }
    var a2 by rememberSaveable(id) { mutableStateOf("") }
    var a3 by rememberSaveable(id) { mutableStateOf("") }
    if (finished) {
        PageColumn {
            Art(if (result >= 2) "owl" else "fox", Modifier.size(210.dp).align(Alignment.CenterHorizontally))
            Text(stringResource(R.string.quiz_complete), style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.score, result), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.quiz_encouragement), color = Muted)
            PrimaryButton(stringResource(R.string.back_lesson), back)
            OutlinedButton(
                { index = 0; selected = ""; checked = false; finished = false; a1 = ""; a2 = ""; a3 = "" },
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.retry_local))
            }
        }
        return
    }
    val q = c.quiz[index]
    PageColumn {
        PageTitle(stringResource(R.string.quiz_title), back = back)
        LinearProgressIndicator(
            progress = { (index + (if (checked) 1 else 0)) / 3f },
            Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            color = Green,
            trackColor = Lavender,
        )
        Text(stringResource(R.string.question_count, index + 1), color = Muted, style = MaterialTheme.typography.bodySmall)
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(q.question, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                Art(if (index == 0) "fox" else if (index == 1) "elephant" else "owl", Modifier.size(100.dp))
            }
        }
        q.options.forEach { option ->
            val isSelected = selected == option.id
            val correct = checked && option.id == q.correctOptionId
            val label = stringResource(R.string.answer_option, option.id.uppercase(), option.text)
            Surface(
                Modifier
                    .fillMaxWidth()
                    .selectable(isSelected, enabled = !checked, role = Role.RadioButton, onClick = { selected = option.id })
                    .semantics { contentDescription = label },
                shape = RoundedCornerShape(22.dp),
                color = if (correct) Mint else if (isSelected) Lavender else Color.White,
                border = BorderStroke(
                    if (isSelected || correct) 2.dp else 1.dp,
                    if (correct) Green else if (isSelected) Purple else Color(0xFFE9E3EF),
                ),
                shadowElevation = 2.dp,
            ) {
                Row(Modifier.padding(16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = if (correct) Green else if (isSelected) Purple else Lavender) {
                        Text(
                            option.id.uppercase(),
                            Modifier.padding(12.dp),
                            color = if (correct || isSelected) Color.White else DeepPurple,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(option.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (correct) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.correct), tint = Green)
                }
            }
        }
        AnimatedVisibility(checked) {
            SoftCard(color = if (selected == q.correctOptionId) Mint else Butter) {
                Text(stringResource(if (selected == q.correctOptionId) R.string.correct else R.string.try_again_feedback), style = MaterialTheme.typography.titleMedium)
                Text(q.feedback, style = MaterialTheme.typography.bodyLarge)
            }
        }
        PrimaryButton(
            stringResource(if (!checked) R.string.check_answer else if (index == 2) R.string.finish_quiz else R.string.next_question),
            {
                if (!checked) {
                    checked = true
                    when (index) {
                        0 -> a1 = selected
                        1 -> a2 = selected
                        else -> a3 = selected
                    }
                } else if (index < 2) {
                    index++
                    checked = false
                    selected = ""
                } else {
                    vm.score(id, mapOf(c.quiz[0].id to a1, c.quiz[1].id to a2, c.quiz[2].id to a3)) {
                        result = it
                        finished = true
                    }
                }
            },
            enabled = selected.isNotEmpty(),
        )
    }
}

@Composable
fun HistoryScreen(state: AppState, vm: AppViewModel, open: (String) -> Unit) {
    var search by remember { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("all") }
    var deleting by remember { mutableStateOf<String?>(null) }
    PageColumn {
        PageTitle(stringResource(R.string.history_title), stringResource(R.string.history_subtitle))
        OutlinedTextField(
            search,
            { search = it },
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.search)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all", "science", "math", "reading").forEach { s ->
                FilterChip(subject == s, { subject = s }, label = { Text(if (s == "all") stringResource(R.string.all) else subjectName(s)) })
            }
        }
        val matches = state.myLessons.filter { l ->
            val c = vm.repo.content(l)
            (subject == "all" || subject == c.subject) && c.topic.contains(search, true)
        }
        if (matches.isEmpty()) {
            Art("book", Modifier.size(170.dp).align(Alignment.CenterHorizontally))
            Text(stringResource(if (state.myLessons.isEmpty()) R.string.empty_history else R.string.no_matches), style = MaterialTheme.typography.titleLarge)
        }
        matches.forEach { l ->
            LessonRow(l, vm.repo) { open(l.id) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.expires_on, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(l.expiresAt))),
                    Modifier.weight(1f),
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
                IconButton({ deleting = l.id }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete), tint = Muted) }
            }
        }
    }
    if (deleting != null) {
        ConfirmDialog(stringResource(R.string.delete_confirm), { deleting = null }) {
            vm.deleteLesson(deleting!!)
            deleting = null
        }
    }
}

@Composable
fun ProgressScreen(state: AppState, repo: Repository) {
    val lessons = state.myLessons
    val quizzes = lessons.filter { it.score != null }
    val correct = quizzes.sumOf { it.score ?: 0 }
    PageColumn {
        PageTitle(stringResource(R.string.progress_title), stringResource(R.string.progress_help))
        Art("leaf", Modifier.size(160.dp).align(Alignment.CenterHorizontally))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SoftCard(Modifier.weight(1f), Lavender) {
                Text(lessons.size.toString(), style = MaterialTheme.typography.headlineLarge, color = DeepPurple)
                Text(stringResource(R.string.lessons_completed))
            }
            SoftCard(Modifier.weight(1f), Mint) {
                Text(quizzes.size.toString(), style = MaterialTheme.typography.headlineLarge, color = Green)
                Text(stringResource(R.string.quizzes_completed))
            }
        }
        SoftCard {
            Text(stringResource(R.string.understanding), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Text("$correct / ${quizzes.size * 3}", style = MaterialTheme.typography.headlineMedium)
            LinearProgressIndicator(
                progress = { if (quizzes.isEmpty()) 0f else correct / (quizzes.size * 3f) },
                Modifier.fillMaxWidth().padding(top = 12.dp).height(8.dp).clip(CircleShape),
                color = Green,
                trackColor = Mint,
            )
        }
        if (lessons.isEmpty()) Text(stringResource(R.string.progress_empty), color = Muted)
        SectionTitle(stringResource(R.string.by_subject))
        listOf("science", "math", "reading").forEach { s ->
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(when (s) { "math" -> "blocks"; "reading" -> "book"; else -> "flask" }, Modifier.size(56.dp))
                    Text(subjectName(s), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Text(lessons.count { repo.content(it).subject == s }.toString(), style = MaterialTheme.typography.headlineMedium, color = DeepPurple)
                }
            }
        }
    }
}

@Composable
fun ProfileScreen(state: AppState, vm: AppViewModel, navigate: (String) -> Unit) {
    val p = state.profile ?: return
    val resetMillis = if (state.resetsAt > 0L) state.resetsAt else (state.now / 86400000 + 1) * 86400000
    PageColumn {
        PageTitle(stringResource(R.string.profile_title))
        SoftCard {
            Art(p.avatar, Modifier.size(140.dp).align(Alignment.CenterHorizontally))
            Text(p.nickname, Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.standard_value, p.standard) + " · " + languageName(p.language),
                Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                color = Muted,
            )
            if (!state.userEmail.isNullOrBlank()) {
                Text(state.userEmail, Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(stringResource(R.string.switch_profile), style = MaterialTheme.typography.titleLarge)
        state.profiles.forEach { profile ->
            Surface(
                Modifier.fillMaxWidth().selectable(profile.id == p.id, role = Role.RadioButton, onClick = { vm.selectProfile(profile.id) }),
                color = if (profile.id == p.id) Lavender else Color.White,
                shape = RoundedCornerShape(20.dp),
            ) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Art(profile.avatar, Modifier.size(56.dp))
                    Text(profile.nickname, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (profile.id == p.id) Icon(Icons.Rounded.CheckCircle, null, tint = DeepPurple)
                }
            }
        }
        SoftCard(color = Mint) {
            Text(stringResource(R.string.quota, state.remaining), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.quota_reset, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(resetMillis))),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
        PrimaryButton(stringResource(R.string.account_settings), { navigate("settings") }, icon = Icons.Rounded.Settings)
        TextButton({ navigate("tutorial") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.replay_tutorial)) }
        Text(stringResource(R.string.privacy_note), style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}

@Composable
fun AccountSettingsScreen(state: AppState, vm: AppViewModel, navigate: (String) -> Unit, back: () -> Unit, reset: () -> Unit) {
    var destructive by remember { mutableStateOf("") }
    PageColumn {
        PageTitle(stringResource(R.string.account_settings), back = back)
        PrimaryButton(stringResource(R.string.edit_profile), { navigate("edit") }, icon = Icons.Rounded.Edit)
        OutlinedButton(
            { if (state.profiles.size < 3) navigate("add") else vm.error("profile_limit") },
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Text(stringResource(R.string.add_profile))
        }
        Text(stringResource(R.string.ui_language), style = MaterialTheme.typography.titleLarge)
        LanguageSelector(state.language, vm::language)
        OutlinedButton(
            { vm.signOut(reset) },
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Text(stringResource(R.string.sign_out))
        }
        OutlinedButton(
            { destructive = "profile" },
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Text(stringResource(R.string.delete_profile))
        }
        TextButton({ destructive = "account" }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.delete_account), color = MaterialTheme.colorScheme.error)
        }
    }
    if (destructive.isNotBlank()) {
        ConfirmDialog(stringResource(R.string.confirm_destructive), { destructive = "" }) {
            val action = destructive
            destructive = ""
            if (action == "profile") vm.deleteProfile(reset) else vm.deleteAccount(reset)
        }
    }
}

@Composable
fun ConfirmDialog(body: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.delete)) },
        text = { Text(body) },
        confirmButton = { TextButton(confirm) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
