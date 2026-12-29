package io.github.lector81.suplus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lector81.suplus.R
import io.github.lector81.suplus.Settings
import io.github.lector81.suplus.CitySearch
import io.github.lector81.suplus.Weather
import io.github.lector81.suplus.SpeechStatus
import io.github.lector81.suplus.TabletBattery
import io.github.lector81.suplus.UpdateState
import io.github.lector81.suplus.VoiceState
import io.github.lector81.suplus.Warning
import io.github.lector81.suplus.core.Away
import io.github.lector81.suplus.core.ChannelView
import io.github.lector81.suplus.core.Ask
import io.github.lector81.suplus.core.Kind
import io.github.lector81.suplus.core.P
import io.github.lector81.suplus.core.askOfGroup
import io.github.lector81.suplus.core.Link
import io.github.lector81.suplus.core.LinkStatus
import io.github.lector81.suplus.core.Op
import io.github.lector81.suplus.core.HvacMode
import io.github.lector81.suplus.core.Group
import io.github.lector81.suplus.core.Notice
import io.github.lector81.suplus.core.Room
import io.github.lector81.suplus.core.Scene
import io.github.lector81.suplus.core.Tab
import io.github.lector81.suplus.core.VoiceCommand
import io.github.lector81.suplus.core.channelsFor
import io.github.lector81.suplus.core.channelsIn
import io.github.lector81.suplus.core.fmt
import io.github.lector81.suplus.core.hiddenAway
import io.github.lector81.suplus.core.ordered
import io.github.lector81.suplus.core.roomsOf
import io.github.lector81.suplus.core.visibleTabs
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.ZoneId

