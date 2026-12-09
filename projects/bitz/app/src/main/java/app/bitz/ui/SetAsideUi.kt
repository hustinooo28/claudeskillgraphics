package app.bitz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*

/**
 * Set Aside: money kept for one irregular cost (padala, school fees, medicine, a birthday).
 * It's a goal with a date it's needed by. Safe to spend holds back what's still missing when the date
 * comes before the next income, and "Use it" records the spend without touching the jar again.
 */
@Composable
fun SetAsideForm(s: Sheet.EditSetAside, data: AppData) {
    val g = s.goal
    val cur = data.settings.currency
    var name by remember { mutableStateOf(g?.name ?: "") }
    var target by remember { mutableStateOf(g?.target?.plain() ?: "") }
    var due by remember { mutableStateOf(g?.deadlineEpochDay ?: addMonths(today(), 1)) }
    var repeat by remember { mutableStateOf(g?.repeat ?: Repeat.NONE) }

    FormTitle(if (g == null) "Set aside" else "Edit set-aside", "For a cost that doesn't come every week: padala, fees, medicine, a birthday.")
    if (g == null) {
        ChoiceRow(setAsideTemplates, setAsideTemplates.firstOrNull { it.name == name }, { it.name }) { t ->
            name = t.name; repeat = t.repeat; due = addMonths(today(), t.months)
        }
        Spacer(Modifier.height(12.dp))
    }
    Field(name, { name = it.take(40) }, "What is it for?")
    Spacer(Modifier.height(10.dp))
    Field(target, { target = it }, "How much will you need?", number = true, prefix = cur)
    DateField("Needed by", due, { due = it ?: due })
    FieldLabel("Comes back")
    ChoiceRow(listOf(Repeat.NONE, Repeat.MONTHLY, Repeat.YEARLY), repeat, { if (it == Repeat.NONE) "Just once" else it.label }) { repeat = it }
    val amt = target.toAmount()
    if (amt > 0) {
        val weeks = ((due - today()) / 7.0).let { kotlin.math.ceil(it).toInt() }.coerceAtLeast(1)
        val left = amt - (g?.saved ?: 0.0)
        if (left > 0) Text("About ${money(kotlin.math.ceil(left / weeks), cur, false)} a week until ${due.pretty()}. Bitz keeps it out of what you can spend.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 10.dp))
    }
    FormActions(
        "Save", name.isNotBlank() && amt > 0,
        onSave = {
            Repo.upsertGoal((g ?: Goal(name = "", target = 0.0, kind = GoalKind.SET_ASIDE)).copy(
                name = name.trim(), target = amt, deadlineEpochDay = due, repeat = repeat, kind = GoalKind.SET_ASIDE))
        },
        onDelete = g?.let { { Repo.deleteGoal(it.id) } },
    )
}

/** "Use it": the padala was sent, the fees were paid. Records the spend from the set-aside, not the jar. */
@Composable
fun UseSetAsideForm(s: Sheet.UseSetAside, data: AppData) {
    val ui = LocalUi.current
    val g = data.goals.find { it.id == s.goalId } ?: return
    val cur = data.settings.currency
    var amount by remember { mutableStateOf(g.saved.plain()) }
    val amt = amount.toAmount()
    FormTitle("Use ${g.name}", "${money(g.saved, cur)} kept aside. Your jar stays the same.")
    Field(amount, { amount = it }, "Amount used", number = true, prefix = cur,
        supporting = if (amt > g.saved + 0.005) "Only ${money(g.saved, cur)} is set aside" else null)
    if (g.repeat != Repeat.NONE) Text("It comes back ${g.repeat.label.lowercase()}, so Bitz starts setting aside for the next one.",
        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
    FormActions(
        "Record it", amt > 0 && amt <= g.saved + 0.005,
        sound = Feel.Kind.COIN,
        run = {
            Repo.useSetAside(g.id, amt) ?: run { ui.toast("Recorded ${money(amt, cur, false)} for ${g.name}."); null }
        },
    )
}

/** The Goals tab's Set aside list: what's kept, by when, and one button to use it or add to it. */
@Composable
fun SetAsideList(asides: List<Goal>, cur: String) {
    val ui = LocalUi.current
    ListCard {
        if (asides.isEmpty()) {
            ListRow("Prepare for padala, fees or medicine", "Keep money aside for costs that don't come every week", "Start") {
                ui.sheet(Sheet.EditSetAside())
            }
        }
        asides.forEachIndexed { i, g ->
            if (i > 0) Hairline()
            val ready = g.saved >= g.target - 0.005
            ListRow(
                g.name,
                (g.deadlineEpochDay?.let { "Needed ${it.relative()}" } ?: "No date") +
                    (if (g.repeat != Repeat.NONE) " · ${g.repeat.label.lowercase()}" else "") +
                    (if (ready) " · ready" else " · ${money(g.target - g.saved, cur, false)} to go"),
                money(g.saved, cur, false), "of ${money(g.target, cur, false)}",
                onClick = { ui.sheet(Sheet.EditSetAside(g)) },
            )
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!ready) PrimaryButton("Add", Modifier.weight(1f)) { ui.sheet(Sheet.Contribute(g.id)) }
                if (g.saved > 0) GhostButton("Use it", Modifier.weight(1f)) { ui.sheet(Sheet.UseSetAside(g.id)) }
            }
        }
    }
}
