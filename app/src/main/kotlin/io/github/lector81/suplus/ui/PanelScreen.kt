package io.github.lector81.suplus.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.lector81.suplus.ChartData
import io.github.lector81.suplus.ShareState
import androidx.compose.ui.geometry.Offset
import io.github.lector81.suplus.core.CounterRef
import io.github.lector81.suplus.core.withPeriod
import io.github.lector81.suplus.core.Period
import io.github.lector81.suplus.Usage
import androidx.compose.ui.graphics.ImageBitmap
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.layout.onGloballyPositioned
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
import io.github.lector81.suplus.core.isPower
import io.github.lector81.suplus.core.Access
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
import io.github.lector81.suplus.core.ChartKey
import io.github.lector81.suplus.core.Group
import io.github.lector81.suplus.core.Mic
import io.github.lector81.suplus.core.Notice
import io.github.lector81.suplus.core.Room
import io.github.lector81.suplus.core.Scene
import io.github.lector81.suplus.core.Tab
import io.github.lector81.suplus.core.VoiceCommand
import io.github.lector81.suplus.core.VoiceReply
import io.github.lector81.suplus.core.Boxes
import io.github.lector81.suplus.core.QUIET_ITEM
import io.github.lector81.suplus.core.QUIET_NAME
import io.github.lector81.suplus.core.fmt
import io.github.lector81.suplus.core.hiddenAway
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDateTime
import java.time.ZoneId

data class UiState(
    val settings: Settings,
    val link: LinkStatus,
    val channels: List<ChannelView>,
    val warnings: List<Warning> = emptyList(),
    /** Za dlugo wlaczone. */
    val lit: List<Warning> = emptyList(),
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
    val quietUntil: Long = 0,                                // do kiedy trwa cisza (czas zegarowy)
    val asleep: Boolean = false,                             // ekran przygaszony: pora na wygaszacz
    val away: Map<Int, Away> = emptyMap(),                   // od kiedy kanaly sa offline
    val usage: Map<Int, Usage> = emptyMap(),                 // zuzycie z historii SUPLA Cloud, wedlug licznika
    val charts: Map<ChartKey, ChartData> = emptyMap(),   // wykresy z historii, wedlug kanalu i okresu
    val share: ShareState = ShareState.Off,
    val canUndo: Boolean = false,                            // jest wyglad, do ktorego mozna wrocic
    val mic: StateFlow<Mic> = MutableStateFlow(Mic()),       // podglad mikrofonu; osobno, bo zmienia sie 10 razy na sekunde
    val icons: Map<Int, List<ImageBitmap>> = emptyMap(),     // wlasne ikony z SUPLA Cloud
) {
    /** Liczniki z wybranym okresem pokazuja zuzycie zamiast stanu, a pomiary sa w kolejnosci uzytkownika. */
    fun forTiles(): UiState = if (settings.periods.isEmpty() && settings.measures.isEmpty()) this else copy(channels = channels.map(::forTile))
    fun forTile(v: ChannelView): ChannelView {
        val p = settings.periods[v.id] ?: Period.TOTAL
        val order = settings.measures[v.id]
        return withPeriod(if (order == null) v else v.copy(measures = order), p, usage[v.meterRef?.id]?.spans?.get(p))
    }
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
    fun checkAccess(id: Int, password: String, done: (Access) -> Unit) = Unit   // numer i haslo identyfikatora dostepu z SUPLA Cloud
    fun say(text: String)
    fun muteWarning()
    fun leaveOn()
    fun quiet()                                              // wlacza albo konczy cisze
    fun testSound()
    fun listen()
    fun closeVoice()
    fun enableWakeWord()
    fun enableCamera()
    fun runVoice(commands: List<VoiceCommand>)
    fun pickVoice(r: VoiceReply)                             // pozycja wybrana z listy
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
    fun keepLook()                                           // zapamietaj wyglad, zeby dalo sie cofnac nastepna zmiane
    fun undoLook()
    fun saveLook(then: () -> Unit)                           // then = po udanym zapisie
    fun loadLook()
    fun shareLook(send: Boolean)
    fun shareCode(code: String)
    fun closeShare()
    fun chart(what: Pair<CounterRef, ChartKey>?)              // wykres, ktory jest teraz na ekranie
    fun watchMic(on: Boolean)                                // podglad mikrofonu jest na ekranie
    fun history(id: Int?)                                    // licznik, ktorego historia jest teraz ogladana
}