data class UiState(
    val settings: Settings,
    val link: LinkStatus,
    val channels: List<ChannelView>,
    val warnings: List<Warning> = emptyList(),
    val message: Pair<Int, String> = 0 to "",
    val update: UpdateState = UpdateState.Idle,
    val connecting: Boolean = false,
    val setupError: String = "",
    val now: LocalDateTime,
    val lastTouch: Long = 0,
    val blackout: Boolean = false,
    val version: String = "",
    val voice: VoiceState = VoiceState.Off,
    val canAutostart: Boolean = false,
    val lastExit: String = "",                               // dlaczego aplikacja zamknela sie ostatnim razem
    val battery: TabletBattery? = null,                      // null = urzadzenie bez baterii
    val hasCamera: Boolean = false,                          // przednia kamera
    val weather: Weather? = null,
    val cities: CitySearch = CitySearch.Idle,
    val scenes: List<Scene> = emptyList(),
    val groups: List<Group> = emptyList(),
    val notices: List<Notice> = emptyList(),                 // historia, najnowsze pierwsze
    val popup: Pair<Int, Notice?> = 0 to null,               // nowe powiadomienie do pokazania na ekranie
    val speech: SpeechStatus = SpeechStatus.NONE,
    val asleep: Boolean = false,                             // ekran przygaszony: pora na wygaszacz
    val away: Map<Int, Away> = emptyMap(),                   // od kiedy kanaly sa offline
) {
    /** Ukryte recznie i te, ktore sa za dlugo offline. */
    val hidden: Set<Int> get() = settings.hidden + hiddenOffline
    val hiddenOffline: Set<Int> get() = hiddenAway(away, settings.hideOffline, settings.watched(channels), now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
}

interface Actions {
    fun send(op: Op, id: Int, param: Int = 0)
    fun change(f: (Settings) -> Settings)
    fun connect(email: String, server: String, password: String)
    fun acceptCertificate()
    fun erase()
    fun say(text: String)
    fun muteWarning()
    fun testSound()
    fun listen()
    fun closeVoice()
    fun enableWakeWord()
    fun enableCamera()
    fun runVoice(commands: List<VoiceCommand>)
    fun checkUpdate()
    fun installUpdate()
    fun withOverlay(f: (Settings) -> Settings)             // zmiana dopiero po zgodzie na wyswietlanie nad innymi aplikacjami
    fun findCity(name: String)
    fun testSpeech()
    fun speechSettings()
    fun readNotices()
    fun clearNotices()
    fun testNotice(kind: Int)
    fun hideOffline(ids: Set<Int>)
    fun group(op: Op, id: Int, param: Int = 0)
    fun scene(id: Int, run: Boolean)
}

/** Pytanie na srodku ekranu. */
class Question(
    val title: String, val text: String, val yes: String = "Tak",           // puste yes = wybor tylko z [extra]
    val extra: List<Pair<String, () -> Unit>> = emptyList(), val rows: List<Pair<String, String>> = emptyList(), val action: () -> Unit,
)

internal val DAYS = listOf("poniedziałek", "wtorek", "środa", "czwartek", "piątek", "sobota", "niedziela")
internal val MONTHS = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia")

private val ICONS = mapOf(
    Tab.HOME to { Icons.Home }, Tab.GATES to { Icons.Garage }, Tab.SHUTTERS to { Icons.Blind }, Tab.CLIMATE to { Icons.Thermo },
    Tab.LIGHTS to { Icons.Bulb }, Tab.POWER to { Icons.Plug }, Tab.SENSORS to { Icons.Eye }, Tab.OTHER to { Icons.Sliders }, Tab.SCENES to { Icons.Play }, Tab.GROUPS to { Icons.Layers }, Tab.PANEL to { Icons.Gear },
)

@Composable
fun PanelScreen(ui: UiState, actions: Actions, startTab: Tab = Tab.HOME, startPage: Page = Page.STATUS, startRoom: Int = 0) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var room by rememberSaveable { mutableStateOf(startRoom) }
    var lamp by remember { mutableStateOf<Int?>(null) }     // otwarte okno swiatla: ID kanalu
    var thermostat by remember { mutableStateOf<Int?>(null) }   // wybor trybu: ID termostatu
    var details by remember { mutableStateOf<Pair<Int, Int>?>(null) }   // okno po przytrzymaniu: P.SUBJECT_* i ID
    var page by rememberSaveable { mutableStateOf(startPage) }   // strona, na ktorej otworzy sie Panel
    var bell by remember { mutableStateOf<Long?>(null) }      // otwarta lista powiadomien: do kiedy byly przeczytane
    val openBell = { bell = ui.settings.noticesSeen; actions.readNotices() }
    var picking by remember { mutableStateOf(false) }         // wybor termometru do gornego paska
    var question by remember { mutableStateOf<Question?>(null) }
    val asking = remember(actions, ui.channels, ui.groups, ui.scenes, ui.settings) { Asking(actions, ui) { question = it } }
    val hold = { subject: Int, id: Int -> details = subject to id }

    // Uklad jest zaprojektowany na 1280 jednostek szerokosci (jak ekran SupLans) i skaluje sie do kazdego tabletu
    BoxWithConstraints(Modifier.fillMaxSize().background(C.Bg)) {
        val d = LocalDensity.current
        val k = (maxWidth.value / 1280f).coerceIn(0.6f, 1.6f)
        CompositionLocalProvider(LocalDensity provides Density(d.density * k, d.fontScale.coerceIn(1f, 1.15f))) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                val hidden = ui.hidden
                val byRoom = ui.settings.byLocation
                val scenes = ui.scenes.isNotEmpty()
                val groups = ui.groups.isNotEmpty()
                val tabs = remember(ui.channels, hidden, byRoom, scenes, groups) {
                    (if (byRoom) setOf(Tab.HOME, Tab.PANEL) else visibleTabs(ui.channels, hidden)) + listOfNotNull(Tab.SCENES.takeIf { scenes }, Tab.GROUPS.takeIf { groups })
                }
                val rooms = remember(ui.channels, hidden, byRoom) { if (byRoom) roomsOf(ui.channels, hidden) else emptyList() }
                if (tab !in tabs && (tab != Tab.ROOM || rooms.none { it.id == room })) tab = Tab.HOME
                BackHandler(tab != Tab.HOME) { tab = Tab.HOME }
                // po ustawionym czasie bez dotyku wracamy na ekran glowny
                LaunchedEffect(ui.lastTouch, tab, room, ui.settings.homeAfter) {
                    if (tab != Tab.HOME && tab != Tab.PANEL && ui.settings.homeAfter > 0) {
                        delay(ui.settings.homeAfter * 60_000L)
                        tab = Tab.HOME
                    }
                }
                if (!ui.settings.setupDone && ui.link.link != Link.OK) SetupScreen(ui, actions)
                else Row(Modifier.fillMaxSize()) {
                    SideBar(tab, tabs, rooms, room, ui.channels) { t, r -> tab = t; room = r; page = Page.STATUS }
                    Column(Modifier.weight(1f).fillMaxHeight().padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
                        Header(ui, { tab = Tab.PANEL }, openBell) {
                            if (ui.settings.voiceInfo) actions.listen()
                            else question = Question(
                                "Sterowanie głosem",
                                "Polecenie nagrywa się dopiero, gdy widać „Słucham”. Mowę zamienia na tekst usługa rozpoznawania z tabletu, zwykle Google, która może wysłać nagranie na swoje serwery.",
                                "Dalej",
                            ) {
                                actions.change { it.copy(voiceInfo = true) }
                                actions.listen()
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        key(tab, room, page) {
                            if (tab == Tab.PANEL) SettingsScreen(ui, actions, page, { picking = true }) { question = it }
                            else if (tab == Tab.SCENES) ScenesPage(ui, asking, hold)
                            else if (tab == Tab.GROUPS) GroupsPage(ui, asking, hold)
                            else BoxWithConstraints(Modifier.fillMaxSize()) {
                                val width = maxWidth.value.toInt()
                                val list = remember(ui.channels, ui.settings.favourites, hidden, ui.settings.order) {
                                    val all = ordered(ui.channels, ui.settings.order)
                                    if (tab == Tab.ROOM) channelsIn(room, all, hidden) else channelsFor(tab, all, ui.settings.favourites, hidden)
                                }
                                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                                    val extra = tab == Tab.HOME && HomeExtras(ui, asking, hold)
                                    if (list.isEmpty() && extra) Unit
                                    else if (list.isEmpty()) Txt(
                                        if (ui.link.link == Link.OK) "Brak kanałów w tej zakładce." else "Czekam na połączenie z SUPLA...",
                                        T.s24, C.Mut, Modifier.padding(20.dp),
                                    )
                                    else Sections(list, tab == Tab.HOME || tab == Tab.ROOM, width, TileEnv(ui.settings, ui.now, asking, { question = it }, { lamp = it }, { thermostat = it }, tab == Tab.HOME, ui.weather.takeIf { ui.settings.windowWeather }) { hold(P.SUBJECT_CHANNEL, it) })
                                }
                            }
                        }
                    }
                }
                NoticePopup(ui, openBell)
                Toast(ui.message)
                bell?.let { seen -> NoticeBox(ui, seen, actions, { bell = null; page = Page.NOTICES; tab = Tab.PANEL }) { bell = null; actions.readNotices() } }
                if (ui.voice != VoiceState.Off) VoiceBox(ui.voice, actions)
                if (picking) TempBox(ui, actions) { picking = false }
                thermostat?.let { id ->
                    val v = ui.channels.firstOrNull { it.id == id }
                    if (v != null && v.online) ModeBox(v, asking) { thermostat = null } else thermostat = null
                }
                details?.let { (subject, id) ->
                    val close = { details = null }
                    val asks = ui.settings.asks
                    val v = if (subject == P.SUBJECT_CHANNEL) ui.channels.firstOrNull { it.id == id } else null
                    val g = if (subject == P.SUBJECT_GROUP) ui.groups.firstOrNull { it.id == id } else null
                    val s = if (subject == P.SUBJECT_SCENE) ui.scenes.firstOrNull { it.id == id } else null
                    val group = g?.let { askOfGroup(it.func) }
                    if (v != null && (v.parts.isNotEmpty() || v.counter != null || v.kind != Kind.READONLY)) PartsBox(v, asks, ui.settings.gateLooks, asking, close)
                    else if (g != null && group != null) AskBox(g.name.ifBlank { "Grupa $id" }, asks, subject, id, group, actions, close)
                    else if (s != null) AskBox(s.name.ifBlank { "Scena $id" }, asks, subject, id, Ask.SCENE, actions, close)
                    else close()
                }
                lamp?.let { id ->
                    val v = ui.channels.firstOrNull { it.id == id }
                    if (v?.light != null) LampBox(v, asking, { lamp = null; hold(P.SUBJECT_CHANNEL, id) }) { lamp = null } else lamp = null
                }
                question?.let { q -> QuestionBox(q) { question = null } }
                if (ui.warnings.isNotEmpty()) WarningBox(ui.warnings, actions::muteWarning)
            }
            if (ui.asleep && ui.settings.saver > 0 && ui.warnings.isEmpty()) Saver(ui)
            if (ui.blackout) Box(Modifier.fillMaxSize().background(Color.Black))
        }
    }
}

