package app.pane.agenda.data

/**
 * Starting plans for a new epic: sections, each with tasks dated so many days before the big day.
 * Every date moves when the epic's date moves.
 */
object Templates {
    data class Item(val title: String, val daysBefore: Int?, val children: List<Item> = emptyList())
    data class Section(val title: String, val items: List<Item>)
    data class Template(val name: String, val sections: List<Section>) {
        val taskCount: Int get() = sections.sumOf { s -> s.items.sumOf { 1 + it.children.size } }
    }

    private fun t(title: String, days: Int?, vararg kids: Item) = Item(title, days, kids.toList())

    val wedding = Template(
        "Wedding",
        listOf(
            Section("Venue", listOf(
                t("Book the reception venue", 180),
                t("Decor and stage", 90, t("Shortlist decorators", 105), t("Confirm the flower theme", 98)),
                t("Seating plan", 28),
            )),
            Section("Church", listOf(
                t("Meet the vicar", 180),
                t("Marriage preparation course", 120),
                t("Banns in both parishes", 21),
            )),
            Section("Invitations", listOf(
                t("Guest list", 150),
                t("Print the cards", 90, t("Wording in English and Malayalam", 100)),
                t("Hand-deliver to family", 60),
            )),
            Section("Food", listOf(
                t("Book the caterer", 120),
                t("Tasting session", 90),
                t("Final head count to caterer", 7),
            )),
            Section("Clothes and gold", listOf(
                t("Wedding saree and suit", 90),
                t("Fittings", 30),
                t("Gold and rings", 60),
            )),
            Section("Photography", listOf(
                t("Book the photographer", 150),
                t("Pre-wedding shoot", 45),
            )),
            Section("Travel and stay", listOf(
                t("Flights for family from abroad", 120),
                t("Rooms for out-of-town guests", 60),
            )),
        ),
    )

    val houseMove = Template(
        "House move",
        listOf(
            Section("Before", listOf(
                t("Give notice to the landlord", 60),
                t("Book packers and movers", 30),
                t("Declutter and sell", 21),
            )),
            Section("Paperwork", listOf(
                t("Update address: bank, Aadhaar, gas", 7),
                t("Move the internet connection", 14),
            )),
            Section("Moving day", listOf(
                t("Pack an essentials box", 1),
                t("Meter readings at both places", 0),
            )),
        ),
    )

    val trip = Template(
        "Trip",
        listOf(
            Section("Book", listOf(t("Flights or trains", 45), t("Stay", 40))),
            Section("Prepare", listOf(t("Packing list", 3), t("Cash and cards", 2))),
            Section("Plan", listOf(t("Day-by-day plan", 10))),
        ),
    )

    val blank = Template("Blank", emptyList())

    val all = listOf(wedding, houseMove, trip, blank)
}
