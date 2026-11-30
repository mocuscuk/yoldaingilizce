package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * A real life role play. The AI plays [role] in [setting], the learner tries to reach [goal].
 * [title] and [goalTr] are spoken in Turkish; the English fields only go to the AI.
 */
data class Scenario(
    val id: String,
    val title: String,
    val lv: String,
    val role: String,
    val setting: String,
    val goal: String,
    val goalTr: String,
    /** Who the AI is, said in Turkish before the start ("Ben resepsiyon görevlisiyim"). */
    val roleTr: String,
)

/** How one scenario went so far. Kept in memory.json. */
@Serializable
data class ScenarioResult(
    val played: Int = 0,
    val reached: Int = 0,
    /** Epoch day of the last time it was played. */
    val lastDay: Long = 0,
)

object Scenarios {
    val ALL = listOf(
        Scenario(
            "cafe", "Kafede sipariş", "A1",
            "a friendly barista in a small cafe", "The learner comes to the counter to order.",
            "order a drink and something to eat, and ask how much it is",
            "bir içecek ve yiyecek bir şey sipariş etmek, sonra fiyatını sormak", "Ben kafedeki baristayım.",
        ),
        Scenario(
            "taxi", "Taksiye binmek", "A1",
            "a taxi driver", "The learner gets into the taxi at the airport.",
            "tell the driver where to go and ask how long the ride takes",
            "şoföre nereye gideceğini söylemek ve yolculuğun ne kadar süreceğini sormak", "Ben taksi şoförüyüm.",
        ),
        Scenario(
            "hotel_room", "Otelde check-in", "A2",
            "a hotel receptionist", "The learner arrives at the hotel to check in. The room you first give them faces a noisy street.",
            "check in and get a different, quieter room",
            "check-in yapmak ve daha sessiz başka bir odaya geçmek", "Ben otelin resepsiyon görevlisiyim.",
        ),
        Scenario(
            "restaurant", "Restoranda yemek", "A2",
            "a waiter in a restaurant", "The learner sits down for dinner. The menu has fish, chicken and a vegetable pasta.",
            "order a main course and a drink, ask what is in one dish, and at the end ask for the bill",
            "ana yemek ve içecek sipariş etmek, bir yemeğin içinde ne olduğunu sormak ve sonunda hesabı istemek", "Ben restorandaki garsonum.",
        ),
        Scenario(
            "directions", "Yol sormak", "A2",
            "a local person on the street", "The learner stops you in a city they do not know.",
            "find out how to get to the train station and how long it takes on foot",
            "tren istasyonuna nasıl gidileceğini ve yürüyerek ne kadar sürdüğünü öğrenmek", "Ben sokakta yürüyen biriyim.",
        ),
        Scenario(
            "weekend_plan", "Hafta sonu planı", "A2",
            "a friend of the learner", "You call the learner to meet up this weekend.",
            "agree on a day, a time and a place to meet",
            "buluşmak için bir gün, saat ve yer üzerinde anlaşmak", "Ben senin bir arkadaşınım.",
        ),
        Scenario(
            "doctor", "Doktordan randevu", "A2",
            "a receptionist at a doctor's office, on the phone", "The learner calls because they feel ill.",
            "say what the problem is and get an appointment for tomorrow",
            "rahatsızlığını anlatmak ve yarın için randevu almak", "Ben doktor muayenehanesinin sekreteriyim, telefondayız.",
        ),
        Scenario(
            "shop_return", "Ürün iadesi", "B1",
            "a shop assistant in an electronics shop", "The learner bought headphones last week and one side does not work. Ask for the receipt at some point.",
            "explain the problem and get a refund or a new pair",
            "sorunu anlatmak ve paranı geri almak ya da yenisiyle değiştirmek", "Ben elektronik mağazasında satış görevlisiyim.",
        ),
        Scenario(
            "flight", "Uçuş iptal oldu", "B1",
            "an airline agent at the airport desk", "The learner's flight to London was just cancelled.",
            "get a seat on the next flight and ask about a meal or hotel voucher",
            "bir sonraki uçuşta yer almak ve yemek ya da otel kuponu istemek", "Ben havayolu şirketinin görevlisiyim.",
        ),
        Scenario(
            "work_meeting", "İş toplantısı", "B1",
            "the learner's manager in a weekly team meeting", "The team is reviewing a project that is a bit late.",
            "give a short update on your work and suggest a new deadline with a reason",
            "işin hakkında kısa bilgi vermek ve gerekçesiyle yeni bir teslim tarihi önermek", "Ben senin yöneticinim, haftalık toplantıdayız.",
        ),
        Scenario(
            "opinion", "Fikrini söyle", "B1",
            "a colleague having coffee with the learner", "You ask the learner what they think about working from home.",
            "give your opinion with at least two reasons and ask for the colleague's opinion",
            "en az iki gerekçeyle fikrini söylemek ve iş arkadaşının fikrini sormak", "Ben senin iş arkadaşınım, kahve molasındayız.",
        ),
        Scenario(
            "delivery", "Kargo gelmedi", "B1",
            "a customer service agent of an online shop, on the phone", "The learner's order should have arrived three days ago.",
            "find out where the package is and get a delivery date",
            "kargonun nerede olduğunu öğrenmek ve bir teslim tarihi almak", "Ben online mağazanın müşteri temsilcisiyim, telefondayız.",
        ),
        Scenario(
            "disagree", "Kibarca itiraz", "B2",
            "a colleague who proposes moving the team meeting to Friday evening", "You are sure your idea is good.",
            "politely disagree, explain why, and agree on another time",
            "kibarca itiraz etmek, nedenini açıklamak ve başka bir saatte anlaşmak", "Ben senin iş arkadaşınım.",
        ),
        Scenario(
            "negotiate", "Pazarlık", "B2",
            "a supplier selling office chairs", "The learner wants to buy twenty chairs. Your first price is high and you only give a discount if they argue well.",
            "get at least ten percent discount or free delivery",
            "en az yüzde on indirim ya da ücretsiz teslimat almak", "Ben ofis sandalyesi satan bir tedarikçiyim.",
        ),
        Scenario(
            "interview", "İş görüşmesi", "B2",
            "an interviewer for a project coordinator job", "This is a short job interview.",
            "talk about one of your strengths with a real example and ask one question about the job",
            "bir güçlü yönünü gerçek bir örnekle anlatmak ve iş hakkında bir soru sormak", "Ben iş görüşmesini yapan kişiyim.",
        ),
    )

