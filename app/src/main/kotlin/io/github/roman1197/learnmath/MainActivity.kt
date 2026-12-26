package io.github.roman1197.learnmath

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.roman1197.learnmath.core.Game
import io.github.roman1197.learnmath.core.GameSpec
import io.github.roman1197.learnmath.core.Role
import io.github.roman1197.learnmath.core.StudentData
import io.github.roman1197.learnmath.ui.AdminHome
import io.github.roman1197.learnmath.ui.GameScreen
import io.github.roman1197.learnmath.ui.LearnTheme
import io.github.roman1197.learnmath.ui.NewTaskScreen
import io.github.roman1197.learnmath.ui.OutcomeScreen
import io.github.roman1197.learnmath.ui.PracticeScreen
import io.github.roman1197.learnmath.ui.StatsScreen
import io.github.roman1197.learnmath.ui.ResultScreen
import io.github.roman1197.learnmath.ui.SettingsScreen
import io.github.roman1197.learnmath.ui.SetupScreen
import io.github.roman1197.learnmath.ui.StudentHome
import java.time.LocalDate

fun today(): Long = LocalDate.now().toEpochDay()

sealed interface Screen {
    data object Home : Screen
    data object Progress : Screen
    data object Settings : Screen
    data object NewTask : Screen
    data class Practice(val blitz: Boolean) : Screen
    data class Play(val spec: GameSpec) : Screen
    /** [before]: каким был прогресс до этой игры, чтобы показать, что изменилось. */
    data class Outcome(val game: Game, val before: StudentData) : Screen
    data class ResultDetail(val id: String) : Screen
}

/** Текущий экран и игра переживают пересоздание activity. */
class Nav : ViewModel() {
    var screen: Screen by mutableStateOf(Screen.Home)
        private set
    var game: Game? by mutableStateOf(null)

    fun go(to: Screen) {
        screen = to
    }

    fun home() {
        game = null
        screen = Screen.Home
    }

    fun play(spec: GameSpec, app: LearnApp) {
        game = Game.start(spec, app.store.now.student.journal.stats, SystemClock.elapsedRealtime(), today())
        screen = Screen.Play(spec)
    }

    fun finish(game: Game, app: LearnApp) {
        val before = app.store.now.student
        app.store.update { it.finishGame(game, System.currentTimeMillis(), today()) }
        app.sync.flush()
        screen = Screen.Outcome(game, before)
        this.game = null
    }
}

class MainActivity : ComponentActivity() {
    private val nav: Nav by viewModels()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { LearnTheme { Root() } }
    }

    override fun onStart() {
        super.onStart()
        app.sync.startListening()
        LiveService.refresh(this)
    }

    override fun onStop() {
        app.sync.stopListening()
        super.onStop()
    }

    @Composable
    private fun Root() {
        val state by app.store.state.collectAsStateWithLifecycle()
        val online by app.sync.online.collectAsStateWithLifecycle()

        LaunchedEffect(state.role, state.code, state.instantOn) {
            LiveService.refresh(this@MainActivity)
            if (state.role != null && Build.VERSION.SDK_INT >= 33 && !Notify.allowed(this@MainActivity)) {
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val screen = nav.screen
        BackHandler(enabled = screen != Screen.Home && screen !is Screen.Play) { nav.home() }

        when {
            state.role == null -> SetupScreen(state, app)
            screen is Screen.Settings -> SettingsScreen(state, app, nav)
            screen is Screen.NewTask -> NewTaskScreen(app, nav)
            screen is Screen.ResultDetail -> ResultScreen(state, screen.id, nav)
            screen is Screen.Practice -> PracticeScreen(screen.blitz, state, app, nav)
            screen is Screen.Play -> GameScreen(app, nav)
            screen is Screen.Outcome -> OutcomeScreen(screen, state, app, nav)
            screen is Screen.Progress -> StatsScreen(state, nav)
            state.role == Role.ADMIN -> AdminHome(state, online, app, nav)
            else -> StudentHome(state, app, nav)
        }
    }
}
