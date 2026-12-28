package io.github.lector81.suplus.core

/**
 * Ochrona baterii tabletu: laduje do gornego progu i pozwala jej odpoczac do dolnego, sterujac gniazdkiem z ladowarka.
 * Gniazdko jest wylaczane zawsze tylko na czas. Gdy panel przestanie dzialac albo straci siec, ladowanie wroci samo.
 */
class Charger {
    /** ms = na jak dlugo wylaczyc gniazdko; ON = wlacz. */
    enum class Step(val ms: Int) { NONE(0), ON(0), REST(3_600_000), CYCLE(10_000) }

    private var charge: Boolean? = null
    private var sentAt = NEVER
    private var armedAt = NEVER
    private var since = 0L
    private var base = 0
    private var tries = 0
    private var warned = false
    private var lowSaid = false
    private var cycling = false

    var text = ""
        private set
    /** Ostrzezenie do pokazania raz. */
    var alert: String? = null
        private set
    /** Gniazdko jest wylaczone na nasze polecenie. */
    val resting get() = charge == false || cycling

    fun takeAlert(): String? = alert.also { alert = null }

    /** on = stan gniazdka, null = brak lacznosci z nim. plugged = tablet dostaje prad. */
    fun tick(level: Int, plugged: Boolean, on: Boolean?, low: Int, high: Int, now: Long): Step {
        if (plugged) lowSaid = false
        else if (level <= 15 && !lowSaid) {
            lowSaid = true
            alert = "Zostało $level%, a tablet się nie ładuje. Sprawdź ładowarkę i gniazdko."
        }
        if (on == null) {
            since = now
            text = "Brak łączności z gniazdkiem. Gdy było wyłączone, włączy się samo najpóźniej po godzinie."
            return Step.NONE
        }
        val settled = now - sentAt > 30_000
        if (cycling && on && settled) cycling = false
        var c = charge ?: on
        // miedzy progami reczne wlaczenie albo wylaczenie gniazdka ma pierwszenstwo
        if (level <= low) c = true
        else if (level >= high) c = false
        else if (settled && charge != null && !cycling) c = on
        if (c != charge) {
            charge = c
            since = now
            base = level
            tries = 0
            warned = false
            cycling = false
        }
        val step = if (c) charging(level, plugged, on, now, settled) else resting(plugged, on, now, settled)
        text = when {
            c -> if (warned) "Gniazdko jest włączone, ale tablet się nie ładuje." else "Ładowanie do $high%."
            else -> if (warned) "Gniazdko jest wyłączone, a tablet nadal się ładuje." else "Bateria odpoczywa, ładowanie od $low%."
        }
        return step
    }

    private fun charging(level: Int, plugged: Boolean, on: Boolean, now: Long, settled: Boolean): Step {
        if (!on) return if (settled) send(Step.ON, now) else Step.NONE
        if (plugged && level > base) {
            base = level
            since = now
            tries = 0
            warned = false
        }
        val wait = now - since
        if (wait <= 120_000 || plugged && wait <= 1_800_000) return Step.NONE
        if (tries < 3) {                                     // niektore ladowarki i tablety ruszaja dopiero po odlaczeniu pradu
            tries++
            since = now
            cycling = true
            return send(Step.CYCLE, now)
        }
        if (!warned) {
            warned = true
            alert = "Gniazdko jest włączone, ale bateria się nie ładuje ($level%). Sprawdź ładowarkę i kabel."
        }
        return Step.NONE
    }

    private fun resting(plugged: Boolean, on: Boolean, now: Long, settled: Boolean): Step {
        if (on) {
            since = now
            return if (settled) send(Step.REST, now) else Step.NONE
        }
        if (plugged && now - since > 180_000 && !warned) {
            warned = true
            alert = "Gniazdko jest wyłączone, a tablet nadal się ładuje. Sprawdź, czy wybrane jest właściwe gniazdko."
        }
        return if (now - armedAt >= 1_200_000) send(Step.REST, now) else Step.NONE
    }

    private fun send(s: Step, now: Long): Step {
        sentAt = now
        if (s == Step.REST) armedAt = now
        return s
    }

    private companion object {
        const val NEVER = -10_000_000L
    }
}