@Composable
private fun SideBar(tab: Tab, visible: Set<Tab>, rooms: List<Room>, room: Int, channels: List<ChannelView>, onTab: (Tab, Int) -> Unit) {
    val high = if (visible.size + rooms.size > 10) 58 else if (visible.size + rooms.size > 8) 64 else 72              // komplet zakladek miesci sie bez przewijania
    Row(Modifier.width(96.dp).fillMaxHeight().background(C.Side)) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)))
            Spacer(Modifier.height(20.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (high < 64) 4.dp else if (high < 72) 6.dp else 8.dp)) {
                for (t in Tab.entries) if (t != Tab.PANEL && t in visible) TabButton(t, t == tab, high) { onTab(t, 0) }
                for (r in rooms) RoomButton(r, tab == Tab.ROOM && r.id == room, high, channels) { onTab(Tab.ROOM, r.id) }
            }
            TabButton(Tab.PANEL, tab == Tab.PANEL, high) { onTab(Tab.PANEL, 0) }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Color(0xFF222C33)))
    }
}

@Composable
private fun TabButton(t: Tab, on: Boolean, high: Int, onClick: () -> Unit) {
    val c = if (on) C.Fg else C.TabOff
    Column(
        Modifier.size(84.dp, high.dp).ring(RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(if (on) C.Tile else C.Side).clickable(role = Role.Tab, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(ICONS.getValue(t)(), null, Modifier.height(24.dp).widthIn(max = 32.dp), tint = c)
        Txt(t.title, T.s16.copy(fontSize = 15.sp), c, lines = 1)
    }
}

/** Zakladka lokalizacji: nazwa i temperatura, jesli jest tam termometr. */
@Composable
private fun RoomButton(r: Room, on: Boolean, high: Int, channels: List<ChannelView>, onClick: () -> Unit) {
    val temp = channels.firstOrNull { it.room?.id == r.id && it.temp != null }?.temp
    Column(
        Modifier.size(84.dp, high.dp).ring(RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(if (on) C.Tile else C.Side)
            .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt(r.name, T.s16.copy(fontSize = 15.sp, lineHeight = 18.sp), if (on) C.Fg else C.TabOff, lines = if (temp == null) 3 else 2, align = TextAlign.Center)
        if (temp != null) Txt(fmt("%.1f°", temp), T.s16.copy(fontSize = 14.sp, lineHeight = 17.sp), if (on) C.Blue else C.TabOff, lines = 1)
    }
}

@Composable
private fun Header(ui: UiState, onUpdate: () -> Unit, onBell: () -> Unit, onMic: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 80.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column {
            Txt("%02d:%02d".format(ui.now.hour, ui.now.minute), T.s60, lines = 1)
            Txt("${DAYS[ui.now.dayOfWeek.value - 1]}, ${ui.now.dayOfMonth} ${MONTHS[ui.now.monthValue - 1]}", T.s16, C.Mut, lines = 1)
        }
        WeatherBar(ui, Modifier.weight(1f))
        if (ui.update is UpdateState.Available || ui.update is UpdateState.Downloading)
            Btn(onUpdate, Modifier.size(230.dp, 48.dp), "Dostępna aktualizacja", style = T.s16, bg = C.Card, fg = C.Orange)
        val (text, color) = linkText(ui.link)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Txt(text.replace(" z SUPLA", "\nz SUPLA").replace("Brak konf", "Brak\nkonf"), T.s16, C.Mut, lines = 2)
        }
        Bell(ui, onBell)
        if (ui.settings.voice) Btn(onMic, Modifier.size(68.dp).border(4.dp, C.Acc.copy(alpha = 0.3f), CircleShape).padding(4.dp), icon = Icons.Mic, iconSize = 26, label = "Mikrofon", bg = C.Acc, fg = C.OnAcc, shape = CircleShape)
    }
}

fun linkText(s: LinkStatus): Pair<String, Color> = when (s.link) {
    Link.NO_CONFIG -> "Brak konfiguracji" to C.Orange
    Link.CONNECTING -> "Łączenie z SUPLA..." to C.Yellow
    Link.OK -> "Połączono z SUPLA" to Color(0xFF2ECC71)
    Link.ERROR -> "Brak połączenia z SUPLA" to C.Red
}

@Composable
private fun Toast(message: Pair<Int, String>) {
    var shown by remember { mutableStateOf("") }
    LaunchedEffect(message.first) {
        if (message.first == 0) return@LaunchedEffect
        shown = message.second
        delay(3500)
        shown = ""
    }
    if (shown.isNotEmpty()) Box(Modifier.fillMaxSize().padding(start = 96.dp, bottom = 28.dp), contentAlignment = Alignment.BottomCenter) {
        Txt(shown, T.s20, modifier = Modifier.widthIn(max = 900.dp).background(Color(0xFF2B3640), RoundedCornerShape(16.dp)).padding(horizontal = 24.dp, vertical = 14.dp))
    }
}

/** Przyciemnione tlo pod oknem. Pilot nie wychodzi poza okno, a Wstecz je zamyka. [step] = zmienila sie tresc okna, wiec pilot zaczyna w nim od nowa. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Shade(onClick: () -> Unit, step: Any = Unit, content: @Composable () -> Unit) {
    val inside = remember { FocusRequester() }
    val click by rememberUpdatedState(onClick)
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    BackHandler(onBack = onClick)
    LaunchedEffect(keys, step) { if (keys) runCatching { inside.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)).pointerInput(Unit) { detectTapGestures { click() } },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.focusRequester(inside).focusProperties { exit = { FocusRequester.Cancel } }.focusGroup()) { content() } }
}

/** Dotkniecia wewnatrz okna nie zamykaja go. */
@Composable
internal fun Modifier.keepTaps() = pointerInput(Unit) { detectTapGestures { } }

/** Tryb termostatu: program tygodniowy, reczny albo wylaczony. Obecny jest zielony. */
@Composable
private fun ModeBox(v: ChannelView, actions: Actions, close: () -> Unit) = Shade(close) {
    Column(
        Modifier.width(560.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Txt(v.name, T.s24, lines = 1)
        for ((mode, op, name) in listOf(
            Triple(HvacMode.PROGRAM, Op.PROGRAM, "Program tygodniowy"), Triple(HvacMode.MANUAL, Op.MANUAL, "Ręcznie"), Triple(HvacMode.OFF, Op.B, "Wyłączony"),
        )) {
            val now = mode == v.mode
            Btn(
                { close(); if (!now) actions.send(op, v.id) }, Modifier.fillMaxWidth().height(60.dp), name, style = T.s20,
                bg = if (now) C.Acc else C.Btn, fg = if (now) C.OnAcc else C.Fg,
            )
        }
        Btn(close, Modifier.fillMaxWidth().height(48.dp), "Anuluj", style = T.s16, bg = C.Card, fg = C.Mut)
    }
}

@Composable
private fun QuestionBox(q: Question, close: () -> Unit) = Shade(close) {
    Column(
        Modifier.width(560.dp).background(C.Card, RoundedCornerShape(28.dp)).keepTaps().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Txt(q.title, T.s24)
        for ((name, state) in q.rows.take(6)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Txt(name, T.s20, modifier = Modifier.weight(1f), lines = 1)
            Txt(state, T.s20, if (state == "otwarta" || state == "uchylona") C.Orange else C.Mut, lines = 1)
        }
        if (q.text.isNotEmpty()) Txt(q.text, T.s20, C.Mut)
        if (q.yes.isEmpty()) for ((name, run) in q.extra) Btn({ close(); run() }, Modifier.fillMaxWidth().height(56.dp), name)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Btn(close, Modifier.weight(1f).height(64.dp), "Anuluj", style = T.s24)
            if (q.yes.isNotEmpty()) Btn({ close(); q.action() }, Modifier.weight(1f).height(64.dp), q.yes, style = T.s24, bg = C.Acc, fg = C.OnAcc)
        }
        if (q.yes.isNotEmpty()) for ((name, run) in q.extra) Btn({ close(); run() }, Modifier.fillMaxWidth().height(48.dp), name, style = T.s16, bg = C.Card, fg = C.Mut)
    }
}

@Composable
private fun WarningBox(list: List<Warning>, mute: () -> Unit) = Shade(mute) {
    Column(
        Modifier.width(760.dp).background(C.Card, RoundedCornerShape(28.dp)).border(3.dp, C.Orange, RoundedCornerShape(28.dp))
            .clickable(remember { MutableInteractionSource() }, null, onClick = mute).padding(36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Warning, null, Modifier.size(42.dp), tint = C.Orange)
        Txt(if (list.size == 1) "Za długo otwarte" else "Za długo otwarte kanały", T.s36)
        for (w in list.take(3)) Row(
            Modifier.fillMaxWidth().height(64.dp).background(C.Tile, RoundedCornerShape(16.dp)).padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Txt(w.name, T.s24, modifier = Modifier.weight(1f), lines = 1)
            Txt(w.since, T.s24, C.Orange, lines = 1)
        }
        if (list.size > 3) Txt("i jeszcze ${list.size - 3}", T.s20, C.Mut)
        Txt("Dotknij ekranu, aby wyciszyć.", T.s20, C.Mut)
    }
}

/** Pierwsze uruchomienie: konto SUPLA. */
@Composable
private fun SetupScreen(ui: UiState, actions: Actions) {
    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(640.dp).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(110.dp).clip(RoundedCornerShape(28.dp)))
            Txt("Suplus", T.s36)
            Txt("Zaloguj panel do konta SUPLA. Przed połączeniem włącz w SUPLA Cloud rejestrację aplikacji, a potem przypisz tam panelowi identyfikator dostępu.", T.s20, C.Mut, align = TextAlign.Center)
            AccountForm(ui, actions)
            Txt("wersja ${ui.version}", T.s16, C.Mut)
        }
    }
}