/** Pytanie na srodku ekranu. */
class Question(
    val title: String, val text: String, val yes: String = "Tak",           // puste yes = wybor tylko z [extra]
    val extra: List<Pair<String, () -> Unit>> = emptyList(), val rows: List<Pair<String, String>> = emptyList(), val first: Boolean = false /* pierwszy wybor zielony */, val action: () -> Unit,
)

internal val DAYS = listOf("poniedziałek", "wtorek", "środa", "czwartek", "piątek", "sobota", "niedziela")
internal val MONTHS = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia")

@Composable
fun PanelScreen(full: UiState, actions: Actions, startTab: Tab = Tab.HOME, startPage: Page = Page.STATUS, startRoom: Int = 0) {
    val ui = remember(full) { full.forTiles() }
    val gate = remember { PinGate() }
    gate.code = ui.settings.pin
    val raw = actions                                         // zmiany, o ktore nie trzeba pytac: odczytane wskazowki i powiadomienia
    @Suppress("NAME_SHADOWING") val actions = remember(raw) { Locked(raw, gate) }
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var room by rememberSaveable { mutableStateOf(startRoom) }
    var lamp by remember { mutableStateOf<Int?>(null) }     // otwarte okno swiatla: ID kanalu
    var thermostat by remember { mutableStateOf<Int?>(null) }   // wybor trybu: ID termostatu
    var details by remember { mutableStateOf<Pair<Int, Int>?>(null) }   // okno po przytrzymaniu: P.SUBJECT_* i ID
    var page by rememberSaveable { mutableStateOf(startPage) }   // strona, na ktorej otworzy sie Panel
    var visit by rememberSaveable { mutableStateOf(0) }       // bateria otwiera swoja strone takze wtedy, gdy ustawienia sa juz na ekranie
    var bell by remember { mutableStateOf<Long?>(null) }      // otwarta lista powiadomien: do kiedy byly przeczytane
    val openBell = { bell = ui.settings.noticesSeen; actions.readNotices() }
    var picking by remember { mutableStateOf(false) }         // wybor termometru do gornego paska
    var question by remember { mutableStateOf<Question?>(null) }
    val home = remember { HomeEditor() }
    val side = remember { SideEditor() }
    val asking = remember(actions, ui.channels, ui.groups, ui.scenes, ui.settings) { Asking(actions, ui) { question = it } }
    val hold = { subject: Int, id: Int -> details = subject to id }

    // Uklad jest zaprojektowany na 1280 jednostek szerokosci (jak ekran SupLans) i skaluje sie do kazdego tabletu
    BoxWithConstraints(Modifier.fillMaxSize().background(C.Bg)) {
        val d = LocalDensity.current
        val k = (maxWidth.value / 1280f).coerceIn(0.6f, 1.6f)
        CompositionLocalProvider(LocalDensity provides Density(d.density * k, d.fontScale.coerceIn(1f, 1.15f)), LocalOwnIcons provides ownIcons(ui), LocalTileIcons provides ui.settings.tileIcons, LocalPin provides gate::run) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().onGloballyPositioned { home.root = it; side.root = it }) {
                val hidden = ui.hidden
                val items = remember(ui.channels, ui.scenes, ui.groups, ui.settings, hidden) { sideItems(ui) }
                if (tab != Tab.HOME && tab != Tab.PANEL && items.none { it.tab == tab && it.room == room }) tab = Tab.HOME
                // nowy ekran otwiera sie, gdy tylko jest na pasku, od razu z wyborem ikony
                LaunchedEffect(items, side.open) { items.firstOrNull { it.key == side.open }?.let { tab = it.tab; room = it.room; side.open = null; side.icon = it.key } }
                // uklady sprzed 0.8.0: przejscie do „Własne” dopiero wtedy, gdy serwer podal juz wszystkie kanaly
                LaunchedEffect(ui.settings.moving, ui.link.link, ui.channels.size, ui.scenes.size) {
                    if (!ui.settings.moving || ui.link.link != Link.OK || ui.channels.isEmpty()) return@LaunchedEffect
                    delay(3000)
                    raw.keepLook()
                    raw.change { if (it.moving) it.copied(ui) else it }
                }
                // zmiana kart wlacza „Własne”; gdy taki uklad juz jest, najpierw trzeba zgody na jego zastapienie
                val own: (() -> Unit) -> Unit = { run ->
                    if (ui.settings.custom || ui.settings.cards == null) run()
                    else question = Question(
                        "Masz już układ „Własne”", "Ta zmiana zastąpi go kopią tego, co widzisz teraz. Poprzedni przywrócisz w Panel → Wygląd przyciskiem „Cofnij”.", "Zastąp",
                        listOf("Przejdź do „Własne”" to { actions.change { it.copy(custom = true) } }),
                    ) { actions.keepLook(); actions.change { it.copied(ui) }; run() }
                }
                var was by remember { mutableStateOf(ui.settings.custom) }
                LaunchedEffect(ui.settings.custom) {
                    if (ui.settings.custom && !was && tab != Tab.PANEL) actions.say("Włączono układ „Własne”. Poprzedni wybierzesz w Panel → Wygląd.")
                    was = ui.settings.custom
                }
                val env = TileEnv(ui.settings, ui.now, asking, { question = it }, { lamp = it }, { thermostat = it }, tab == Tab.HOME, ui.weather.takeIf { ui.settings.windowWeather }, hold, if (ui.settings.layoutLock || tab == Tab.REST) null else ({ at, id -> home.menu = at?.let { c -> home.root?.localPositionOf(c, Offset(0f, c.size.height.toFloat())) } to id })) { hold(P.SUBJECT_CHANNEL, it) }
                val here = remember(ui.channels, ui.settings, tab, room) { pageOf(ui, tab, room) }
                LaunchedEffect(here?.key) { home.leave() }
                LaunchedEffect(ui.settings.layoutLock) { if (ui.settings.layoutLock) home.stop() }
                BackHandler(tab != Tab.HOME) { tab = Tab.HOME }
                // PIN: wyjscie z ustawien zamyka je od razu, chyba ze prowadzi do ukladania; poza tym po chwili bez dotyku
                var before by remember { mutableStateOf(tab) }
                LaunchedEffect(tab) {
                    if (before == Tab.PANEL && tab != Tab.PANEL && !home.later && !home.editing && side.icon == null) gate.open = false
                    before = tab
                }
                LaunchedEffect(ui.lastTouch, gate.open, tab == Tab.PANEL) {
                    if (gate.open) { delay(if (tab == Tab.PANEL) 300_000 else 60_000); gate.open = false }
                }
                LaunchedEffect(ui.asleep) { if (ui.asleep) { gate.open = false; gate.waiting = emptyList(); gate.forgot = false } }
                LaunchedEffect(gate.blocked) { if (gate.blocked) { delay(30_000); gate.wrong = 0 } }
                // po ustawionym czasie bez dotyku wracamy na ekran glowny
                LaunchedEffect(ui.lastTouch, tab, room, ui.settings.homeAfter, home.busy) {
                    if (!home.busy && tab != Tab.HOME && tab != Tab.PANEL && ui.settings.homeAfter > 0) {
                        delay(ui.settings.homeAfter * 60_000L)
                        tab = Tab.HOME
                    }
                }
                if (!ui.settings.setupDone && ui.link.link != Link.OK) SetupScreen(ui, actions)
                else Row(Modifier.fillMaxSize()) {
                    SideBar(ui, tab, room, items, side, actions) { t, r ->
                        side.sorting = false
                        if (t == Tab.PANEL && !ui.settings.logoSeen) raw.change { it.copy(logoSeen = true) }
                        tab = t; room = r; page = Page.STATUS
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
                        if (home.editing && here != null) EditBar(ui, here, actions, home)
                        else if (home.tiles != 0 && here != null) TileBar(ui, here, actions, home)
                        else Header(ui, { page = Page.BATTERY; visit++; tab = Tab.PANEL }, { tab = Tab.PANEL }, openBell) {
                            if (ui.settings.voiceInfo) actions.listen()
                            else question = Question(
                                "Sterowanie głosem",
                                "Polecenie nagrywa się dopiero, gdy widać „Słucham”. Mowę zamienia na tekst usługa rozpoznawania z tabletu, zwykle Google, która może wysłać nagranie na swoje serwery.",
                                "Dalej",
                            ) {
                                raw.change { it.copy(voiceInfo = true) }
                                actions.listen()
                            }
                        }
                        val boxed = here != null && !here.rest && (here.main || home.busy || ui.settings.layout(here) != null)
                        Spacer(Modifier.height((if (boxed) 18 - TOP else 18).dp))
                        key(tab, room, page) {
                            if (tab == Tab.PANEL && gate.code.isNotEmpty() && !gate.open) Box(Modifier.fillMaxSize().padding(bottom = 24.dp), contentAlignment = Alignment.Center) { PinAsk(gate, null) }
                            else if (tab == Tab.PANEL) key(visit) { SettingsScreen(ui, actions, page, { picking = true }, { tab = Tab.HOME; home.later = true }, actions::shareLook, { own { side.adding = true } }, { gate.making = true }) { question = it } }
                            else if (tab == Tab.SCENES) ScenesPage(ui, asking, hold)
                            else if (tab == Tab.GROUPS) GroupsPage(ui, asking, hold)
                            else if (boxed) BoxesPage(ui, here!!, env, home)
                            else BoxWithConstraints(Modifier.fillMaxSize()) {
                                val width = maxWidth.value.toInt()
                                val list = remember(ui.channels, ui.settings, hidden, here) { here?.let { ownChannels(ui, it, hidden) }.orEmpty() }
                                val quiet = tab == Tab.REST && quietLoose(ui)
                                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                                    if (quiet) QuietCard(ui, env)
                                    if (list.isEmpty()) { if (!quiet) Txt(
                                        if (ui.link.link == Link.OK) "Brak kanałów w tej zakładce." else "Czekam na połączenie z SUPLA...",
                                        T.s24, C.Mut, Modifier.padding(20.dp),
                                    ) }
                                    else Sections(list, here?.compact == true, width, env)
                                }
                            }
                        }
                    }
                }
                SideDialogs(ui, items, tab, side, actions, { question = it }, own)
                if (here != null) HomeDialogs(ui, here, env, home, own)
                NoticePopup(ui, openBell)
                Toast(ui.message)
                bell?.let { seen -> NoticeBox(ui, seen, raw, { bell = null; page = Page.NOTICES; tab = Tab.PANEL }) { bell = null; actions.readNotices() } }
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
                    if (subject == SUBJECT_QUIET) {
                        if (ui.settings.layoutLock) { close(); actions.say("Układ jest zablokowany. Odblokujesz go w Panel → Wygląd.") }
                        else TargetBox(ui, QUIET_ITEM, QUIET_NAME, { "SUPLUS" }, here?.takeIf { p -> !p.rest && Boxes.has(boxesOf(ui, p), QUIET_ITEM) }, actions, own, close)
                    } else if (v != null) HoldBox(full.channels.first { it.id == id }, ui, here, asking, own, close)
                    else if (g != null && group != null) AskBox(g.name.ifBlank { "Grupa $id" }, asks, subject, id, group, actions, close)
                    else if (s != null) AskBox(s.name.ifBlank { "Scena $id" }, asks, subject, id, Ask.SCENE, actions, close)
                    else close()
                }
                lamp?.let { id ->
                    val v = ui.channels.firstOrNull { it.id == id }
                    if (v?.light != null) LampBox(v, asking, { lamp = null; hold(P.SUBJECT_CHANNEL, id) }) { lamp = null } else lamp = null
                }
                if (ui.share != ShareState.Off) ShareBox(ui.share, actions)
                if (ui.lit.isNotEmpty() && ui.warnings.isEmpty()) LitBox(ui.lit, asking, actions::leaveOn)        // pytanie „Na pewno?” ma stanac nad nim
                question?.let { q -> QuestionBox(q) { question = null } }
                if (gate.waiting.isNotEmpty()) Shade({ gate.waiting = emptyList() }) { PinAsk(gate) { gate.waiting = emptyList() } }
                if (gate.forgot) PinForgot(raw, { gate.forgot = false; gate.pass(); gate.making = true }) { gate.forgot = false }
                if (tab == Tab.PANEL && ui.settings.setupDone && gate.code.isEmpty() && !ui.settings.pinAsked && !gate.making) PinOffer({ gate.making = true }) { raw.change { it.copy(pinAsked = true) } }
                if (gate.making) PinMake({ code -> gate.making = false; gate.open = true; raw.change { it.copy(pin = code, pinAsked = true) } }) { gate.making = false }
                if (ui.warnings.isNotEmpty()) WarningBox(ui.warnings, actions::muteWarning)
            }
            if (ui.asleep && ui.settings.saver > 0 && ui.warnings.isEmpty() && ui.lit.isEmpty()) Saver(ui)
            if (ui.blackout) Box(Modifier.fillMaxSize().background(Color.Black))
        }
    }
}

