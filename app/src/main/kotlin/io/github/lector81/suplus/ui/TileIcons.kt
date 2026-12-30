package io.github.lector81.suplus.ui

private const val METER = "gauge battery bolt clock solar wind rain sun drop hot bell box fish heart"

/** Ikony z [ROOM_ICONS], ktore pasuja do rodzaju kanalu. Pusta lista = zostaje tylko automatyczna, np. brama ma wlasny wybor rodzaju. */
internal fun iconsFor(func: Int): List<String> = when (func) {
    10 -> "gate door key lock house"
    90 -> "door key lock house warehouse building"
    130 -> "washer fridge tv computer server wifi print sound gamepad charge fan kitchen mug radiator hot robot broom bulb tree spa fish bolt power tools bed"
    140, 300, 180, 185, 190, 200, 205 -> "sun moon star couch bed kitchen bath stairs tv door warehouse tree seedling swim building baby computer"
    960 -> "drop tap swim spa seedling radiator fish shower"
    970 -> "fire hot radiator solar sun snow"
    500, 510 -> "tap fire seedling shower radiator swim washer"
    50, 100 -> "door gate lock key mailbox box fridge house"
    60, 70 -> "gate warehouse car lock barrier"
    120, 125, 230 -> "house bed kitchen bath couch lock stairs"
    240 -> "bell box house"
    1010 -> "motion shield camera paw stairs car door"
    1030, 1040, 1050 -> "smoke fire bell shield"
    1000, 80 -> "tap washer bath toilet shower kitchen"
    40, 42, 45 -> "house couch bed bath kitchen baby tree sun snow hot fire warehouse swim spa fridge seedling radiator building"
    310, 315 -> "plug solar house charge gauge battery washer industry building"
    320 -> "fire hot radiator kitchen"
    330 -> "tap shower seedling swim house"
    340 -> "radiator fire hot house"
    250 -> "wind fan"
    260 -> "sun rain wind"
    270 -> "rain drop"
    980, 981, 982 -> "drop toilet rain seedling swim box"
    1020, 235, 236, 990 -> "bell shield lock key mailbox motion power plug bolt washer car drop fire box clock"
    210, 220, 280, 350, 360, 520, 530 -> METER
    else -> ""
}.split(' ').filter { it.isNotEmpty() }
