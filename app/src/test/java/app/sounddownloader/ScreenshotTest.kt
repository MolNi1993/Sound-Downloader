package app.sounddownloader

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy

/**
 * Pictures of the screens in every language, all with invented content.
 * Runs only with -PscreenshotDir=<folder> -Proborazzi.test.record=true.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w412dp-h892dp-xhdpi")
class ScreenshotTest(private val language: String) {
    @get:Rule(order = 0) val qualifiers = TestRule { base: Statement, _: Description ->
        object : Statement() {
            override fun evaluate() {
                RuntimeEnvironment.setQualifiers("+" + if (language == "zh") "zh-rCN" else language)
                base.evaluate()
            }
        }
    }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

    private val folder = System.getProperty("screenshotDir")

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        assumeTrue(folder != null)
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        compose.setContent { AppTheme { content() } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(File(folder, "$language/$name.png"))
    }

    private val words = mapOf(
        "en" to listOf("Sounds for a short film", "Rain", "Steps", "Door", "steady rain on leaves", "distant thunder", "leather shoes on gravel", "slow, on wood", "old barn door creaks"),
        "de" to listOf("Klänge für einen Kurzfilm", "Regen", "Schritte", "Tür", "gleichmäßiger Regen auf Laub", "ferner Donner", "Lederschuhe auf Kies", "langsam, auf Holz", "altes Scheunentor knarrt"),
        "fr" to listOf("Sons pour un court métrage", "Pluie", "Pas", "Porte", "pluie régulière sur des feuilles", "tonnerre lointain", "chaussures en cuir sur gravier", "lents, sur du bois", "vieille porte de grange qui grince"),
        "ru" to listOf("Звуки для короткометражки", "Дождь", "Шаги", "Дверь", "ровный дождь по листве", "далёкий гром", "кожаные ботинки по гравию", "медленно, по дереву", "скрип старых ворот сарая"),
        "zh" to listOf("短片音效", "雨", "脚步", "门", "落在树叶上的细雨", "远处的雷声", "皮鞋踩在碎石上", "缓慢，木地板", "老谷仓门吱呀作响"),
        "hi" to listOf("लघु फ़िल्म की ध्वनियाँ", "बारिश", "क़दम", "दरवाज़ा", "पत्तों पर लगातार बारिश", "दूर की गरज", "बजरी पर चमड़े के जूते", "धीमे, लकड़ी पर", "पुराने खलिहान का चरमराता दरवाज़ा"),
    ).let { it[language] ?: it.getValue("en") }

    private fun sound(id: Int, title: String, group: Int, note: Int, author: String, size: Long, license: String, status: Status = Status.WAITING, site: Site = Site.FREESOUND) = SoundItem(
        site, "$id", "", title, words[0], words[group], words[note], author, license,
        sizeBytes = size, status = status,
    )

    private fun items(a: Status, b: Status, c: Status) = listOf(
        sound(1, "Rain on leaves.wav", 1, 4, "field_notes", 14_200_000, "CC0", a),
        sound(2, "Thunder far away", 1, 5, "cloudwatcher", 6_800_000, "CC BY 4.0", b),
        sound(3, "Gravel walk", 2, 6, "studio_north", 3_100_000, "CC0", c),
        sound(4, "Wood steps slow.wav", 2, 7, "studio_north", 2_400_000, "CC0", site = Site.OPENGAMEART),
        sound(5, "Barn door", 3, 8, "", 1_900_000, "CC0", site = Site.BIGSOUNDBANK),
    )

    private val accounts = mapOf(Site.FREESOUND to Account.SignedIn("field_notes"), Site.BIGSOUNDBANK to Account.SignedIn(""), Site.OPENGAMEART to Account.NotNeeded)
    private val target = "Download/Sound Downloader"
    private val settings = SettingsData(language, true, 1, false, null, true, "wav", true, 3)

    private inline fun <reified T> nothing(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T

    @Composable
    private fun Home(items: List<SoundItem>, run: RunState = RunState(), accounts: Map<Site, Account> = this.accounts) =
        HomeScreen(items, run, accounts, target, SnackbarHostState(), nothing())

    private val running = RunState(true, Phase.DOWNLOAD, 46f, 38_000, 45_000, "Thunder far away", 1, 0, 5)

    @Test fun list() = shot("list") { Home(items(Status.WAITING, Status.WAITING, Status.WAITING)) }
    @Test fun progress() = shot("progress") { Home(items(Status.DONE, Status.RUNNING, Status.WAITING), running) }
    @Test fun progressDark() = shot("progress-dark", dark = true) { Home(items(Status.DONE, Status.RUNNING, Status.WAITING), running) }
    @Test fun bankStep() = shot("bank-step") {
        Home(
            items(Status.DONE, Status.DONE, Status.DONE).map { if (it.site == Site.BIGSOUNDBANK) it.copy(heart = it.id) else it.copy(status = Status.DONE) },
            RunState(outcome = Outcome.FINISHED, percent = 93f, elapsedMs = 41_000, done = 4, total = 5),
        )
    }

    @Test fun welcome() = shot("welcome") { Home(emptyList(), accounts = accounts + (Site.BIGSOUNDBANK to Account.SignedOut)) }
    @Test fun settings() = shot("settings") { SettingsScreen(settings, accounts, target, false, true, null, nothing()) }
    @Test fun firstLanguage() = shot("first-language") { LanguageScreen(language, {}, {}) }

    @Test fun problems() = shot("problems") {
        val list = items(Status.DONE, Status.FAILED, Status.FAILED)
        Home(
            list.mapIndexed { i, s -> if (i == 1) s.copy(problem = Problem.LOGIN) else if (i == 2) s.copy(problem = Problem.LAYOUT) else s },
            RunState(outcome = Outcome.FINISHED, percent = 100f, elapsedMs = 83_000, done = 3, failed = 2, total = 5),
            accounts + (Site.FREESOUND to Account.SignedOut),
        )
    }

    @Test fun limit() = shot("limit") {
        val list = items(Status.DONE, Status.WAITING, Status.WAITING).map { if (it.site == Site.FREESOUND && it.status == Status.WAITING) it.copy(problem = Problem.LIMIT) else it.copy(status = Status.DONE) }
        Home(list, RunState(outcome = Outcome.FINISHED, percent = 62f, elapsedMs = 83_000, done = 3, total = 5, limited = 2, limitedUntil = 1_798_934_400_000))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages() = Languages.all.map { it.code }
    }
}