@Composable
private fun Header(ui: UiState, onBattery: () -> Unit, onUpdate: () -> Unit, onBell: () -> Unit, onMic: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 80.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        ClockBox(ui, onBattery)
        WeatherBar(ui, Modifier.weight(1f))
        if (ui.update is UpdateState.Available || ui.update is UpdateState.Downloading)
            Btn(onUpdate, Modifier.size(230.dp, 48.dp).then(if (ui.update is UpdateState.Available && !ui.asleep) Modifier.wave(C.Orange) else Modifier), "Dostępna aktualizacja", style = T.s16, bg = C.Card, fg = C.Orange)
        val (text, color) = linkText(ui.link)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Txt(text.replace(" z SUPLA", "\nz SUPLA").replace("Brak konf", "Brak\nkonf"), T.s16, C.Mut, lines = 2)
        }
        Bell(ui, onBell)
        if (ui.settings.voice) Btn(onMic, Modifier.size(68.dp).border(4.dp, C.Acc.copy(alpha = 0.3f), CircleShape).padding(4.dp), icon = Icons.Mic, iconSize = 26, label = "Mikrofon", bg = C.Acc, fg = C.OnAcc, shape = CircleShape)
    }
}

/** Fala od ramki na zewnatrz. Stan czytamy dopiero przy rysowaniu, wiec ekran nie uklada sie od nowa w kazdej klatce. */
@Composable
private fun Modifier.wave(color: Color): Modifier {
    val k = rememberInfiniteTransition(label = "aktualizacja").animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "aktualizacja")
    return drawBehind {
        fun frame(grow: Float, alpha: Float) = drawRoundRect(
            color.copy(alpha = alpha), Offset(-grow, -grow), Size(size.width + 2 * grow, size.height + 2 * grow), CornerRadius(12.dp.toPx() + grow), Stroke(2.dp.toPx()),
        )
        // dwie fale, druga rusza w polowie drogi pierwszej
        for (shift in listOf(0f, 0.5f)) ((k.value + shift) % 1f).let { frame(14.dp.toPx() * it, 0.9f * (1 - it)) }
        frame(0f, 1f)
    }
}