    fun byId(id: String): Scenario? = ALL.firstOrNull { it.id == id }

    /**
     * The next scenario to play: one a step below up to a step above the learner's [level],
     * the least played first, then the one not played for longest. [avoid] is skipped when possible.
     */
    fun next(
        level: String,
        results: Map<String, ScenarioResult>,
        avoid: String = "",
        random: Random = Random.Default,
    ): Scenario {
        val lv = levelIndex(level)
        val fit = ALL.filter { levelIndex(it.lv) in (lv - 1)..(lv + 1) }.ifEmpty { ALL }
        val pool = fit.filter { it.id != avoid }.ifEmpty { fit }
        fun played(s: Scenario) = results[s.id]?.played ?: 0
        fun last(s: Scenario) = results[s.id]?.lastDay ?: 0
        val least = pool.minOf { played(it) }
        val fresh = pool.filter { played(it) == least }
        val oldest = fresh.minOf { last(it) }
        return fresh.filter { last(it) == oldest }.random(random)
    }

    /** Counts one more play, and a reached goal. */
    fun record(results: Map<String, ScenarioResult>, id: String, reached: Boolean, today: Long): Map<String, ScenarioResult> {
        val old = results[id] ?: ScenarioResult()
        return results + (id to old.copy(played = old.played + 1, reached = old.reached + if (reached) 1 else 0, lastDay = today))
    }
}