/** Kafelek ciszy na karcie Pozostale. */
@Composable
private fun QuietCard(ui: UiState, env: TileEnv) = Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).background(C.Card, RoundedCornerShape(20.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Txt("SUPLUS", T.s16.copy(letterSpacing = T.s16.fontSize / 16), C.Mut, lines = 1)
    Box(Modifier.width(540.dp)) { QuietTile(ui, env, big = true) }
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
internal fun Shade(onClick: () -> Unit, light: Boolean = false, step: Any = Unit, content: @Composable () -> Unit) {
    val inside = remember { FocusRequester() }
    val click by rememberUpdatedState(onClick)
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    BackHandler(onBack = onClick)
    LaunchedEffect(keys, step) { if (keys) runCatching { inside.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (light) 0.35f else 0.8f)).pointerInput(Unit) { detectTapGestures { click() } }.then(if (light) Modifier else Modifier.imePadding()),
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
        if (q.yes.isEmpty()) for ((i, x) in q.extra.withIndex()) Btn({ close(); x.second() }, Modifier.fillMaxWidth().height(56.dp), x.first, bg = if (i == 0 && q.first) C.Acc else C.Btn, fg = if (i == 0 && q.first) C.OnAcc else C.Fg)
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

/** Za dlugo wlaczone: zolte jak zapalone swiatlo, z przyciskiem przy kazdym kanale. */
@Composable
private fun LitBox(list: List<Warning>, actions: Actions, leave: () -> Unit) = Shade(leave) {
    Column(
        Modifier.width(760.dp).background(C.Card, RoundedCornerShape(28.dp)).border(3.dp, C.Yellow, RoundedCornerShape(28.dp)).keepTaps().padding(36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Warning, null, Modifier.size(42.dp), tint = C.Yellow)
        Txt("Za długo włączone", T.s36)
        for (w in list.take(4)) Row(
            Modifier.fillMaxWidth().height(72.dp).background(C.Tile, RoundedCornerShape(16.dp)).padding(start = 22.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(Icons.of(w.func), null, Modifier.size(26.dp), tint = if (isPower(w.func)) C.Green else C.Yellow)
            Txt(w.name, T.s24, modifier = Modifier.weight(1f), lines = 1)
            Txt(w.since, T.s24, C.Yellow, lines = 1)
            Btn({ actions.send(Op.B, w.id) }, Modifier.height(52.dp), "Wyłącz", describe = "wyłącz: ${w.name}", bg = C.Acc, fg = C.OnAcc, pad = PaddingValues(horizontal = 22.dp))
        }
        if (list.size > 4) Txt("i jeszcze ${list.size - 4}", T.s20, C.Mut)
        Btn(leave, Modifier.fillMaxWidth().height(60.dp), if (list.size == 1) "Zostaw włączone" else "Zostaw wszystkie włączone")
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
